package net.iakee.hivemind.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Development-only, error-tolerant live UI hot-reloader.
 *
 * <p>Watches {@code client/gui/*.java} and {@code HiveMindSettingsScreen.java} when running in a
 * Fabric dev environment (excluding {@code fabric.client.gametest}), compiles edits in the background
 * via {@link JavaCompiler}, swaps a child-first {@link URLClassLoader}, and hosts UI screens behind
 * an error boundary so compile or runtime mistakes show a non-fatal overlay and auto-recover on save.
 */
@Environment(EnvType.CLIENT)
public final class DevUiHotReload {
    private static final String GUI_PACKAGE_PREFIX = "net.iakee.hivemind.client.gui.";
    private static final String SETTINGS_SCREEN_CLASS = "net.iakee.hivemind.client.HiveMindSettingsScreen";
    private static final long DEBOUNCE_MS = 250L;

    private static final Object STATE_LOCK = new Object();
    private static volatile boolean initialized = false;
    private static volatile boolean enabled = false;
    private static volatile @Nullable Path projectRoot = null;
    private static volatile @Nullable Path guiSourceDir = null;
    private static volatile @Nullable Path clientSourceDir = null;
    private static volatile @Nullable JavaCompiler compiler = null;
    private static volatile @Nullable ChildFirstClassLoader activeClassLoader = null;
    private static volatile @Nullable String lastCompileError = null;
    private static volatile int lastShownErrorGeneration = -1;
    private static volatile int compileGeneration = 0;

    private static final AtomicInteger SUCCESS_GENERATION = new AtomicInteger(0);
    private static final AtomicInteger ERROR_GENERATION = new AtomicInteger(0);

    private static @Nullable ExecutorService compileExecutor;

    private DevUiHotReload() {
    }

    public static void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!FabricLoader.getInstance().isDevelopmentEnvironment()
            || Boolean.getBoolean("fabric.client.gametest")
            || FabricLoader.getInstance().isModLoaded("hivemind-test")) {
            return;
        }
        Path root = locateProjectRoot();
        if (root == null) {
            HiveMindMod.LOGGER.debug("Dev UI hot-reload disabled: source root not found from {}", Path.of("").toAbsolutePath());
            return;
        }
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        if (javac == null) {
            HiveMindMod.LOGGER.warn("Dev UI hot-reload disabled: JDK JavaCompiler unavailable (running on JRE?).");
            return;
        }
        Path guiDir = root.resolve("src/main/java/net/iakee/hivemind/client/gui");
        Path clientDir = root.resolve("src/main/java/net/iakee/hivemind/client");
        if (!Files.isDirectory(guiDir) || !Files.isRegularFile(clientDir.resolve("HiveMindSettingsScreen.java"))) {
            return;
        }

        projectRoot = root;
        guiSourceDir = guiDir;
        clientSourceDir = clientDir;
        compiler = javac;
        compileExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "HiveMind-UI-Compiler");
            t.setDaemon(true);
            return t;
        });
        enabled = true;
        startWatcherThread(guiDir, clientDir);
        HiveMindMod.LOGGER.info("Dev UI hot-reload enabled (watching {} and HiveMindSettingsScreen.java).", guiDir);
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean isReloadableClassName(@Nullable String className) {
        if (className == null) {
            return false;
        }
        return className.startsWith(GUI_PACKAGE_PREFIX)
            || className.equals(SETTINGS_SCREEN_CLASS)
            || className.startsWith(SETTINGS_SCREEN_CLASS + "$");
    }

    public static boolean isActiveScreen(@Nullable Minecraft minecraft, Screen candidate) {
        if (minecraft == null || candidate == null) {
            return false;
        }
        Screen current = minecraft.gui.screen();
        if (current == candidate) {
            return true;
        }
        return current instanceof DevHotReloadHostScreen host && host.delegate == candidate;
    }

    public static Screen createScreen(Class<? extends Screen> screenClass, @Nullable Screen parent) {
        if (!enabled) {
            return instantiateDirect(screenClass.getName(), parent, null, null, null);
        }
        Screen safeParent = unwrapScreen(parent);
        ScreenDescriptor descriptor = new ScreenDescriptor(screenClass.getName(), safeParent, safeParent, null, null, null, null);
        return new DevHotReloadHostScreen(descriptor, instantiateFromActiveLoader(descriptor));
    }

    public static Screen createInventorySlotsScreen(
        @Nullable Screen parent,
        @Nullable String targetHiveId,
        @Nullable String targetHiveDisplayName,
        @Nullable HiveSettings initialSettings
    ) {
        String className = net.iakee.hivemind.client.gui.HiveMindInventorySlotsScreen.class.getName();
        if (!enabled) {
            return instantiateSlotScreenDirect(className, parent, targetHiveId, targetHiveDisplayName, initialSettings);
        }
        Screen safeParent = unwrapScreen(parent);
        ScreenDescriptor descriptor = new ScreenDescriptor(className, safeParent, safeParent, null, targetHiveId, targetHiveDisplayName, initialSettings);
        return new DevHotReloadHostScreen(descriptor, instantiateFromActiveLoader(descriptor));
    }

    public static Screen createSettingsScreen(Screen lastScreen, Options options) {
        if (!enabled) {
            return new HiveMindSettingsScreen(lastScreen, options);
        }
        Screen safeParent = unwrapScreen(lastScreen);
        ScreenDescriptor descriptor = new ScreenDescriptor(SETTINGS_SCREEN_CLASS, safeParent, null, null, null, null, null);
        return new DevHotReloadHostScreen(descriptor, instantiateFromActiveLoader(descriptor));
    }

    public static void tick(Minecraft minecraft) {
        if (!enabled || minecraft == null) {
            return;
        }
        Screen current = minecraft.gui.screen();
        if (current != null && !(current instanceof DevHotReloadHostScreen) && isReloadableClassName(current.getClass().getName())) {
            ScreenDescriptor descriptor = extractDescriptor(current);
            minecraft.gui.setScreen(new DevHotReloadHostScreen(descriptor, current));
            return;
        }

        if (current instanceof DevHotReloadHostScreen host) {
            host.syncWithLatestGeneration();
            return;
        }

        String compileError = lastCompileError;
        int errGen = ERROR_GENERATION.get();
        if (compileError != null && errGen != lastShownErrorGeneration && minecraft.player != null) {
            lastShownErrorGeneration = errGen;
            minecraft.player.sendSystemMessage(
                Component.literal("[HiveMind HotReload] UI compile failed (non-fatal). Press H or open Settings to view error.")
                    .withStyle(ChatFormatting.RED)
            );
        }
    }

    public static void triggerManualReload() {
        if (enabled) {
            submitCompile();
        }
    }

    private static @Nullable String getLastCompileError() {
        return lastCompileError;
    }

    public static @Nullable Screen unwrapDelegate(@Nullable Screen screen) {
        if (screen instanceof DevHotReloadHostScreen host) {
            return host.delegate;
        }
        return screen;
    }

    private static @Nullable Screen unwrapScreen(@Nullable Screen screen) {
        if (screen instanceof DevHotReloadHostScreen host) {
            return host.descriptor.parent;
        }
        return screen;
    }

    private static void startWatcherThread(Path guiDir, Path clientDir) {
        Thread watcher = new Thread(() -> {
            try (WatchService ws = FileSystems.getDefault().newWatchService()) {
                guiDir.register(
                    ws,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE
                );
                clientDir.register(
                    ws,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY
                );
                while (!Thread.currentThread().isInterrupted()) {
                    WatchKey key = ws.take();
                    Path watchedDir = (Path) key.watchable();
                    boolean relevant = false;
                    for (WatchEvent<?> event : key.pollEvents()) {
                        if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                            relevant = true;
                            continue;
                        }
                        Object ctx = event.context();
                        if (ctx instanceof Path filePath && isRelevantChange(watchedDir, guiDir, clientDir, filePath.toString())) {
                            relevant = true;
                        }
                    }
                    key.reset();
                    if (!relevant) {
                        continue;
                    }
                    Thread.sleep(DEBOUNCE_MS);
                    // Drain any extra bursts before compiling once.
                    while (true) {
                        WatchKey extra = ws.poll();
                        if (extra == null) {
                            break;
                        }
                        extra.pollEvents();
                        extra.reset();
                    }
                    submitCompile();
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                HiveMindMod.LOGGER.warn("Dev UI hot-reload watcher stopped: {}", e.getMessage());
            }
        }, "HiveMind-UI-Watcher");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static boolean isRelevantChange(Path watchedDir, Path guiDir, Path clientDir, String fileName) {
        if (!fileName.endsWith(".java")) {
            return false;
        }
        if (watchedDir.equals(guiDir)) {
            return true;
        }
        return watchedDir.equals(clientDir) && "HiveMindSettingsScreen.java".equals(fileName);
    }

    private static void submitCompile() {
        ExecutorService exec = compileExecutor;
        if (exec == null) {
            return;
        }
        exec.submit(DevUiHotReload::compileUiSourcesSafely);
    }

    private static void compileUiSourcesSafely() {
        JavaCompiler javac = compiler;
        Path root = projectRoot;
        Path guiDir = guiSourceDir;
        Path clientDir = clientSourceDir;
        if (javac == null || root == null || guiDir == null || clientDir == null) {
            return;
        }

        List<Path> sourceFiles = new ArrayList<>();
        try (Stream<Path> walk = Files.list(guiDir)) {
            walk.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".java"))
                .forEach(sourceFiles::add);
        } catch (IOException e) {
            recordCompileFailure("Failed to list UI sources: " + e.getMessage());
            return;
        }
        Path settingsSource = clientDir.resolve("HiveMindSettingsScreen.java");
        if (Files.isRegularFile(settingsSource)) {
            sourceFiles.add(settingsSource);
        }
        if (sourceFiles.isEmpty()) {
            return;
        }

        int nextGen;
        synchronized (STATE_LOCK) {
            nextGen = ++compileGeneration;
        }
        Path outDir = root.resolve("build/dev-hotreload/gen-" + nextGen);
        try {
            deleteRecursively(outDir);
            Files.createDirectories(outDir);
        } catch (IOException e) {
            recordCompileFailure("Failed to create hot-reload output directory: " + e.getMessage());
            return;
        }

        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fm = javac.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units = fm.getJavaFileObjectsFromPaths(sourceFiles);
            List<String> options = List.of(
                "-classpath", buildCompileClasspath(root),
                "-d", outDir.toAbsolutePath().toString(),
                "-proc:none"
            );
            StringWriter compilerOut = new StringWriter();
            boolean ok = Boolean.TRUE.equals(javac.getTask(compilerOut, fm, diagnostics, options, null, units).call());
            if (!ok) {
                StringBuilder sb = new StringBuilder();
                for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
                    if (d.getKind() == Diagnostic.Kind.ERROR) {
                        String file = d.getSource() != null ? Path.of(d.getSource().toUri()).getFileName().toString() : "<unknown>";
                        sb.append(file).append(':').append(d.getLineNumber()).append(": ")
                            .append(d.getMessage(Locale.ROOT)).append('\n');
                    }
                }
                if (sb.isEmpty()) {
                    sb.append(compilerOut);
                }
                if (sb.isEmpty()) {
                    sb.append("Compilation failed with unknown diagnostics.");
                }
                recordCompileFailure(sb.toString().trim());
                return;
            }

            ChildFirstClassLoader nextLoader = new ChildFirstClassLoader(
                new URL[]{outDir.toUri().toURL()},
                DevUiHotReload.class.getClassLoader()
            );
            ChildFirstClassLoader previousLoader;
            synchronized (STATE_LOCK) {
                previousLoader = activeClassLoader;
                activeClassLoader = nextLoader;
                lastCompileError = null;
                lastShownErrorGeneration = -1;
            }
            SUCCESS_GENERATION.incrementAndGet();
            HiveMindMod.LOGGER.info("Dev UI hot-reload compiled generation {} cleanly.", nextGen);
            closeQuietly(previousLoader);
            cleanupOldGenerations(root.resolve("build/dev-hotreload"), outDir);
        } catch (Throwable t) {
            recordCompileFailure(formatThrowable(t));
        }
    }

    private static void recordCompileFailure(String message) {
        synchronized (STATE_LOCK) {
            lastCompileError = message;
        }
        ERROR_GENERATION.incrementAndGet();
        HiveMindMod.LOGGER.warn("Dev UI hot-reload compile error (non-fatal):\n{}", message);
    }

    private static String buildCompileClasspath(Path root) {
        Set<String> entries = new LinkedHashSet<>();
        String sysCp = System.getProperty("java.class.path");
        if (sysCp != null && !sysCp.isBlank()) {
            for (String part : sysCp.split(File.pathSeparator)) {
                if (!part.isBlank()) {
                    entries.add(part);
                }
            }
        }
        Path mainClasses = root.resolve("build/classes/java/main");
        if (Files.isDirectory(mainClasses)) {
            entries.add(mainClasses.toAbsolutePath().toString());
        }
        Path mainResources = root.resolve("build/resources/main");
        if (Files.isDirectory(mainResources)) {
            entries.add(mainResources.toAbsolutePath().toString());
        }
        // Reflection fallback for Fabric Loom's Knot classpath so javac resolves Minecraft + Fabric jars cleanly.
        try {
            Class<?> launcherBase = Class.forName("net.fabricmc.loader.impl.launch.FabricLauncherBase");
            Object launcher = launcherBase.getMethod("getLauncher").invoke(null);
            if (launcher != null) {
                Object cpObj = launcher.getClass().getMethod("getClassPath").invoke(launcher);
                if (cpObj instanceof Iterable<?> paths) {
                    for (Object p : paths) {
                        if (p instanceof Path path) {
                            entries.add(path.toAbsolutePath().toString());
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return String.join(File.pathSeparator, entries);
    }

    private static @Nullable Path locateProjectRoot() {
        Path cur = Path.of("").toAbsolutePath();
        for (int i = 0; i < 5 && cur != null; i++) {
            if (Files.isDirectory(cur.resolve("src/main/java/net/iakee/hivemind/client/gui"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        return null;
    }

    private static @Nullable Screen instantiateFromActiveLoader(ScreenDescriptor descriptor) {
        ClassLoader loader = activeClassLoader != null ? activeClassLoader : DevUiHotReload.class.getClassLoader();
        return instantiateWithLoader(loader, descriptor);
    }

    private static Screen instantiateDirect(
        String className,
        @Nullable Screen parent,
        @Nullable Screen rootParent,
        HiveMindStateSyncPayload.@Nullable HiveSummary targetHive,
        @Nullable ClassLoader customLoader
    ) {
        ClassLoader loader = customLoader != null ? customLoader : DevUiHotReload.class.getClassLoader();
        try {
            return createInstance(loader, className, parent, rootParent, targetHive);
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to instantiate screen " + className, t);
        }
    }

    private static @Nullable Screen instantiateWithLoader(ClassLoader loader, ScreenDescriptor descriptor) {
        try {
            return createInstance(loader, descriptor);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Screen instantiateSlotScreenDirect(
        String className,
        @Nullable Screen parent,
        @Nullable String targetHiveId,
        @Nullable String targetHiveDisplayName,
        @Nullable HiveSettings initialSettings
    ) {
        try {
            return createInstance(
                DevUiHotReload.class.getClassLoader(),
                new ScreenDescriptor(className, parent, parent, null, targetHiveId, targetHiveDisplayName, initialSettings)
            );
        } catch (Throwable t) {
            throw new IllegalStateException("Failed to instantiate screen " + className, t);
        }
    }

    private static Screen createInstance(
        ClassLoader loader,
        String className,
        @Nullable Screen parent,
        @Nullable Screen rootParent,
        HiveMindStateSyncPayload.@Nullable HiveSummary targetHive
    ) throws Exception {
        return createInstance(loader, new ScreenDescriptor(className, parent, rootParent, targetHive, null, null, null));
    }

    private static Screen createInstance(ClassLoader loader, ScreenDescriptor descriptor) throws Exception {
        Class<?> cls = loader.loadClass(descriptor.className);
        if (SETTINGS_SCREEN_CLASS.equals(descriptor.className)) {
            Constructor<?> ctor = cls.getConstructor(Screen.class, Options.class);
            return (Screen) ctor.newInstance(descriptor.parent, Minecraft.getInstance().options);
        }
        if (descriptor.slotTargetHiveId != null || descriptor.slotInitialSettings != null) {
            try {
                Constructor<?> ctor = cls.getConstructor(Screen.class, String.class, String.class, HiveSettings.class);
                return (Screen) ctor.newInstance(
                    descriptor.parent,
                    descriptor.slotTargetHiveId,
                    descriptor.slotTargetHiveDisplayName,
                    descriptor.slotInitialSettings
                );
            } catch (NoSuchMethodException ignored) {
            }
        }
        if (descriptor.targetHive != null) {
            try {
                Constructor<?> ctor = cls.getConstructor(Screen.class, Screen.class, HiveMindStateSyncPayload.HiveSummary.class);
                return (Screen) ctor.newInstance(descriptor.parent, descriptor.rootParent, descriptor.targetHive);
            } catch (NoSuchMethodException ignored) {
            }
        }
        if (descriptor.rootParent != null) {
            try {
                Constructor<?> ctor = cls.getConstructor(Screen.class, Screen.class);
                return (Screen) ctor.newInstance(descriptor.parent, descriptor.rootParent);
            } catch (NoSuchMethodException ignored) {
            }
        }
        Constructor<?> ctor = cls.getConstructor(Screen.class);
        return (Screen) ctor.newInstance(descriptor.parent);
    }

    private static ScreenDescriptor extractDescriptor(Screen screen) {
        Screen parent = readScreenField(screen, "parent", null);
        if (parent == null) {
            parent = readScreenField(screen, "lastScreen", null);
        }
        parent = unwrapScreen(parent);
        Screen rootParent = unwrapScreen(readScreenField(screen, "rootParent", parent));
        HiveMindStateSyncPayload.HiveSummary targetHive = readHiveSummaryField(screen, "targetHive");
        return new ScreenDescriptor(screen.getClass().getName(), parent, rootParent, targetHive, null, null, null);
    }

    private static @Nullable Screen readScreenField(Object instance, String fieldName, @Nullable Screen fallback) {
        Class<?> cls = instance.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object val = f.get(instance);
                return val instanceof Screen s ? s : fallback;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (Throwable t) {
                return fallback;
            }
        }
        return fallback;
    }

    private static HiveMindStateSyncPayload.@Nullable HiveSummary readHiveSummaryField(Object instance, String fieldName) {
        Class<?> cls = instance.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object val = f.get(instance);
                return val instanceof HiveMindStateSyncPayload.HiveSummary h ? h : null;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            List<Path> paths = walk.sorted((a, b) -> b.compareTo(a)).toList();
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
        }
    }

    private static void cleanupOldGenerations(Path baseDir, Path keepDir) {
        try (Stream<Path> walk = Files.list(baseDir)) {
            walk.filter(p -> !p.equals(keepDir) && p.getFileName().toString().startsWith("gen-"))
                .forEach(p -> {
                    try {
                        deleteRecursively(p);
                    } catch (IOException ignored) {
                    }
                });
        } catch (IOException ignored) {
        }
    }

    private static void closeQuietly(@Nullable Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static String formatThrowable(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    private record ScreenDescriptor(
        String className,
        @Nullable Screen parent,
        @Nullable Screen rootParent,
        HiveMindStateSyncPayload.@Nullable HiveSummary targetHive,
        @Nullable String slotTargetHiveId,
        @Nullable String slotTargetHiveDisplayName,
        @Nullable HiveSettings slotInitialSettings
    ) {
    }

    private static final class ChildFirstClassLoader extends URLClassLoader {
        private ChildFirstClassLoader(URL[] urls, ClassLoader parent) {
            super(urls, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded != null) {
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                if (isReloadableClassName(name)) {
                    try {
                        Class<?> found = findClass(name);
                        if (resolve) {
                            resolveClass(found);
                        }
                        return found;
                    } catch (ClassNotFoundException ignored) {
                    }
                }
                return super.loadClass(name, resolve);
            }
        }
    }

    /**
     * Error-boundary host wrapping a dynamically reloadable {@link Screen}.
     * Any runtime or compile exception renders cleanly inside the UI without crashing the game.
     */
    @Environment(EnvType.CLIENT)
    public static final class DevHotReloadHostScreen extends Screen {
        private final ScreenDescriptor descriptor;
        private @Nullable Screen delegate;
        private @Nullable String runtimeError;
        private int seenSuccessGeneration;
        private int seenErrorGeneration;
        private Button retryButton;
        private Button closeButton;

        private DevHotReloadHostScreen(ScreenDescriptor descriptor, @Nullable Screen initialDelegate) {
            super(initialDelegate != null ? initialDelegate.getTitle() : Component.literal("UI Hot-Reload"));
            this.descriptor = descriptor;
            this.delegate = initialDelegate;
            this.seenSuccessGeneration = SUCCESS_GENERATION.get();
            this.seenErrorGeneration = ERROR_GENERATION.get();
        }

        public @Nullable Screen delegate() {
            return this.delegate;
        }

        @Override
        protected void init() {
            this.clearWidgets();
            int btnY = Math.max(40, this.height - 34);
            int halfW = 100;
            this.retryButton = Button.builder(Component.literal("Retry Reload (Ctrl+R)"), btn -> {
                this.runtimeError = null;
                DevUiHotReload.triggerManualReload();
                rebuildDelegate();
            }).bounds(this.width / 2 - halfW - 4, btnY, halfW, 20).build();
            this.closeButton = Button.builder(CommonComponents.GUI_BACK, btn -> this.onClose())
                .bounds(this.width / 2 + 4, btnY, halfW, 20)
                .build();
            this.addRenderableWidget(this.retryButton);
            this.addRenderableWidget(this.closeButton);

            if (lastCompileError == null) {
                if (this.delegate == null) {
                    rebuildDelegate();
                } else {
                    initDelegateSafely();
                }
            }
            updateErrorControlsVisibility();
        }

        private void syncWithLatestGeneration() {
            int curSuccess = SUCCESS_GENERATION.get();
            int curError = ERROR_GENERATION.get();
            if (curSuccess != this.seenSuccessGeneration) {
                this.seenSuccessGeneration = curSuccess;
                this.seenErrorGeneration = curError;
                this.runtimeError = null;
                rebuildDelegate();
                updateErrorControlsVisibility();
            } else if (curError != this.seenErrorGeneration) {
                this.seenErrorGeneration = curError;
                updateErrorControlsVisibility();
            }
        }

        private void rebuildDelegate() {
            try {
                if (this.delegate != null) {
                    try {
                        this.delegate.removed();
                    } catch (Throwable ignored) {
                    }
                }
                ClassLoader loader = activeClassLoader != null ? activeClassLoader : DevUiHotReload.class.getClassLoader();
                this.delegate = createInstance(loader, this.descriptor);
                initDelegateSafely();
            } catch (Throwable t) {
                captureRuntimeError(t);
            }
        }

        private void initDelegateSafely() {
            if (this.delegate == null) {
                return;
            }
            try {
                this.delegate.init(this.width, this.height);
            } catch (Throwable t) {
                captureRuntimeError(t);
            }
        }

        private void captureRuntimeError(Throwable t) {
            this.runtimeError = formatThrowable(t);
            HiveMindMod.LOGGER.warn("Dev UI hot-reload caught screen error (non-fatal):", t);
            updateErrorControlsVisibility();
        }

        private void updateErrorControlsVisibility() {
            boolean hasErr = hasActiveError();
            if (this.retryButton != null) {
                this.retryButton.visible = hasErr;
                this.retryButton.active = hasErr;
            }
            if (this.closeButton != null) {
                this.closeButton.visible = hasErr;
                this.closeButton.active = hasErr;
            }
        }

        private boolean hasActiveError() {
            return this.runtimeError != null || DevUiHotReload.getLastCompileError() != null || this.delegate == null;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            if (!hasActiveError() && this.delegate != null) {
                try {
                    this.delegate.extractRenderState(g, mouseX, mouseY, partialTick);
                    Component pill = Component.literal("HOT-RELOAD READY").withStyle(ChatFormatting.GREEN);
                    int pw = this.font.width(pill) + 8;
                    g.fill(this.width - pw - 6, 4, this.width - 4, 16, 0xA0102818);
                    g.text(this.font, pill, this.width - pw - 2, 6, 0xFF6EE7B7);
                    return;
                } catch (Throwable t) {
                    captureRuntimeError(t);
                }
            }
            renderErrorOverlay(g);
            super.extractRenderState(g, mouseX, mouseY, partialTick);
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            if (!hasActiveError() && this.delegate != null) {
                try {
                    this.delegate.extractBackground(g, mouseX, mouseY, partialTick);
                    return;
                } catch (Throwable t) {
                    captureRuntimeError(t);
                }
            }
            super.extractBackground(g, mouseX, mouseY, partialTick);
        }

        private void renderErrorOverlay(GuiGraphicsExtractor g) {
            int pad = 16;
            int boxW = Math.min(540, Math.max(240, this.width - pad * 2));
            int boxH = Math.max(120, this.height - 64);
            int left = (this.width - boxW) / 2;
            int top = 16;

            g.fill(0, 0, this.width, this.height, 0xD812141C);
            g.fill(left, top, left + boxW, top + boxH, 0xF01C1216);
            g.fill(left, top, left + boxW, top + 2, 0xFFF87171);

            String compileErr = DevUiHotReload.getLastCompileError();
            String kind = compileErr != null ? "Compile Error (Game Safe - Fix & Save to Auto-Reload)" : "Runtime Screen Error (Game Safe - Fix & Save to Auto-Reload)";
            g.text(this.font, Component.literal(kind).withStyle(ChatFormatting.RED, ChatFormatting.BOLD), left + 10, top + 10, 0xFFF87171);

            String rawBody = compileErr != null ? compileErr : (this.runtimeError != null ? this.runtimeError : "Screen could not be instantiated.");
            int y = top + 26;
            int maxY = top + boxH - 12;
            for (String rawLine : rawBody.split("\r?\n")) {
                List<FormattedCharSequence> wrapped = this.font.split(Component.literal(rawLine), boxW - 20);
                for (FormattedCharSequence line : wrapped) {
                    if (y + 10 > maxY) {
                        g.text(this.font, Component.literal("... (see latest.log for full trace)"), left + 10, maxY - 10, 0xFFFBBF24);
                        return;
                    }
                    g.text(this.font, line, left + 10, y, 0xFFE5E7EB);
                    y += 10;
                }
            }
        }

        @Override
        public void tick() {
            syncWithLatestGeneration();
            if (!hasActiveError() && this.delegate != null) {
                try {
                    this.delegate.tick();
                } catch (Throwable t) {
                    captureRuntimeError(t);
                }
            }
        }

        @Override
        public void removed() {
            if (this.delegate != null) {
                try {
                    this.delegate.removed();
                } catch (Throwable ignored) {
                }
            }
            super.removed();
        }

        @Override
        public boolean isPauseScreen() {
            if (!hasActiveError() && this.delegate != null) {
                try {
                    return this.delegate.isPauseScreen();
                } catch (Throwable t) {
                    captureRuntimeError(t);
                }
            }
            return false;
        }

        @Override
        public boolean shouldCloseOnEsc() {
            if (!hasActiveError() && this.delegate != null) {
                try {
                    return this.delegate.shouldCloseOnEsc();
                } catch (Throwable t) {
                    captureRuntimeError(t);
                }
            }
            return true;
        }

        @Override
        public void onClose() {
            if (!hasActiveError() && this.delegate != null) {
                try {
                    this.delegate.onClose();
                    return;
                } catch (Throwable t) {
                    captureRuntimeError(t);
                }
            }
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(this.descriptor.parent);
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (hasActiveError()) {
                return super.mouseClicked(event, doubleClick);
            }
            if (this.delegate != null) {
                try {
                    return this.delegate.mouseClicked(event, doubleClick);
                } catch (Throwable t) {
                    captureRuntimeError(t);
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            if (hasActiveError()) {
                return super.mouseReleased(event);
            }
            if (this.delegate != null) {
                try {
                    return this.delegate.mouseReleased(event);
                } catch (Throwable t) {
                    captureRuntimeError(t);
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
            if (hasActiveError()) {
                return super.mouseDragged(event, dx, dy);
            }
            if (this.delegate != null) {
                try {
                    return this.delegate.mouseDragged(event, dx, dy);
                } catch (Throwable t) {
                    captureRuntimeError(t);
                    return true;
                }
            }
            return false;
        }

        @Override
        public void mouseMoved(double x, double y) {
            if (!hasActiveError() && this.delegate != null) {
                try {
                    this.delegate.mouseMoved(x, y);
                } catch (Throwable t) {
                    captureRuntimeError(t);
                }
            }
        }

        @Override
        public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
            if (hasActiveError()) {
                return super.mouseScrolled(x, y, scrollX, scrollY);
            }
            if (this.delegate != null) {
                try {
                    return this.delegate.mouseScrolled(x, y, scrollX, scrollY);
                } catch (Throwable t) {
                    captureRuntimeError(t);
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            boolean isManualReload = event.key() == InputConstants.KEY_F5
                || (event.key() == InputConstants.KEY_R && event.hasControlDown());
            if (isManualReload) {
                this.runtimeError = null;
                DevUiHotReload.triggerManualReload();
                rebuildDelegate();
                updateErrorControlsVisibility();
                return true;
            }
            if (hasActiveError()) {
                return super.keyPressed(event);
            }
            if (this.delegate != null) {
                try {
                    if (this.delegate.keyPressed(event)) {
                        return true;
                    }
                    if (event.key() == InputConstants.KEY_ESCAPE && shouldCloseOnEsc()) {
                        this.onClose();
                        return true;
                    }
                    return false;
                } catch (Throwable t) {
                    captureRuntimeError(t);
                    return true;
                }
            }
            return super.keyPressed(event);
        }

        @Override
        public boolean keyReleased(KeyEvent event) {
            if (hasActiveError()) {
                return super.keyReleased(event);
            }
            if (this.delegate != null) {
                try {
                    return this.delegate.keyReleased(event);
                } catch (Throwable t) {
                    captureRuntimeError(t);
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            if (hasActiveError()) {
                return super.charTyped(event);
            }
            if (this.delegate != null) {
                try {
                    return this.delegate.charTyped(event);
                } catch (Throwable t) {
                    captureRuntimeError(t);
                    return true;
                }
            }
            return false;
        }
    }
}

package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * S2C snapshot of all discoverable Hives, current hive details, leader authority flags,
 * pending invitations, incoming/outgoing join requests, world hive defaults, and per-hive sharing settings.
 */
public record HiveMindStateSyncPayload(
    String currentHiveId,
    String currentHiveDisplayName,
    boolean inHive,
    boolean isWorldDefault,
    @Nullable UUID currentLeaderUuid,
    String currentLeaderName,
    HivePrivacyMode currentPrivacyMode,
    boolean currentHasPassword,
    boolean isServerAdmin,
    boolean isCurrentHiveLeader,
    boolean canEditCurrentHiveSettings,
    boolean canManageJoinRequests,
    boolean currentHiveManaged,
    boolean departureDeletesHive,
    boolean visitorTutorialToasts,
    boolean allowNoHive,
    boolean showKofiButton,
    String defaultHiveName,
    DefaultHiveJoinMode defaultHiveJoinMode,
    String defaultHiveMembers,
    HiveSettings currentHiveSettings,
    List<MemberSummary> currentMembers,
    List<HiveSummary> hives,
    List<InviteSummary> pendingInvites,
    List<PlayerSummary> invitablePlayers,
    List<JoinRequestSummary> pendingJoinRequests,
    List<String> outgoingJoinRequests
) implements CustomPacketPayload {
    public HiveMindStateSyncPayload(
        String currentHiveId,
        String currentHiveDisplayName,
        boolean inHive,
        boolean isWorldDefault,
        @Nullable UUID currentLeaderUuid,
        String currentLeaderName,
        HivePrivacyMode currentPrivacyMode,
        boolean currentHasPassword,
        boolean isServerAdmin,
        boolean isCurrentHiveLeader,
        boolean canEditCurrentHiveSettings,
        boolean canManageJoinRequests,
        boolean currentHiveManaged,
        boolean departureDeletesHive,
        boolean visitorTutorialToasts,
        boolean allowNoHive,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        HiveSettings currentHiveSettings,
        List<MemberSummary> currentMembers,
        List<HiveSummary> hives,
        List<InviteSummary> pendingInvites,
        List<PlayerSummary> invitablePlayers,
        List<JoinRequestSummary> pendingJoinRequests,
        List<String> outgoingJoinRequests
    ) {
        this(
            currentHiveId,
            currentHiveDisplayName,
            inHive,
            isWorldDefault,
            currentLeaderUuid,
            currentLeaderName,
            currentPrivacyMode,
            currentHasPassword,
            isServerAdmin,
            isCurrentHiveLeader,
            canEditCurrentHiveSettings,
            canManageJoinRequests,
            currentHiveManaged,
            departureDeletesHive,
            visitorTutorialToasts,
            allowNoHive,
            true,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            currentHiveSettings,
            currentMembers,
            hives,
            pendingInvites,
            invitablePlayers,
            pendingJoinRequests,
            outgoingJoinRequests
        );
    }

    public HiveMindStateSyncPayload(
        String currentHiveId,
        String currentHiveDisplayName,
        boolean isWorldDefault,
        @Nullable UUID currentLeaderUuid,
        String currentLeaderName,
        HivePrivacyMode currentPrivacyMode,
        boolean currentHasPassword,
        boolean isServerAdmin,
        boolean isCurrentHiveLeader,
        boolean canEditCurrentHiveSettings,
        boolean currentHiveManaged,
        boolean departureDeletesHive,
        boolean visitorTutorialToasts,
        HiveSettings currentHiveSettings,
        List<MemberSummary> currentMembers,
        List<HiveSummary> hives,
        List<InviteSummary> pendingInvites,
        List<PlayerSummary> invitablePlayers
    ) {
        this(
            currentHiveId,
            currentHiveDisplayName,
            currentHiveId != null && !currentHiveId.isEmpty(),
            isWorldDefault,
            currentLeaderUuid,
            currentLeaderName,
            currentPrivacyMode,
            currentHasPassword,
            isServerAdmin,
            isCurrentHiveLeader,
            canEditCurrentHiveSettings,
            isCurrentHiveLeader || isServerAdmin,
            currentHiveManaged,
            departureDeletesHive,
            visitorTutorialToasts,
            true,
            true,
            HiveMindConfig.DEFAULT_WORLD_HIVE_NAME,
            DefaultHiveJoinMode.EVERYONE,
            "",
            currentHiveSettings,
            currentMembers,
            hives,
            pendingInvites,
            invitablePlayers,
            List.of(),
            List.of()
        );
    }

    public HiveMindStateSyncPayload(
        String currentHiveId,
        String currentHiveDisplayName,
        boolean isWorldDefault,
        @Nullable UUID currentLeaderUuid,
        String currentLeaderName,
        HivePrivacyMode currentPrivacyMode,
        boolean currentHasPassword,
        boolean isServerAdmin,
        boolean isCurrentHiveLeader,
        boolean canEditCurrentHiveSettings,
        boolean currentHiveManaged,
        boolean departureDeletesHive,
        HiveSettings currentHiveSettings,
        List<MemberSummary> currentMembers,
        List<HiveSummary> hives,
        List<InviteSummary> pendingInvites,
        List<PlayerSummary> invitablePlayers
    ) {
        this(
            currentHiveId,
            currentHiveDisplayName,
            isWorldDefault,
            currentLeaderUuid,
            currentLeaderName,
            currentPrivacyMode,
            currentHasPassword,
            isServerAdmin,
            isCurrentHiveLeader,
            canEditCurrentHiveSettings,
            currentHiveManaged,
            departureDeletesHive,
            true,
            currentHiveSettings,
            currentMembers,
            hives,
            pendingInvites,
            invitablePlayers
        );
    }
    public static final int MAX_LIST_ENTRIES = 512;
    /** Max characters for any string field; longer values are clipped on write so encoding never fails. */
    public static final int MAX_TEXT_LENGTH = 64;

    public static final CustomPacketPayload.Type<HiveMindStateSyncPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "hive_state_sync"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindStateSyncPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindStateSyncPayload::write, HiveMindStateSyncPayload::new);

    public record MemberSummary(UUID uuid, String name, boolean online, boolean leader) {
    }

    public record HiveSummary(
        String hiveId,
        String displayName,
        HivePrivacyMode privacyMode,
        String leaderName,
        int onlineCount,
        int totalCount,
        boolean customSettings,
        boolean isCurrent,
        boolean managed,
        List<MemberSummary> members
    ) {
        public HiveSummary(
            String hiveId,
            String displayName,
            HivePrivacyMode privacyMode,
            String leaderName,
            int onlineCount,
            int totalCount,
            boolean customSettings,
            boolean isCurrent
        ) {
            this(hiveId, displayName, privacyMode, leaderName, onlineCount, totalCount, customSettings, isCurrent, true, List.of());
        }
    }

    public record InviteSummary(String hiveId, String displayName, String leaderName) {
    }

    public record PlayerSummary(UUID uuid, String name, String currentHiveDisplayName) {
    }

    public record JoinRequestSummary(UUID requesterUuid, String requesterName, String currentHiveDisplayName) {
    }

    private HiveMindStateSyncPayload(FriendlyByteBuf in) {
        this(
            in.readUtf(MAX_TEXT_LENGTH),
            in.readUtf(MAX_TEXT_LENGTH),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean() ? in.readUUID() : null,
            in.readUtf(MAX_TEXT_LENGTH),
            HivePrivacyMode.STREAM_CODEC.decode(in),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean(),
            in.readBoolean(),
            in.readUtf(MAX_TEXT_LENGTH),
            DefaultHiveJoinMode.STREAM_CODEC.decode(in),
            in.readUtf(512),
            HiveSettings.STREAM_CODEC.decode(in),
            readMembers(in),
            readHives(in),
            readInvites(in),
            readPlayers(in),
            readJoinRequests(in),
            readOutgoingRequests(in)
        );
    }

    private void write(FriendlyByteBuf out) {
        out.writeUtf(clip(this.currentHiveId), MAX_TEXT_LENGTH);
        out.writeUtf(clip(this.currentHiveDisplayName), MAX_TEXT_LENGTH);
        out.writeBoolean(this.inHive);
        out.writeBoolean(this.isWorldDefault);
        out.writeBoolean(this.currentLeaderUuid != null);
        if (this.currentLeaderUuid != null) {
            out.writeUUID(this.currentLeaderUuid);
        }
        out.writeUtf(clip(this.currentLeaderName), MAX_TEXT_LENGTH);
        HivePrivacyMode.STREAM_CODEC.encode(out, this.currentPrivacyMode != null ? this.currentPrivacyMode : HivePrivacyMode.OPEN);
        out.writeBoolean(this.currentHasPassword);
        out.writeBoolean(this.isServerAdmin);
        out.writeBoolean(this.isCurrentHiveLeader);
        out.writeBoolean(this.canEditCurrentHiveSettings);
        out.writeBoolean(this.canManageJoinRequests);
        out.writeBoolean(this.currentHiveManaged);
        out.writeBoolean(this.departureDeletesHive);
        out.writeBoolean(this.visitorTutorialToasts);
        out.writeBoolean(this.allowNoHive);
        out.writeBoolean(this.showKofiButton);
        out.writeUtf(clip(HiveMindConfig.sanitizeDefaultHiveName(this.defaultHiveName)), MAX_TEXT_LENGTH);
        DefaultHiveJoinMode.STREAM_CODEC.encode(
            out,
            this.defaultHiveJoinMode != null ? this.defaultHiveJoinMode : DefaultHiveJoinMode.EVERYONE
        );
        out.writeUtf(HiveMindConfig.sanitizeDefaultHiveMembers(this.defaultHiveMembers), 512);
        HiveSettings.STREAM_CODEC.encode(out, this.currentHiveSettings != null ? this.currentHiveSettings : HiveSettings.defaults());

        writeList(out, this.currentMembers, m -> {
            out.writeUUID(m.uuid());
            out.writeUtf(clip(m.name()), MAX_TEXT_LENGTH);
            out.writeBoolean(m.online());
            out.writeBoolean(m.leader());
        });
        writeList(out, this.hives, h -> {
            out.writeUtf(clip(h.hiveId()), MAX_TEXT_LENGTH);
            out.writeUtf(clip(h.displayName()), MAX_TEXT_LENGTH);
            HivePrivacyMode.STREAM_CODEC.encode(out, h.privacyMode() != null ? h.privacyMode() : HivePrivacyMode.OPEN);
            out.writeUtf(clip(h.leaderName()), MAX_TEXT_LENGTH);
            out.writeVarInt(Math.max(0, h.onlineCount()));
            out.writeVarInt(Math.max(0, h.totalCount()));
            out.writeBoolean(h.customSettings());
            out.writeBoolean(h.isCurrent());
            out.writeBoolean(h.managed());
            writeList(out, h.members(), m -> {
                out.writeUUID(m.uuid());
                out.writeUtf(clip(m.name()), MAX_TEXT_LENGTH);
                out.writeBoolean(m.online());
                out.writeBoolean(m.leader());
            });
        });
        writeList(out, this.pendingInvites, inv -> {
            out.writeUtf(clip(inv.hiveId()), MAX_TEXT_LENGTH);
            out.writeUtf(clip(inv.displayName()), MAX_TEXT_LENGTH);
            out.writeUtf(clip(inv.leaderName()), MAX_TEXT_LENGTH);
        });
        writeList(out, this.invitablePlayers, p -> {
            out.writeUUID(p.uuid());
            out.writeUtf(clip(p.name()), MAX_TEXT_LENGTH);
            out.writeUtf(clip(p.currentHiveDisplayName()), MAX_TEXT_LENGTH);
        });
        writeList(out, this.pendingJoinRequests, req -> {
            out.writeUUID(req.requesterUuid());
            out.writeUtf(clip(req.requesterName()), MAX_TEXT_LENGTH);
            out.writeUtf(clip(req.currentHiveDisplayName()), MAX_TEXT_LENGTH);
        });
        writeList(out, this.outgoingJoinRequests, id -> out.writeUtf(clip(id), MAX_TEXT_LENGTH));
    }

    private static <T> void writeList(FriendlyByteBuf out, List<T> items, java.util.function.Consumer<T> writer) {
        List<T> safe = items != null ? items : List.of();
        int count = Math.min(safe.size(), MAX_LIST_ENTRIES);
        out.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            writer.accept(safe.get(i));
        }
    }

    private static List<MemberSummary> readMembers(FriendlyByteBuf in) {
        int count = Math.min(Math.max(0, in.readVarInt()), MAX_LIST_ENTRIES);
        List<MemberSummary> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new MemberSummary(in.readUUID(), in.readUtf(MAX_TEXT_LENGTH), in.readBoolean(), in.readBoolean()));
        }
        return List.copyOf(list);
    }

    private static List<HiveSummary> readHives(FriendlyByteBuf in) {
        int count = Math.min(Math.max(0, in.readVarInt()), MAX_LIST_ENTRIES);
        List<HiveSummary> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new HiveSummary(
                in.readUtf(MAX_TEXT_LENGTH),
                in.readUtf(MAX_TEXT_LENGTH),
                HivePrivacyMode.STREAM_CODEC.decode(in),
                in.readUtf(MAX_TEXT_LENGTH),
                Math.max(0, in.readVarInt()),
                Math.max(0, in.readVarInt()),
                in.readBoolean(),
                in.readBoolean(),
                in.readBoolean(),
                readMembers(in)
            ));
        }
        return List.copyOf(list);
    }

    private static List<InviteSummary> readInvites(FriendlyByteBuf in) {
        int count = Math.min(Math.max(0, in.readVarInt()), MAX_LIST_ENTRIES);
        List<InviteSummary> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new InviteSummary(in.readUtf(MAX_TEXT_LENGTH), in.readUtf(MAX_TEXT_LENGTH), in.readUtf(MAX_TEXT_LENGTH)));
        }
        return List.copyOf(list);
    }

    private static List<PlayerSummary> readPlayers(FriendlyByteBuf in) {
        int count = Math.min(Math.max(0, in.readVarInt()), MAX_LIST_ENTRIES);
        List<PlayerSummary> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new PlayerSummary(in.readUUID(), in.readUtf(MAX_TEXT_LENGTH), in.readUtf(MAX_TEXT_LENGTH)));
        }
        return List.copyOf(list);
    }

    private static List<JoinRequestSummary> readJoinRequests(FriendlyByteBuf in) {
        int count = Math.min(Math.max(0, in.readVarInt()), MAX_LIST_ENTRIES);
        List<JoinRequestSummary> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new JoinRequestSummary(in.readUUID(), in.readUtf(MAX_TEXT_LENGTH), in.readUtf(MAX_TEXT_LENGTH)));
        }
        return List.copyOf(list);
    }

    private static List<String> readOutgoingRequests(FriendlyByteBuf in) {
        int count = Math.min(Math.max(0, in.readVarInt()), MAX_LIST_ENTRIES);
        List<String> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(in.readUtf(MAX_TEXT_LENGTH));
        }
        return List.copyOf(list);
    }

    /**
     * Returns {@code s} limited to {@link #MAX_TEXT_LENGTH} characters (without splitting a surrogate pair),
     * so long scoreboard team names can never make {@code writeUtf} throw and disconnect the client.
     */
    public static String clip(@Nullable String s) {
        if (s == null) {
            return "";
        }
        if (s.length() <= MAX_TEXT_LENGTH) {
            return s;
        }
        int end = MAX_TEXT_LENGTH;
        if (Character.isHighSurrogate(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(0, end);
    }

    public static boolean fitsTextLimit(@Nullable String s) {
        return s == null || s.length() <= MAX_TEXT_LENGTH;
    }

    @Override
    public CustomPacketPayload.Type<HiveMindStateSyncPayload> type() {
        return TYPE;
    }
}

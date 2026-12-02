# Contributing to Hive Mind

Thanks for helping improve Hive Mind. Before opening a pull request, check the existing issues and keep each change focused on one behavior or concern.

## Development environment

- Minecraft 26.3
- Java 25
- Fabric Loader 0.20.1 or newer
- Fabric API 0.166.2 or newer

On Windows, use `gradlew.bat`; on Linux/macOS, use `./gradlew`.

## Required checks

Run these before submitting code:

```text
node scripts/validate-translations.mjs --strict-all
./gradlew test --rerun-tasks runGameTest
./gradlew runClientGameTest
./gradlew build
```

Changes to UI, audio, multiplayer synchronization, or destructive inventory behavior must also document the relevant manual checks from `docs/MANUAL_TEST_CHECKLIST.md`.

## Dependency updates

Dependency versions, transitive resolutions and artifact checksums are intentionally pinned. When a reviewed dependency update is required, regenerate both records with Java 25 and include their diff in the pull request:

```text
./gradlew dependencies --write-locks
./gradlew dependencies --write-verification-metadata sha256
./gradlew build
```

Update `distributionSha256Sum` only from the official Gradle distribution checksum, and pin GitHub Actions to the reviewed commit SHA rather than a mutable tag.

## Pull requests

- Explain the user-visible behavior and why the change is needed.
- Add or update automated tests when practical.
- Do not commit generated Gradle output, worlds, logs, or local configuration.
- Preserve backward compatibility for saved worlds and `hivemind.properties`, or clearly document a migration.
- Keep translation placeholders (`%1$s`, `%2$s`, and similar) compatible with `en_us.json`.
- Do not submit generated translations without documenting the generator, review status, and rights/provenance.

By contributing, you confirm that you have the right to submit the work under the repository's MIT license and that any third-party material is clearly identified.

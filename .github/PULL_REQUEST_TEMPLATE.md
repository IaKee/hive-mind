## Summary

Describe the behavior changed and why.

## Validation

- [ ] `node scripts/validate-translations.mjs --strict-all`
- [ ] `./gradlew test --rerun-tasks runGameTest`
- [ ] `./gradlew runClientGameTest`
- [ ] `./gradlew build`
- [ ] Relevant manual checks documented (UI/audio/multiplayer/inventory changes)

## Compatibility and safety

- [ ] Saved-world and config compatibility considered
- [ ] Item duplication/loss and permission boundaries considered
- [ ] New third-party material has license/provenance documentation

# Translation policy

## Supported languages

Only these languages are reviewed, supported, and included in release JARs:

- `en_us` — English (United States), the reference key set;
- `pt_br` — Portuguese (Brazil).

Every other JSON under `src/main/resources/assets/hivemind/lang/` is an **unreviewed experimental draft**. Those drafts have not received guaranteed human review, have no confirmed translator provenance, and are excluded from release artifacts by `processResources` in `build.gradle`. Their presence in the source tree is not a claim of support or a grant of rights beyond any rights that their respective contributors can establish.

## Current coverage

As of 28 November 2026 (post Hive Mind rename and visitor onboarding/UI additions), the language directory matches the Minecraft 26.3 / asset-index 34 locale set used by this project:

- 145 locale files in total;
- 230 reference keys in `en_us`;
- 2 reviewed release languages (`en_us` and `pt_br`) with 230/230 keys, updated to `Hive Mind` and `hive` / `hive group` terminology (note: `hivemind.settings.section.bond` remains unused in `en_us`/`pt_br` after the `HiveMindSettingsScreen` section reorganization and is tracked for cleanup);
- 143 experimental drafts with 206/230 keys: their `206` pre-existing keys were migrated to `hivemind.*` / `death.hivemind.*` / `effect.hivemind.*`, while the 24 keys added later for join summaries, onboarding toasts, and `hivemind.settings.section.general` are still missing (so `node scripts/validate-translations.mjs` passes with warnings, whereas `--strict-all` reports 143 errors).

The 143 experimental drafts were generated earlier via automated translation as temporary placeholders. During the Hive Mind rename, their keys and explicit `OIMR` / `One Inventory, Many Regrets` tags were migrated, **but their translated prose still contains pre-rename `group` / `party` / `team` terminology (and any localized mod-title phrasing)** relative to the updated `en_us.json` reference. They remain unreviewed drafts and require regeneration/human review before release support.

## Automated validation

Run:

```text
node scripts/validate-translations.mjs
```

The default CI policy requires all language files to be valid JSON with string values, checks placeholders on every translated key, and requires `en_us` and `pt_br` to have exactly the same keys. Experimental drafts may be incomplete and produce a warning. To require every draft to be complete during a translation campaign, run:

```text
node scripts/validate-translations.mjs --strict-all
```

Placeholder order may change through positional forms (`%1$s`, `%2$s`), but the index and conversion type must remain compatible with the English reference.

## Updating experimental drafts

`scripts/update-experimental-translations.mjs` finds keys that are present in `en_us` but absent from experimental locale files. It supports:

```text
node scripts/update-experimental-translations.mjs --dry-run
node scripts/update-experimental-translations.mjs --only=fr_fr,de_de
```

When missing keys require a network translation, the script sends only their English source values to Google Translate. Run that mode only with explicit authorization to disclose those strings. English novelty locales use local transformations, and selected same-language regional variants reuse an already-complete local source. Constructed languages (`jbo_en`, `qya_aa`, `tlh_aa`, `tok`, and `vp_vl`) deliberately fail automatic updates and require manual translation instead of an English fallback. Always review the generated diff and run the strict validator afterward.

## Contributing a translation

1. Start from the current `en_us.json`, not another experimental draft.
2. Translate every key and preserve placeholder semantics.
3. Run the validator with `--strict-all` (or validate the submitted file against `en_us`).
4. In the pull request, state the translator, whether machine translation was used, the reviewer's language proficiency, and the license/permission for the contribution.
5. A language becomes supported and packaged only after a maintainer records human review and adds it to both `supportedFiles` in the validator and the allow-list in `build.gradle`.

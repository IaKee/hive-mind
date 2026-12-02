# Translation policy

## Supported languages

Only these languages are reviewed and officially supported:

- `en_us` — English (United States), the reference key set;
- `pt_br` — Portuguese (Brazil).

Every other JSON under `src/main/resources/assets/hivemind/lang/` is an **unreviewed experimental draft**. The 143 drafts are included in release JARs so Minecraft can offer broad locale coverage, but they have not received guaranteed human review and are not officially supported. Missing post-rename strings were synchronized on 30 November 2026 with an English fallback, without sending project text to a network translation service.

## Current coverage

As of 30 November 2026, the language directory matches the Minecraft 26.3 / asset-index 34 locale set used by this project:

- 145 locale files in total;
- 431 reference keys in `en_us`;
- 2 reviewed languages (`en_us` and `pt_br`) with 431/431 keys;
- 143 packaged but unreviewed experimental drafts with the same 431-key schema.

The legacy `hivemind.settings.section.bond` key has been removed from every locale, and `node scripts/validate-translations.mjs --strict-all` passes. Older translated prose can still contain pre-rename `group` / `party` / `team` terminology, while newly synchronized strings may fall back to English. These languages require human review before being promoted to supported status.

## Automated validation

Release validation requires every packaged language file to be valid JSON, use string values, preserve placeholder types and indexes, and contain exactly the English reference key set:

```text
node scripts/validate-translations.mjs --strict-all
```

The non-strict command remains useful while developing a new translation, but it is not sufficient for a release candidate:

```text
node scripts/validate-translations.mjs
```

Placeholder order may change through positional forms (`%1$s`, `%2$s`), but the index and conversion type must remain compatible with the English reference.

## Updating experimental drafts

`scripts/update-experimental-translations.mjs` finds keys present in `en_us` but absent from experimental locale files. It supports:

```text
node scripts/update-experimental-translations.mjs --dry-run
node scripts/update-experimental-translations.mjs --only=fr_fr,de_de
node scripts/update-experimental-translations.mjs --english-fallback
```

Without `--english-fallback`, missing keys may send their English source values to Google Translate. Run network mode only with explicit authorization to disclose those strings. `--english-fallback` stays local and is suitable for schema synchronization, but does not count as translation review. Always review the generated diff and run the strict validator afterward.

## Contributing a translation

1. Start from the current `en_us.json`, not another experimental draft.
2. Translate every key and preserve placeholder semantics.
3. Run the validator with `--strict-all`.
4. In the pull request, state the translator, whether machine translation was used, the reviewer's language proficiency, and the license/permission for the contribution.
5. A language becomes officially supported only after a maintainer records human review and adds it to `supportedFiles` in the validator.

# Guards

Two kinds of script live here, and the difference matters before you run one.

## Gates: run by CI on every push

`.github/workflows/android.yml` runs these four in a `guards` job, and the lint and
test jobs wait on that job. A red guard stops the build.

| script | fails when |
| --- | --- |
| `no_arabic_in_exports.py` | one of the export sources in its `TARGET_FILES` list contains an Arabic character. Exports are English only. |
| `contrast_check.py` | a theme or palette colour pair falls below the ratio in `contrast_baseline.json`, or the count of hard-coded colours and `fontSize` literals outside `ui/theme/` goes up. |
| `dxf_validate.py` | a DXF under the given directory fails to load or audit, carries non-ASCII text, or places an entity outside its frame. |
| `no_duplicate_engines.py` | a class exists in both `app/domain/calculations` and `core/calculations`, or an entry in `duplicate_engines_baseline.json` was fixed and left in the baseline. The baseline may only shrink. |

Run them before pushing:

```
python tools/guards/no_arabic_in_exports.py
python -I tools/guards/contrast_check.py .
python tools/guards/dxf_validate.py tools/
python tools/guards/no_duplicate_engines.py
```

Two limits to know about, because both can make a local run look greener than it is:

- `dxf_validate.py` needs `ezdxf`. Without it the script prints a warning and skips the
  audit, so a local pass with the package missing checked less than CI does. CI installs it.
- `no_arabic_in_exports.py` checks a fixed list of files. An exporter added since that list
  was written is not covered until it is added.

## One-off migrations: do not run

`clean_english_only.py`, `clean_pdf_drawings.py`, `clean_pdf_translations.py`,
`fix_pdf_arabic.py`, `replace_t_calls.py` and `strip_arabic_args.py` rewrote source in
place to remove the two-language `t(ar, en)` calls from the export code, keeping the English
argument. That migration is done, and the pattern they match no longer exists. They are kept
as a record of how it was done. Running one now edits source with regexes and will damage
files it does not understand.

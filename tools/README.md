# tools/ (build-time only, not part of the app)

Python scripts that turn source texts into `.maj` dictionary packs. They run on a developer machine or in CI. They are not packaged into the APK, and the app contains no Python and no scripts.

- `build_pack.py`: builds the packs (SQLite + manifest, zipped).
- `thematic.py`: parses OpenITI mARkdown (al-Mukhassas, Fiqh al-Lugha) into topic sections.
- `norm.py`: reference Arabic normalizer. `app/.../Normalizer.kt` is the Kotlin copy; a unit test checks both give the same output.

Usage: `M3_SRC=<dir with roots.parquet, words.parquet> M3_OI=<dir with mukh.txt, fiqh.txt> M3_OUT=<out dir> python3 tools/build_pack.py [pack ids]` (needs `pyarrow`).

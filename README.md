# معاجم (Maajim)

Offline Arabic dictionary app for Android. RTL, no INTERNET permission, no tracking, no permissions at all.

- Native Kotlin + Jetpack Compose. Colors: petrol #075B55, gold #C58A35, ivory #F7F2E8, brown #49392D. Fonts: IBM Plex Sans Arabic (UI), Amiri / Noto Naskh Arabic (entries).
- Dictionaries are installable packs (`.maj` = zip of `pack.db` SQLite + `manifest.json`). The release APK bundles the phase-1 packs; more can be installed from a file.
- Pack kinds: `root` (lexicons), `word` (headword-ordered), `thematic` (topic sections with volume/page). A new thematic pack (for example a better al-Mukhassas) drops in with no app change.
- Search levels: exact, orthographic, morphological, root. Meaning search runs over thematic packs and over entry text.
- `tools/` builds the packs: `build_pack.py` (lexicons from the mysamai/m3ajim dataset, CC BY-NC 4.0; thematic from OpenITI, CC BY-NC-SA 4.0), `norm.py` is the shared normalizer (Kotlin copy checked by a unit test).

Data licenses are non-commercial. The app must stay free. Fonts are SIL OFL.

Downloads (APK + dictionary packs) are published on [Maajim-assets releases](https://github.com/youssefhoummad/Maajim-assets/releases); this repository carries source code only.

See [ATTRIBUTION.md](ATTRIBUTION.md) for the sources and licences of the bundled dictionaries, and how to ask for removal of a text.

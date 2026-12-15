# Build-time corpora

These texts are read while the packs are built and never shipped in the APK. Each candidate the
display-time recogniser would draw is checked against them; what does not match gets no row in the
pack's `citation` table, and the app draws no card for it.

- `hadith/*.json` — Bukhari, Muslim, Muwatta and the four Sunan, from fawazahmed0/hadith-api
  (editions `ara-bukhari`, `ara-muslim`, `ara-malik`, `ara-abudawud`, `ara-tirmidhi`, `ara-nasai`,
  `ara-ibnmajah`, pinned at tag 1). The build fetches them; they are not committed and not shipped.
- `quran-simple.txt` — the Quran, simple (Imla'i) text, from Tanzil (https://tanzil.net/download/),
  1,301,949 bytes. Tanzil's terms: verbatim copies only, no changes, and credit to Tanzil with a
  link to tanzil.net. Used here unchanged, as a build input only.

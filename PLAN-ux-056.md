# Maajim 0.1.56 — approved UX sheet + audit defects

Source: maajim-ux-proposals-6cbd066c-3884405a.xlsx, sheet «المقترحات», rows 4-23 = proposals 1-20.
Decision column «قرارك»: every row «نعم» except proposal 7 (row A10: name line under each cover) = «لا» — do NOT do it.
Keep untouched (sheet «ما يعمل جيدًا»): splash, covers as drawn, result card shape, search card (word + gear),
levels, pack filter behaviour, comparison stack (no next/prev buttons, drag reorder), citation cards, entry page
font size/tashkeel/copy/share/favourite/source line/root chips, continuous book browse, settings items,
pack install/delete messages, privacy text, RTL/MSA/Western digits/dark mode.

## The 19 approved items
1. Bottom padding equal to the floating bar height on: Home, Settings, Manage packs, Favourites, History.
2. Previous/Next entry buttons (with words) under the entry, as in book browse; top bar unchanged.
3. Record a search query when results appear (or when a result is opened), not only on the search key.
4. Loading state when a result is opened: skeleton entry page, or a small indicator on the pressed card.
5. Built-in packs: trash → «إزالة» with a way back: «استعادة» in the row, or «استعادة المعاجم المضمَّنة» at the bottom.
6. Comparison: small line under the stack «الصحاح · 1 من 4»; card expands to full page keeping the next card's edge; «افتح المادة» inside.
8. Copy in ⋮ → short «تم النسخ» message.
9. Meanings mode: hint «ابحث بالمعنى» and a meaning-shaped empty message.
10. Settings: tint the selected mode row's background, keep the check mark.
11. Results: hide the pack-filter icon when there are 0 results.
12. Favourites: count in the title «المفضلة · 12», optional grouping by pack.
13. History: date per row, delete one row, raise the 30 limit (or page it).
14. Manage packs: one licence line at the bottom; rows carry name, author, entries, size only.
15. Search suggestions stay visible after the keyboard hides, until a result is opened.
16. Manifest: lock portrait.
17. Wide screens: cap the reading column width (or two columns in results).
18. Empty home (no packs): one guiding sentence («المزيد ← إدارة المعاجم») and hide the two category cards.
19. Entry top bar: Aa opens one sheet with size, spacing, tashkeel, font; مقارنة and ⋮ stay in the bar.
20. Meanings: example chips under the field (الخيل، الشيب، المطر).

## Audit defects (functional)
A. The gear's search-options menu and the entry's ⋮ menu are absent from the accessibility tree; expose items properly.
B. Comparison deck: only one of four cards exposes its pack name to the a11y tree.
C. Next/previous entry from an opened entry (step() exists, no UI calls it) — pairs with item 2.
D. Low-memory kill loses the reading position and returns home; persist and restore it (favourites/history/packs already survive).
NOTE: main said "five defects" but listed four bullets — ask which one is missing.

## State
- branch ci/seam-join @ bdab84d, v0.1.55 published.
- Local compile toolchain: /workspace/toolchain (gradle 8.10.2, jdk17, sdk 35) + GRADLE_USER_HOME=/tmp/gh.
  /workspace is an S3 mount: gradle caches must live in /tmp/gh, and large copies there are slow.
- CI is the fallback compile: push to ci/seam-join, read the build job.

# Attribution and licenses of the bundled dictionary packs

Maajim (معاجم) is a non-commercial, offline reader. The text of every dictionary comes from
one of two public corpora, each released by its maintainers under a Creative Commons
non-commercial licence. The app shows the credit in "About" (حول التطبيق) and in every pack's
own manifest (`license` block), and each result is labelled with the dictionary it came from.

## Source 1: mysamai/m3ajim (Hugging Face)
- URL: https://huggingface.co/datasets/mysamai/m3ajim
- Licence tag set by the uploader: **CC BY-NC 4.0** (https://creativecommons.org/licenses/by-nc/4.0/)
- The dataset is a digitised collection of printed Arabic dictionaries, one row per entry
  (`dictionary_name`, headword, body). The uploader gives no per-dictionary provenance of the
  digitisation or of the rights in the printed editions; the CC tag is the uploader's own and
  Maajim relies on it as published. We do not know, and do not claim, who first digitised each book.
- Processing done by Maajim: headword occurrences are removed from the entry body, Arabic-Indic
  digits are converted to Western digits, normalised search keys are added. No text is rewritten.

| Pack | Dictionary (dataset name) | Author / body (as given by the dataset or the book) | Notes |
|---|---|---|---|
| lisan | لسان العرب | ابن منظور (d. 711 AH) | |
| sihah | الصّحّاح في اللغة | الجوهري (d. 393 AH) | |
| maqayis | مقاييس اللغة | ابن فارس (d. 395 AH) | |
| qamus | القاموس المحيط | الفيروزآبادي (d. 817 AH) | |
| wasit | المعجم الوسيط | مجمع اللغة العربية بالقاهرة (2nd edition 1972 per our metadata) | Modern work of the Cairo Academy (later editions 2004). Included on the strength of the dataset's licence tag only. |

(The الرائد pack, a modern dictionary by جبران مسعود, was removed in 0.1.10. كتاب العين, معجم الغني and جمهرة اللغة were removed in 0.1.15.)

## Source 2: OpenITI corpus (release 2025.1.9)
- URL: https://github.com/OpenITI
- Licence: **CC BY-NC-SA 4.0** (https://creativecommons.org/licenses/by-nc-sa/4.0/)
- The texts come from the Shamela library through OpenITI. Page and volume numbers are taken from
  OpenITI's page markers of the digital copy and may differ from the printed edition by a page.

| Pack | Book | Author | Edition behind the digital text |
|---|---|---|---|
| mukhassas | المخصص | ابن سيده (d. 458 AH) | ed. Khalil Ibrahim Jaffal, Dar Ihya al-Turath al-Arabi, 1996 |
| fiqhlugha | فقه اللغة وسر العربية | الثعالبي (d. 429 AH) | ed. Abd al-Razzaq al-Mahdi, Ihya al-Turath al-Arabi, 2002 |

Because OpenITI is share-alike (SA), the packs derived from it are redistributed under the same
CC BY-NC-SA 4.0 licence.

## Conditions Maajim follows
- Non-commercial use only: free, no ads, no tracking, no INTERNET permission.
- Credit to the sources and to each dictionary on every result.
- Packs ship as release assets of this repository.

## Not verified
- Whether the printed modern dictionary الوسيط was released by its rights holder under CC BY-NC.
  The uploader's tag is the only evidence we have.
- The names of the people who digitised the books inside either corpus.

## Rights holders: contact and removal
If you hold rights in any text listed above and want it removed, open an issue on this repository
(or contact the maintainer, Youssef Temzit, through the repository profile) naming the dictionary.
The pack will be removed from the next release and from the release assets promptly, without argument.

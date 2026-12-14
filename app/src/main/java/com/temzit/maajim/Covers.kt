package com.temzit.maajim

import androidx.annotation.DrawableRes

/**
 * Supplied cover art for the dictionaries, keyed by pack id (and by the pack title, for the
 * small badges that only carry a title). The covers are used exactly as supplied: whole frame,
 * no crop, no recolouring, no added text. They are 3:4, the same shape as the dictionary cards.
 * A pack with no cover keeps the typographic card.
 */
private val CoverById = mapOf(
    "lisan" to R.drawable.cover_lisan,
    "sihah" to R.drawable.cover_sihah,
    "maqayis" to R.drawable.cover_maqayis,
    "qamus" to R.drawable.cover_qamus,
    "wasit" to R.drawable.cover_wasit,
    "fiqhlugha" to R.drawable.cover_fiqhlugha,
    "mukhassas" to R.drawable.cover_mukhassas,
)

private val CoverByTitle = mapOf(
    "لسان العرب" to R.drawable.cover_lisan,
    "الصحاح" to R.drawable.cover_sihah,
    "مقاييس اللغة" to R.drawable.cover_maqayis,
    "القاموس المحيط" to R.drawable.cover_qamus,
    "المعجم الوسيط" to R.drawable.cover_wasit,
    "فقه اللغة وسر العربية" to R.drawable.cover_fiqhlugha,
    "المخصص" to R.drawable.cover_mukhassas,
)

/** Cover for a pack id, or null when the pack has none. */
@DrawableRes
fun coverRes(id: String): Int? = CoverById[id]

/** Cover for a pack title, or null when the pack has none. */
@DrawableRes
fun coverResForTitle(title: String): Int? = CoverByTitle[title]

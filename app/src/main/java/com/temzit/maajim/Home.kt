package com.temzit.maajim

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val MutedTeal = Color(0xFF4E5B58)
private val MutedGold = Color(0xFF7A6440)

@Composable
fun HomeTab(vm: MainViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("معاجم", fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.weight(1f))
            Text("${vm.packs.sumOf { it.entries }} مادة في ${vm.packs.size} معاجم، كلها على جهازك.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Surface(
            onClick = { vm.tab = Tab.SEARCH }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).height(56.dp).testTag("home_search"),
        ) {
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("ابحث عن كلمة أو جذر…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigCard("معاجم الألفاظ", "ابحث عن الكلمة في المعاجم الأصلية", Modifier.weight(1f).testTag("card_words"), { CoverIcon(R.drawable.ic_cat_words, it) }) { vm.tab = Tab.SEARCH }
            BigCard("معاجم المعاني", "تصفّح الألفاظ بحسب المعنى والموضوع", Modifier.weight(1f).testTag("card_meanings"), { CoverIcon(R.drawable.ic_cat_meanings, it) }) { vm.tab = Tab.MEANINGS }
        }
        Spacer(Modifier.height(28.dp))
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("أشهر المعاجم", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(12.dp))
            if (vm.packs.isEmpty()) Text(if (vm.installing) "جارٍ تجهيز المعاجم…" else "لا توجد معاجم مثبّتة. افتح «المزيد» لتثبيت حزمة.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                // two rows: word dictionaries on one, thematic dictionaries on the other
                val words = vm.packs.filter { it.kind != "thematic" }
                val themes = vm.packs.filter { it.kind == "thematic" }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        words.forEachIndexed { i, p -> DictCard(p, i) { vm.browse(p.id) } }
                    }
                    if (themes.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        themes.forEachIndexed { i, p -> DictCard(p, i + words.size) { vm.browseThematic(p.id) } }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** Supplied category icon (book with a sprout, book with a star network), drawn whole at its own 3:4 shape. */
@Composable
fun CoverIcon(res: Int, modifier: Modifier) {
    Image(painterResource(res), contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
}

/** Quill in an inkwell, drawn as simple vector strokes. */
@Composable
fun QuillIcon(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val sw = 2.dp.toPx()
        val feather = Path().apply {
            moveTo(w * 0.32f, h * 0.76f)
            cubicTo(w * 0.30f, h * 0.40f, w * 0.52f, h * 0.14f, w * 0.84f, h * 0.06f)
            cubicTo(w * 0.80f, h * 0.38f, w * 0.60f, h * 0.64f, w * 0.40f, h * 0.78f)
            close()
        }
        drawPath(feather, color.copy(alpha = 0.22f))
        drawPath(feather, color, style = Stroke(width = sw))
        drawLine(color, Offset(w * 0.35f, h * 0.74f), Offset(w * 0.78f, h * 0.11f), strokeWidth = sw / 1.5f)
        drawRoundRect(color, Offset(w * 0.14f, h * 0.72f), Size(w * 0.38f, h * 0.24f), CornerRadius(h * 0.08f), style = Stroke(width = sw))
    }
}

@Composable
private fun BigCard(title: String, sub: String, modifier: Modifier, glyph: @Composable (Modifier) -> Unit, onClick: () -> Unit) {
    Card(onClick = onClick, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)), modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            glyph(Modifier.size(width = 34.dp, height = 46.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 3)
        }
    }
}

/**
 * A dictionary card: the supplied cover art when the pack has one, otherwise the typographic
 * card (title, author). The cover is drawn whole - 104x139 dp is the cover's own 3:4 shape -
 * with no crop, no recolour and no text on top. Corners are a slight 4 dp so the card reads
 * as a book rather than a rounded tile.
 */
@Composable
fun DictCard(p: PackInfo, index: Int, onClick: () -> Unit) {
    val colors = listOf(Petrol, PetrolDark, MutedGold, MutedTeal)
    val c = colors[index % colors.size]
    val cover = coverRes(p.id)
    if (cover != null) {
        Card(onClick = onClick, shape = RoundedCornerShape(4.dp), colors = CardDefaults.cardColors(containerColor = PetrolDark), modifier = Modifier.width(104.dp).height(139.dp).testTag("dict_" + p.id)) {
            Image(painterResource(cover), contentDescription = p.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        return
    }
    Card(onClick = onClick, shape = RoundedCornerShape(4.dp), colors = CardDefaults.cardColors(containerColor = c), modifier = Modifier.width(104.dp).height(132.dp).testTag("dict_" + p.id)) {
        Box(Modifier.fillMaxSize().padding(6.dp).border(1.dp, Gold.copy(alpha = 0.8f), RoundedCornerShape(3.dp)).padding(8.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(p.title, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, color = Ivory, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(p.author.substringBefore(" (").ifEmpty { p.author }, style = MaterialTheme.typography.labelSmall, color = Ivory.copy(alpha = 0.8f), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuggestionsCard(vm: MainViewModel) {
    if (vm.suggestions.isEmpty() || vm.query.isBlank() || vm.textMode) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("اقتراحات البحث", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).testTag("suggestions"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in vm.suggestions) AssistChip(onClick = { vm.onQuery(s) }, label = { Text(s, fontFamily = NaskhFamily, fontSize = 17.sp) }, shape = RoundedCornerShape(20.dp))
            }
        }
    }
}

/**
 * Every installed dictionary under an empty search box, word dictionaries first and the thematic ones
 * after them. Tapping a row limits the search to that book; the arrow opens the book itself.
 */
@Composable
fun AvailablePacks(vm: MainViewModel) {
    val words = if (vm.scope == 2) emptyList() else vm.packs.filter { it.kind != "thematic" }
    val themes = if (vm.scope == 1) emptyList() else vm.packs.filter { it.kind == "thematic" }
    if (words.isEmpty() && themes.isEmpty()) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text("المعاجم المتاحة", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            var row = 0
            for ((label, group) in listOf("معاجم الألفاظ" to words, "معاجم المعاني" to themes)) {
                if (group.isEmpty()) continue
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (row == 0) 2.dp else 10.dp, bottom = 2.dp).testTag("group_" + if (label == "معاجم الألفاظ") "words" else "meanings"))
                group.forEachIndexed { i, p ->
                    Row(Modifier.fillMaxWidth().clickable { vm.togglePack(p.id) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val cover = coverRes(p.id)
                        Box(Modifier.size(width = 40.dp, height = 53.dp).clip(RoundedCornerShape(6.dp)).background(listOf(Petrol, PetrolDark, MutedGold, MutedTeal)[row % 4]), contentAlignment = Alignment.Center) {
                            if (cover != null) Image(painterResource(cover), contentDescription = p.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            else Text(p.title.removePrefix("ال").take(1), fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, color = Ivory, fontSize = 18.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.title, fontFamily = NaskhFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                            Text(p.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (p.id in vm.packFilter) Icon(Icons.Default.Check, "محدد", tint = MaterialTheme.colorScheme.primary)
                        IconButton(onClick = { if (p.kind == "thematic") vm.browseThematic(p.id) else vm.browse(p.id) },
                            modifier = Modifier.size(36.dp).testTag("open_" + p.id)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "فتح " + p.title, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                        }
                    }
                    row++
                    if (i < group.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                }
            }
        }
    }
}

@Composable
fun ActionItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 6.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

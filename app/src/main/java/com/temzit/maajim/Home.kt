package com.temzit.maajim

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Teal = Color(0xFF2F6F68)
private val DeepGold = Color(0xFF9A6A22)

/** Shared top bar: back arrow, centered title, optional gold subtitle. Vector only, in the app palette. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null, onBack: () -> Unit) {
    Surface(color = headerBg()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ivory) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = Ivory)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Gold)
            }
            Spacer(Modifier.width(48.dp))
        }
    }
}

/** Light header: shelf of books, a quill and an inkwell, all drawn as vectors in the palette. */
@Composable
fun HeroArt(modifier: Modifier) {
    val bg = MaterialTheme.colorScheme.background
    val dark = bg.luminance() < 0.5f
    val top = if (dark) Color(0xFF0B4D48) else Color(0xFFEFE3C8)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(top, bg)))
        val base = h * 0.80f
        val cols = listOf(Brown, Petrol, Color(0xFF9A6A22), Color(0xFF2F6F68), Brown, Petrol)
        var x = w * 0.04f
        val hs = listOf(0.50f, 0.62f, 0.44f, 0.58f, 0.48f, 0.56f)
        for (i in 0 until 6) {
            val bw = w * 0.055f; val bh = h * hs[i]
            drawRoundRect(cols[i], Offset(x, base - bh), androidx.compose.ui.geometry.Size(bw, bh), androidx.compose.ui.geometry.CornerRadius(5f))
            drawLine(Gold.copy(alpha = 0.9f), Offset(x + 3f, base - bh * 0.8f), Offset(x + bw - 3f, base - bh * 0.8f), strokeWidth = 3f)
            drawLine(Gold.copy(alpha = 0.9f), Offset(x + 3f, base - bh * 0.2f), Offset(x + bw - 3f, base - bh * 0.2f), strokeWidth = 3f)
            x += bw + w * 0.008f
        }
        drawLine(Brown.copy(alpha = 0.5f), Offset(w * 0.02f, base), Offset(w * 0.46f, base), strokeWidth = 4f)
        // inkwell
        val ix = w * 0.80f
        drawRoundRect(Brown, Offset(ix, base - h * 0.14f), androidx.compose.ui.geometry.Size(w * 0.08f, h * 0.14f), androidx.compose.ui.geometry.CornerRadius(10f))
        drawRoundRect(Gold, Offset(ix + w * 0.02f, base - h * 0.17f), androidx.compose.ui.geometry.Size(w * 0.04f, h * 0.035f), androidx.compose.ui.geometry.CornerRadius(4f))
        // quill
        val q = Path().apply {
            moveTo(ix + w * 0.04f, base - h * 0.17f)
            cubicTo(ix + w * 0.06f, base - h * 0.45f, ix + w * 0.14f, base - h * 0.55f, ix + w * 0.17f, base - h * 0.62f)
            cubicTo(ix + w * 0.17f, base - h * 0.40f, ix + w * 0.10f, base - h * 0.28f, ix + w * 0.04f, base - h * 0.17f)
        }
        drawPath(q, Gold.copy(alpha = 0.85f)); drawPath(q, Brown, style = Stroke(width = 2f))
        drawLine(Brown.copy(alpha = 0.5f), Offset(w * 0.70f, base), Offset(w * 0.98f, base), strokeWidth = 4f)
    }
}

@Composable
fun HomeTab(vm: MainViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(250.dp)) {
            HeroArt(Modifier.matchParentSize())
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.tab = Tab.FAVORITES }, modifier = Modifier.testTag("home_favorites")) { Icon(Icons.Default.Favorite, "المفضلة", tint = MaterialTheme.colorScheme.primary) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.tab = Tab.MORE }, modifier = Modifier.testTag("home_settings")) { Icon(Icons.Default.Menu, "القائمة", tint = MaterialTheme.colorScheme.primary) }
            }
            Column(Modifier.align(Alignment.Center).padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("معاجم", fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 68.sp, color = MaterialTheme.colorScheme.primary)
                Text("في رحاب اللغة العربية", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${vm.packs.sumOf { it.entries }} مادة في ${vm.packs.size} معاجم، كلها على جهازك.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Surface(
            onClick = { vm.tab = Tab.SEARCH }, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).offset(y = (-18).dp).testTag("home_search"),
        ) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(12.dp))
                Text("ابحث عن كلمة أو جذر…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BigCard("معاجم الألفاظ", "ابحث عن الكلمة في المعاجم الأصلية", Color(0xFFEFE3C8), Icons.Default.Search, Modifier.weight(1f).testTag("card_words")) { vm.tab = Tab.SEARCH }
            BigCard("معاجم المعاني", "تصفّح الألفاظ بحسب المعنى والموضوع", Petrol, Icons.Default.List, Modifier.weight(1f).testTag("card_meanings")) { vm.tab = Tab.MEANINGS }
        }
        Spacer(Modifier.height(18.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        ) {
            Column(Modifier.padding(vertical = 14.dp)) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Star, null, tint = Gold, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("أشهر المعاجم", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(Modifier.height(10.dp))
                if (vm.packs.isEmpty()) Text(if (vm.installing) "جارٍ تجهيز المعاجم…" else "لا توجد معاجم مثبّتة. افتح «المزيد» لتثبيت حزمة.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    vm.packs.forEachIndexed { i, p -> DictCard(p, i) { vm.tab = if (p.kind == "thematic") Tab.MEANINGS else Tab.SEARCH } }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun BigCard(title: String, sub: String, color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val fg = if (color.luminance() > 0.5f) Petrol else Ivory
    Card(onClick = onClick, shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = color), modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(38.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = fg, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.9f), textAlign = TextAlign.Center, minLines = 3)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(26.dp).clip(CircleShape).background(fg.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = fg, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** A dictionary shown as a typographic card (title, author). No cover art: sources have none. */
@Composable
fun DictCard(p: PackInfo, index: Int, onClick: () -> Unit) {
    val colors = listOf(Petrol, Brown, DeepGold, Teal)
    val c = colors[index % colors.size]
    Card(onClick = onClick, shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = c), modifier = Modifier.width(104.dp).height(132.dp).testTag("dict_" + p.id)) {
        Box(Modifier.fillMaxSize().padding(6.dp).border(1.dp, Gold.copy(alpha = 0.8f), RoundedCornerShape(10.dp)).padding(8.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(p.title, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, color = Ivory, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(p.author.substringBefore(" (").ifEmpty { p.author }, style = MaterialTheme.typography.labelSmall, color = Gold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuggestionsCard(vm: MainViewModel) {
    if (vm.suggestions.isEmpty() || vm.query.isBlank() || vm.textMode) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Star, null, tint = Gold, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("اقتراحات البحث", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).testTag("suggestions"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in vm.suggestions) AssistChip(onClick = { vm.onQuery(s) }, label = { Text(s, fontFamily = AmiriFamily, fontSize = 17.sp) }, shape = RoundedCornerShape(20.dp))
            }
        }
    }
}

/** Word dictionaries listed under an empty search box. Tapping one limits the search to it. */
@Composable
fun AvailablePacks(vm: MainViewModel) {
    val words = vm.packs.filter { it.kind != "thematic" }
    if (words.isEmpty()) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text("معاجم الألفاظ المتاحة", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            words.forEachIndexed { i, p ->
                Row(Modifier.fillMaxWidth().clickable { vm.togglePack(p.id) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 34.dp, height = 44.dp).clip(RoundedCornerShape(6.dp)).background(listOf(Petrol, Brown, DeepGold, Teal)[i % 4]), contentAlignment = Alignment.Center) {
                        Text(p.title.removePrefix("ال").take(1), fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, color = Ivory, fontSize = 18.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text(p.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (p.id in vm.packFilter) Icon(Icons.Default.Check, "محدد", tint = MaterialTheme.colorScheme.primary)
                }
                if (i < words.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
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

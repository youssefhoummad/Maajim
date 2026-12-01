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

/** Soft arch and eight-point stars drawn as vectors. No bitmap, no outside art. */
@Composable
fun HeroArt(modifier: Modifier) {
    val bg = MaterialTheme.colorScheme.background
    val dark = bg.luminance() < 0.5f
    val top = if (dark) Color(0xFF0B4D48) else Color(0xFFEFDDB5)
    val line = if (dark) Gold.copy(alpha = 0.55f) else Gold.copy(alpha = 0.6f)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(top, bg)))
        fun arch(scale: Float, alpha: Float) {
            val cx = w / 2; val l = cx - w * 0.40f * scale; val r = cx + w * 0.40f * scale
            val p = Path().apply {
                moveTo(l, h); lineTo(l, h * 0.52f)
                cubicTo(l, h * 0.26f, cx - w * 0.05f, h * 0.30f, cx, h * 0.04f * (2f - scale))
                cubicTo(cx + w * 0.05f, h * 0.30f, r, h * 0.26f, r, h * 0.52f)
                lineTo(r, h)
            }
            drawPath(p, line.copy(alpha = line.alpha * alpha), style = Stroke(width = 2.5.dp.toPx()))
        }
        arch(1f, 1f); arch(0.93f, 0.5f)
        fun star(c: Offset, rad: Float) {
            val p = Path()
            for (i in 0 until 16) {
                val a = Math.PI * i / 8 - Math.PI / 2; val rr = if (i % 2 == 0) rad else rad * 0.55f
                val x = c.x + (rr * Math.cos(a)).toFloat(); val y = c.y + (rr * Math.sin(a)).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close(); drawPath(p, line.copy(alpha = 0.35f), style = Stroke(width = 1.5.dp.toPx()))
        }
        star(Offset(w * 0.14f, h * 0.30f), 16.dp.toPx()); star(Offset(w * 0.86f, h * 0.30f), 16.dp.toPx()); star(Offset(w * 0.5f, h * 0.62f), 10.dp.toPx())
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
                IconButton(onClick = { vm.tab = Tab.MORE }, modifier = Modifier.testTag("home_settings")) { Icon(Icons.Default.Settings, "الإعدادات", tint = MaterialTheme.colorScheme.primary) }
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
            BigCard("معاجم الألفاظ", "ابحث عن الكلمة في المعاجم الأصلية", Petrol, Icons.Default.Search, Modifier.weight(1f).testTag("card_words")) { vm.tab = Tab.SEARCH }
            BigCard("معاجم المعاني", "تصفّح الألفاظ بحسب المعنى والموضوع", DeepGold, Icons.Default.List, Modifier.weight(1f).testTag("card_meanings")) { vm.tab = Tab.MEANINGS }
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
                    Text("أهم المعاجم بين يديك", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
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
    Card(onClick = onClick, shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = color), modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Ivory, modifier = Modifier.size(38.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, fontFamily = AmiriFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Ivory, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Ivory.copy(alpha = 0.9f), textAlign = TextAlign.Center, minLines = 3)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(26.dp).clip(CircleShape).background(Ivory.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Ivory, modifier = Modifier.size(16.dp))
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
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 6.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

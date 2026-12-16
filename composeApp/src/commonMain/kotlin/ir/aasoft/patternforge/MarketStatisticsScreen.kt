package ir.aasoft.patternforge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun MarketStatisticsScreen(candles: List<Candle>, source: String, quality: DataQuality, stats: MarketStats?) {
    if (candles.isEmpty()) {
        Text("برای دیدن آمار، در صفحهٔ بازار یک بازهٔ تاریخی دارای داده انتخاب کنید.", color = Palette.dim)
        return
    }
    var page by remember(candles) { mutableIntStateOf(0) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("آمار و دفتر داده", color = Palette.text, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.headlineSmall)
        Text("منبع: $source · محاسبه روی بازهٔ انتخاب‌شده · زمان‌ها UTC", color = Palette.dim)
        if (stats == null) {
            Text("در حال محاسبهٔ آمار بازار...", color = Palette.dim)
        } else {
            Panel("خلاصهٔ بازار") {
                Text("${candleDateUtc(stats.startTime)}  ←  ${candleDateUtc(stats.endTime)} UTC",
                    color = Palette.dim, style = MaterialTheme.typography.bodySmall)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 520.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            StatCard("بازده قیمت", "${statNumber(stats.changePercent)}٪", if (stats.changePercent >= 0) Palette.green else Palette.red, Modifier.weight(1f))
                            StatCard("بیشترین قیمت", statNumber(stats.high), Palette.text, Modifier.weight(1f))
                            StatCard("کمترین قیمت", statNumber(stats.low), Palette.text, Modifier.weight(1f))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            StatCard("بازده قیمت", "${statNumber(stats.changePercent)}٪", if (stats.changePercent >= 0) Palette.green else Palette.red)
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                StatCard("بیشترین قیمت", statNumber(stats.high), Palette.text, Modifier.weight(1f))
                                StatCard("کمترین قیمت", statNumber(stats.low), Palette.text, Modifier.weight(1f))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("کندل‌ها", "${stats.count}", Palette.text, Modifier.weight(1f))
                    StatCard("افت بسته‌شدن‌ها", "${statNumber(stats.maxDrawdownPercent)}٪", Palette.red, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("دامنهٔ میانگین هر کندل", "${statNumber(stats.avgRangePercent)}٪", Palette.blue, Modifier.weight(1f))
                    StatCard("حجم میانگین", statNumber(stats.avgVolume), Palette.text, Modifier.weight(1f))
                }
                quality.warnings.forEach { Text("⚠ $it", color = Color(0xFFFFC579), style = MaterialTheme.typography.bodySmall) }
            }
            Panel("ساختار و نوسان قیمت") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("صعودی", "${stats.upBars}", Palette.green, Modifier.weight(1f))
                    StatCard("نزولی", "${stats.downBars}", Palette.red, Modifier.weight(1f))
                    StatCard("خنثی", "${stats.flatBars}", Palette.dim, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("نوسان بازده هر کندل (σ)", "${statNumber(stats.returnVolatilityPercent)}٪", Palette.blue, Modifier.weight(1f))
                    StatCard("بهترین کندل", "+${statNumber(stats.biggestGainPercent)}٪", Palette.green, Modifier.weight(1f))
                    StatCard("بدترین کندل", "${statNumber(stats.biggestLossPercent)}٪", Palette.red, Modifier.weight(1f))
                }
                Text("توزیع تغییرات بسته‌شدن کندل‌ها نسبت به کندل قبل (درصد)", color = Palette.dim,
                    style = MaterialTheme.typography.bodySmall)
                val maximum = max(1, stats.returnHistogram.maxOrNull() ?: 1)
                Row(Modifier.fillMaxWidth().height(152.dp), horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.Bottom) {
                    stats.returnHistogram.forEachIndexed { index, count ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("$count", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                            Box(Modifier.fillMaxWidth().height((12 + count * 94f / maximum).dp)
                                .background(if (index < 4) Palette.red.copy(alpha = 0.75f) else Palette.green.copy(alpha = 0.75f),
                                    RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)))
                            Text(MarketAnalytics.returnBucketLabels[index], color = Palette.dim,
                                style = MaterialTheme.typography.labelSmall, maxLines = 2)
                        }
                    }
                }
            }
        }
        Panel("دفتر کندل‌های تاریخی") {
            val pages = max(1, (candles.size + 49) / 50)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("۵۰ ردیف در هر صفحه · جدیدترین ابتدا", color = Palette.dim,
                    style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = page > 0, onClick = { page-- }) { Text("جدیدتر") }
                    Text("${page + 1}/$pages", color = Palette.text, style = MaterialTheme.typography.labelSmall)
                    TextButton(enabled = page < pages - 1, onClick = { page++ }) { Text("قدیمی‌تر") }
                }
            }
            val from = page * 50
            val rowCount = min(50, (candles.size - from).coerceAtLeast(0))
            LazyColumn(Modifier.fillMaxWidth().height(362.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(rowCount, key = { index -> candles[candles.lastIndex - from - index].time }) { index ->
                    val bar = candles[candles.lastIndex - from - index]
                    Column(Modifier.fillMaxWidth().background(Palette.bg, RoundedCornerShape(9.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${candleDateUtc(bar.time)} UTC", color = Palette.text,
                                style = MaterialTheme.typography.labelSmall)
                            Text(if (bar.close >= bar.open) "▲" else "▼",
                                color = if (bar.close >= bar.open) Palette.green else Palette.red)
                        }
                        Text("O ${statNumber(bar.open)}   H ${statNumber(bar.high)}   L ${statNumber(bar.low)}   C ${statNumber(bar.close)}   V ${statNumber(bar.volume)}",
                            color = Palette.dim, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.panel, RoundedCornerShape(17.dp))
        .border(1.dp, Palette.border, RoundedCornerShape(17.dp)).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = Palette.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable private fun StatCard(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(Palette.panelRaised, RoundedCornerShape(11.dp)).padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Palette.dim, style = MaterialTheme.typography.labelSmall)
        Text(value, color = tint, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
    }
}

private fun statNumber(value: Double): String = if (!value.isFinite()) "—" else
    (kotlin.math.round(value * 100.0) / 100.0).toString()

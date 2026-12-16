package ir.aasoft.patternforge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun ReplayScreen(history: List<Candle>, source: String, symbol: String, config: StrategyConfig,
                          onExit: () -> Unit, exportCsv: (String) -> Unit) {
    if (history.size < 2 || !config.startingCapital.isFinite() || config.startingCapital <= 0 || config.feeBps !in 0.0..1000.0 || config.slippageBps !in 0.0..1000.0) {
        Text("برای بازپخش حداقل دو کندل و تنظیمات معتبر سرمایه و هزینه لازم است.")
        Button(onClick = onExit) { Text("بازگشت") }
        return
    }
    val engineResult by produceState<Result<ReplayEngine>?>(null, history, config) {
        value = null
        value = withContext(Dispatchers.Default) {
            runCatching { ReplayEngine(history, config.startingCapital, config.feeBps, config.slippageBps) }
        }
    }
    val engine = engineResult?.getOrNull()
    if (engine == null) {
        if (engineResult == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else Text("دادهٔ بازپخش باید معتبر و به ترتیب زمانی باشد.", color = Palette.red)
        return
    }
    key(engine) {
        var state by remember { mutableStateOf(engine.start()) }
        var playing by remember { mutableStateOf(false) }
        var speed by remember { mutableIntStateOf(1) }
        var allocation by remember { mutableFloatStateOf(config.allocationPercent.toFloat().coerceIn(1f, 100f)) }
        var sessionDrawings by remember { mutableStateOf<List<ChartDrawing>>(emptyList()) }
        var revision by remember { mutableIntStateOf(0) }
        var showJournal by remember { mutableStateOf(false) }
        var showAllocation by remember { mutableStateOf(false) }
        var confirmReset by remember { mutableStateOf(false) }
        var confirmExit by remember { mutableStateOf(false) }
        val chartState = remember(revision) { ChartUiState() }
        val visible = remember(state.revealed) { engine.visible(state) }
        val last = engine.current(state)
        val finished = engine.finished(state)
        val equity = engine.equity(state)
        LaunchedEffect(playing, speed, engine) {
            while (playing && !engine.finished(state)) {
                delay(1000L / speed)
                if (!playing) break
                state = engine.advance(state)
                if (engine.finished(state)) playing = false
            }
        }
        FullscreenBackHandler(true) { playing = false; confirmExit = true }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("بازپخش و تمرین", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("$symbol · ${candleDateUtc(last.time)} UTC", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { playing = false; confirmExit = true }) { Text("خروج") }
            }
            Text("$source · فقط آموزش، بدون معامله واقعی", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
            LinearProgressIndicator(progress = { state.revealed.toFloat() / engine.total }, modifier = Modifier.fillMaxWidth())
            Text("کندل ${state.revealed} از ${engine.total} · آینده پنهان است", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ReplayMetric("ارزش حساب", formatMarketPrice(equity), if (equity >= engine.capital) Palette.green else Palette.red, Modifier.weight(1f))
                ReplayMetric("سود بسته", formatMarketPrice(engine.realized(state)), Palette.text, Modifier.weight(1f))
                ReplayMetric("نقد", formatMarketPrice(state.cash), Palette.text, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { playing = !playing }, enabled = !finished, modifier = Modifier.weight(1f)) {
                    Text(if (playing) "Ⅱ مکث" else "▶ پخش")
                }
                OutlinedButton(onClick = { playing = false; state = engine.advance(state) }, enabled = !finished,
                    modifier = Modifier.weight(1f)) { Text("کندل بعد") }
                TextButton(onClick = { speed = if (speed == 4) 1 else speed * 2 }) { Text("${speed}×") }
                TextButton(onClick = { playing = false; confirmReset = true }) { Text("↻") }
            }
            TextButton(onClick = { showAllocation = !showAllocation }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("سهم سرمایه: ${allocation.toInt()}٪ ${if (showAllocation) "▴" else "▾"}") }
            if (showAllocation) Slider(allocation, { allocation = it }, valueRange = 1f..100f, enabled = state.pending == null && state.position == null)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { playing = false; state = engine.queue(state, ReplayOrder.BUY, allocation.toDouble()) },
                    enabled = !finished && state.pending == null && state.position == null && state.cash > 0,
                    modifier = Modifier.weight(1f)) { Text("خرید آزمایشی") }
                Button(onClick = { playing = false; state = engine.queue(state, ReplayOrder.SELL) },
                    enabled = !finished && state.pending == null && state.position != null,
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.red, contentColor = Palette.bg),
                    modifier = Modifier.weight(1f)) { Text("بستن خرید") }
            }
            TradingChart(visible, 12, 26, false, false, sessionDrawings,
                onDrawingsChanged = { sessionDrawings = it }, onCreateRule = {}, onConfigureRisk = {},
                chartHeight = 290.dp, showVolume = false, uiState = chartState, researchActions = false,
                forceCompact = true, followLatest = true, replayFills = state.fills)
            state.pending?.let { order ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (order == ReplayOrder.BUY) "خرید در بازشدن کندل بعدی" else "فروش در بازشدن کندل بعدی",
                        modifier = Modifier.weight(1f), color = Palette.blue)
                    TextButton(onClick = { state = engine.cancel(state) }) { Text("لغو") }
                }
            }
            state.position?.let { position ->
                Text("موقعیت باز: ${formatMarketPrice(position.units)} واحد · ورود ${formatMarketPrice(position.price)}", color = Palette.dim)
            }
            if (finished) Text("پایان تاریخچه؛ موقعیت باز با قیمت آخر ارزش‌گذاری شده است و اجباری بسته نمی‌شود.", color = Palette.blue)
            Text("فقط خرید نقدی؛ کارمزد و لغزش از تنظیمات استراتژی. حد سود/ضرر خودکار فعال نیست. رسم‌ها مخصوص این جلسه‌اند.",
                color = Palette.dim, style = MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { showJournal = !showJournal; playing = false }) { Text("دفتر معاملات (${state.fills.size}) ${if (showJournal) "▴" else "▾"}") }
                TextButton(enabled = state.fills.isNotEmpty(), onClick = { playing = false; exportCsv(engine.csv(state)) }) { Text("خروجی CSV") }
            }
            if (showJournal) LazyColumn(Modifier.fillMaxWidth().height(240.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(state.fills.asReversed()) { fill ->
                    Column(Modifier.fillMaxWidth().background(Palette.panel, RoundedCornerShape(12.dp)).padding(10.dp)) {
                        Text("${if (fill.side == ReplayOrder.BUY) "خرید" else "فروش"} · ${formatMarketPrice(fill.price)}", color = if (fill.side == ReplayOrder.BUY) Palette.green else Palette.red)
                        Text("${candleDateUtc(fill.time)} UTC · کارمزد ${formatMarketPrice(fill.fee)}", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                        fill.realized?.let { Text("سود خالص: ${formatMarketPrice(it)}") }
                    }
                }
            }
        }
        if (confirmReset || confirmExit) AlertDialog(onDismissRequest = { confirmReset = false; confirmExit = false },
            title = { Text(if (confirmExit) "خروج از تمرین؟" else "شروع مجدد؟") },
            text = { Text("معاملات و رسم‌های این جلسه حذف می‌شوند؛ در صورت نیاز ابتدا CSV را ذخیره کنید.") },
            confirmButton = { TextButton(onClick = {
                if (confirmExit) onExit() else {
                    state = engine.start(); revision++; sessionDrawings = emptyList(); showJournal = false
                }
                confirmReset = false; confirmExit = false
            }) { Text("تأیید") } }, dismissButton = { TextButton(onClick = { confirmReset = false; confirmExit = false }) { Text("انصراف") } })
    }
}

@Composable private fun ReplayMetric(label: String, value: String, tint: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier.background(Palette.panelRaised, RoundedCornerShape(12.dp)).padding(9.dp)) {
        Text(label, color = Palette.dim, style = MaterialTheme.typography.labelSmall)
        Text(value, color = tint, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

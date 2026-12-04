package ir.aasoft.patternforge

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.max

internal class ResearchWorkspaceState {
    var data by mutableStateOf<ResearchData?>(null)
    var experiment by mutableStateOf<ResearchExperiment?>(null)
    var examples by mutableStateOf<List<PatternExample>>(emptyList())
    var first by mutableStateOf<Int?>(null)
    var positive by mutableStateOf(true)
    var mark by mutableStateOf(false)
    var inspect by mutableStateOf(false)
    var drawings by mutableStateOf<List<ChartDrawing>>(emptyList())
    val chart = ChartUiState()
    var proposal by mutableStateOf<RuleProposal?>(null)
    var bars by mutableStateOf("5"); var width by mutableStateOf("2.0"); var buffer by mutableStateOf("0.1")
    var horizon by mutableStateOf("5"); var bullish by mutableStateOf(true)
    var enableExecution by mutableStateOf(false)
    var capital by mutableStateOf(""); var allocation by mutableStateOf(""); var fee by mutableStateOf(""); var slip by mutableStateOf(""); var hold by mutableStateOf("")
    var calibration by mutableStateOf<PatternScan?>(null)
    var test by mutableStateOf<PatternScan?>(null)
    var sensitivity by mutableStateOf<List<Sensitivity>>(emptyList())
    var trainSimulation by mutableStateOf<ResearchSimulation?>(null)
    var testSimulation by mutableStateOf<ResearchSimulation?>(null)
    var confirmed by mutableStateOf(false)
    var viewTest by mutableStateOf(false)
    var selected by mutableStateOf<PatternEvidence?>(null)
    var busy by mutableStateOf(false)
    var notice by mutableStateOf("")
    fun rule() = ConsolidationRule(bars.toIntOrNull() ?: 0, width.toDoubleOrNull() ?: -1.0,
        buffer.toDoubleOrNull() ?: -1.0, horizon.toIntOrNull() ?: 0, bullish).takeIf { it.valid() }
    fun execution() = ResearchExecution(capital.toDoubleOrNull() ?: -1.0, allocation.toDoubleOrNull() ?: -1.0,
        fee.toDoubleOrNull() ?: -1.0, slip.toDoubleOrNull() ?: -1.0, hold.toIntOrNull() ?: 0).takeIf { it.valid() }
    fun invalidate() { confirmed=false; calibration=null; selected=null; sensitivity=emptyList(); trainSimulation=null }
    fun install(d: ResearchData) {
        data=d; experiment=ResearchExperiment(d); examples=emptyList(); first=null; mark=false; inspect=false; drawings=emptyList()
        proposal=null; test=null; viewTest=false; testSimulation=null; enableExecution=false
        bars="5"; width="2.0"; buffer="0.1"; horizon="5"; bullish=true
        capital=""; allocation=""; fee=""; slip=""; hold=""
        invalidate(); chart.viewport.value=ChartViewport(); chart.boundCandles=null
    }
    fun addExample(a:Int,b:Int) {
        val d=data ?: return
        if (test != null || experiment?.frozenRule != null) return
        val start=min(a,b); val end=max(a,b)
        if (start < 0 || end-start+1 !in 2..60 || end+1>=d.split) { notice="۲ تا ۶۰ کندل و یک کندل تأیید بعد از آن در بخش تنظیم انتخاب کنید."; return }
        if (examples.size>=30 || examples.any { it.start==start && it.end==end }) { notice="نمونه تکراری یا سقف ۳۰ نمونه"; return }
        examples=examples+PatternExample(start,end,positive); first=null; proposal=null; invalidate(); mark=false
        notice="نمونه ثبت شد؛ کندل بعد از انتهای ناحیه، کندل تأیید است."
    }
}
private fun rfmt(v: Double?): String = v?.let { ((kotlin.math.round(it*100)/100).toString()) } ?: "—"

@Composable
internal fun ResearchWorkspace(s: ResearchWorkspaceState, pickCsv: ((String)->Unit)->Unit,
    exportCsv:(String)->Unit, nowMillis:()->Long, onFullscreen:(Boolean)->Unit,
    loadLocks:()->String, appendLock:(String)->Unit, onExit:()->Unit) {
    val scope=rememberCoroutineScope()
    var fullscreen by remember { mutableStateOf(true) }
    var confirmTest by remember { mutableStateOf(false) }
    var jumpDate by remember { mutableStateOf("") }
    var csvOrigin by remember { mutableStateOf("") }
    LaunchedEffect(fullscreen) { onFullscreen(fullscreen) }
    DisposableEffect(Unit) { onDispose { onFullscreen(false) } }
    FullscreenBackHandler(true) { if (fullscreen) fullscreen=false else if (!s.busy) onExit() }
    suspend fun acceptData(d:ResearchData) {
        if (s.data?.fingerprint==d.fingerprint) { s.notice="همین نسخه داده اکنون باز است"; return }
        val used=withContext(Dispatchers.IO) { ResearchAudit.conflicts(loadLocks(),d) }
        if (used) s.notice="بازهٔ آزمون با آزمون قبلی همپوشانی دارد؛ داده‌ای با بخش آزمون زمانی جدید انتخاب کنید."
        else { s.install(d); s.notice="داده آماده است؛ فقط ۶۰٪ نخست برای ساخت قانون نمایش داده می‌شود." }
    }
    fun train() {
        val d=s.data ?: return; val rule=s.rule() ?: return
        val ex=s.experiment ?: return
        val execution=if(s.enableExecution) s.execution() ?: return else null
        s.busy=true
        scope.launch {
            try {
                val result=withContext(Dispatchers.Default) {
                    val scan=ex.calibration(rule)
                    Triple(scan, PatternResearch.sensitivity(d,rule), execution?.let { PatternResearch.simulate(d.candles,scan,it) })
                }
                s.calibration=result.first; s.sensitivity=result.second; s.trainSimulation=result.third; s.viewTest=false; s.selected=null; s.mark=false; s.inspect=true
                s.notice="اسکن تنظیم کامل شد. قانون را نهایی کنید یا قبل از آزمون اصلاح کنید."
            } catch(e:Exception) { s.notice=e.message.orEmpty() } finally { s.busy=false }
        }
    }
    fun holdout() {
        val d=s.data ?: return; val ex=s.experiment ?: return; val rule=s.rule() ?: return
        val execution=if(s.enableExecution) s.execution() ?: return else null
        if (!s.confirmed || s.calibration==null || ex.frozenRule!=null) return
        s.busy=true
        scope.launch {
            try {
                // Save the exact rule before revealing held-out data. Refuse if the audit file cannot be written.
                withContext(Dispatchers.IO) {
                    check(!ResearchAudit.conflicts(loadLocks(),d)) { "این بازه آزمون قبلاً باز شده است" }
                    appendLock(ResearchAudit.entry(d,rule,execution))
                }
                val result=withContext(Dispatchers.Default) {
                    val scan=ex.holdout(rule,execution)
                    scan to execution?.let { PatternResearch.simulate(d.candles,scan,it) }
                }
                s.test=result.first; s.testSimulation=result.second; s.mark=false; s.inspect=true; s.first=null; s.viewTest=true; s.selected=null; s.drawings=emptyList()
                s.notice="آزمون زمانی باز شد؛ قانون و هزینه‌ها قفل شده‌اند."
            } catch(e:Exception) { s.notice="آزمون متوقف شد: ${e.message}" } finally { s.busy=false }
        }
    }
    val d=s.data
    val locked=s.experiment?.frozenRule!=null || s.test!=null
    val visible=remember(d,s.viewTest) { d?.let { if(s.viewTest) it.candles.subList(it.split,it.candles.size) else it.candles.subList(0,it.split) }.orEmpty() }
    val scan=if(s.viewTest) s.test else s.calibration
    val offset=if(s.viewTest) d?.split ?: 0 else 0
    val marks=remember(d,s.examples,s.first,scan,s.viewTest,s.selected) {
        buildMap<Long,Color> {
            if(d!=null) {
                if(!s.viewTest) {
                    s.examples.forEach { e -> for(i in e.start..e.confirmation) put(d.candles[i].time, if(e.positive) Palette.green else Palette.red) }
                    s.first?.let { put(d.candles[it].time, Color(0xFFFFC579)) }
                }
                scan?.events?.forEach { put(d.candles[it.index].time,Palette.blue) }
                s.selected?.let { e -> for(i in e.start..e.index) put(d.candles[i].time, Color(0xFFFFC579)) }
            }
        }
    }
    fun select(e:PatternEvidence) {
        s.selected=e
        val local=e.index-offset
        if(local in visible.indices) {
            val bars=min(100,visible.size); s.chart.viewport.value=ChartViewport(bars,(local+bars/3+1).coerceIn(bars,visible.size))
        }
    }
    fun chartIndex(time:Long)=visible.binarySearchBy(time){it.time}.takeIf { it>=0 }?.plus(offset)
    val panel: @Composable ()->Unit = {
        Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
            Text("۱ · داده پژوهش",style=MaterialTheme.typography.titleMedium,color=Palette.blue)
            Text("BTC/USDT Spot · 1h · UTC | فایل CSV یک‌ساعته نیز پذیرفته می‌شود.",style=MaterialTheme.typography.bodySmall)
            OutlinedTextField(csvOrigin,{csvOrigin=it.take(120)},modifier=Modifier.fillMaxWidth(),label={Text("منبع CSV (اختیاری)")},singleLine=true,enabled=!s.busy)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Button(enabled=!s.busy,onClick={
                    s.busy=true; scope.launch {
                        try {
                            val end=nowMillis()/RESEARCH_HOUR*RESEARCH_HOUR
                            // Exactly 180 days; last open candle excluded.
                            val start=end-180L*24*RESEARCH_HOUR
                            val loaded=withContext(Dispatchers.Default) { ResearchData(Network.binanceSpot("BTCUSDT","1h",start,end),"Binance Spot BTCUSDT / 1h",start,end) }
                            acceptData(loaded)
                        } catch(e:Exception) { s.notice="دریافت ناموفق؛ CSV یا تنظیم شبکه: ${e.message}" } finally { s.busy=false }
                    }
                }, modifier=Modifier.weight(1f)) { Text("دریافت ۱۸۰ روز") }
                OutlinedButton(enabled=!s.busy,onClick={ pickCsv { raw ->
                    s.busy=true; scope.launch { try {
                        val loaded=withContext(Dispatchers.Default) { require(raw.length <= 20_000_000) { "فایل بزرگ‌تر از ۲۰ مگاکاراکتر است" }; ResearchData(CsvMarketData.parse(raw),"CSV / 1h UTC / ${csvOrigin.trim().ifBlank { "منبع اعلام‌نشده" }}") }
                        acceptData(loaded)
                    } catch(e:Exception) { s.notice="CSV نامعتبر: ${e.message}" } finally { s.busy=false } }
                } },modifier=Modifier.weight(1f)) { Text("CSV") }
            }
            if(d!=null) {
                Text("${d.source}\nنسخه داده: ${d.fingerprint}\n${candleDateUtc(d.candles.first().time)} — ${candleDateUtc(d.candles.last().time)} UTC\n${d.candles.size} کندل؛ ${d.missingHours} ساعت ناقص؛ تنظیم ${d.split} / آزمون ${d.candles.size-d.split}",style=MaterialTheme.typography.bodySmall)
                if(d.missingHours>0) Text("ناپیوستگی داده: پنجره‌های دارای شکاف حذف می‌شوند؛ شبیه‌سازی سفارش در بخش دارای شکاف غیرفعال است.",color=Palette.red)
                OutlinedButton(onClick={ exportCsv(CsvMarketData.encode(d.candles.subList(0, if(locked) d.candles.size else d.split))) },enabled=!s.busy) { Text(if(locked) "خروجی کل داده" else "خروجی داده تنظیم") }
                HorizontalDivider()
                Text("۲ · نمونه‌ها (رسم ≠ قانون)",style=MaterialTheme.typography.titleMedium,color=Palette.blue)
                Text("اول و آخر تثبیت را روی کندل‌ها با دو کلیک یا کشیدن انتخاب کنید. کندل بعدی تأیید است. خطوط و ناحیه‌های معمولی فقط یادداشت‌اند.",style=MaterialTheme.typography.bodySmall)
                if(!locked) {
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        FilterChip(s.mark && s.positive,onClick={s.mark=true;s.inspect=false;s.positive=true;s.first=null},label={Text("+ نمونه مثبت")},enabled=!s.busy)
                        FilterChip(s.mark && !s.positive,onClick={s.mark=true;s.inspect=false;s.positive=false;s.first=null},label={Text("− منفی")},enabled=!s.busy)
                        TextButton(onClick={s.mark=false;s.inspect=false;s.first=null}) { Text("جابجایی") }
                    }
                    if(s.mark) Text(if(s.first==null) "کندل مرجع یا ابتدای تثبیت را انتخاب کنید" else "آخرین کندل تثبیت را انتخاب کنید",color=Palette.green)
                }
                s.examples.forEachIndexed { i,e ->
                    val rule=s.rule(); val ev=rule?.let { PatternResearch.evidence(d.candles,e.confirmation,it) }
                    val match=if (rule != null && ev != null) ev.matches(rule) else false
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("${if(e.positive) "+" else "−"} ${candleDateUtc(d.candles[e.start].time)} · ${e.end-e.start+1} کندل · ${if(s.proposal==null) "بررسی نشده" else if(match==e.positive) "سازگار" else "ناسازگار"}",modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                        if(!locked) TextButton(enabled=!s.busy,onClick={s.examples=s.examples.filterIndexed { j,_->i!=j };s.proposal=null;s.invalidate()}){Text("حذف")}
                    }
                }
                Button(enabled=!locked && !s.busy && s.examples.any{it.positive},onClick={
                    runCatching{PatternResearch.propose(d,s.examples)}.onSuccess{p->
                        s.proposal=p;s.bars=p.rule.bars.toString();s.width=p.rule.maxWidthPct.toString();s.buffer=p.rule.breakoutBufferPct.toString();s.horizon=p.rule.horizon.toString();s.bullish=p.rule.requireBullish;s.invalidate();s.mark=false
                    }.onFailure{s.notice=it.message.orEmpty()}
                },modifier=Modifier.fillMaxWidth()){Text("پیشنهاد قانون از نمونه‌ها")}
                s.proposal?.notices?.forEach{Text(it,color=Palette.dim,style=MaterialTheme.typography.bodySmall)}
                HorizontalDivider()
                Text("۳ · قانون شفاف",style=MaterialTheme.typography.titleMedium,color=Palette.blue)
                Text("سقف = بیشترین High تثبیت؛ کف = کمترین Low. عرض = (سقف/کف−۱)×۱۰۰. بسته‌شدن کندل بعدی بالاتر از سقف + حاشیه، با بسته‌شدن قبلی زیر آستانه.",style=MaterialTheme.typography.bodySmall)
                val editable=!locked && !s.busy
                ResearchField("تعداد کندل تثبیت (۲–۶۰)",s.bars,editable){s.bars=it;s.invalidate()}
                ResearchField("حداکثر عرض ٪",s.width,editable){s.width=it;s.invalidate()}
                ResearchField("حاشیه شکست ٪",s.buffer,editable){s.buffer=it;s.invalidate()}
                ResearchField("افق حرکت بعدی (۱–۴۸ کندل)",s.horizon,editable){s.horizon=it;s.invalidate()}
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(s.bullish,{s.bullish=it;s.invalidate()},enabled=editable);Text("کندل تأیید صعودی باشد؟")}
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(s.enableExecution,{s.enableExecution=it;s.invalidate()},enabled=editable);Text("تعریف سفارش فرضی (اختیاری)")}
                if(s.enableExecution) {
                    Text("فقط خرید نقدی؛ ورود Open کندل بعد، خروج Open پس از N کندل، بدون حدضرر/حدسود داخل کندل؛ بدون همپوشانی.",style=MaterialTheme.typography.bodySmall)
                    ResearchField("سرمایه اولیه",s.capital,editable){s.capital=it;s.invalidate()}
                    ResearchField("تخصیص سرمایه ٪",s.allocation,editable){s.allocation=it;s.invalidate()}
                    ResearchField("کارمزد هر طرف (bps)",s.fee,editable){s.fee=it;s.invalidate()}
                    ResearchField("لغزش هر طرف (bps)",s.slip,editable){s.slip=it;s.invalidate()}
                    ResearchField("مدت نگهداری (کندل)",s.hold,editable){s.hold=it;s.invalidate()}
                }
                val valid=s.rule()!=null && (!s.enableExecution || s.execution()!=null)
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(s.confirmed,{s.confirmed=it},enabled=editable && valid && s.proposal!=null);Text("این شروط، تأیید و افق را فهمیدم و قبول دارم")}
                Button(enabled=editable && valid && s.confirmed && s.proposal!=null,onClick={train()},modifier=Modifier.fillMaxWidth()){Text("اسکن بخش تنظیم")}
                Button(enabled=editable && valid && s.confirmed && s.calibration!=null,onClick={confirmTest=true},modifier=Modifier.fillMaxWidth()){Text("قفل قانون و آزمون مستقل")}
                Text("آزمون فقط یک بار برای هر بازهٔ آزمون بدون همپوشانی در این نصب؛ دیدن داده در بیرون این میزکار یا تغییر/حذف فایل قفل، استقلال را از بین می‌برد.",color=Palette.dim,style=MaterialTheme.typography.labelSmall)
                if(s.sensitivity.isNotEmpty()) {Text("حساسیت فقط در تنظیم",color=Palette.blue);s.sensitivity.forEach{Text("${it.label}: ${it.matches} رخداد",style=MaterialTheme.typography.bodySmall)}}
                if(s.test!=null) Row { FilterChip(!s.viewTest,{s.viewTest=false;s.selected=null;s.drawings=emptyList();s.mark=false;s.inspect=true},label={Text("تنظیم")});FilterChip(s.viewTest,{s.viewTest=true;s.selected=null;s.drawings=emptyList();s.mark=false;s.inspect=true},label={Text("آزمون")}) }
                scan?.let { report ->
                    HorizontalDivider();Text("۴ · گزارش ${if(s.viewTest) "آزمون" else "تنظیم"}",color=Palette.blue,style=MaterialTheme.typography.titleMedium)
                    Text("${report.events.size} رخداد از ${report.candidates} پنجره معتبر؛ ${report.skippedGaps} پنجره شکاف‌دار\nحرکت بعدی: ${report.measured.size} نمونه کامل؛ میانگین ${rfmt(report.avgForward)}٪؛ نرخ حرکت مثبت ${rfmt(report.positiveRate)}٪")
                    if(report.measured.size<30)Text("هشدار: نمونه کم؛ نتیجه قابل تعمیم نیست.",color=Palette.red)
                    Text("حرکت Close تا Close است، نه سود قابل معامله؛ رخدادهای همپوشان مستقل نیستند.",style=MaterialTheme.typography.bodySmall)
                    val sim=if(s.viewTest)s.testSimulation else s.trainSimulation
                    if(s.enableExecution) {
                        if(sim==null)Text("شبیه‌سازی به دلیل شکاف داده در این بخش قابل محاسبه نیست.",color=Palette.red)
                        else Text("معامله فرضی ${sim.trades}؛ نرخ برد ${rfmt(if(sim.trades>0)sim.winners*100.0/sim.trades else null)}٪؛ بازده خالص ${rfmt(sim.netPct)}٪؛ افت سرمایه ${rfmt(sim.drawdownPct)}٪\nحذف همپوشان ${sim.skippedOverlap}؛ انتهای بازه ${sim.skippedTail}")
                    } else Text("بدون قواعد سفارش: سود و زیان محاسبه نشده است.",color=Palette.dim)
                    OutlinedButton(onClick={exportCsv(researchReportCsv(d,s.rule()!!,report,if(s.enableExecution)s.execution() else null,sim))}){Text("خروجی گزارش CSV")}
                    s.selected?.let { e ->
                        Text("علت تطبیق · ${candleDateUtc(d.candles[e.index].time)}",color=Palette.green)
                        Text("مرجع ${candleDateUtc(d.candles[e.start].time)} (H=${formatMarketPrice(d.candles[e.start].high)} / L=${formatMarketPrice(d.candles[e.start].low)}) | سقف ${formatMarketPrice(e.high)} | کف ${formatMarketPrice(e.low)}\nعرض ${rfmt(e.widthPct)}٪ ≤ ${rfmt(s.rule()?.maxWidthPct)}٪\nClose قبلی ${formatMarketPrice(e.previousClose)} ≤ آستانه ${formatMarketPrice(e.threshold)}؛ Close تأیید ${formatMarketPrice(e.close)} > آستانه؛ صعودی: ${if(e.bullish)"بله" else "خیر"}\nحرکت بعدی: ${rfmt(e.forwardPct)}٪")
                    }
                    Text("رخدادها · برای دیدن روی نمودار انتخاب کنید")
                    LazyColumn(Modifier.fillMaxWidth().height(220.dp)) { items(report.events,key={it.index}){ e ->
                        TextButton(onClick={select(e)},modifier=Modifier.fillMaxWidth()){Text("${candleDateUtc(d.candles[e.index].time)} · ${rfmt(e.forwardPct)}٪")}
                    } }
                }
            }
        }
    }
    MaterialTheme(colorScheme=darkColorScheme(primary=Palette.green,onPrimary=Palette.bg,background=Palette.bg,surface=Palette.panel,onSurface=Palette.text,secondary=Palette.blue,error=Palette.red)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Palette.bg).safeDrawingPadding().onPreviewKeyEvent{e->
                if(e.key==Key.Escape && e.type==KeyEventType.KeyDown){fullscreen=false;true}else false
            }) {
                val wide=maxWidth>=850.dp; val chartHeight=(maxHeight-260.dp).coerceAtLeast(230.dp)
                Column(Modifier.fillMaxSize().padding(10.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                        Text(if(wide) "آزمایشگاه الگو · پژوهش نه سیگنال" else "آزمایشگاه الگو",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=Palette.text)
                        Row { TextButton(onClick={fullscreen=!fullscreen}){Text(if(fullscreen)"خروج تمام‌صفحه" else "تمام‌صفحه")};TextButton(enabled=!s.busy,onClick=onExit){Text("بازگشت")} }
                    }
                    if(s.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(s.notice.isNotBlank())Text(s.notice,color=Palette.dim,style=MaterialTheme.typography.bodySmall)
                    val chartContent: @Composable ()->Unit = {
                        if(visible.isEmpty()) Text("ابتدا داده دریافت یا وارد کنید.",color=Palette.dim)
                        else {
                            Text(if(s.viewTest)"آزمون قفل‌شده · رخداد آبی" else "بخش تنظیم · مثبت سبز، منفی قرمز، رخداد آبی",color=Palette.dim)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                                if(!locked) {
                                    FilterChip(s.mark && s.positive,{s.mark=true;s.inspect=false;s.positive=true;s.first=null},label={Text("+ رسم نمونه")},enabled=!s.busy)
                                    FilterChip(s.mark && !s.positive,{s.mark=true;s.inspect=false;s.positive=false;s.first=null},label={Text("− نمونه")},enabled=!s.busy)
                                }
                                FilterChip(!s.mark && !s.inspect,{s.mark=false;s.inspect=false;s.first=null;s.chart.tool.value=DrawingTool.PAN},label={Text("حرکت/ابزار")})
                                if(scan!=null) FilterChip(s.inspect,{s.inspect=true;s.mark=false;s.first=null},label={Text("انتخاب رخداد")})
                            }
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick={val n=min(80,visible.size);s.chart.viewport.value=ChartViewport(n,n)}){Text("ابتدای بازه")}
                                TextButton(onClick={s.chart.viewport.value=ChartViewport(80,visible.size)}){Text("انتهای بازه")}
                                OutlinedTextField(jumpDate,{jumpDate=it},modifier=Modifier.width(150.dp),label={Text("YYYY-MM-DD")},singleLine=true)
                                TextButton(onClick={val time=parseUtcBoundary(jumpDate);if(time==null || time !in visible.first().time..visible.last().time)s.notice="تاریخ باید در همین بخش باشد" else { val i=candleIndexAtOrNearest(visible,time);val n=min(80,visible.size);s.chart.viewport.value=ChartViewport(n,(i+n/2).coerceIn(n,visible.size)) }}){Text("برو")}
                            }
                            if(s.mark && !locked)Text(if(s.first==null)"ابتدا کندل مرجع را انتخاب کنید" else "انتهای تثبیت را انتخاب کنید",color=Palette.green)
                            TradingChart(visible,12,26,false,false,s.drawings,{s.drawings=it},onCreateRule={},onConfigureRisk={},
                                fullscreen=fullscreen,chartHeight=if(wide)chartHeight else 300.dp,uiState=s.chart,researchActions=false,forceCompact=true,
                                researchMarkMode=(s.mark || s.inspect) && !s.busy,onResearchCandle={time->
                                    val index=chartIndex(time)
                                    if(index!=null) {
                                        if(s.inspect)scan?.events?.firstOrNull{it.index==index}?.let{select(it)}
                                        else if(s.first==null)s.first=index else s.addExample(s.first!!,index)
                                    }
                                },onResearchRange={a,b->if(!locked && s.mark && !s.inspect){val x=chartIndex(a);val y=chartIndex(b);if(x!=null && y!=null)s.addExample(x,y)}},researchMarks=marks)
                            if(scan!=null) Text("حالت انتخاب رخداد را فعال کنید و روی ستون آبی کلیک کنید، یا از فهرست گزارش انتخاب کنید.",style=MaterialTheme.typography.labelSmall)
                        }
                    }
                    if(wide)Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.width(360.dp).fillMaxHeight().background(Palette.panel).verticalScroll(rememberScrollState()).padding(10.dp)){panel()}
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(5.dp)){chartContent()}
                    } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){chartContent();panel()}
                }
            }
        }
    }
    if(confirmTest) AlertDialog(onDismissRequest={confirmTest=false},title={Text("باز کردن داده آزمون؟")},text={Text("قانون و تنظیم هزینه قفل می‌شود. ۴۰٪ پایانی فقط برای ارزیابی است؛ اصلاح بر اساس نتیجه آن مجاز نیست. برای آزمون بعدی از دوره زمانی واقعاً جدید استفاده کنید.")},confirmButton={Button(onClick={confirmTest=false;holdout()}){Text("تأیید نهایی")}},dismissButton={TextButton(onClick={confirmTest=false}){Text("لغو")}})
}

@Composable
private fun ResearchField(label:String,value:String,enabled:Boolean,onChange:(String)->Unit) {
    OutlinedTextField(value,onChange,modifier=Modifier.fillMaxWidth(),label={Text(label)},singleLine=true,enabled=enabled)
}

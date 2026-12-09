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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.min
import kotlin.math.max

internal class ResearchWorkspaceState {
    var data by mutableStateOf<ResearchData?>(null)
    var historyKey by mutableStateOf("")
    var historyMarket by mutableStateOf("CSV")
    var trainReport by mutableStateOf("")
    var testReport by mutableStateOf("")
    var received by mutableStateOf(0L)
    var experiment by mutableStateOf<ResearchExperiment?>(null)
    var examples by mutableStateOf<List<PatternExample>>(emptyList())
    var first by mutableStateOf<Int?>(null)
    var positive by mutableStateOf(true)
    var mark by mutableStateOf(false)
    var inspect by mutableStateOf(false)
    var trainDrawings by mutableStateOf<List<ChartDrawing>>(emptyList())
    var testDrawings by mutableStateOf<List<ChartDrawing>>(emptyList())
    var drawings:List<ChartDrawing>
        get()=if(viewTest)testDrawings else trainDrawings
        set(value){if(viewTest)testDrawings=value else trainDrawings=value}
    val chart = ChartUiState()
    var proposal by mutableStateOf<RuleProposal?>(null)
    var bars by mutableStateOf("5"); var width by mutableStateOf("2.0"); var buffer by mutableStateOf("0.1")
    var horizon by mutableStateOf("5"); var bullish by mutableStateOf(true)
    var enableExecution by mutableStateOf(false)
    var stop by mutableStateOf("0"); var target by mutableStateOf("0"); var risk by mutableStateOf("0")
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
        fee.toDoubleOrNull() ?: -1.0, slip.toDoubleOrNull() ?: -1.0, hold.toIntOrNull() ?: 0, stop.toDoubleOrNull() ?: -1.0, target.toDoubleOrNull() ?: -1.0, risk.toDoubleOrNull() ?: -1.0).takeIf { it.valid() }
    fun invalidate() { trainReport=""; confirmed=false; calibration=null; selected=null; sensitivity=emptyList(); trainSimulation=null }
    fun install(d: ResearchData) {
        data=d; experiment=ResearchExperiment(d); examples=emptyList(); first=null; mark=false; inspect=false; trainDrawings=emptyList(); testDrawings=emptyList()
        proposal=null; test=null; testReport=""; viewTest=false; testSimulation=null; enableExecution=false
        bars="5"; width="2.0"; buffer="0.1"; horizon="5"; bullish=true
        capital=""; allocation=""; fee=""; slip=""; hold=""; stop="0"; target="0"; risk="0"
        invalidate(); chart.viewport.value=ChartViewport(); chart.boundCandles=null; chart.restoreViewport=false
    }
    fun addExample(a:Int,b:Int) {
        val d=data ?: return
        if (busy || test != null || experiment?.frozenRule != null) return
        val start=min(a,b); val end=max(a,b)
        if (start < 0 || end-start+1 !in 2..60 || end+1>=d.split) { notice="۲ تا ۶۰ کندل و یک کندل تأیید بعد از آن در بخش تنظیم انتخاب کنید."; return }
        if (examples.size>=30 || examples.any { it.start==start && it.end==end }) { notice="نمونه تکراری یا سقف ۳۰ نمونه"; return }
        examples=examples+PatternExample(start,end,positive); first=null; proposal=null; invalidate(); mark=false
        notice="نمونه ثبت شد؛ کندل بعد از انتهای ناحیه، کندل تأیید است."
    }
}
private fun rfmt(v: Double?): String = v?.let { ((kotlin.math.round(it*100)/100).toString()) } ?: "—"

@OptIn(FlowPreview::class)
@Composable
internal fun ResearchWorkspace(s: ResearchWorkspaceState, pickCsv: ((String)->Unit)->Unit,
    exportCsv:(String)->Unit, nowMillis:()->Long, onFullscreen:(Boolean)->Unit,
    loadLocks:()->String, appendLock:(String)->Unit, storage:ResearchStorage, onExit:()->Unit) {
    val scope=rememberCoroutineScope()
    var fullscreen by remember { mutableStateOf(true) }
    var confirmTest by remember { mutableStateOf(false) }
    var jumpDate by remember { mutableStateOf("") }
    var csvOrigin by remember { mutableStateOf("") }
    var symbol by remember { mutableStateOf("BTCUSDT") }
    var section by remember { mutableStateOf(0) } // 0 data, 1 samples, 2 rule, 3 report
    var phoneChart by remember { mutableStateOf(false) }
    var chartOnly by remember { mutableStateOf(false) }
    var eventFilter by remember { mutableStateOf(0) }
    var rejected by remember { mutableStateOf("") }
    var jumpOpen by remember { mutableStateOf(false) }
    var indicatorMenu by remember { mutableStateOf(false) }
    var showEma by remember { mutableStateOf(false) }
    var showRsi by remember { mutableStateOf(false) }
    var showVolume by remember { mutableStateOf(false) }
    var showBands by remember { mutableStateOf(false) }
    var showLedger by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var saveStatus by remember { mutableStateOf("در حال بازیابی…") }
    var saveBlocked by remember { mutableStateOf(false) }
    var startDate by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf("") }
    var downloadProgress by remember { mutableStateOf("") }
    var cacheBytes by remember { mutableStateOf(0L) }
    var confirmClear by remember { mutableStateOf(false) }
    val saveMutex=remember { Mutex() }
    fun capture():ResearchProject? {
        if(s.data==null || s.historyKey.isBlank())return null
        val bits=listOf(s.enableExecution,s.calibration!=null,s.test!=null,s.viewTest,s.confirmed,showEma,showRsi,showVolume,showBands,
            s.chart.hideDrawings.value,s.chart.lockAll.value,s.chart.stayDrawing.value,chartOnly,phoneChart,s.inspect,showLedger)
            .foldIndexed(0){i,a,v->if(v)a or (1 shl i) else a}
        return ResearchProject(s.historyKey,listOf(s.bars,s.width,s.buffer,s.horizon,s.bullish.toString(),s.stop,s.target,s.risk,s.capital,s.allocation,s.fee,s.slip,s.hold),s.examples,s.trainDrawings,s.testDrawings,s.chart.viewport.value,s.chart.style.value,s.chart.snapMode.value,bits,section,eventFilter,s.selected?.index?:-1,s.trainReport,s.testReport)
    }
    suspend fun saveNow(project:ResearchProject?=capture()):Boolean {
        if(project==null)return true
        if(saveBlocked)return false
        return saveMutex.withLock {
            // A queued autosave must not replace a more recent explicit save.
            if(project!=capture())return@withLock false
            saveStatus="در حال ذخیره…"
            try {
                val market=s.historyMarket
                withContext(Dispatchers.IO){storage.write("project-$market",project.encode());storage.write("project-active",project.encode())}
                saveStatus="ذخیره شد";true
            }catch(e:CancellationException){throw e}catch(e:Exception){saveStatus="خطای ذخیره: ${e.message}";false}
        }
    }
    suspend fun saveReport(d:ResearchData,rule:ConsolidationRule,scan:PatternScan,execution:ResearchExecution?,simulation:ResearchSimulation?,phase:String):String {
        val key="report-${s.historyKey}-$phase-${nowMillis()}"
        withContext(Dispatchers.IO){storage.write(key,researchReportCsv(d,rule,scan,execution,simulation))}
        return key
    }
    suspend fun restore(key:String):Boolean {
        return try {
            val raw=withContext(Dispatchers.IO){storage.read(key)} ?: return false
            val project=ResearchProject.decode(raw)
            val history=withContext(Dispatchers.IO){StoredHistory.decode(requireNotNull(storage.read(project.historyKey)){"نسخهٔ داده پیدا نشد"})}
            val d=history.data;val f=project.fields
            fun flag(i:Int)=project.flags and (1 shl i)!=0
            require(project.examples.all{it.start>=0 && it.end-it.start+1 in 2..60 && it.confirmation<d.split})
            val rule=ConsolidationRule(f[0].toIntOrNull()?:0,f[1].toDoubleOrNull()?:-1.0,f[2].toDoubleOrNull()?:-1.0,f[3].toIntOrNull()?:0,f[4].toBooleanStrict())
            val execution=if(flag(0))ResearchExecution(f[8].toDoubleOrNull()?:-1.0,f[9].toDoubleOrNull()?:-1.0,f[10].toDoubleOrNull()?:-1.0,f[11].toDoubleOrNull()?:-1.0,f[12].toIntOrNull()?:0,f[5].toDoubleOrNull()?:-1.0,f[6].toDoubleOrNull()?:-1.0,f[7].toDoubleOrNull()?:-1.0) else null
            val log=withContext(Dispatchers.IO){loadLocks()}
            val audited=rule.valid() && (execution==null || execution.valid()) && log.lineSequence().any{it==ResearchAudit.entry(d,rule,execution)}
            require(!flag(2) || audited){"قفل آزمون با پروژه همخوان نیست؛ پروژه بازنویسی نشد"}
            require(audited || !ResearchAudit.conflicts(log,d)){"این دوره با آزمون قبلی تداخل دارد"}
            val ex=ResearchExperiment(d)
            val trainScan=withContext(Dispatchers.Default){if(flag(1)||audited){require(rule.valid());ex.calibration(rule)}else null}
            val testScan=withContext(Dispatchers.Default){if(audited)ex.holdout(rule,execution)else null}
            val trainSim=withContext(Dispatchers.Default){if(trainScan!=null && execution?.valid()==true)PatternResearch.simulate(d.candles,trainScan,execution)else null}
            val testSim=withContext(Dispatchers.Default){if(testScan!=null && execution?.valid()==true)PatternResearch.simulate(d.candles,testScan,execution)else null}
            val restoredSensitivity=withContext(Dispatchers.Default){if(trainScan!=null)PatternResearch.sensitivity(d,rule)else emptyList()}
            // Verify saved statistics against the exact historical snapshot, never retune on restore.
            withContext(Dispatchers.IO) {
                if(project.trainReport.isNotBlank())require(trainScan!=null && storage.read(project.trainReport)==researchReportCsv(d,rule,trainScan,execution,trainSim)){"گزارش تنظیم با نسخه داده همخوان نیست"}
                if(project.testReport.isNotBlank())require(testScan!=null && storage.read(project.testReport)==researchReportCsv(d,rule,testScan,execution,testSim)){"گزارش آزمون با نسخه داده همخوان نیست"}
            }
            s.install(d);s.experiment=ex;s.historyKey=project.historyKey;s.historyMarket=history.market;s.received=history.received
            s.bars=f[0];s.width=f[1];s.buffer=f[2];s.horizon=f[3];s.bullish=f[4].toBooleanStrict();s.stop=f[5];s.target=f[6];s.risk=f[7];s.capital=f[8];s.allocation=f[9];s.fee=f[10];s.slip=f[11];s.hold=f[12]
            s.examples=project.examples;s.proposal=project.examples.takeIf{it.any{e->e.positive}}?.let{PatternResearch.propose(d,it)};s.trainDrawings=project.trainDrawings;s.testDrawings=project.testDrawings;s.enableExecution=flag(0)
            s.trainReport=project.trainReport;s.testReport=project.testReport;s.calibration=trainScan;s.test=testScan;s.trainSimulation=trainSim;s.testSimulation=testSim;s.sensitivity=restoredSensitivity;s.confirmed=flag(4)||audited
            s.viewTest=audited && (flag(3)||!flag(2));s.selected=(if(s.viewTest)testScan else trainScan)?.events?.firstOrNull{it.index==project.selected}
            s.chart.style.value=project.style;s.chart.snapMode.value=project.snap;s.chart.hideDrawings.value=flag(9);s.chart.lockAll.value=flag(10);s.chart.stayDrawing.value=flag(11)
            s.chart.viewport.value=project.viewport;s.chart.restoreViewport=true
            showEma=flag(5);showRsi=flag(6);showVolume=flag(7);showBands=flag(8);chartOnly=flag(12);phoneChart=flag(13);s.inspect=flag(14);showLedger=flag(15)
            section=if(audited&&!flag(2))3 else project.section;eventFilter=project.filter
            if(history.market!="CSV")symbol=history.market
            startDate=candleDateUtc(d.expectedStart).take(10);endDate=candleDateUtc(d.expectedEndExclusive-1).take(10)
            if(testScan!=null && s.testReport.isEmpty())s.testReport=saveReport(d,rule,testScan,execution,testSim,"test")
            saveStatus="بازیابی شد";saveBlocked=false;s.notice="پروژه و نسخهٔ داده بازیابی شدند؛ نتایج از همان داده و قانون محاسبه شدند.";true
        }catch(e:CancellationException){throw e}catch(e:Exception){saveBlocked=true;saveStatus="خطای بازیابی: ${e.message}";false}
    }
    LaunchedEffect(Unit) {
        s.busy=true
        try { restore("project-active");cacheBytes=withContext(Dispatchers.IO){storage.bytes("chunk-")} }
        catch(e:CancellationException){throw e}catch(e:Exception){saveStatus="خطای کش: ${e.message}"}
        finally { if(!saveBlocked && s.data==null)saveStatus="پروژه‌ای ذخیره نشده";ready=true;s.busy=false }
    }
    LaunchedEffect(ready) {
        if(ready)snapshotFlow { if(!s.busy && !saveBlocked)capture() else null }.debounce(250).filterNotNull().collect { saveNow(it) }
    }
    fun exitWorkspace(){ if(!s.busy)scope.launch{if(saveBlocked || saveNow())onExit() else s.notice="خروج متوقف شد؛ ابتدا خطای ذخیره را بررسی کنید."} }
    LaunchedEffect(fullscreen) { onFullscreen(fullscreen) }
    DisposableEffect(Unit) { onDispose { onFullscreen(false) } }
    FullscreenBackHandler(true) { if (chartOnly) chartOnly=false else if (phoneChart) phoneChart=false else if (fullscreen) fullscreen=false else exitWorkspace() }
    suspend fun acceptData(history:StoredHistory) {
        val d=history.data
        if(saveBlocked)error("پروژهٔ خراب بازنویسی نمی‌شود؛ ابتدا یک پروژهٔ سالم بازیابی کنید")
        if(s.data?.fingerprint==d.fingerprint && s.data?.source==d.source && s.data?.expectedStart==d.expectedStart && s.data?.expectedEndExclusive==d.expectedEndExclusive) { s.notice="همین نسخه داده اکنون باز است"; return }
        val used=withContext(Dispatchers.IO) { ResearchAudit.conflicts(loadLocks(),d) }
        if (used) {s.notice="بازهٔ آزمون با آزمون قبلی همپوشانی دارد؛ پروژهٔ ذخیره‌شده یا دورهٔ جدید را باز کنید.";return}
        check(saveNow()){ "ذخیره پروژه فعلی ناموفق بود" }
        val key="history-${history.market}-${d.fingerprint}-${history.received}"
        withContext(Dispatchers.IO){storage.write(key,history.encode())}
        s.install(d);s.historyKey=key;s.historyMarket=history.market;s.received=history.received;section=1;phoneChart=true
        s.notice="داده آماده است؛ فقط ۶۰٪ نخست برای ساخت قانون نمایش داده می‌شود."
        check(saveNow()){ "داده ذخیره شد اما ثبت پروژه ناموفق بود" }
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
                s.trainReport=saveReport(d,rule,result.first,execution,result.third,"train")
                s.calibration=result.first; s.sensitivity=result.second; s.trainSimulation=result.third; s.viewTest=false; s.selected=null; s.mark=false; s.inspect=true
                section=3; phoneChart=false; eventFilter=0
                s.notice="اسکن تنظیم کامل شد. قانون را نهایی کنید یا قبل از آزمون اصلاح کنید."
                saveNow()
            } catch(e:CancellationException){throw e} catch(e:Exception) { s.notice=e.message.orEmpty() } finally { s.busy=false }
        }
    }
    fun holdout() {
        val d=s.data ?: return; val ex=s.experiment ?: return; val rule=s.rule() ?: return
        val execution=if(s.enableExecution) s.execution() ?: return else null
        if (!s.confirmed || s.calibration==null || ex.frozenRule!=null || saveBlocked) return
        s.busy=true
        scope.launch {
            try {
                check(saveNow()){ "ذخیره قانون پیش از آزمون ناموفق بود" }
                // Save the exact rule before revealing held-out data. Refuse if the audit file cannot be written.
                withContext(Dispatchers.IO) {
                    check(!ResearchAudit.conflicts(loadLocks(),d)) { "این بازه آزمون قبلاً باز شده است" }
                    appendLock(ResearchAudit.entry(d,rule,execution))
                }
                val result=withContext(Dispatchers.Default) {
                    val scan=ex.holdout(rule,execution)
                    scan to execution?.let { PatternResearch.simulate(d.candles,scan,it) }
                }
                s.testReport=saveReport(d,rule,result.first,execution,result.second,"test")
                s.test=result.first; s.testSimulation=result.second; s.mark=false; s.inspect=true; s.first=null; s.viewTest=true; s.selected=null
                section=3; phoneChart=false; eventFilter=0
                s.notice="آزمون زمانی باز شد؛ قانون و هزینه‌ها قفل شده‌اند."
                saveNow()
            } catch(e:CancellationException){throw e} catch(e:Exception) { s.notice="آزمون متوقف شد: ${e.message}" } finally { s.busy=false }
        }
    }
    val d=s.data
    LaunchedEffect(d,s.viewTest,s.calibration,s.test){rejected=""}
    val locked=s.experiment?.frozenRule!=null || s.test!=null
    val visible=remember(d,s.viewTest) { d?.let { if(s.viewTest) it.candles.subList(it.split,it.candles.size) else it.candles.subList(0,it.split) }.orEmpty() }
    val scan=if(s.viewTest) s.test else s.calibration
    val activeSimulation=if(s.viewTest)s.testSimulation else s.trainSimulation
    val eventList=remember(scan,eventFilter) { scan?.events.orEmpty().filter { when(eventFilter) { 1 -> (it.forwardPct ?: 0.0)>0; 2 -> it.forwardPct?.let{v->v<=0}==true; 3 -> it.forwardPct==null; else -> true } } }
    val eventIndex=remember(scan) { scan?.events.orEmpty().associateBy { it.index } }
    val summary by produceState<ExcursionSummary?>(null,d,scan,s.horizon) {
        value=null
        val horizon=s.rule()?.horizon ?: 5
        if(d!=null && scan!=null) value=withContext(Dispatchers.Default) { excursionSummary(d.candles,scan,horizon) }
    }
    val selectedTrade=remember(activeSimulation,s.selected) { activeSimulation?.ledger?.firstOrNull { it.eventIndex==s.selected?.index } }
    val tradeMarks=remember(d,selectedTrade) { if(d!=null && selectedTrade!=null) listOf(
        ReplayFill(d.candles[selectedTrade.entry].time,ReplayOrder.BUY,selectedTrade.entryPrice,selectedTrade.units,0.0,null),
        ReplayFill(d.candles[selectedTrade.exit].time,ReplayOrder.SELL,selectedTrade.exitPrice,selectedTrade.units,selectedTrade.fees,selectedTrade.pnl)) else emptyList() }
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
        rejected="";s.selected=e
        s.chart.tool.value=DrawingTool.PAN
        phoneChart=true
        val local=e.index-offset
        if(local in visible.indices) {
            val bars=min(100,visible.size); s.chart.boundCandles=visible; s.chart.viewport.value=ChartViewport(bars,(local+bars/3+1).coerceIn(bars,visible.size))
        }
    }
    fun chartIndex(time:Long)=visible.binarySearchBy(time){it.time}.takeIf { it>=0 }?.plus(offset)
    val panel: @Composable ()->Unit = {
        Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                listOf("داده","نمونه‌ها","قانون","گزارش").forEachIndexed { i,label -> FilterChip(section==i,{section=i},label={Text(label)},enabled=i==0 || d!=null) }
            }
            if(section==0 || d==null) {
            Text("۱ · داده پژوهش",style=MaterialTheme.typography.titleMedium,color=Palette.blue)
            Text("Binance Spot · 1h · UTC | فایل CSV یک‌ساعته نیز پذیرفته می‌شود.",style=MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                listOf("BTCUSDT","ETHUSDT","SOLUSDT").forEach { item -> FilterChip(symbol==item,{symbol=item},label={Text(item)},enabled=!s.busy) }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(startDate,{startDate=normalizeResearchNumber(it).take(10)},Modifier.weight(1f),label={Text("شروع UTC")},placeholder={Text("YYYY-MM-DD")},singleLine=true,enabled=!s.busy)
                OutlinedTextField(endDate,{endDate=normalizeResearchNumber(it).take(10)},Modifier.weight(1f),label={Text("پایان UTC")},placeholder={Text("YYYY-MM-DD")},singleLine=true,enabled=!s.busy)
            }
            Text("خالی = ۱۸۰ روز اخیر؛ تاریخ پایان شامل روز انتخابی، بدون کندل باز.",style=MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
                OutlinedButton(enabled=ready&&!s.busy,onClick={scope.launch{s.busy=true;try{if(saveBlocked || saveNow()){if(!restore("project-$symbol"))s.notice="پروژهٔ ذخیره‌شده برای این نماد پیدا نشد" else saveNow()}}finally{s.busy=false}}}){Text("بازکردن پروژه $symbol")}
                TextButton(enabled=ready&&!s.busy,onClick={scope.launch{s.busy=true;try{if(saveBlocked||saveNow()){if(!restore("project-CSV"))s.notice="پروژه CSV پیدا نشد" else saveNow()}}finally{s.busy=false}}}){Text("CSV ذخیره‌شده")}
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("کش دریافت: ${cacheBytes/1024} KiB",modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelSmall)
                TextButton(enabled=!s.busy,onClick={confirmClear=true}){Text("پاک‌سازی $symbol")}
            }
            if(downloadProgress.isNotEmpty())Text(downloadProgress,color=Palette.blue,style=MaterialTheme.typography.bodySmall)
            OutlinedTextField(csvOrigin,{csvOrigin=it.take(120)},modifier=Modifier.fillMaxWidth(),label={Text("منبع CSV (اختیاری)")},singleLine=true,enabled=!s.busy)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Button(enabled=!s.busy,onClick={
                    s.busy=true; scope.launch {
                        try {
                            val closedEnd=nowMillis()/RESEARCH_HOUR*RESEARCH_HOUR
                            val end=if(endDate.isBlank())closedEnd else minOf(closedEnd,requireNotNull(parseUtcBoundary(endDate,true)){"تاریخ پایان نامعتبر"}+1)
                            val start=if(startDate.isBlank())end-180L*24*RESEARCH_HOUR else requireNotNull(parseUtcBoundary(startDate)){"تاریخ شروع نامعتبر"}
                            val chosen=symbol
                            val loaded=withContext(Dispatchers.IO) { ResearchDownloads.load(storage,chosen,start,end,nowMillis,{done,total,hits->
                                withContext(Dispatchers.Main){downloadProgress="پوشش درخواست $done/$total ساعت · $hits بخش از کش"}
                            },{a,b->Network.researchPage(chosen,a,b)}) }
                            acceptData(loaded)
                        } catch(e:CancellationException){throw e} catch(e:Exception) { s.notice="دریافت ناموفق؛ CSV یا تنظیم شبکه: ${e.message}" } finally { s.busy=false;cacheBytes=withContext(Dispatchers.IO){storage.bytes("chunk-")} }
                    }
                }, modifier=Modifier.weight(1f)) { Text("دریافت / ادامه") }
                OutlinedButton(enabled=!s.busy,onClick={ pickCsv { raw ->
                    s.busy=true; scope.launch { try {
                        val loaded=withContext(Dispatchers.Default) { require(raw.length <= 20_000_000) { "فایل بزرگ‌تر از ۲۰ مگاکاراکتر است" }; ResearchData(CsvMarketData.parse(raw),"CSV / 1h UTC / ${csvOrigin.trim().ifBlank { "منبع اعلام‌نشده" }}") }
                        acceptData(StoredHistory(loaded,nowMillis(),"CSV"))
                    } catch(e:CancellationException){throw e} catch(e:Exception) { s.notice="CSV نامعتبر: ${e.message}" } finally { s.busy=false } }
                } },modifier=Modifier.weight(1f)) { Text("CSV") }
            }
            if(d!=null) {
                Text("${d.source}\nنسخه داده: ${d.fingerprint}\nدریافت: ${candleDateUtc(s.received)} UTC\n${candleDateUtc(d.candles.first().time)} — ${candleDateUtc(d.candles.last().time)} UTC\n${d.candles.size} کندل؛ ${d.missingHours} ساعت ناقص؛ تنظیم ${d.split} / آزمون ${d.candles.size-d.split}",style=MaterialTheme.typography.bodySmall)
                if(d.missingHours>0) Text("ناپیوستگی داده: پنجره‌های دارای شکاف حذف می‌شوند؛ شبیه‌سازی سفارش در بخش دارای شکاف غیرفعال است.",color=Palette.red)
                OutlinedButton(onClick={ exportCsv(CsvMarketData.encode(d.candles.subList(0, if(locked) d.candles.size else d.split))) },enabled=!s.busy) { Text(if(locked) "خروجی کل داده" else "خروجی داده تنظیم") }
            }
            }
            if(d!=null && section==1) {
                Text("۲ · نمونه‌ها (رسم ≠ قانون)",style=MaterialTheme.typography.titleMedium,color=Palette.blue)
                Text("اول و آخر تثبیت را روی کندل‌ها با دو کلیک یا کشیدن انتخاب کنید. کندل بعدی تأیید است. خطوط و ناحیه‌های معمولی فقط یادداشت‌اند.",style=MaterialTheme.typography.bodySmall)
                if(!locked) {
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        FilterChip(s.mark && s.positive,onClick={s.mark=true;s.inspect=false;s.positive=true;s.first=null;phoneChart=true},label={Text("+ نمونه مثبت")},enabled=!s.busy)
                        FilterChip(s.mark && !s.positive,onClick={s.mark=true;s.inspect=false;s.positive=false;s.first=null;phoneChart=true},label={Text("− منفی")},enabled=!s.busy)
                        TextButton(onClick={s.mark=false;s.inspect=false;s.first=null}) { Text("جابجایی") }
                    }
                    if(s.mark) Text(if(s.first==null) "کندل مرجع یا ابتدای تثبیت را انتخاب کنید" else "آخرین کندل تثبیت را انتخاب کنید",color=Palette.green)
                }
                s.examples.forEachIndexed { i,e ->
                    val rule=s.rule(); val ev=rule?.let { PatternResearch.evidence(d.candles,e.confirmation,it) }
                    val sameLength=rule?.bars==e.end-e.start+1
                    val match=if (rule != null && ev != null) ev.matches(rule) else false
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("${if(e.positive) "+" else "−"} ${candleDateUtc(d.candles[e.start].time)} · ${e.end-e.start+1} کندل · ${if(s.proposal==null) "بررسی نشده" else if(!sameLength) "طول متفاوت" else if(match==e.positive) "سازگار" else "ناسازگار"}",modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                        TextButton(onClick={val n=min(80,visible.size);if(!s.viewTest && n>0){s.chart.boundCandles=visible;s.chart.viewport.value=ChartViewport(n,(e.confirmation+n/3+1).coerceIn(n,visible.size));phoneChart=true}}){Text("نمودار")}
                        if(!locked) TextButton(enabled=!s.busy,onClick={s.examples=s.examples.filterIndexed { j,_->i!=j };s.proposal=null;s.invalidate()}){Text("حذف")}
                    }
                }
                Button(enabled=!locked && !s.busy && s.examples.any{it.positive},onClick={
                    runCatching{PatternResearch.propose(d,s.examples)}.onSuccess{p->
                        s.proposal=p;s.bars=p.rule.bars.toString();s.width=p.rule.maxWidthPct.toString();s.buffer=p.rule.breakoutBufferPct.toString();s.horizon=p.rule.horizon.toString();s.bullish=p.rule.requireBullish;s.invalidate();s.mark=false;section=2;phoneChart=false
                    }.onFailure{s.notice=it.message.orEmpty()}
                },modifier=Modifier.fillMaxWidth()){Text("پیشنهاد قانون از نمونه‌ها")}
                s.proposal?.notices?.forEach{Text(it,color=Palette.dim,style=MaterialTheme.typography.bodySmall)}
            }
            if(d!=null && section==2) {
                Text("۳ · قانون شفاف",style=MaterialTheme.typography.titleMedium,color=Palette.blue)
                s.proposal?.notices?.forEach{Text(it,color=Palette.dim,style=MaterialTheme.typography.bodySmall)}
                Text("سقف = بیشترین High تثبیت؛ کف = کمترین Low. عرض = (سقف/کف−۱)×۱۰۰. بسته‌شدن کندل بعدی بالاتر از سقف + حاشیه، با بسته‌شدن قبلی زیر آستانه.",style=MaterialTheme.typography.bodySmall)
                val editable=!locked && !s.busy
                ResearchField("تعداد کندل تثبیت (۲–۶۰)",s.bars,editable){s.bars=it;s.invalidate()}
                ResearchField("حداکثر عرض ٪",s.width,editable){s.width=it;s.invalidate()}
                ResearchField("حاشیه شکست ٪",s.buffer,editable){s.buffer=it;s.invalidate()}
                ResearchField("افق حرکت بعدی (۱–۴۸ کندل)",s.horizon,editable){s.horizon=it;s.invalidate()}
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(s.bullish,{s.bullish=it;s.invalidate()},enabled=editable);Text("کندل تأیید صعودی باشد؟")}
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(s.enableExecution,{s.enableExecution=it;s.invalidate()},enabled=editable);Text("تعریف سفارش فرضی (اختیاری)")}
                if(s.enableExecution) {
                    Text("فقط خرید نقدی؛ ورود Open کندل بعد. خروج زمانی یا حد ضرر/هدف؛ اگر هر دو در یک کندل لمس شوند، حد ضرر اول است. شکاف با قیمت بازشدن و لغزش محاسبه می‌شود؛ خروج هدف سفارش بازار فرضی است.",style=MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled=editable,onClick={s.capital="10000";s.allocation="25";s.fee="10";s.slip="5";s.hold="5";s.stop="0";s.target="0";s.risk="0";s.invalidate()}){Text("پرکردن نمونه آموزشی (نه پیشنهاد معامله)")}
                    ResearchField("سرمایه اولیه",s.capital,editable){s.capital=it;s.invalidate()}
                    ResearchField("تخصیص سرمایه ٪",s.allocation,editable){s.allocation=it;s.invalidate()}
                    ResearchField("کارمزد هر طرف (bps)",s.fee,editable){s.fee=it;s.invalidate()}
                    ResearchField("لغزش هر طرف (bps)",s.slip,editable){s.slip=it;s.invalidate()}
                    ResearchField("حداکثر مدت نگهداری (کندل)",s.hold,editable){s.hold=it;s.invalidate()}
                    ResearchField("حد ضرر ٪ (۰ = خاموش)",s.stop,editable){s.stop=it;s.invalidate()}
                    ResearchField("هدف ٪ (۰ = خاموش)",s.target,editable){s.target=it;s.invalidate()}
                    ResearchField("ریسک هدف از سرمایه ٪ (۰ = فقط تخصیص)",s.risk,editable){s.risk=it;s.invalidate()}
                    Text("ریسک هدف شامل هزینه‌هاست، ولی در شکاف قیمت تضمین نمی‌شود. افت سرمایه با قیمت بسته‌شدن و خروج محاسبه می‌شود، نه مسیر تیک.",color=Palette.dim,style=MaterialTheme.typography.bodySmall)
                }
                val valid=s.rule()!=null && (!s.enableExecution || s.execution()!=null)
                if(!valid) Text("پارامترهای نامعتبر یا خالی؛ تعداد کندل ۲–۶۰، افق ۱–۴۸، عرض ۰٫۰۱–۳۰٪، حاشیه ۰–۱۰٪. برای معامله، سرمایه و هزینه‌ها را کامل کنید؛ ریسک غیرصفر به حد ضرر نیاز دارد.",color=Palette.red,style=MaterialTheme.typography.labelSmall)
                Row(verticalAlignment=Alignment.CenterVertically){Checkbox(s.confirmed,{s.confirmed=it},enabled=editable && valid && s.proposal!=null);Text("این شروط، تأیید و افق را فهمیدم و قبول دارم")}
                Button(enabled=editable && valid && s.confirmed && s.proposal!=null,onClick={train()},modifier=Modifier.fillMaxWidth()){Text("اسکن بخش تنظیم")}
                Button(enabled=editable && valid && s.confirmed && s.calibration!=null,onClick={confirmTest=true},modifier=Modifier.fillMaxWidth()){Text("قفل قانون و آزمون مستقل")}
                Text("آزمون فقط یک بار برای هر بازهٔ آزمون بدون همپوشانی در این نصب؛ دیدن داده در بیرون این میزکار یا تغییر/حذف فایل قفل، استقلال را از بین می‌برد.",color=Palette.dim,style=MaterialTheme.typography.labelSmall)
            }
            if(d!=null && section==3) {
                if(scan==null) Text("ابتدا قانون را تأیید و اسکن کنید.",color=Palette.dim)
                if(s.test==null && s.calibration!=null) OutlinedButton(onClick={section=2}){Text("بازگشت به قانون و آزمون مستقل")}
                if(s.sensitivity.isNotEmpty() && !s.viewTest) {Text("حساسیت فقط در تنظیم",color=Palette.blue);s.sensitivity.forEach{Text("${it.label}: ${it.matches} رخداد",style=MaterialTheme.typography.bodySmall)}}
                if(s.test!=null) Row { FilterChip(!s.viewTest,{s.viewTest=false;s.selected=null;s.mark=false;s.inspect=true},label={Text("تنظیم")});FilterChip(s.viewTest,{s.viewTest=true;s.selected=null;s.mark=false;s.inspect=true},label={Text("آزمون")}) }
                scan?.let { report ->
                    HorizontalDivider();Text("۴ · گزارش ${if(s.viewTest) "آزمون" else "تنظیم"}",color=Palette.blue,style=MaterialTheme.typography.titleMedium)
                    Text("${report.events.size} رخداد از ${report.candidates} پنجره معتبر؛ ${report.skippedGaps} پنجره شکاف‌دار\nحرکت بعدی: ${report.measured.size} نمونه کامل؛ میانگین ${rfmt(report.avgForward)}٪؛ نرخ حرکت مثبت ${rfmt(report.positiveRate)}٪")
                    summary?.let { a ->
                        Text("میانه حرکت ${rfmt(a.median)}٪ · صدک ۱۰ / ۹۰: ${rfmt(a.p10)} / ${rfmt(a.p90)}٪")
                        Text("میانه بیشترین حرکت موافق ${rfmt(a.favorableMedian)}٪ · مخالف ${rfmt(a.adverseMedian)}٪ (${a.count} نمونه)",style=MaterialTheme.typography.bodySmall)
                    }
                    if(report.measured.size<30)Text("هشدار: نمونه کم؛ نتیجه قابل تعمیم نیست.",color=Palette.red)
                    Text("حرکت Close تا Close است، نه سود قابل معامله؛ رخدادهای همپوشان مستقل نیستند.",style=MaterialTheme.typography.bodySmall)
                    val sim=if(s.viewTest)s.testSimulation else s.trainSimulation
                    if(s.enableExecution) {
                        if(sim==null)Text("شبیه‌سازی به دلیل شکاف داده در این بخش قابل محاسبه نیست.",color=Palette.red)
                        else Text("معامله فرضی ${sim.trades}؛ نرخ برد ${rfmt(if(sim.trades>0)sim.winners*100.0/sim.trades else null)}٪؛ بازده خالص ${rfmt(sim.netPct)}٪؛ افت سرمایه ${rfmt(sim.drawdownPct)}٪\nحذف همپوشان ${sim.skippedOverlap}؛ انتهای بازه ${sim.skippedTail}")
                    } else Text("بدون قواعد سفارش: سود و زیان محاسبه نشده است.",color=Palette.dim)
                    OutlinedButton(onClick={exportCsv(researchReportCsv(d,s.rule()!!,report,if(s.enableExecution)s.execution() else null,sim))}){Text("خروجی گزارش CSV")}
                    if(sim!=null && s.execution()!=null) {
                        OutlinedButton(onClick={exportCsv(tradeLedgerCsv(d,s.rule()!!,s.execution()!!,sim))}){Text("خروجی دفتر معاملات CSV")}
                        Text("کارمزد کل ${rfmt(sim.ledger.sumOf{it.fees})} · خروج مبهم با حد ضرر ${sim.ledger.count{it.reason==ResearchExit.AMBIGUOUS_STOP}}")
                        val points=remember(d,sim) { listOf(EquityPoint(d.candles[report.from].time,s.execution()!!.capital))+sim.ledger.map{EquityPoint(d.candles[it.exit].time,it.equity)} }
                        Text("ارزش حساب پس از هر خروج (نه درون معامله)",style=MaterialTheme.typography.labelMedium)
                        EquityChart(points)
                        FilterChip(showLedger,{showLedger=!showLedger},label={Text("دفتر معاملات (${sim.trades})")})
                        if(showLedger) LazyColumn(Modifier.fillMaxWidth().height(200.dp)) { items(sim.ledger,key={it.eventIndex}) { t ->
                            TextButton(onClick={eventIndex[t.eventIndex]?.let{select(it)}},modifier=Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth()) { Text("${candleDateUtc(d.candles[t.entry].time)} · ${exitLabel(t.reason)}",style=MaterialTheme.typography.labelMedium);Text("خالص ${rfmt(t.pnl)} · موجودی ${rfmt(t.equity)}",color=if(t.pnl>=0)Palette.green else Palette.red) }
                            }
                        } }
                    }
                    s.selected?.let { e ->
                        Text("علت تطبیق · ${candleDateUtc(d.candles[e.index].time)}",color=Palette.green)
                        Text("مرجع ${candleDateUtc(d.candles[e.start].time)} (H=${formatMarketPrice(d.candles[e.start].high)} / L=${formatMarketPrice(d.candles[e.start].low)}) | سقف ${formatMarketPrice(e.high)} | کف ${formatMarketPrice(e.low)}\nعرض ${rfmt(e.widthPct)}٪ ≤ ${rfmt(s.rule()?.maxWidthPct)}٪\nClose قبلی ${formatMarketPrice(e.previousClose)} ≤ آستانه ${formatMarketPrice(e.threshold)}؛ Close تأیید ${formatMarketPrice(e.close)} > آستانه؛ صعودی: ${if(e.bullish)"بله" else "خیر"}\nحرکت بعدی: ${rfmt(e.forwardPct)}٪")
                    }
                    selectedTrade?.let { t -> Text("معامله رخداد: ${exitLabel(t.reason)} · ورود ${formatMarketPrice(t.entryPrice)} · خروج ${formatMarketPrice(t.exitPrice)} · سود خالص ${rfmt(t.pnl)} · کارمزد ${rfmt(t.fees)}",color=if(t.pnl>=0)Palette.green else Palette.red) }
                    Text("رخدادها · ${eventList.size} مورد")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        listOf("همه","مثبت","غیرمثبت","ناقص").forEachIndexed { i,label -> FilterChip(eventFilter==i,{eventFilter=i},label={Text(label)}) }
                    }
                    LazyColumn(Modifier.fillMaxWidth().height(220.dp)) { items(eventList,key={it.index}){ e ->
                        TextButton(onClick={select(e)},modifier=Modifier.fillMaxWidth()){Text("${candleDateUtc(d.candles[e.index].time)} · ${rfmt(e.forwardPct)}٪")}
                    } }
                }
            }
        }
    }
    MaterialTheme(colorScheme=darkColorScheme(primary=Palette.green,onPrimary=Palette.bg,background=Palette.bg,surface=Palette.panel,onSurface=Palette.text,secondary=Palette.blue,error=Palette.red)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Palette.bg).safeDrawingPadding().onPreviewKeyEvent{e->
                if(e.key==Key.Escape && e.type==KeyEventType.KeyDown){if(chartOnly)chartOnly=false else fullscreen=false;true}else false
            }) {
                val wide=maxWidth>=850.dp; val chartHeight=(maxHeight-(if(wide) 310.dp else 345.dp)).coerceAtLeast(220.dp)
                Column(Modifier.fillMaxSize().padding(10.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                        Text(if(wide) "آزمایشگاه الگو · پژوهش نه سیگنال" else "آزمایشگاه الگو",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=Palette.text)
                        Row { TextButton(onClick={fullscreen=!fullscreen}){Text(if(fullscreen)"خروج تمام‌صفحه" else "تمام‌صفحه")};TextButton(enabled=!s.busy,onClick={exitWorkspace()}){Text("بازگشت")} }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        if(!wide) { FilterChip(phoneChart,{phoneChart=true},label={Text("نمودار")},enabled=d!=null);FilterChip(!phoneChart,{phoneChart=false;chartOnly=false},label={Text("میز پژوهش")}) }
                        if(d!=null) FilterChip(chartOnly,{chartOnly=!chartOnly;phoneChart=true},label={Text(if(chartOnly)"نمای کامل" else "فقط نمودار")})
                        if(s.test!=null) FilterChip(s.viewTest,{s.viewTest=!s.viewTest;s.selected=null;s.mark=false;s.inspect=true},label={Text(if(s.viewTest)"آزمون" else "تنظیم")})
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) { Text(saveStatus,modifier=Modifier.weight(1f),color=if(saveBlocked)Palette.red else Palette.dim,style=MaterialTheme.typography.labelSmall);TextButton(enabled=ready&&!s.busy&&s.data!=null&&!saveBlocked,onClick={scope.launch{saveNow()}}){Text("ذخیره اکنون")} }
                    if(s.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(s.notice.isNotBlank())Text(s.notice,color=Palette.dim,style=MaterialTheme.typography.bodySmall)
                    val chartContent: @Composable ()->Unit = {
                        if(visible.isEmpty()) Text("ابتدا داده دریافت یا وارد کنید.",color=Palette.dim)
                        else {
                            if(!chartOnly)Text(if(s.viewTest)"آزمون قفل‌شده · رخداد آبی" else "بخش تنظیم · مثبت سبز، منفی قرمز، رخداد آبی",color=Palette.dim)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                                if(!locked) {
                                    FilterChip(s.mark && s.positive,{s.mark=true;s.inspect=false;s.positive=true;s.first=null;phoneChart=true},label={Text("+ رسم نمونه")},enabled=!s.busy)
                                    FilterChip(s.mark && !s.positive,{s.mark=true;s.inspect=false;s.positive=false;s.first=null;phoneChart=true},label={Text("− نمونه")},enabled=!s.busy)
                                }
                                FilterChip(!s.mark && !s.inspect,{s.mark=false;s.inspect=false;s.first=null;s.chart.tool.value=DrawingTool.PAN},label={Text("حرکت/ابزار")})
                                TextButton(onClick={indicatorMenu=true}){Text("اندیکاتورها") }
                                if(scan!=null) FilterChip(s.inspect,{s.inspect=true;s.mark=false;s.first=null;s.chart.tool.value=DrawingTool.PAN},label={Text("انتخاب رخداد")})
                            }
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick={val n=min(80,visible.size);s.chart.viewport.value=ChartViewport(n,n)}){Text("ابتدای بازه")}
                                TextButton(onClick={s.chart.viewport.value=ChartViewport(80,visible.size)}){Text("انتهای بازه")}
                                TextButton(onClick={jumpOpen=true}){Text("تاریخ…")}
                                if(eventList.isNotEmpty()) {
                                    val pos=eventList.indexOfFirst{it.index==s.selected?.index}
                                    TextButton(enabled=pos>0,onClick={select(eventList[pos-1])}){Text("رخداد قبلی")}
                                    TextButton(enabled=pos<eventList.lastIndex,onClick={select(eventList[pos+1])}){Text("رخداد بعدی")}
                                    Text("${pos+1}/${eventList.size}",color=Palette.dim)
                                }
                            }
                            if(!locked && !chartOnly) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Text("نمونه مثبت ${s.examples.count{it.positive}} · منفی ${s.examples.count{!it.positive}}",modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,color=Palette.dim)
                                TextButton(onClick={section=1;phoneChart=false;chartOnly=false}){Text("مدیریت نمونه‌ها")}
                            }
                            if(s.mark && !locked)Text(if(s.first==null)"ابتدا کندل مرجع را انتخاب کنید" else "انتهای تثبیت را انتخاب کنید",color=Palette.green)
                            TradingChart(visible,12,26,false,false,s.drawings,{s.drawings=it},onCreateRule={},onConfigureRisk={},
                                fullscreen=fullscreen,chartHeight=chartHeight,uiState=s.chart,replayFills=tradeMarks,researchActions=false,forceCompact=!wide,
                                showEma=showEma,showRsi=showRsi,showVolume=showVolume,showBollinger=showBands,
                                researchRangeMode=s.mark && !s.inspect && !s.busy,
                                researchLevels=s.selected?.let { listOf(it.high to Palette.blue,it.low to Palette.blue,it.threshold to Color(0xFFFFC579)) }.orEmpty(),
                                onToolChosen={s.mark=false;s.inspect=false;s.first=null},
                                researchMarkMode=(s.mark || s.inspect) && !s.busy,onResearchCandle={time->
                                    val index=chartIndex(time)
                                    if(index!=null) {
                                        if(s.inspect) {
                                            val event=eventIndex[index]
                                            if(event!=null)select(event) else {
                                                s.selected=null
                                                val reasons=s.rule()?.let { PatternResearch.rejectionReasons(d!!.candles,index,it,offset,offset+visible.size) }.orEmpty()
                                                rejected="${candleDateUtc(d!!.candles[index].time)} UTC · "+if(reasons.isEmpty())"در گزارش فعلی رخدادی ثبت نشده است" else reasons.joinToString(" | ")
                                            }
                                        }
                                        else if(s.first==null)s.first=index else s.addExample(s.first!!,index)
                                    }
                                },onResearchRange={a,b->if(!locked && s.mark && !s.inspect){val x=chartIndex(a);val y=chartIndex(b);if(x!=null && y!=null)s.addExample(x,y)}},researchMarks=marks)
                            if(rejected.isNotBlank())Text(rejected,color=Palette.red,style=MaterialTheme.typography.bodySmall)
                            s.selected?.let { e ->
                                Text("تأیید ${candleDateUtc(d!!.candles[e.index].time)} | خطوط آبی: سقف ${formatMarketPrice(e.high)} و کف ${formatMarketPrice(e.low)} | طلایی: آستانه ${formatMarketPrice(e.threshold)} | حرکت ${rfmt(e.forwardPct)}٪",color=Palette.green,style=MaterialTheme.typography.bodySmall)
                                TextButton(onClick={section=3;phoneChart=false;chartOnly=false}){Text("جزئیات رخداد")}
                            }
                            if(scan!=null && !chartOnly) Text("حالت انتخاب رخداد را فعال کنید و روی ستون آبی کلیک کنید، یا از فهرست گزارش انتخاب کنید.",style=MaterialTheme.typography.labelSmall)
                        }
                    }
                    if(chartOnly || (!wide && phoneChart && d!=null)) Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())){chartContent()}
                    else if(wide)Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.width(360.dp).fillMaxHeight().background(Palette.panel).verticalScroll(rememberScrollState()).padding(10.dp)){panel()}
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(5.dp)){chartContent()}
                    } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){panel()}
                }
            }
        }
    }
    if(confirmClear) AlertDialog(onDismissRequest={confirmClear=false},title={Text("پاک‌سازی کش $symbol؟")},text={Text("فقط بخش‌های دانلودشدهٔ این نماد حذف می‌شوند؛ پروژه‌ها و نسخهٔ دادهٔ بک‌تست محفوظ می‌مانند.")},confirmButton={Button(onClick={confirmClear=false;scope.launch{s.busy=true;try{cacheBytes=withContext(Dispatchers.IO){storage.keys("chunk-$symbol-").forEach{storage.remove(it)};storage.bytes("chunk-")}}catch(e:Exception){s.notice="پاک‌سازی ناموفق: ${e.message}"}finally{s.busy=false}}}){Text("حذف کش")}},dismissButton={TextButton(onClick={confirmClear=false}){Text("لغو")}})
    if(indicatorMenu) AlertDialog(onDismissRequest={indicatorMenu=false},title={Text("اندیکاتورهای پژوهش")},text={Column {
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(showEma,{showEma=it});Text("EMA 20")}
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(showBands,{showBands=it});Text("Bollinger")}
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(showRsi,{showRsi=it});Text("RSI 14")}
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(showVolume,{showVolume=it});Text("حجم")}
        Text("فقط نمایش؛ این اندیکاتورها شرط قانون نیستند.",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton(onClick={indicatorMenu=false}){Text("بستن")}})
    if(jumpOpen) AlertDialog(onDismissRequest={jumpOpen=false},title={Text("رفتن به تاریخ UTC")},text={OutlinedTextField(jumpDate,{jumpDate=it},label={Text("YYYY-MM-DD")},singleLine=true)},confirmButton={TextButton(onClick={
        val time=parseUtcBoundary(jumpDate)
        if(time==null || visible.isEmpty() || time !in visible.first().time..visible.last().time)s.notice="تاریخ باید در همین بخش باشد" else {val i=candleIndexAtOrNearest(visible,time);val n=min(80,visible.size);s.chart.boundCandles=visible;s.chart.viewport.value=ChartViewport(n,(i+n/2).coerceIn(n,visible.size));jumpOpen=false}
    }){Text("برو")}},dismissButton={TextButton(onClick={jumpOpen=false}){Text("لغو")}})
    if(confirmTest) AlertDialog(onDismissRequest={confirmTest=false},title={Text("باز کردن داده آزمون؟")},text={Text("قانون و تنظیم هزینه قفل می‌شود. ۴۰٪ پایانی فقط برای ارزیابی است؛ اصلاح بر اساس نتیجه آن مجاز نیست. برای آزمون بعدی از دوره زمانی واقعاً جدید استفاده کنید.")},confirmButton={Button(onClick={confirmTest=false;holdout()}){Text("تأیید نهایی")}},dismissButton={TextButton(onClick={confirmTest=false}){Text("لغو")}})
}

@Composable
private fun ResearchField(label:String,value:String,enabled:Boolean,onChange:(String)->Unit) {
    OutlinedTextField(value,{onChange(normalizeResearchNumber(it).take(80))},modifier=Modifier.fillMaxWidth(),label={Text(label)},singleLine=true,enabled=enabled)
}

private fun exitLabel(reason:ResearchExit)=when(reason) {
    ResearchExit.TIME -> "زمانی"; ResearchExit.STOP -> "حد ضرر"; ResearchExit.TARGET -> "هدف";
    ResearchExit.STOP_GAP -> "شکاف حد ضرر"; ResearchExit.TARGET_GAP -> "شکاف هدف"; ResearchExit.AMBIGUOUS_STOP -> "کندل مبهم؛ حد ضرر اول"
}

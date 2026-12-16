package ir.aasoft.patternforge

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

const val RESEARCH_HOUR = 3_600_000L
const val RESEARCH_RULE_VERSION = "consolidation-close-v1"

data class ResearchData(val candles: List<Candle>, val source: String,
    val expectedStart: Long = candles.first().time, val expectedEndExclusive: Long = candles.last().time + RESEARCH_HOUR) {
    init {
        require(candles.size in 40..100_000) { "حداقل ۴۰ و حداکثر ۱۰۰ هزار کندل لازم است" }
        require(candles.all { it.valid() && it.time % RESEARCH_HOUR == 0L }) { "کندل معتبر یک‌ساعته UTC لازم است" }
        require((1 until candles.size).all { candles[it].time > candles[it-1].time }) { "زمان تکراری یا نامرتب" }
        require(expectedStart % RESEARCH_HOUR == 0L && expectedEndExclusive % RESEARCH_HOUR == 0L &&
            expectedStart <= candles.first().time && expectedEndExclusive > candles.last().time)
    }
    val split = (candles.size * 0.6).toInt()
    val missingHours: Long = (expectedEndExclusive - expectedStart) / RESEARCH_HOUR - candles.size
    // Stable non-cryptographic content ID, over timestamps and exact IEEE 754 values.
    val fingerprint: String = run {
        var h = -3750763034362895579L
        fun mix(v: Long) { repeat(8) { shift -> h = (h xor ((v ushr (shift*8)) and 255L)) * 1099511628211L } }
        candles.forEach { c -> mix(c.time); mix(c.open.toBits()); mix(c.high.toBits()); mix(c.low.toBits()); mix(c.close.toBits()); mix(c.volume.toBits()) }
        h.toULong().toString(16).padStart(16, '0')
    }
}

/** Example: first consolidation candle (reference), last consolidation candle, then confirmation. */
data class PatternExample(val start: Int, val end: Int, val positive: Boolean) {
    val confirmation: Int get() = end + 1
}
data class ConsolidationRule(val bars: Int = 5, val maxWidthPct: Double = 2.0,
    val breakoutBufferPct: Double = 0.1, val horizon: Int = 5, val requireBullish: Boolean = true, val filters: RuleBlocks = RuleBlocks()) {
    fun valid() = bars in 2..60 && maxWidthPct in 0.01..30.0 && breakoutBufferPct in 0.0..10.0 && horizon in 1..48 && filters.valid()
    // Preserve audit identity for existing unfiltered 0.9 projects.
    override fun toString():String = "ConsolidationRule(bars=$bars, maxWidthPct=$maxWidthPct, breakoutBufferPct=$breakoutBufferPct, horizon=$horizon, requireBullish=$requireBullish" + (if(filters.blocks.isEmpty()) "" else ", filters=${filters.encode()}") + ")"
}
data class PatternEvidence(val index: Int, val start: Int, val high: Double, val low: Double,
    val widthPct: Double, val threshold: Double, val close: Double, val bullish: Boolean,
    val continuous: Boolean, val previousClose: Double, val forwardPct: Double? = null, val blockEvidence:List<BlockEvidence> = emptyList()) {
    fun matches(rule: ConsolidationRule) = continuous && widthPct <= rule.maxWidthPct &&
        previousClose <= threshold && close > threshold && (!rule.requireBullish || bullish) && rule.filters.passes(blockEvidence)
}
data class RuleProposal(val rule: ConsolidationRule, val notices: List<String>)
data class PatternScan(val from: Int, val until: Int, val candidates: Int, val skippedGaps: Int,
    val events: List<PatternEvidence>) {
    val measured = events.mapNotNull { it.forwardPct }
    val avgForward = measured.takeIf { it.isNotEmpty() }?.average()
    val positiveRate = measured.takeIf { it.isNotEmpty() }?.let { it.count { v -> v > 0 } * 100.0 / it.size }
}
data class Sensitivity(val label: String, val matches: Int)
data class ResearchExecution(val capital: Double, val allocationPct: Double, val feeBps: Double,
    val slippageBps: Double, val holdingBars: Int,
    val stopPct: Double = 0.0, val targetPct: Double = 0.0, val riskPct: Double = 0.0,
    val spreadBps:Double=0.0, val delayBars:Int=0) {
    fun valid() = capital.isFinite() && capital in 1.0..1e12 && allocationPct in 0.01..100.0 &&
        feeBps in 0.0..1000.0 && slippageBps in 0.0..1000.0 && holdingBars in 1..48 && stopPct in 0.0..50.0 && targetPct in 0.0..100.0 &&
        riskPct in 0.0..100.0 && (riskPct == 0.0 || stopPct > 0.0) && spreadBps in 0.0..1000.0 && delayBars in 0..24
    override fun toString():String = "ResearchExecution(capital=$capital, allocationPct=$allocationPct, feeBps=$feeBps, slippageBps=$slippageBps, holdingBars=$holdingBars, stopPct=$stopPct, targetPct=$targetPct, riskPct=$riskPct" + (if(spreadBps==0.0 && delayBars==0) "" else ", spreadBps=$spreadBps, delayBars=$delayBars") + ")"
}
data class ResearchSimulation(val trades: Int, val winners: Int, val netPct: Double, val drawdownPct: Double,
    val skippedOverlap: Int, val skippedTail: Int, val ledger: List<ResearchTrade> = emptyList())

object PatternResearch {
    /** All detection inputs end at the confirmation close. Future movement is computed separately. */
    fun evidence(data: List<Candle>, index: Int, rule: ConsolidationRule, from:Int=0): PatternEvidence? {
        if (!rule.valid() || index-from < rule.bars || index >= data.size) return null
        val start = index - rule.bars
        var high = Double.NEGATIVE_INFINITY; var low = Double.POSITIVE_INFINITY; var continuous = true
        for (i in start until index) {
            high = max(high, data[i].high); low = min(low, data[i].low)
            if (data[i+1].time - data[i].time != RESEARCH_HOUR) continuous = false
        }
        val bar = data[index]
        return PatternEvidence(index, start, high, low, (high / low - 1)*100,
            high * (1 + rule.breakoutBufferPct/100), bar.close, bar.close > bar.open, continuous, data[index-1].close, blockEvidence=if(rule.filters.blocks.isEmpty())emptyList() else rule.filters.evaluate(data,index,from))
    }
    /** Candidate explanation uses only the selected partition and data up to its close. */
    fun rejectionReasons(data:List<Candle>,index:Int,rule:ConsolidationRule,from:Int,until:Int):List<String> {
        if(index !in from until until || index-from<rule.bars)return listOf("کندل مرجع کافی در همین بخش وجود ندارد")
        val e=evidence(data,index,rule,from)?:return listOf("قانون یا کندل نامعتبر است")
        return buildList {
            if(!e.continuous)add("شکاف زمانی در محدوده")
            if(e.widthPct>rule.maxWidthPct)add("عرض تثبیت ${e.widthPct}٪ بیشتر از حد ${rule.maxWidthPct}٪ است")
            if(e.previousClose>e.threshold)add("کندل قبلی از آستانه عبور کرده بود")
            if(e.close<=e.threshold)add("قیمت بسته‌شدن ${e.close} به آستانه ${e.threshold} نرسیده است")
            if(rule.requireBullish&&!e.bullish)add("کندل تأیید صعودی نیست")
            if(!rule.filters.passes(e.blockEvidence)) e.blockEvidence.filter{!it.passed}.forEach{add("${it.label}: ${it.actual ?: "داده کافی نیست"}")}
        }
    }
    fun propose(data: ResearchData, examples: List<PatternExample>): RuleProposal {
        require(examples.size in 1..30 && examples.all { it.start >= 0 && it.end >= it.start+1 && it.end-it.start+1 <= 60 && it.confirmation < data.split }) { "نمونه باید ۲ تا ۶۰ کندل تثبیت و یک کندل تأیید در بخش تنظیم داشته باشد" }
        val positives = examples.filter { it.positive }; require(positives.isNotEmpty()) { "حداقل یک نمونه مثبت لازم است" }
        val counts = positives.map { it.end-it.start+1 }.sorted()
        val bars = counts[counts.size/2]
        val observations = positives.map { e -> evidence(data.candles, e.confirmation, ConsolidationRule(e.end-e.start+1))!! }
        val width = (observations.maxOf { it.widthPct } * 1.10).coerceIn(0.01,30.0)
        val minimumBreak = observations.minOf { (it.close / it.high - 1)*100 }
        val buffer = (minimumBreak/2).coerceIn(0.0,10.0)
        val rule = ConsolidationRule(bars,width,buffer,5,observations.all { it.bullish })
        return RuleProposal(rule, buildList {
            add("سقف/کف از بیشترین High و کمترین Low بازه گرفته می‌شود؛ قیمت رسم‌شده قانون نیست.")
            if (counts.distinct().size > 1) add("طول نمونه‌ها متفاوت است؛ میانه پیشنهاد شد. تعداد کندل را تأیید کنید.")
            if (minimumBreak <= 0 || observations.any { !it.continuous }) add("حداقل یک نمونه مثبت شکست معتبر یا داده پیوسته ندارد؛ برچسب و شرط را بررسی کنید.")
            if (positives.size < 3) add("نمونه مثبت کم است؛ پیشنهاد فقط یک فرضیه است.")
            add("نمونه منفی صرفاً برای بررسی تضاد است؛ الگوریتم آن را بهینه‌سازی نمی‌کند.")
        })
    }
    fun scan(data: List<Candle>, rule: ConsolidationRule, from: Int, until: Int): PatternScan {
        require(rule.valid() && from in 0..until && until <= data.size)
        val events = ArrayList<PatternEvidence>(); var candidates = 0; var gaps = 0
        for (i in from+rule.bars until until) {
            val e = evidence(data,i,rule,from) ?: continue
            if (!e.continuous) { gaps++; continue }; candidates++
            if (!e.matches(rule)) continue
            val end = i + rule.horizon
            val forward = if (end < until && data[end].time - data[i].time == rule.horizon*RESEARCH_HOUR &&
                (i until end).all { data[it+1].time-data[it].time == RESEARCH_HOUR }) (data[end].close/e.close-1)*100 else null
            events += e.copy(forwardPct = forward)
        }
        return PatternScan(from,until,candidates,gaps,events)
    }
    /** Only calibration data is used for sensitivity. No held-out results are used for tuning. */
    fun sensitivity(data: ResearchData, rule: ConsolidationRule): List<Sensitivity> = listOf(
        "عرض × ۰٫۸" to rule.copy(maxWidthPct=(rule.maxWidthPct*.8).coerceAtLeast(.01)),
        "عرض × ۱٫۲" to rule.copy(maxWidthPct=(rule.maxWidthPct*1.2).coerceAtMost(30.0)),
        "تعداد کندل − ۱" to rule.copy(bars=(rule.bars-1).coerceAtLeast(2)),
        "تعداد کندل + ۱" to rule.copy(bars=(rule.bars+1).coerceAtMost(60)),
        "حاشیه شکست + ۰٫۱٪" to rule.copy(breakoutBufferPct=(rule.breakoutBufferPct+.1).coerceAtMost(10.0))
    ).map { (label,r) -> Sensitivity(label,scan(data.candles,r,0,data.split).events.size) }

    /** Long-only next-open entries. Stop-first on ambiguous candles; gap opens are honored.
     * Targets are modeled as triggered market exits (not guaranteed limit fills).
     * Drawdown uses close marks and actual exits, not unobservable tick-level paths. */
    fun simulate(data: List<Candle>, scan: PatternScan, config: ResearchExecution): ResearchSimulation? {
        require(config.valid()); require(scan.from >= 0 && scan.until <= data.size)
        if ((scan.from+1 until scan.until).any { data[it].time-data[it-1].time != RESEARCH_HOUR }) return null
        val fee = config.feeBps/10000; val slip = config.slippageBps/10000 + config.spreadBps/20000
        var cash = config.capital; var peak = cash; var dd = 0.0; var wins = 0; var overlap = 0; var tail = 0; var lastExit = -1
        val ledger = ArrayList<ResearchTrade>()
        fun mark(equity: Double) { peak=max(peak,equity); dd=max(dd,(peak-equity)/peak*100) }
        for (e in scan.events) {
            val entry = e.index+1+config.delayBars; val deadline = entry+config.holdingBars
            // Require the whole scheduled holding window; selection does not depend on future prices.
            if (deadline >= scan.until) { tail++; continue }
            if (entry <= lastExit) { overlap++; continue }
            val before = cash; val fill = data[entry].open*(1+slip)
            val stop = if(config.stopPct>0) fill*(1-config.stopPct/100) else null
            val target = if(config.targetPct>0) fill*(1+config.targetPct/100) else null
            val cap = cash * config.allocationPct/100
            val unitCost = fill*(1+fee)
            val riskPerUnit = stop?.let { unitCost-it*(1-slip)*(1-fee) } ?: 0.0
            val units = if(config.riskPct>0 && riskPerUnit>0) min(cap/unitCost,cash*config.riskPct/100/riskPerUnit) else cap/unitCost
            val budget = units*unitCost; cash -= budget
            var exit = deadline; var rawExit = data[deadline].open; var reason = ResearchExit.TIME
            for(i in entry until deadline) {
                val c=data[i]
                val stopGap=stop!=null && c.open<=stop
                val targetGap=target!=null && c.open>=target
                val stopHit=stop!=null && c.low<=stop
                val targetHit=target!=null && c.high>=target
                when {
                    stopGap -> { exit=i; rawExit=c.open; reason=ResearchExit.STOP_GAP }
                    targetGap -> { exit=i; rawExit=c.open; reason=ResearchExit.TARGET_GAP }
                    stopHit -> { exit=i; rawExit=stop!!; reason=if(targetHit) ResearchExit.AMBIGUOUS_STOP else ResearchExit.STOP }
                    targetHit -> { exit=i; rawExit=target!!; reason=ResearchExit.TARGET }
                    else -> { mark(cash+units*c.close*(1-slip)*(1-fee)); continue }
                }
                break
            }
            val exitFill=rawExit*(1-slip); val proceeds=units*exitFill*(1-fee)
            cash += proceeds; mark(cash)
            val pnl=cash-before; if(pnl>0) wins++
            ledger+=ResearchTrade(e.index,entry,exit,fill,exitFill,units,units*(fill+exitFill)*fee,pnl,cash,reason)
            lastExit=exit
        }
        return ResearchSimulation(ledger.size,wins,(cash/config.capital-1)*100,dd,overlap,tail,ledger)
    }

}

/** The experiment owns a frozen dataset and rule. Held-out scan is one-shot in this instance. */
class ResearchExperiment(val data: ResearchData) {
    var frozenRule: ConsolidationRule? = null; private set
    var frozenExecution: ResearchExecution? = null; private set
    private var lastCalibratedRule: ConsolidationRule? = null
    fun calibration(rule: ConsolidationRule): PatternScan {
        check(frozenRule == null) { "قانون پس از آزمون قفل است" }
        val scan = PatternResearch.scan(data.candles,rule,0,data.split)
        lastCalibratedRule = rule
        return scan
    }
    fun holdout(rule: ConsolidationRule, execution: ResearchExecution?): PatternScan {
        check(frozenRule == null) { "آزمون قبلاً باز شده است" }; require(rule.valid() && (execution == null || execution.valid()))
        check(lastCalibratedRule == rule) { "ابتدا همین قانون را روی بخش تنظیم اسکن کنید" }
        frozenRule = rule; frozenExecution = execution
        return PatternResearch.scan(data.candles,rule,data.split,data.candles.size)
    }
}

/** CSV includes reproducible settings and event evidence on every row, even for an empty scan. */
fun researchReportCsv(d:ResearchData,r:ConsolidationRule,scan:PatternScan,execution:ResearchExecution?,sim:ResearchSimulation?):String=buildString {
    fun quote(v:Any?):String { val raw=v?.toString().orEmpty(); val safe=if(v is String && raw.trimStart().firstOrNull() in listOf('=','+','-','@')) "'"+raw else raw; return "\""+safe.replace("\"","\"\"")+"\"" }
    appendLine("data_id,source,timezone,interval_ms,expected_start_ms,expected_end_exclusive_ms,missing_hours,rule_version,split_index,from_index,until_exclusive,bars,max_width_pct,buffer_pct,bullish,horizon,capital,allocation_pct,fee_bps,slippage_bps,holding_bars,trades,winners,skipped_overlap,skipped_tail,net_pct,drawdown_pct,candidates,skipped_gaps,measured_count,mean_forward_pct,positive_rate_pct,confirmation_utc_ms,reference_utc_ms,high,low,width_pct,threshold,previous_close,close,forward_pct,stop_pct,target_pct,risk_pct" + (if(r.filters.blocks.isEmpty()) "" else ",filter_ast,filter_evidence") + (if(execution!=null && (execution.spreadBps!=0.0 || execution.delayBars!=0)) ",spread_bps,delay_bars" else ""))
    val common=listOf(d.fingerprint,d.source,"UTC",RESEARCH_HOUR,d.expectedStart,d.expectedEndExclusive,d.missingHours,RESEARCH_RULE_VERSION,d.split,scan.from,scan.until,r.bars,r.maxWidthPct,r.breakoutBufferPct,r.requireBullish,r.horizon,execution?.capital,execution?.allocationPct,execution?.feeBps,execution?.slippageBps,execution?.holdingBars,sim?.trades,sim?.winners,sim?.skippedOverlap,sim?.skippedTail,sim?.netPct,sim?.drawdownPct,scan.candidates,scan.skippedGaps,scan.measured.size,scan.avgForward,scan.positiveRate)
    val rows:List<PatternEvidence?> = if(scan.events.isEmpty()) listOf(null) else scan.events
    rows.forEach { e -> val evidence=if(e==null) List(9){null} else listOf(d.candles[e.index].time,d.candles[e.start].time,e.high,e.low,e.widthPct,e.threshold,e.previousClose,e.close,e.forwardPct);appendLine((common+evidence+listOf(execution?.stopPct,execution?.targetPct,execution?.riskPct)+(if(r.filters.blocks.isEmpty())emptyList() else listOf(r.filters.encode(),e?.blockEvidence?.joinToString("; "){"${it.label}: ${it.actual} = ${it.passed}"}))+(if(execution!=null && (execution.spreadBps!=0.0 || execution.delayBars!=0))listOf(execution.spreadBps,execution.delayBars)else emptyList())).joinToString(","){quote(it)}) }
}

/** Conservative local audit: a new held-out time range may not overlap any previously revealed
 * held-out range in this workspace, even if the file or provider changes. This is not tamper-proof. */
object ResearchAudit {
    fun entry(data: ResearchData, rule: ConsolidationRule, execution: ResearchExecution?): String =
        "${data.fingerprint}|${data.candles[data.split].time}|${data.expectedEndExclusive}|$RESEARCH_RULE_VERSION|$rule|$execution"
    fun conflicts(log: String, data: ResearchData): Boolean {
        val from = data.candles[data.split].time
        val until = data.expectedEndExclusive
        return log.lineSequence().filter { it.isNotBlank() }.any { line ->
            val fields = line.split('|')
            val a = fields.getOrNull(1)?.toLongOrNull(); val b = fields.getOrNull(2)?.toLongOrNull()
            fields.firstOrNull() == data.fingerprint || a == null || b == null || a >= b || (from < b && a < until)
        }
    }
}

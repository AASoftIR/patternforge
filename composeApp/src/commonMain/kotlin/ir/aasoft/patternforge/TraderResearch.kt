package ir.aasoft.patternforge

import kotlin.math.max
import kotlin.math.min

enum class ResearchExit { TIME, STOP, TARGET, STOP_GAP, TARGET_GAP, AMBIGUOUS_STOP }
data class ResearchTrade(val eventIndex:Int,val entry:Int,val exit:Int,val entryPrice:Double,val exitPrice:Double,
    val units:Double,val fees:Double,val pnl:Double,val equity:Double,val reason:ResearchExit)

data class Excursion(val favorable:Double,val adverse:Double,val terminal:Double)
data class ExcursionSummary(val count:Int,val median:Double?,val favorableMedian:Double?,val adverseMedian:Double?,val p10:Double?,val p90:Double?)
/** Observations only, measured from confirmation close; not fills or a trading strategy. */
fun excursion(data:List<Candle>, event:PatternEvidence, horizon:Int, until:Int):Excursion? {
    if(horizon !in 1..48 || event.index !in data.indices || until>data.size || event.index+horizon>=until) return null
    var high=event.close; var low=event.close
    for(i in event.index+1..event.index+horizon) {
        if(data[i].time-data[i-1].time!=RESEARCH_HOUR)return null
        high=max(high,data[i].high); low=min(low,data[i].low)
    }
    return Excursion((high/event.close-1)*100,(low/event.close-1)*100,(data[event.index+horizon].close/event.close-1)*100)
}
fun excursionSummary(data:List<Candle>,scan:PatternScan,horizon:Int):ExcursionSummary {
    val samples=scan.events.mapNotNull{excursion(data,it,horizon,scan.until)}
    fun quantile(values:List<Double>,q:Double):Double? {
        if(values.isEmpty())return null
        val sorted=values.sorted();val index=q*(sorted.size-1);val a=index.toInt();val b=min(a+1,sorted.lastIndex)
        return sorted[a]+(sorted[b]-sorted[a])*(index-a)
    }
    val terminal=samples.map{it.terminal}
    return ExcursionSummary(samples.size,quantile(terminal,.5),quantile(samples.map{it.favorable},.5),quantile(samples.map{it.adverse},.5),quantile(terminal,.1),quantile(terminal,.9))
}
fun tradeLedgerCsv(data:ResearchData,rule:ConsolidationRule,config:ResearchExecution,sim:ResearchSimulation):String=buildString {
    appendLine("data_id,rule_version,bars,width_pct,buffer_pct,bullish,horizon,capital,allocation_pct,fee_bps,slip_bps,holding_bars,stop_pct,target_pct,risk_pct,signal_utc_ms,entry_utc_ms,exit_utc_ms,entry_fill,exit_fill,units,fees,pnl,equity,exit_reason,filter_ast,spread_bps,delay_bars")
    sim.ledger.forEach { t -> appendLine(listOf(data.fingerprint,RESEARCH_RULE_VERSION,rule.bars,rule.maxWidthPct,rule.breakoutBufferPct,rule.requireBullish,rule.horizon,config.capital,config.allocationPct,config.feeBps,config.slippageBps,config.holdingBars,config.stopPct,config.targetPct,config.riskPct,data.candles[t.eventIndex].time,data.candles[t.entry].time,data.candles[t.exit].time,t.entryPrice,t.exitPrice,t.units,t.fees,t.pnl,t.equity,t.reason,"\"${rule.filters.encode()}\"",config.spreadBps,config.delayBars).joinToString(",")) }
}

/** Accept Persian/Arabic-Indic digits and the Arabic decimal mark; do not silently interpret grouping. */
fun normalizeResearchNumber(raw:String):String = raw.trim().map { c -> when(c) {
    in '۰'..'۹' -> '0'+(c-'۰')
    in '٠'..'٩' -> '0'+(c-'٠')
    '٫' -> '.'
    '−' -> '-'
    else -> c
} }.joinToString("")

/** Filter only the current partition; ambiguous trades come from its own ledger. */
fun filterResearchEvents(events:List<PatternEvidence>,filter:Int,ledger:List<ResearchTrade>):List<PatternEvidence> {
    if(filter==0)return events
    val ambiguous=if(filter==4)ledger.asSequence().filter{it.reason==ResearchExit.AMBIGUOUS_STOP}.map{it.eventIndex}.toSet() else emptySet()
    return events.filter{e->when(filter){1->e.forwardPct?.let{it>0}==true;2->e.forwardPct?.let{it<=0}==true;3->e.forwardPct==null;4->e.index in ambiguous;else->true}}
}

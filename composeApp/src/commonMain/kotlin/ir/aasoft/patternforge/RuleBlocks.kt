package ir.aasoft.patternforge

/** Closed, bounded predicate AST. No evaluation of arbitrary text or external code. */
enum class RuleMetric(val label:String, val unit:String, val min:Double, val max:Double) {
    BODY_PCT("بدنه کندل نسبت به قیمت بازشدن", "٪", -100.0, 1000.0),
    RANGE_PCT("دامنه کندل نسبت به کف", "٪", 0.0, 1000.0),
    VOLUME_RATIO("حجم نسبت به میانگین ۵ کندل قبلی", "برابر", 0.0, 10000.0),
    SMA_DISTANCE("فاصله بسته‌شدن از میانگین ۲۰ کندل قبلی", "٪", -100.0, 1000.0)
}
enum class RuleCompare(val label:String) { AT_LEAST("حداقل"), AT_MOST("حداکثر") }
data class RuleBlock(val metric:RuleMetric,val compare:RuleCompare,val value:Double) {
    fun valid()=value.isFinite() && value in metric.min..metric.max
}
data class BlockEvidence(val label:String,val actual:Double?,val passed:Boolean)
data class RuleBlocks(val any:Boolean=false,val blocks:List<RuleBlock> = emptyList()) {
    fun valid()=blocks.size<=8 && blocks.all{it.valid()}
    fun encode():String = if(blocks.isEmpty()) "" else (if(any) "OR" else "AND")+":"+blocks.joinToString(";"){"${it.metric.name},${it.compare.name},${it.value}"}
    fun evaluate(data:List<Candle>,index:Int,from:Int):List<BlockEvidence> {
        require(valid() && from in 0..index && index in data.indices)
        val c=data[index]
        fun previousAverage(n:Int,volume:Boolean):Double? {
            if(index-from<n)return null
            var sum=0.0
            for(i in index-n until index) {
                if(data[i+1].time-data[i].time!=RESEARCH_HOUR)return null
                sum+=if(volume)data[i].volume else data[i].close
            }
            return (sum/n).takeIf{it>0 && it.isFinite()}
        }
        val volumeAverage=if(blocks.any{it.metric==RuleMetric.VOLUME_RATIO})previousAverage(5,true) else null
        val closeAverage=if(blocks.any{it.metric==RuleMetric.SMA_DISTANCE})previousAverage(20,false) else null
        return blocks.map { b ->
            val x=when(b.metric) {
                RuleMetric.BODY_PCT -> (c.close/c.open-1)*100
                RuleMetric.RANGE_PCT -> (c.high/c.low-1)*100
                RuleMetric.VOLUME_RATIO -> volumeAverage?.let{c.volume/it}
                RuleMetric.SMA_DISTANCE -> closeAverage?.let{(c.close/it-1)*100}
            }?.takeIf{it.isFinite()}
            BlockEvidence("${b.metric.label} ${b.compare.label} ${b.value} ${b.metric.unit}",x,x!=null && if(b.compare==RuleCompare.AT_LEAST)x>=b.value else x<=b.value)
        }
    }
    fun passes(e:List<BlockEvidence>)=blocks.isEmpty() || (e.size==blocks.size && e.all{it.actual!=null} && if(any)e.any{it.passed}else e.all{it.passed})
    companion object {
        fun decode(raw:String):RuleBlocks {
            if(raw.isEmpty())return RuleBlocks()
            require(raw.length<=600)
            val parts=raw.split(':');require(parts.size==2 && parts[0] in listOf("AND","OR"))
            return RuleBlocks(parts[0]=="OR",parts[1].split(';').map { v ->
                val f=v.split(',');require(f.size==3);RuleBlock(RuleMetric.valueOf(f[0]),RuleCompare.valueOf(f[1]),f[2].toDouble())
            }).also{require(it.valid() && it.blocks.isNotEmpty())}
        }
    }
}

/** Provider identity is bound to each immutable research snapshot and cache namespace. */
internal enum class ResearchProvider {
    BINANCE, OANDA_PRACTICE;
    fun accepts(symbol:String)=when(this){BINANCE->symbol.matches(Regex("[A-Z0-9]{4,20}"));OANDA_PRACTICE->symbol in setOf("EUR_USD","GBP_USD","USD_JPY")}
    fun description(symbol:String)=when(this){BINANCE->"Binance Spot $symbol / 1h UTC";OANDA_PRACTICE->"OANDA Practice $symbol / H1 UTC / MID / tick count / historical / session gaps not classified"}
}

internal object RuleRevisionCodec {
    fun encode(r:ConsolidationRule)=RecordFields.pack(listOf(r.bars.toString(),r.maxWidthPct.toString(),r.breakoutBufferPct.toString(),r.horizon.toString(),r.requireBullish.toString(),r.filters.encode()))
    fun decode(raw:String):ConsolidationRule {
        val f=RecordFields.unpack(raw,6)
        return ConsolidationRule(f[0].toInt(),f[1].toDouble(),f[2].toDouble(),f[3].toInt(),f[4].toBooleanStrict(),RuleBlocks.decode(f[5])).also{require(it.valid())}
    }
}

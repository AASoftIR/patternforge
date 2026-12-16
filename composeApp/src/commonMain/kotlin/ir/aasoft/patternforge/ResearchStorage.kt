package ir.aasoft.patternforge

/** Small, typed storage boundary shared by Android and desktop. No keys from arbitrary paths. */
interface ResearchStorage {
    fun read(key: String): String?
    fun write(key: String, value: String)
    fun remove(key: String)
    fun keys(prefix: String): List<String>
    fun bytes(prefix: String): Long
}

/** Strict length-prefixed fields (allows Persian text and embedded CSV). */
internal object RecordFields {
    fun pack(fields: List<String>): String = buildString { fields.forEach { append(it.length); append(':'); append(it) } }
    fun unpack(raw: String, count: Int): List<String> {
        require(raw.length <= 24_000_000)
        var pos=0
        val result=ArrayList<String>(count)
        repeat(count) {
            val colon=raw.indexOf(':',pos); require(colon in pos..minOf(pos+8,raw.lastIndex))
            val n=raw.substring(pos,colon).toInt(); require(n>=0 && n<=raw.length-colon-1)
            pos=colon+1; result.add(raw.substring(pos,pos+n)); pos+=n
        }
        require(pos==raw.length)
        return result
    }
}

internal data class StoredHistory(val data: ResearchData, val received: Long, val market: String, val receipts:String="") {
    init { require(received>0 && market.matches(Regex("[A-Z0-9_-]{1,40}"))) }
    fun encode()=RecordFields.pack(listOf("history-2",market,received.toString(),data.source,data.expectedStart.toString(),data.expectedEndExclusive.toString(),data.fingerprint,CsvMarketDataParser.encode(data.candles),receipts))
    companion object {
        fun decode(raw:String): StoredHistory {
            val f=RecordFields.unpack(raw,9); require(f[0]=="history-2")
            val candles=CsvMarketDataParser.parse(f[7]) { error("Numeric UTC required") }
            val d=ResearchData(candles,f[3],f[4].toLong(),f[5].toLong()); require(d.fingerprint==f[6])
            return StoredHistory(d,f[2].toLong(),f[1],f[8])
        }
    }
}

/** Persist closed candles before the next request. Exact UTC chunks enable resume and extension. */
internal object ResearchDownloads {
    private const val CHUNK=720L*RESEARCH_HOUR
    fun validate(candles:List<Candle>, start:Long, end:Long) {
        require(candles.size<=1000 && candles.all { it.valid() && it.time in start until end && it.time%RESEARCH_HOUR==0L }) { "کندل ناقص یا خارج از بازه" }
        require(candles.zipWithNext().all { (a,b)->a.time<b.time }) { "کندل تکراری یا نامرتب" }
    }
    suspend fun load(store:ResearchStorage, symbol:String, start:Long,end:Long, now:()->Long,
        progress:suspend (Int,Int,Int)->Unit, fetch:suspend (Long,Long)->List<Candle>, provider:ResearchProvider=ResearchProvider.BINANCE): StoredHistory {
        require(provider.accepts(symbol))
        require(start>0 && start%RESEARCH_HOUR==0L && end%RESEARCH_HOUR==0L && end>start && end-start<=370L*24*RESEARCH_HOUR && end<=now()/RESEARCH_HOUR*RESEARCH_HOUR)
        var cursor=start; val all=ArrayList<Candle>(); val receipts=StringBuilder(); var hits=0; var covered=0; var latestReceipt=0L
        val total=((end-start)/RESEARCH_HOUR).toInt()
        while(cursor<end) {
            val next=minOf(end,(cursor/CHUNK+1)*CHUNK)
            val key=if(provider==ResearchProvider.BINANCE)"chunk-$symbol-$cursor-$next" else "chunk-$symbol-${provider.name}-$cursor-$next"
            val cached=store.read(key)
            var receipt=now()
            val batch=if(cached!=null) {
                val f=RecordFields.unpack(cached,3); require(f[0]=="chunk-1" && f[1].toLong()>0); receipt=f[1].toLong()
                // Empty and short pages are legal; missing hours remain missing.
                parsePage(f[2]).also { validate(it,cursor,next); hits++ }
            } else {
                fetch(cursor,next).also { validate(it,cursor,next); receipt=now(); store.write(key,RecordFields.pack(listOf("chunk-1",receipt.toString(),CsvMarketDataParser.encode(it)))) }
            }
            latestReceipt=maxOf(latestReceipt,receipt);receipts.appendLine("$cursor,$next,$receipt,${batch.size}");all.addAll(batch); covered+=((next-cursor)/RESEARCH_HOUR).toInt(); progress(covered,total,hits); cursor=next
        }
        require(all.size>=40) { "داده کافی نیست؛ شکاف‌ها پر نشده‌اند" }
        return StoredHistory(ResearchData(all,provider.description(symbol),start,end),latestReceipt,symbol,receipts.toString())
    }
    private fun parsePage(raw:String):List<Candle> {
        val rows=raw.lineSequence().filter { it.isNotBlank() }.toList()
        require(rows.firstOrNull()=="timestamp,open,high,low,close,volume")
        return rows.drop(1).map { line -> val f=line.split(',');require(f.size==6);Candle(f[0].toLong(),f[1].toDouble(),f[2].toDouble(),f[3].toDouble(),f[4].toDouble(),f[5].toDouble()) }
    }
}

/** Snapshot of user-edited state. Results are recomputed from immutable history + frozen settings. */
internal data class ResearchProject(val historyKey:String,val fields:List<String>,val examples:List<PatternExample>,
    val trainDrawings:List<ChartDrawing>,val testDrawings:List<ChartDrawing>,val viewport:ChartViewport,
    val style:ChartStyle,val snap:SnapMode,val flags:Int,val section:Int,val filter:Int,val selected:Int,
    val trainReport:String="",val testReport:String="") {
    fun encode()=RecordFields.pack(listOf("project-2",RESEARCH_RULE_VERSION,historyKey,RecordFields.pack(fields),
        examples.joinToString(";"){"${it.start},${it.end},${it.positive}"},DrawingCodec.encode(trainDrawings),DrawingCodec.encode(testDrawings),
        viewport.bars.toString(),viewport.endExclusive.toString(),style.name,snap.name,flags.toString(),section.toString(),filter.toString(),selected.toString(),trainReport,testReport))
    companion object {
        fun decode(raw:String):ResearchProject {
            val f=RecordFields.unpack(raw,17);require(f[0]=="project-2" && f[1]==RESEARCH_RULE_VERSION && f[2].matches(Regex("history-[A-Za-z0-9_-]{1,100}")))
            val examples=if(f[4].isEmpty())emptyList() else f[4].split(';').map { val a=it.split(',');require(a.size==3);PatternExample(a[0].toInt(),a[1].toInt(),a[2].toBooleanStrict()) }
            val fields=runCatching{RecordFields.unpack(f[3],17)}.getOrElse{runCatching{RecordFields.unpack(f[3],15)}.getOrElse{runCatching{RecordFields.unpack(f[3],14)}.getOrElse{RecordFields.unpack(f[3],13)}}};require(fields.take(13).all{it.length<=80} && fields.drop(15).all{it.length<=80});fields.getOrNull(13)?.let{RuleBlocks.decode(it)};fields.getOrNull(14)?.takeIf{it.isNotEmpty()}?.let{RuleRevisionCodec.decode(it)};require(examples.size<=30)
            fun drawings(raw:String)=DrawingCodec.decode(raw).also { require(DrawingCodec.encode(it)==raw) }
            return ResearchProject(f[2],fields,examples,drawings(f[5]),drawings(f[6]),ChartViewport(f[7].toInt(),f[8].toInt()),ChartStyle.valueOf(f[9]),SnapMode.valueOf(f[10]),f[11].toInt().also{require(it in 0..65535)},f[12].toInt().also{require(it in 0..3)},f[13].toInt().also{require(it in 0..4)},f[14].toInt(),f[15].also{require(it.isEmpty()||it.matches(Regex("report-[A-Za-z0-9_-]{1,130}")))},f[16].also{require(it.isEmpty()||it.matches(Regex("report-[A-Za-z0-9_-]{1,130}")))})
        }
    }
}

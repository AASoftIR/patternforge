package ir.aasoft.patternforge

/** User import only. Persisted snapshots still use the strict, existing parser. */
data class ResearchImport(val candles: List<Candle>, val invalid: Int, val incomplete: Int,
    val duplicate: Int, val conflicting: Int, val offGrid: Int, val reordered: Int, val firstIssues: List<String>) {
    fun receipt(): String = "CSV H1 UTC | invalid=$invalid | incomplete=$incomplete | duplicate=$duplicate | conflict_rows=$conflicting | off_grid=$offGrid | out_of_order=$reordered"
}

object ResearchCsvImport {
    fun read(raw: String, closedEnd: Long, parseIso: (String) -> Long, checkpoint: () -> Unit = {}): ResearchImport {
        require(raw.length <= 20_000_000) { "فایل بزرگ‌تر از ۲۰ مگاکاراکتر است" }
        val lines = raw.lineSequence().iterator()
        require(lines.hasNext()) { "CSV خالی است" }
        val names = lines.next().trimStart('\uFEFF').split(',').map { it.trim().trim('"').lowercase() }
        require(names.distinct().size == names.size) { "نام ستون تکراری است" }
        fun col(vararg aliases: String) = aliases.firstNotNullOfOrNull { names.indexOf(it).takeIf { i -> i >= 0 } }
            ?: error("ستون لازم: ${aliases.joinToString()}")
        val t=col("timestamp","time","date","datetime","open_time"); val o=col("open","o"); val h=col("high","h")
        val l=col("low","l"); val c=col("close","c"); val v=col("volume","vol","v")
        val complete=names.indexOf("complete")
        val byTime=mutableMapOf<Long,Candle>(); val conflicts=mutableSetOf<Long>()
        val issues=ArrayList<String>(); var invalid=0;var incomplete=0;var duplicate=0;var conflicting=0;var offGrid=0;var reordered=0;var row=1;var last=0L
        fun issue(reason:String) { if(issues.size<12)issues.add("$row: $reason") }
        while(lines.hasNext()) {
            val line=lines.next();row++
            if(row%256==0)checkpoint()
            if(line.isBlank())continue
            val f=line.split(',').map{it.trim().trim('"')}
            val bar=try {
                require(f.size==names.size)
                val time=f[t].toLongOrNull()?.let { if(it in 1..99_999_999_999L)it*1000 else it } ?: parseIso(f[t])
                if(complete>=0 && f[complete].lowercase() in listOf("false","0")) { incomplete++;issue("کندل ناقص");continue }
                require(complete<0 || f[complete].lowercase() in listOf("true","1"))
                Candle(time,f[o].toDouble(),f[h].toDouble(),f[l].toDouble(),f[c].toDouble(),f[v].toDouble()).also{require(it.valid())}
            } catch(e:Exception) { invalid++;issue("ردیف نامعتبر");continue }
            if(bar.time%RESEARCH_HOUR!=0L){offGrid++;issue("خارج از شبکه H1 UTC");continue}
            if(bar.time>=closedEnd){incomplete++;issue("هنوز بسته نشده یا زمان آینده");continue}
            if(bar.time<last)reordered++
            last=bar.time
            if(bar.time in conflicts){conflicting++;issue("زمان دارای تعارض");continue}
            val old=byTime[bar.time]
            if(old==bar){duplicate++;issue("تکرار یکسان");continue}
            if(old!=null){byTime.remove(bar.time);conflicts.add(bar.time);conflicting+=2;issue("دو قیمت متفاوت برای یک زمان؛ هر دو حذف شدند");continue}
            byTime[bar.time]=bar
            require(byTime.size<=100_000){"حداکثر ۱۰۰ هزار کندل؛ بازه کوچک‌تر انتخاب کنید"}
        }
        checkpoint()
        val candles=byTime.values.sortedBy{it.time}
        require(candles.size>=40){"پس از بررسی CSV حداقل ۴۰ کندل معتبر لازم است"}
        return ResearchImport(candles,invalid,incomplete,duplicate,conflicting,offGrid,reordered,issues)
    }
}

/** Drafts cannot cross the chronological boundary. Indices refer to immutable dataset. */
data class SampleDraft(val start:Int,val end:Int,val positive:Boolean,val replaceIndex:Int?=null) {
    fun valid(split:Int):Boolean = start>=0 && end>=start && end.toLong()-start+1 in 2L..60L && end<split-1
    fun example()=PatternExample(start,end,positive)
    companion object { fun between(a:Int,b:Int,positive:Boolean)=SampleDraft(minOf(a,b),maxOf(a,b),positive) }
}
fun applySampleDraft(examples:List<PatternExample>,draft:SampleDraft,split:Int):List<PatternExample> {
    require(draft.valid(split)){"۲ تا ۶۰ کندل و یک کندل تأیید در بخش تنظیم لازم است"}
    val i=draft.replaceIndex
    require(i==null || i in examples.indices)
    require(examples.withIndex().none{it.index!=i && it.value.start==draft.start && it.value.end==draft.end}){"نمونه تکراری"}
    require(i!=null || examples.size<30){"حداکثر ۳۰ نمونه"}
    return if(i==null) examples+draft.example() else examples.mapIndexed{j,e->if(j==i)draft.example() else e}
}

/** Only the revealed prefix is returned to the renderer. No report or future marks belong here. */
fun replayPrefix(candles:List<Candle>,from:Int,until:Int,revealed:Int):List<Candle> {
    require(from in 0 until until && until<=candles.size && revealed in 1..(until-from))
    return candles.subList(from,from+revealed)
}

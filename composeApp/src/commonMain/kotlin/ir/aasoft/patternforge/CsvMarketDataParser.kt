package ir.aasoft.patternforge

/** Shared parser; caller supplies ISO timestamp support. Numeric UTC is independent of platform. */
object CsvMarketDataParser {
    fun parse(csv: String, parseIso: (String) -> Long): List<Candle> {
        // Iterate input once instead of retaining a second list of every CSV line on low-RAM phones.
        val rows = csv.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.iterator()
        require(rows.hasNext()) { "فایل CSV داده کافی ندارد" }
        val names = rows.next().split(',').map { it.trim().trim('"').lowercase() }
        fun index(vararg aliases: String) = aliases.firstNotNullOfOrNull { names.indexOf(it).takeIf { i -> i >= 0 } }
            ?: error("ستون موردنیاز در CSV پیدا نشد: ${aliases.joinToString()}")

        val t = index("time", "timestamp", "date", "datetime", "open_time")
        val o = index("open", "o")
        val h = index("high", "h")
        val l = index("low", "l")
        val c = index("close", "c")
        val v = index("volume", "vol", "v")
        val parsed = ArrayList<Candle>()
        var rowNumber = 1
        while (rows.hasNext()) {
            val raw = rows.next()
            rowNumber++
            val cols = raw.split(',').map { it.trim().trim('"') }
            require(cols.size >= names.size) { "ستون‌های ردیف $rowNumber ناقص است" }
            try {
                val stamp = cols[t].toLongOrNull()?.let { if (it < 100_000_000_000L) it * 1000 else it }
                    ?: parseIso(cols[t])
                Candle(stamp, cols[o].toDouble(), cols[h].toDouble(), cols[l].toDouble(), cols[c].toDouble(), cols[v].toDouble())
                    .takeIf { it.valid() }?.let { parsed += it } ?: error("Invalid candle at row $rowNumber")
            } catch (e: Exception) { throw IllegalArgumentException("ردیف $rowNumber معتبر نیست: ${e.message}") }
        }
        parsed.sortBy { it.time }
        for (i in 1 until parsed.size) require(parsed[i - 1].time < parsed[i].time) { "داده شامل زمان تکراری است" }
        require(parsed.size >= 3) { "کندل معتبر کافی نیست؛ فرمت CSV و زمان را بررسی کنید" }
        return parsed
    }

    fun encode(candles: List<Candle>): String = buildString {
        appendLine("timestamp,open,high,low,close,volume")
        candles.forEach { appendLine("${it.time},${it.open},${it.high},${it.low},${it.close},${it.volume}") }
    }

}

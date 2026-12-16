package ir.aasoft.patternforge

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Two independently checksummed generations. Never copy a corrupted primary over backup. */
internal class AtomicResearchStorage(private val dir:File, private val fault:(String)->Unit = {}) : ResearchStorage {
    private fun file(key:String,suffix:String):File { require(key.matches(Regex("[A-Za-z0-9_-]{1,150}")));return File(dir,"$key.$suffix") }
    private fun hash(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun checked(file:File):String? = if(!file.exists() || file.length()>32_000_000L) null else runCatching {
        val bytes=file.readBytes();require(bytes.size>=65 && bytes[64]==10.toByte());val payload=bytes.copyOfRange(65,bytes.size)
        require(bytes.copyOfRange(0,64).toString(Charsets.US_ASCII)==hash(payload));payload.toString(Charsets.UTF_8)
    }.getOrNull()
    private fun syncDirectory() { runCatching { java.nio.channels.FileChannel.open(dir.toPath(),java.nio.file.StandardOpenOption.READ).use{it.force(true)} } }
    private fun commit(file:File,value:String) {
        require(dir.isDirectory || dir.mkdirs()); val bytes=value.toByteArray(Charsets.UTF_8);require(bytes.size<=31_000_000)
        val tmp=File.createTempFile("pf-", ".tmp",dir)
        try {
            FileOutputStream(tmp).use { out->out.write((hash(bytes)+"\n").toByteArray(Charsets.US_ASCII));out.write(bytes);out.fd.sync() }
            fault("before-rename")
            Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            syncDirectory();fault("after-rename")
        } finally { tmp.delete() }
    }
    @Synchronized override fun read(key:String):String? {
        val a=file(key,"current");val b=file(key,"backup");val primary=checked(a)
        // Audit cannot roll back silently: that would re-open consumed holdout data.
        if(key=="audit" && primary==null && (a.exists()||b.exists()))error("سابقه آزمون خراب؛ آزمون مستقل متوقف شد")
        return primary?:checked(b)?:if(a.exists()||b.exists())error("هر دو نسل ذخیره خراب است: $key") else null
    }
    @Synchronized override fun write(key:String,value:String) {
        val a=file(key,"current");val b=file(key,"backup");val previous=checked(a)
        if(previous==value)return
        if(previous!=null)commit(b,previous) else if(a.exists() && checked(b)==null)error("ذخیره خراب؛ بازنویسی متوقف شد: $key")
        else if(!a.exists() && b.exists() && checked(b)==null)error("نسخه پشتیبان خراب است: $key")
        commit(a,value)
    }
    @Synchronized override fun remove(key:String) { listOf(file(key,"current"),file(key,"backup")).forEach { if(it.exists())check(it.delete()) };syncDirectory() }
    @Synchronized override fun keys(prefix:String):List<String> = dir.listFiles().orEmpty().mapNotNull { f-> f.name.substringBeforeLast('.').takeIf { f.extension in setOf("current","backup") && it.startsWith(prefix) } }.distinct().sorted()
    @Synchronized override fun bytes(prefix:String):Long = dir.listFiles().orEmpty().filter { it.name.startsWith(prefix) && it.extension in setOf("current","backup") }.sumOf { it.length() }
}

/** Existing unwrapped files: temp + fsync + atomic replacement; no silent fallback to non-atomic. */
internal fun atomicText(file:File, value:String) {
    val parent=file.absoluteFile.parentFile;require(parent.isDirectory || parent.mkdirs());val tmp=File.createTempFile("pf-", ".tmp",parent)
    try { FileOutputStream(tmp).use{it.write(value.toByteArray(Charsets.UTF_8));it.fd.sync()};Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING) } finally { tmp.delete() }
}

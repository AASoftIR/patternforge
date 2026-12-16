package ir.aasoft.patternforge

import java.io.File
import java.nio.file.Files
import kotlin.coroutines.*
import kotlin.system.measureNanoTime

// Fake transport is synchronous; use a real coroutine test harness for actual network on device.
private fun <T> sync(block:suspend ()->T):T {
    var result:Result<T>?=null
    block.startCoroutine(object:Continuation<T>{override val context=EmptyCoroutineContext;override fun resumeWith(r:Result<T>){result=r}})
    return requireNotNull(result).getOrThrow()
}
private fun fail(block:()->Unit){check(runCatching(block).isFailure)}
private fun withDir(block:(File)->Unit){val dir=Files.createTempDirectory("pf-recovery-").toFile();try{block(dir)}finally{dir.deleteRecursively()}}

internal fun recoveryChecks() {
    val rows=ResearchChecks.fixture();val history=ResearchData(rows,"synthetic fixture")
    val stored=StoredHistory(history,rows.last().time+RESEARCH_HOUR,"CSV")
    val recovered=StoredHistory.decode(stored.encode());check(recovered.data==history && recovered.received==stored.received)
    println("PASS immutable OHLCV history roundtrip and content ID")
    val draw=ChartDrawing(1,DrawingTool.TREND,ChartAnchor(rows[0].time,100.0),ChartAnchor(rows[4].time,101.0),true,true)
    val project=ResearchProject("history-CSV-${history.fingerprint}-${stored.received}",listOf("5","1.1",".2","5","true","2","4","1","10000","25","10","5","5"),listOf(PatternExample(0,4,true)),listOf(draw),emptyList(),ChartViewport(80,123),ChartStyle.CANDLES,SnapMode.OHLC,31,3,1,50,"report-train","report-test")
    check(ResearchProject.decode(project.encode())==project);val revision=ConsolidationRule(filters=RuleBlocks(false,listOf(RuleBlock(RuleMetric.BODY_PCT,RuleCompare.AT_LEAST,1.0))));val upgraded=project.copy(fields=project.fields+listOf(revision.filters.encode(),RuleRevisionCodec.encode(revision),"20","2"));check(ResearchProject.decode(upgraded.encode())==upgraded);fail{ResearchProject.decode(project.encode().dropLast(1))}
    println("PASS project snapshot includes drawings, rule, indicators/flags, viewport, filters and report refs")
    withDir { dir ->
        val store=AtomicResearchStorage(dir);store.write("project",project.encode());store.write("project",project.copy(filter=2).encode())
        File(dir,"project.current").writeText("truncated")
        check(ResearchProject.decode(store.read("project")!!)==project)
        val previous=File(dir,"project.backup").readBytes();store.write("project",project.copy(filter=3).encode());check(File(dir,"project.backup").readBytes().contentEquals(previous))
        File(dir,"project.current").writeText("broken");File(dir,"project.backup").writeText("broken")
        fail{store.read("project")};fail{store.write("project",project.encode())};check(File(dir,"project.current").readText()=="broken")
        println("PASS corruption fallback and refusal to overwrite two damaged generations")
    }
    withDir { dir ->
        val store=AtomicResearchStorage(dir);store.write("audit","old");store.write("audit","old\nnew")
        File(dir,"audit.current").writeText("broken");fail{store.read("audit")}
        println("PASS audit corruption fails closed instead of silently reusing holdout")
    }
    for(stage in listOf("before-rename","after-rename"))withDir {dir->
        AtomicResearchStorage(dir).write("project","old")
        var seen=0;val store=AtomicResearchStorage(dir){if(it==stage && ++seen==2)error("injected interruption")}
        fail{store.write("project","new")}
        check(AtomicResearchStorage(dir).read("project")==if(stage=="before-rename")"old" else "new")
        println("PASS interruption $stage on primary commit")
    }
    withDir { dir ->
        val store=AtomicResearchStorage(dir);val start=rows.first().time;val end=rows.last().time+RESEARCH_HOUR;val now={end+RESEARCH_HOUR};var calls=0
        fail {sync { ResearchDownloads.load(store,"BTCUSDT",start,end,now,{_,_,_->},{a,b->if(++calls==2)error("offline");rows.filter{it.time in a until b}}) }}
        check(store.keys("chunk-").size==1);calls=0;var cached=0
        val result=sync { ResearchDownloads.load(store,"BTCUSDT",start,end,now,{_,_,hits->cached=hits},{a,b->calls++;rows.filter{it.time in a until b}}) }
        check(cached==1 && calls>0 && result.data.candles==rows && result.data.missingHours==0L)
        val reloaded=sync {ResearchDownloads.load(store,"BTCUSDT",start,end,{now()+24*RESEARCH_HOUR},{_,_,_->},{_,_->error("must not fetch cached page")})}
        val fx=sync { ResearchDownloads.load(store,"EUR_USD",start,end,now,{_,_,_->},{a,b->rows.filter{it.time in a until b}},ResearchProvider.OANDA_PRACTICE) }
        check(fx.data.source.contains("MID") && fx.data.source.contains("OANDA"))
        check(store.keys("chunk-EUR_USD-OANDA_PRACTICE-").isNotEmpty())
        check(runCatching{sync{ResearchDownloads.load(store,"EUR_USD",start,end,now,{_,_,_->},{_,_->error("wrong provider")})}}.isFailure)
        println("PASS independent OANDA historical cache namespace, no implicit provider substitution")

        check(reloaded.data==result.data && reloaded.receipts==result.receipts && reloaded.received==result.received)
        store.write("history-example",result.encode());store.keys("chunk-BTCUSDT-").forEach{store.remove(it)};check(store.bytes("chunk-BTCUSDT-")==0L && store.bytes("chunk-EUR_USD-")>0L && StoredHistory.decode(store.read("history-example")!!).data==result.data)
        println("PASS offline interruption, resumed page, offline cache preserves original receipt time; selective cleanup preserves snapshot")
    }
    val a=rows.first();fail{ResearchDownloads.validate(listOf(a,a),a.time,a.time+RESEARCH_HOUR)};fail{ResearchDownloads.validate(listOf(a.copy(high=0.0)),a.time,a.time+RESEARCH_HOUR)}
    val gapped=ResearchData(rows.filterIndexed{i,_->i!=10},"gap",history.expectedStart,history.expectedEndExclusive);check(gapped.missingHours==1L)
    println("PASS duplicate and invalid candle rejection; missing hour not fabricated")
    val rule=ConsolidationRule(5,1.1,.2);val cfg=ResearchExecution(10000.0,25.0,10.0,5.0,5,2.0,4.0,1.0)
    fun report(d:ResearchData):String {val exp=ResearchExperiment(d);exp.calibration(rule);val scan=exp.holdout(rule,cfg);return researchReportCsv(d,rule,scan,cfg,PatternResearch.simulate(d.candles,scan,cfg))}
    check(PatternResearch.rejectionReasons(rows,history.split,rule,history.split,rows.size).isNotEmpty())
    val rejectionIndex=rule.bars
    check(PatternResearch.rejectionReasons(rows,rejectionIndex,rule,0,history.split).isEmpty()==PatternResearch.evidence(rows,rejectionIndex,rule)!!.matches(rule))
    println("PASS candidate rejection explanations respect partition and match predicate")
    check(report(history)==report(recovered.data));println("PASS exact statistics and holdout report reproduced from stored history")
    check(constrainedDrawingShift(2,7,99,10)==2 && constrainedDrawingShift(2,7,-99,10)==-2)
    check(visiblePriceExtrema(rows,10,100)==(rows.subList(10,100).minOf{it.low} to rows.subList(10,100).maxOf{it.high}))
    println("PASS translation preserves anchors at boundaries; viewport extrema identical")
    val data=ResearchChecks.fixture(100000)
    var checksum=0.0
    fun bench(new:Boolean):Double {return measureNanoTime { var v=ChartViewport(120,data.size);repeat(20000){i->v=v.pan(7f,900f,data.size).zoomAt(if(i%2==0)1.02f else .98f,data.size,.4f);val a=v.start(data.size);val b=v.endExclusive;val extrema=if(new)visiblePriceExtrema(data,a,b) else data.subList(a,b).let{it.minOf{c->c.low} to it.maxOf{c->c.high}};checksum+=extrema.first+extrema.second}}/1e6}
    repeat(5){bench(false);bench(true)};val old=mutableListOf<Double>();val fresh=mutableListOf<Double>();repeat(9){if(it%2==0){old+=bench(false);fresh+=bench(true)}else{fresh+=bench(true);old+=bench(false)}}
    println("20k viewport + extrema operations: old median=${old.sorted()[4]} ms; new median=${fresh.sorted()[4]} ms; checksum=$checksum; NOT renderer FPS")
}

internal fun abruptProcessChecks() {
    val jar=System.getProperty("java.class.path")
    for(stage in listOf("before-rename","after-rename"))withDir {dir->
        AtomicResearchStorage(dir).write("project","old")
        val command=listOf(File(System.getProperty("java.home"),"bin/java").path,"-cp",jar,"ir.aasoft.patternforge.ResearchCliKt","--halt-child",dir.path,stage)
        val child=ProcessBuilder(command).redirectErrorStream(true).start();check(child.waitFor()==73)
        check(AtomicResearchStorage(dir).read("project")==if(stage=="before-rename")"old" else "new")
        println("PASS actual child JVM halt $stage (primary file)")
    }
}
internal fun haltChild(dir:File,stage:String) {
    var count=0;AtomicResearchStorage(dir){if(it==stage&&++count==2)Runtime.getRuntime().halt(73)}.write("project","new")
    error("Fault hook not reached")
}

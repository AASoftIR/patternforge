package ir.aasoft.patternforge
import java.io.File
import kotlin.system.measureNanoTime

/** Standalone JVM verification runner for the exact shared Kotlin research sources. */
fun main(args:Array<String>) {
    if(args.firstOrNull()=="--halt-child"){haltChild(File(args[1]),args[2]);return}
    recoveryChecks();abruptProcessChecks()
    for((name,test) in ResearchChecks.cases()){test();println("PASS $name")}
    val fixture=ResearchChecks.fixture()
    if(args.isNotEmpty()) {
        val file=File(args[0]);file.parentFile?.mkdirs();file.writeText(CsvMarketDataParser.encode(fixture))
        // Roundtrip numeric timestamps and prices from the actual generated fixture.
        val parsed=CsvMarketDataParser.parse(file.readText()) { java.time.Instant.parse(it).toEpochMilli() }
        check(parsed==fixture);println("PASS fixture CSV roundtrip (shared app parser)")
    }
    val ds=ResearchData(fixture,"synthetic fixture");val r=PatternResearch.propose(ds,listOf(PatternExample(0,4,true),PatternExample(24,28,true),PatternExample(48,52,false))).rule
    val exp=ResearchExperiment(ds);val train=exp.calibration(r);val test=exp.holdout(r,null)
    println("Fixture ID ${ds.fingerprint}; rule $r; train=${train.events.size}; holdout=${test.events.size}; missing=${ds.missingHours}")
    if(args.size>1)File(args[1]).writeText(researchReportCsv(ds,r,test,null,null))
    if(args.size>2) {
        val cfg=ResearchExecution(10000.0,25.0,10.0,5.0,5,2.0,4.0,1.0)
        // Example execution configuration is fixed, not tuned on the held-out partition.
        val ledgerExperiment=ResearchExperiment(ds);ledgerExperiment.calibration(r)
        val report=ledgerExperiment.holdout(r,cfg);val sim=PatternResearch.simulate(ds.candles,report,cfg)!!
        File(args[2]).writeText(tradeLedgerCsv(ds,r,cfg,sim))
        println("Synthetic ledger: ${sim.trades} trades; net=${sim.netPct}%; close/exit drawdown=${sim.drawdownPct}%; fees=${sim.ledger.sumOf{it.fees}}")
    }
    val large=ResearchData(ResearchChecks.fixture(100000),"synthetic stress");val rule=ConsolidationRule(5,1.1,.2)
    repeat(4){PatternResearch.scan(large.candles,rule,0,large.candles.size)}
    val scan=List(9){measureNanoTime{PatternResearch.scan(large.candles,rule,0,large.candles.size)}/1e6}.sorted()
    var checksum=0L
    val viewport=List(9){measureNanoTime{var v=ChartViewport(80,large.candles.size);repeat(10000){i->v=v.pan(7f,900f,large.candles.size).zoomAt(if(i%2==0)1.01f else .99f,large.candles.size,.4f);checksum+=candleIndexAtOrNearest(large.candles,large.candles[(i*7)%large.candles.size].time)}}/1e6}.sorted()
    println("100k scan median=${scan[4]} ms, max=${scan.last()} ms (9 runs)")
    println("10k viewport pan/zoom + binary search median=${viewport[4]} ms, max=${viewport.last()} ms; checksum=$checksum")
    val filtered=rule.copy(filters=RuleBlocks(false,listOf(RuleBlock(RuleMetric.BODY_PCT,RuleCompare.AT_LEAST,1.0),RuleBlock(RuleMetric.VOLUME_RATIO,RuleCompare.AT_LEAST,1.0))))
    repeat(4){PatternResearch.scan(large.candles,filtered,0,large.candles.size)}
    val blockTimes=List(9){measureNanoTime{PatternResearch.scan(large.candles,filtered,0,large.candles.size)}/1e6}.sorted()
    println("100k filtered scan (body + volume ratio) median=${blockTimes[4]} ms, max=${blockTimes.last()} ms (9 runs)")
    // Compare the exact unchanged 0.10.1 strict parser with the new user-import path.
    for(n in listOf(4320,100000)) {
        val input=CsvMarketDataParser.encode(ResearchChecks.fixture(n));val closed=Long.MAX_VALUE
        val parseIso:(String)->Long={java.time.Instant.parse(it).toEpochMilli()}
        repeat(2){CsvMarketDataParser.parse(input,parseIso);ResearchCsvImport.read(input,closed,parseIso)}
        val before=ArrayList<Double>();val after=ArrayList<Double>();val panBefore=ArrayList<Double>();val panAfter=ArrayList<Double>()
        var witness=0L
        repeat(5){
            before+=measureNanoTime{witness+=CsvMarketDataParser.parse(input,parseIso).size}/1e6
            after+=measureNanoTime{witness+=ResearchCsvImport.read(input,closed,parseIso).candles.size}/1e6
            fun motion(new:Boolean):Double=measureNanoTime{var v=ChartViewport(80,n);repeat(10000){i->
                v=v.pan(if(i%2==0)7f else -7f,900f,n).zoomAt(if(i%2==0)1.02f else .98f,n,.4f)
                val x=(i%900).toFloat();val index=if(new)viewportIndexAtX(v,n,x,900f)else (v.start(n)+(x/(900f/v.bars)).toInt()).coerceIn(v.start(n),v.endExclusive-1)
                witness+=index
            }}/1e6
            panBefore+=motion(false);panAfter+=motion(true)
        }
        println("Clean CSV $n bars: strict baseline median=${before.sorted()[2]} ms; tolerant median=${after.sorted()[2]} ms (5 runs)")
        println("10k pan/zoom + cursor $n bars: baseline median=${panBefore.sorted()[2]} ms; new median=${panAfter.sorted()[2]} ms; witness=$witness")
    }
    println("Renderer FPS NOT measured; no Compose runtime in this runner.")
}

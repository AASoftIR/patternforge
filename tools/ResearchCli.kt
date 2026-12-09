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
    println("Renderer FPS NOT measured; no Compose runtime in this runner.")
}

package ir.aasoft.patternforge

import kotlin.math.abs

/** Deterministic test data; no exchange prices. Exactly 180 days of hourly bars. */
object ResearchChecks {
    const val START=1735689600000L
    fun fixture(size:Int=4320):List<Candle> = List(size) { i ->
        val pos=i%24; val positive=(i/24)%3!=2
        val time=START+i*RESEARCH_HOUR
        when(pos) {
            in 0..4 -> Candle(time,100.3,101.0,100.0,100.5,20.0)
            5 -> if(positive) Candle(time,100.5,103.3,100.4,103.0,35.0) else Candle(time,100.5,102.0,99.0,100.7,35.0)
            else -> Candle(time,103.0,110.0,90.0,104.0,15.0)
        }
    }
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "event filters preserve partition and distinguish ambiguity" to {
            val d=fixture(96);val scan=PatternResearch.scan(d,ConsolidationRule(5,1.1,.2),0,57)
            val sim=PatternResearch.simulate(d,scan,ResearchExecution(1000.0,100.0,0.0,0.0,5,2.0,2.0))!!
            check(filterResearchEvents(scan.events,4,sim.ledger).map{it.index}==sim.ledger.filter{it.reason==ResearchExit.AMBIGUOUS_STOP}.map{it.eventIndex})
            check(filterResearchEvents(scan.events,4,emptyList()).isEmpty())
            check(filterResearchEvents(scan.events,1,sim.ledger).all{it.forwardPct!!>0})
            check(filterResearchEvents(scan.events,0,sim.ledger)===scan.events)
        },
        "repeated metrics use the same past-only average" to {
            val d=fixture(96); val rules=RuleBlocks(false,listOf(RuleBlock(RuleMetric.VOLUME_RATIO,RuleCompare.AT_LEAST,0.0),RuleBlock(RuleMetric.VOLUME_RATIO,RuleCompare.AT_MOST,999.0),RuleBlock(RuleMetric.SMA_DISTANCE,RuleCompare.AT_LEAST,-100.0)))
            val result=rules.evaluate(d,29,0);check(result[0].actual==result[1].actual && rules.passes(result));check(rules.evaluate(d,29,28).all{it.actual==null})
            val changed=d.mapIndexed{i,c->if(i>29)c.copy(volume=999.0)else c};check(rules.evaluate(changed,29,0)==result)
        },
        "positive / negative" to {
            val d=fixture(); val r=ConsolidationRule(5,1.1,.2)
            check(PatternResearch.evidence(d,5,r)!!.matches(r));check(!PatternResearch.evidence(d,53,r)!!.matches(r))
            check(!PatternResearch.evidence(d,6,r)!!.matches(r));check(PatternResearch.evidence(d,4,r)==null)
        },
        "strict confirmation and candle direction" to {
            val d=fixture().take(40).toMutableList();val r=ConsolidationRule(5,1.1,0.0)
            d[5]=Candle(d[5].time,102.0,103.0,100.0,101.0);check(!PatternResearch.evidence(d,5,r)!!.matches(r))
            d[5]=Candle(d[5].time,104.0,105.0,100.0,103.0);check(!PatternResearch.evidence(d,5,r)!!.matches(r));check(PatternResearch.evidence(d,5,r.copy(requireBullish=false))!!.matches(r.copy(requireBullish=false)))
        },
        "proposal, conflicting labels and mixed lengths" to {
            val d=ResearchData(fixture(),"synthetic");val p=PatternResearch.propose(d,listOf(PatternExample(0,4,true),PatternExample(24,28,true),PatternExample(48,52,false)))
            check(p.rule.bars==5);check(PatternResearch.evidence(d.candles,5,p.rule)!!.matches(p.rule));check(!PatternResearch.evidence(d.candles,53,p.rule)!!.matches(p.rule))
            val q=PatternResearch.propose(d,listOf(PatternExample(0,3,true),PatternExample(24,28,true)));check(q.notices.any { it.contains("میانه") })
            check(runCatching { PatternResearch.propose(d,listOf(PatternExample(d.split-5,d.split-1,true))) }.isFailure)
        },
        "future mutation leaves detection unchanged" to {
            val d=fixture();val r=ConsolidationRule(5,1.1,.2);val before=PatternResearch.evidence(d,5,r)
            val after=d.mapIndexed { i,c->if(i>5)c.copy(open=999.0,high=1001.0,low=998.0,close=1000.0) else c }
            check(before==PatternResearch.evidence(after,5,r));check(PatternResearch.scan(d.take(6),r,0,6).events.map{it.index}==listOf(5))
            check(PatternResearch.scan(d.take(6),r,0,6).events.single().forwardPct==null)
        },
        "chronological split and sensitivity" to {
            val d=ResearchData(fixture(),"synthetic");val ex=ResearchExperiment(d);val r=ConsolidationRule(5,1.1,.2)
            val train=ex.calibration(r);val test=ex.holdout(r,null)
            check(d.split==2592);check(train.events.size==72);check(test.events.size==48)
            check(train.events.all{it.index<d.split});check(test.events.all{it.start>=d.split});check(ex.frozenRule==r)
            check(runCatching{ex.holdout(r.copy(bars=3),null)}.isFailure)
            check(runCatching{ex.calibration(r.copy(bars=3))}.isFailure)
            val changed=ResearchData(d.candles.mapIndexed{i,c->if(i>=d.split)c.copy(close=c.open) else c},"changed test")
            check(PatternResearch.sensitivity(d,r)==PatternResearch.sensitivity(changed,r))
        },
        "no forward return crossing split" to {
            val d=fixture();val r=ConsolidationRule(5,1.1,.2,horizon=5)
            check(PatternResearch.scan(d,r,0,8).events.single().forwardPct==null)
            check(PatternResearch.scan(d,r,0,11).events.single().forwardPct!=null)
        },
        "hourly gaps, quality and no fabricated fill" to {
            val d=fixture().filterIndexed { i,_->i!=3 };val ds=ResearchData(d,"gap")
            check(ds.missingHours==1L);val scan=PatternResearch.scan(d,ConsolidationRule(5,1.1,.2),0,ds.split)
            check(scan.skippedGaps>0);check(scan.events.none{d[it.index].time==START+5*RESEARCH_HOUR})
            check(PatternResearch.simulate(d,scan,ResearchExecution(1000.0,100.0,0.0,0.0,5))==null)
        },
        "explicit costs and next open, no overlap" to {
            val d=fixture();val r=ConsolidationRule(5,1.1,.2);val scan=PatternResearch.scan(d,r,0,20)
            val sim=PatternResearch.simulate(d,scan,ResearchExecution(1000.0,100.0,10.0,5.0,5))!!
            val expected=((1-.0005)*(1-.001)/((1+.0005)*(1+.001))-1)*100
            check(sim.trades==1 && sim.winners==0 && abs(sim.netPct-expected)<1e-9)
            val tail=PatternResearch.simulate(d,PatternResearch.scan(d,r,0,7),ResearchExecution(1000.0,100.0,0.0,0.0,5))!!
            check(tail.trades==0 && tail.skippedTail==1)
            val overlap=PatternResearch.simulate(d,PatternResearch.scan(d,r,0,100),ResearchExecution(1000.0,100.0,0.0,0.0,48))!!
            check(overlap.skippedOverlap>0)
        },
        "deterministic ID and CSV report" to {
            val d=ResearchData(fixture(),"synthetic");val r=ConsolidationRule(5,1.1,.2);val scan=PatternResearch.scan(d.candles,r,0,d.split)
            check(d.fingerprint==ResearchData(fixture(),"other source").fingerprint)
            check(d.fingerprint!=ResearchData(fixture().mapIndexed{i,c->if(i==0)c.copy(volume=2.0)else c},"synthetic").fingerprint)
            val csv=researchReportCsv(d,r,scan,null,null);check(csv.lines().filter{it.isNotBlank()}.size==73);check(csv.contains(d.fingerprint))
            check(csv==researchReportCsv(d,r,scan,null,null))
        },
        "invalid data and rules" to {
            check(runCatching{ResearchData(fixture().reversed(),"invalid")}.isFailure)
            check(runCatching{ResearchData(fixture().map{it.copy(time=it.time+1)},"invalid")}.isFailure)
            check(!ConsolidationRule(maxWidthPct=Double.NaN).valid());check(!ResearchExecution(100.0,100.0,-1.0,0.0,2).valid())
        },
        "audit overlap and frozen rule" to {
            val d=ResearchData(fixture(),"synthetic");val r=ConsolidationRule(5,1.1,.2)
            val log=ResearchAudit.entry(d,r,null);check(ResearchAudit.conflicts(log,d))
            val shifted=ResearchData(d.candles.map{it.copy(time=it.time+24*RESEARCH_HOUR)},"other file")
            check(ResearchAudit.conflicts(log,shifted));val later=ResearchData(d.candles.map{it.copy(time=it.time+4320*RESEARCH_HOUR)},"later")
            check(!ResearchAudit.conflicts(log,later));check(ResearchAudit.conflicts("broken audit",later))
            val ex=ResearchExperiment(d);check(runCatching{ex.holdout(r,null)}.isFailure);ex.calibration(r)
            check(runCatching{ex.holdout(r.copy(bars=3),null)}.isFailure)
        },
        "chart nearest and bounded viewport" to {
            val d=fixture();check(candleIndexAtOrNearest(d,d[10].time+1)==10);check(candleIndexAtOrNearest(d,d[10].time+RESEARCH_HOUR-1)==11)
            val v=ChartViewport(999999,Int.MAX_VALUE).normalized(d.size);check(v.bars==320 && v.endExclusive==d.size)
            check(v.zoomAt(2f,d.size,.5f).bars==160)
        },
        "ambiguous candle uses stop first" to {
            val d=fixture().take(40);val scan=PatternResearch.scan(d,ConsolidationRule(5,1.1,.2),0,20)
            val sim=PatternResearch.simulate(d,scan,ResearchExecution(1000.0,100.0,0.0,0.0,5,2.0,2.0))!!;val t=sim.ledger.single()
            check(t.entry==6 && t.exit==6 && t.reason==ResearchExit.AMBIGUOUS_STOP)
            check(abs(t.pnl+20.0)<1e-8 && abs(sim.netPct+2)<1e-8)
        },
        "stop and target gaps use opening price" to {
            val d=fixture().take(40).toMutableList();d[6]=d[6].copy(low=102.0,high=104.0,close=103.0)
            d[7]=d[7].copy(open=90.0,high=94.0,low=89.0,close=92.0)
            val scan=PatternResearch.scan(d,ConsolidationRule(5,1.1,.2),0,20)
            val cfg=ResearchExecution(1000.0,100.0,0.0,0.0,5,2.0,3.0)
            val t=PatternResearch.simulate(d,scan,cfg)!!.ledger.single();check(t.reason==ResearchExit.STOP_GAP && t.exitPrice==90.0 && t.exit==7)
            d[7]=d[7].copy(open=110.0,high=111.0,low=90.0,close=100.0)
            val t2=PatternResearch.simulate(d,scan,cfg)!!.ledger.single();check(t2.reason==ResearchExit.TARGET_GAP && t2.exitPrice==110.0)
            d[6]=d[6].copy(high=108.0);val t3=PatternResearch.simulate(d,scan,cfg)!!.ledger.single();check(t3.reason==ResearchExit.TARGET && t3.exit==6)
        },
        "risk sizing includes costs and allocation cap" to {
            val d=fixture().take(40);val scan=PatternResearch.scan(d,ConsolidationRule(5,1.1,.2),0,20)
            val cfg=ResearchExecution(1000.0,100.0,10.0,5.0,5,2.0,2.0,1.0)
            val t=PatternResearch.simulate(d,scan,cfg)!!.ledger.single()
            check(abs(t.pnl+10)<1e-8 && t.fees>0 && t.units*t.entryPrice<1000)
            val capped=PatternResearch.simulate(d,scan,cfg.copy(allocationPct=5.0))!!.ledger.single();check(capped.units*capped.entryPrice*(1+.001)<=50.000001)
            check(!cfg.copy(stopPct=0.0).valid());check(!cfg.copy(targetPct=Double.NaN).valid())
        },
        "excursions bounded by split and gaps" to {
            val d=fixture();val scan=PatternResearch.scan(d,ConsolidationRule(5,1.1,.2),0,20);val e=scan.events.single()
            check(excursion(d,e,5,10)==null);val a=excursion(d,e,5,20)!!
            check(abs(a.favorable-(110.0/103-1)*100)<1e-9 && abs(a.adverse-(90.0/103-1)*100)<1e-9)
            check(excursionSummary(d,scan,5).count==1)
            val broken=d.toMutableList();broken[7]=broken[7].copy(time=broken[7].time+100);check(excursion(broken,e,5,20)==null)
        },
        "ledger reproducibility and incomplete holding window" to {
            val d=ResearchData(fixture(),"synthetic");val r=ConsolidationRule(5,1.1,.2);val scan=PatternResearch.scan(d.candles,r,0,d.split)
            val cfg=ResearchExecution(1000.0,50.0,10.0,5.0,5,2.0,4.0,1.0)
            val sim=PatternResearch.simulate(d.candles,scan,cfg)!!
            check(sim==PatternResearch.simulate(d.candles,scan,cfg));check(sim.ledger.all{it.entry>it.eventIndex && it.exit<scan.until})
            check(abs(sim.ledger.sumOf{it.pnl}-(sim.netPct/100*cfg.capital))<1e-8)
            check(tradeLedgerCsv(d,r,cfg,sim).lineSequence().count{it.isNotBlank()}==sim.trades+1)
            val tail=PatternResearch.simulate(d.candles,PatternResearch.scan(d.candles,r,0,8),cfg)!!;check(tail.trades==0 && tail.skippedTail==1)
        },
        "Persian numeric entry" to {
            check(normalizeResearchNumber(" ۱۲٫۵ ").toDouble()==12.5)
            check(normalizeResearchNumber("١٢٣").toInt()==123)
            check(normalizeResearchNumber("۱٬۲۳۴").toDoubleOrNull()==null)
        },
        "typed filters AND OR and partition boundary" to {
            val d=fixture();val r=ConsolidationRule(5,1.1,.2)
            val yes=RuleBlock(RuleMetric.BODY_PCT,RuleCompare.AT_LEAST,1.0)
            val no=RuleBlock(RuleMetric.RANGE_PCT,RuleCompare.AT_MOST,.1)
            val and=r.copy(filters=RuleBlocks(false,listOf(yes,no)))
            val or=r.copy(filters=RuleBlocks(true,listOf(yes,no)))
            check(!PatternResearch.evidence(d,5,and)!!.matches(and))
            check(PatternResearch.evidence(d,5,or)!!.matches(or))
            val sma=or.copy(filters=RuleBlocks(true,listOf(yes,RuleBlock(RuleMetric.SMA_DISTANCE,RuleCompare.AT_LEAST,0.0))))
            check(!PatternResearch.evidence(d,5,sma)!!.matches(sma))
            check(!PatternResearch.evidence(d,29,sma,24)!!.matches(sma))
            check(PatternResearch.rejectionReasons(d,5,and,0,40).isNotEmpty())
        },
        "filters no future and version roundtrip" to {
            val d=fixture();val r=ConsolidationRule(5,1.1,.2,filters=RuleBlocks(false,listOf(RuleBlock(RuleMetric.VOLUME_RATIO,RuleCompare.AT_LEAST,1.1))))
            check(RuleBlocks.decode(r.filters.encode())==r.filters)
            check(RuleRevisionCodec.decode(RuleRevisionCodec.encode(r))==r)
            val e=PatternResearch.evidence(d,5,r)!!
            val changed=d.mapIndexed{i,c->if(i>5)c.copy(volume=999999.0) else c}
            check(PatternResearch.evidence(changed,5,r)==e && e.matches(r))
            check(runCatching{RuleBlocks.decode("AND:BODY_PCT,AT_LEAST,NaN")}.isFailure)
            check(runCatching{RuleBlocks.decode("OR:eval,AT_LEAST,0")}.isFailure)
            check(!RuleBlocks(false,List(9){r.filters.blocks[0]}).valid())
            val ds=ResearchData(d,"fixture");val scan=PatternResearch.scan(d,r,0,ds.split)
            check(researchReportCsv(ds,r,scan,null,null).contains("filter_ast,filter_evidence"))
            check(ResearchAudit.entry(ds,r,null)!=ResearchAudit.entry(ds,r.copy(filters=RuleBlocks()),null))
        },
        "spread and delayed fills remain inside partition" to {
            val d=fixture();val r=ConsolidationRule(5,1.1,.2);val scan=PatternResearch.scan(d,r,0,20)
            val base=ResearchExecution(1000.0,50.0,0.0,0.0,2)
            val spread=base.copy(spreadBps=20.0,delayBars=2)
            val trade=PatternResearch.simulate(d,scan,spread)!!.ledger.single()
            check(trade.entry==8 && abs(trade.entryPrice-d[8].open*1.001)<1e-9)
            check(trade.exit==10 && abs(trade.exitPrice-d[10].open*.999)<1e-9)
            check(!spread.copy(delayBars=25).valid())
            val report=researchReportCsv(ResearchData(d,"fixture"),r,scan,spread,PatternResearch.simulate(d,scan,spread))
            check(report.contains("spread_bps,delay_bars"))
            check(PatternResearch.simulate(d,PatternResearch.scan(d,r,0,10),spread)!!.ledger.isEmpty())
        },
        "CSV repair preserves valid rows and reports ambiguity" to {
            val base=fixture(60); val raw=CsvMarketDataParser.encode(base).trimEnd().lines()
            val rows=raw.drop(1).toMutableList();rows.add(rows[4])
            rows.add(rows[8].replaceFirst(",103.0,",",103.1,"));rows.add("bad,row")
            rows.add("${base.last().time+RESEARCH_HOUR},100,101,99,100,1")
            val parsed=ResearchCsvImport.read(raw[0]+"\n"+rows.joinToString("\n"),base.last().time+RESEARCH_HOUR,{error("numeric only")})
            check(parsed.invalid==1 && parsed.incomplete==1 && parsed.duplicate==1 && parsed.conflicting==2)
            check(parsed.candles==base.filterIndexed{i,_->i!=8});check(parsed.reordered>0)
            check(ResearchData(parsed.candles,"fixture").missingHours==1L)
            check(runCatching{CsvMarketDataParser.parse(raw[0]+"\n"+rows.joinToString("\n")){error("numeric")}}.isFailure)
        },
        "CSV complete flag, BOM, grid and cancel" to {
            val base=fixture(60);val lines=CsvMarketDataParser.encode(base).trimEnd().lines()
            val raw="\uFEFF"+lines.first()+",complete\n"+lines.drop(1).mapIndexed{i,line->if(i==4)line+",false" else if(i==5)line.replaceFirst(base[i].time.toString(),(base[i].time+1).toString())+",true" else line+",true"}.joinToString("\n")
            val parsed=ResearchCsvImport.read(raw,Long.MAX_VALUE,{error("numeric")})
            check(parsed.incomplete==1 && parsed.offGrid==1 && parsed.candles.size==58)
            check(runCatching{ResearchCsvImport.read(raw,Long.MAX_VALUE,{error("numeric")}){error("cancel")}}.isFailure)
        },
        "sample draft edit, reverse drag, duplicate and holdout boundary" to {
            val d=ResearchData(fixture(),"fixture");val draft=SampleDraft.between(4,0,true)
            val first=applySampleDraft(emptyList(),draft,d.split);check(first==listOf(PatternExample(0,4,true)))
            val changed=applySampleDraft(first,draft.copy(positive=false,replaceIndex=0),d.split);check(!changed.single().positive && first.single().positive)
            check(runCatching{applySampleDraft(first,draft,d.split)}.isFailure)
            check(runCatching{applySampleDraft(first,SampleDraft(d.split-5,d.split-1,true),d.split)}.isFailure)
            val rule=PatternResearch.propose(d,first).rule;check(PatternResearch.evidence(d.candles,5,rule)!!.matches(rule))
        },
        "visible cursor mapping LTR, edges, pan and zoom" to {
            for(size in listOf(40,4320,100000)) {
                val v=ChartViewport(80,size).normalized(size)
                check(viewportIndexAtX(v,size,-1f,900f)==v.start(size))
                check(viewportIndexAtX(v,size,900f,900f)==v.endExclusive-1)
                check(viewportIndexAtX(v,size,0f,0f)==v.start(size))
                for(i in 0 until v.bars)check(viewportIndexAtX(v,size,(i+.5f)*900f/v.bars,900f)==v.start(size)+i)
                val moved=v.pan(100f,900f,size);check(moved.endExclusive<=v.endExclusive)
                val zoomed=moved.zoomAt(1.25f,size,.5f);check(zoomed.bars<=moved.bars)
                check(kotlin.math.abs(viewportIndexAtX(moved,size,450f,900f)-viewportIndexAtX(zoomed,size,450f,900f))<=1)
            }
        },
        "replay only supplies revealed prefix and never crosses partitions" to {
            val d=ResearchData(fixture(),"fixture")
            val first=replayPrefix(d.candles,0,d.split,20);check(first==d.candles.take(20))
            check(replayPrefix(d.candles,0,d.split,21).last()==d.candles[20]);check(first.size==20)
            check(runCatching{replayPrefix(d.candles,0,d.split,d.split+1)}.isFailure)
            val test=replayPrefix(d.candles,d.split,d.candles.size,20);check(test.first()==d.candles[d.split] && test.last()==d.candles[d.split+19])
            val mutated=d.candles.mapIndexed{i,c->if(i>=20)c.copy(close=c.open) else c};check(replayPrefix(mutated,0,d.split,20)==first)
        },
    )
}

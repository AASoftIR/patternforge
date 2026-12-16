package ir.aasoft.patternforge

/** Exercises the real workspace class, not a duplicate implementation. */
internal object ResearchWorkspaceStateChecks {
    fun cases(): List<Pair<String, () -> Unit>> = listOf(
        "locked samples and blocks cannot change and no-op does not add undo" to {
            val s=ResearchWorkspaceState(); val d=ResearchData(ResearchChecks.fixture(96),"fixture");s.install(d)
            val samples=listOf(PatternExample(0,4,true));s.replaceExamplesWithUndo(samples);val undo=s.exampleUndo.size;s.replaceExamplesWithUndo(samples);check(s.exampleUndo.size==undo)
            val r=ConsolidationRule();s.experiment!!.calibration(r);s.test=s.experiment!!.holdout(r,null)
            s.replaceExamplesWithUndo(emptyList());s.undoExample();s.changeBlocks(RuleBlocks(true,listOf(RuleBlock(RuleMetric.BODY_PCT,RuleCompare.AT_LEAST,1.0))))
            check(s.examples==samples && s.blocks.blocks.isEmpty() && s.exampleUndo.size==undo)
        },
        "sample changes and undo invalidate old calibration" to {
            val s = ResearchWorkspaceState()
            val d = ResearchData(ResearchChecks.fixture(96), "fixture")
            s.install(d)
            val first = PatternExample(0, 4, true)
            val second = PatternExample(24, 28, false)
            s.addExample(4, 0)
            check(s.draft == SampleDraft(0, 4, true))
            s.replaceExamplesWithUndo(applySampleDraft(s.examples, requireNotNull(s.draft), d.split))
            check(s.examples == listOf(first))
            s.proposal = PatternResearch.propose(d, s.examples)
            s.confirmed = true
            s.calibration = PatternResearch.scan(d.candles, ConsolidationRule(), 0, d.split)
            s.trainReport = "old-report"
            s.replaceExamplesWithUndo(s.examples + second)
            check(s.examples == listOf(first, second))
            check(s.proposal == null && !s.confirmed && s.calibration == null && s.trainReport.isEmpty())
            s.replaceExamplesWithUndo(listOf(second))
            s.undoExample()
            check(s.examples == listOf(first, second))
            s.undoExample()
            check(s.examples == listOf(first))
            s.undoExample()
            check(s.examples.isEmpty())
            s.undoExample()
            check(s.examples.isEmpty())
        },
        "restore assignment is separate and dataset install clears history" to {
            val s = ResearchWorkspaceState()
            val d = ResearchData(ResearchChecks.fixture(96), "fixture")
            s.install(d)
            val saved = listOf(PatternExample(0, 4, true))
            s.examples = saved
            check(s.exampleUndo.isEmpty() && s.examples == saved)
            repeat(25) { s.replaceExamplesWithUndo(if (it % 2 == 0) emptyList() else saved) }
            check(s.exampleUndo.size == 20)
            s.install(d)
            check(s.examples.isEmpty() && s.exampleUndo.isEmpty() && s.draft == null)
        },
        "sample drafts cannot cross holdout or bypass busy guard" to {
            val s = ResearchWorkspaceState()
            val d = ResearchData(ResearchChecks.fixture(96), "fixture")
            s.install(d)
            s.addExample(d.split - 3, d.split - 1)
            check(s.draft == null)
            s.busy = true
            s.addExample(0, 4)
            check(s.draft == null)
            s.busy = false
            s.positive = false
            s.addExample(4, 0)
            check(s.draft == SampleDraft(0, 4, false))
        }
    )
}

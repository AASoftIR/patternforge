package ir.aasoft.patternforge
import kotlin.test.Test
class ResearchTest {
    @Test fun positiveNegative()=ResearchChecks.cases()[0].second()
    @Test fun confirmation()=ResearchChecks.cases()[1].second()
    @Test fun proposal()=ResearchChecks.cases()[2].second()
    @Test fun noFuture()=ResearchChecks.cases()[3].second()
    @Test fun holdoutAndSensitivity()=ResearchChecks.cases()[4].second()
    @Test fun noCrossSplit()=ResearchChecks.cases()[5].second()
    @Test fun gaps()=ResearchChecks.cases()[6].second()
    @Test fun costs()=ResearchChecks.cases()[7].second()
    @Test fun deterministic()=ResearchChecks.cases()[8].second()
    @Test fun invalidInput()=ResearchChecks.cases()[9].second()
    @Test fun audit()=ResearchChecks.cases()[10].second()
    @Test fun chartViewport()=ResearchChecks.cases()[11].second()
    @Test fun traderResearchCases(){ ResearchChecks.cases().drop(12).forEach { (name,test) -> try { test() } catch(e:Throwable){ throw AssertionError(name,e) } } }
    @Test fun actualAppCsvRoundtrip() { val fixture=ResearchChecks.fixture(); kotlin.test.assertEquals(fixture,CsvMarketData.parse(CsvMarketData.encode(fixture))) }
}

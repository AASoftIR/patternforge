package ir.aasoft.patternforge

import kotlin.test.Test

class ResearchWorkspaceStateTest {
    @Test fun workspaceStateRegression() {
        ResearchWorkspaceStateChecks.cases().forEach { (name, test) ->
            try { test() } catch (e: Throwable) { throw AssertionError(name, e) }
        }
    }
}

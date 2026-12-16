#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
p=composeApp/src/commonMain/kotlin/ir/aasoft/patternforge
t=composeApp/src/commonTest/kotlin/ir/aasoft/patternforge
out="$(mktemp -d)"; trap 'rm -rf "$out"' EXIT
kotlinc "$p/Candle.kt" "$p/CsvMarketDataParser.kt" "$p/ResearchImport.kt" "$p/ChartModel.kt" "$p/PatternResearch.kt" "$p/RuleBlocks.kt" "$p/TraderResearch.kt" "$p/ResearchStorage.kt" composeApp/src/jvmShared/kotlin/ir/aasoft/patternforge/AtomicResearchStorage.kt "$t/ResearchChecks.kt" tools/ResearchCli.kt composeApp/src/desktopTest/kotlin/ir/aasoft/patternforge/RecoveryChecks.kt -include-runtime -d "$out/research.jar"
java -jar "$out/research.jar" "$@"

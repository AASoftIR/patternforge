#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
p=composeApp/src/commonMain/kotlin/ir/aasoft/patternforge
t=composeApp/src/commonTest/kotlin/ir/aasoft/patternforge
out="$(mktemp -d)"; trap 'rm -rf "$out"' EXIT
kotlinc "$p/Candle.kt" "$p/CsvMarketDataParser.kt" "$p/ChartModel.kt" "$p/PatternResearch.kt" "$t/ResearchChecks.kt" tools/ResearchCli.kt -include-runtime -d "$out/research.jar"
java -jar "$out/research.jar" "$@"

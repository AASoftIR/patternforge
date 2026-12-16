## 0.11.1 — JVM setter hotfix

- Rename the sample-edit method to `replaceExamplesWithUndo` to avoid the JVM property setter collision on Android and desktop. Update all three call sites.
- Add workspace-state regression tests covering edit/undo, invalidation, restore assignment and dataset boundaries.
- Preserve all workflows, publishing destinations, package identity and research engine.

## 0.11.0 — Visual Research Workspace (source candidate)

- Draft samples before committing, adjust bounds and positive/negative labels, undo edits, use a marked candle or existing drawing as a sample.
- Tolerant H1 CSV user import with explicit row-quality receipts; strict snapshot decoding remains unchanged.
- Chart state across layout changes, cursor mapping, Escape, compact controls, rejection overlays, replay prefix only.
- Cancel import/download before committing; cache retains actual fetch timestamps.
- Native Arch optional AppImage packaging, no workflow destination changes.
- Shared JVM tests executed; full Compose compilation, installation and device profiling not verified.

## 0.9.2 — Windows packaging and storage diagnostics

- Independent MSI/EXE attempts with detailed logs and portable fallback; official releases remain strict.
- Platform-selective manual Serv00 builds; storage diagnostics without retries or deletion.

## 0.9.1 — Serv00 diagnostics and independent builds

- Validate HTTPS upload URL without silently appending to arbitrary paths.
- GET preflight, safe BuildHub API/request-ID diagnostics, explicit JSON acknowledgment.
- Upload binaries before checksums; no redirects or automatic POST retry.
- Android and desktop builds are independent; same existing two secrets.
- Preserve preview09 identity; no Kotlin feature changes.

## 0.9.0 — CI/Arch packaging hotfix

- Install SDK components through setup-android on every workflow, avoiding Windows Git Bash lookup of sdkmanager.bat.
- Publish only native Arch x86-64 packages for Linux; keep Windows and Android.
- Stage makepkg inputs with SHA-256 checksums; preserve Serv00 uploader and existing secrets.
- Application source, version, and preview application ID unchanged. Actual runner builds are not yet verified.

# 0.9.0 — Persistent Research Workspace (source candidate)

- Two-generation atomic project storage, immutable OHLCV and report snapshots, holdout recovery, per-symbol last workspace.
- Resumable cached Binance hourly pages, UTC date range, progress, data quality, selective cache cleanup.
- Long press crosshair, combined pan/zoom update, preserve drawing geometry at bounds, single-pass visible extrema, rejected candidate explanation.
- Phone-first Serv00 CI using existing URL/token. 32 standalone checks pass; full Compose/APK/desktop/CI not verified.

# PatternForge changelog

## 0.8.0 — Trader workspace (source candidate)

- Separate research data, samples, rule and report tabs; mobile chart view and chart-only mode; date dialog, event filters, navigation, evidence lines, selected-trade markers and optional display-only indicators.
- Fixed inspect-mode pan conflict, normal-tool switching out of sample mode, keyboard deletion of locked drawings and phase drawing preservation.
- Optional bracket exits with conservative stop-first behavior, gap execution, fee-aware position sizing, trade ledger and excursion statistics. Persian number entry.
- Shared engine verified with 18 checks and CSV round-trip; Compose compilation, device performance and CI not verified.

## 0.6.0 — Mobile-first chart and historical practice (source update)

- Compact drawing toolbar, tool picker, indicator dialog, collapsible history controls, reorganized phone navigation.
- Historical replay with private future candles, next-open simulated orders, allocation, fees/slippage, chart markers, journal and CSV export.
- Fractional pinch zoom accumulation, hidden-object selection fix, dataset-change interaction reset, scale-relative chart price floor, and skipped unused indicator computations.
- Manual CI testing workflow uploads development-signed Android and Linux x86-64 packages to a draft prerelease without GitHub artifact storage.
- Seven new engine/gesture tests passed independently; complete Gradle UI compilation and packages are unverified in this environment.


## 0.5.0 — Pro-style chart interaction and drawing layers

### Canvas interaction and tools

- Real right-hand price scale, live last-close marker, hovered price readout, UTC time labels inside the chart, an OHLC/volume/change information strip, and faint vertical chart grid lines.
- Four chart views: candles, OHLC bars, close-price line and filled area. The price series used by the backtest is unchanged when changing visual style.
- Mousewheel zoom anchored to the candle beneath the pointer; touch pan/pinch zoom remains available with the navigation tool. New older/newer and latest-candle navigation buttons.
- Desktop mouse-hover crosshair and focused chart keyboard shortcuts for drawing selection, undo/redo, delete and moving through the chart.
- Strong OHLC magnet mode snaps endpoints to actual open/high/low/close prices; body translation stays unsnapped to avoid distorting objects.
- Two more drawing tools: extendable ray and price range; range and measure overlays report price/percent/bar count/total volume/high-low.
- Drawing layers manager: select and jump to a drawing, hide/show or lock each object, duplicate or remove it. All objects can be temporarily locked or hidden; toolbar offers repeat-drawing mode.
- Chart style, active tool, magnet, layer-panel visibility and viewport are retained when switching between normal and fullscreen chart modes, instead of resetting the workspace.
- Undo **and** redo for drawing mutations, separate persisted per-object visibility and lock flags, and on-chart quick actions for selected drawings.
- Adaptive numeric display preserves Forex pip precision and small crypto prices instead of rounding everything to four decimals.

### Compatibility and performance

- Drawing persistence upgraded to `PATTERNFORGE_DRAWINGS_2`, while older saved V1 annotation files still load with visible/unlocked defaults.
- Visual drawing state remains independent from executable backtest strategy logic. Hidden/locked objects cannot be accidentally dragged from the canvas.
- Candle/indicator rendering remains viewport-bounded (320 visible bars), while the object tree uses a bounded lazy list and indicator computation remains off the UI thread.
- Preview Android app uses a separate `.preview05` application ID to allow install alongside older development-key builds.

### Still limited

- Professional third-point channels, per-annotation style editor, true replay engine, order book, live tick streaming and short/leverage accounting remain unimplemented.
- Visual testing on the user's actual Redmi A3, Windows GUI and all Linux desktop environments remains necessary.

## 0.4.0 — Fullscreen chart and research workbench

### Market charts and editing

- Desktop native fullscreen and immersive Android chart mode, including an in-workspace exit control.
- An actual UTC time axis, timestamp/OHLC/volume crosshair inspection, and new drawing tools: vertical date line, arrows, two-point parallel channel and percent/bar-count measurement.
- Grouped quick market symbol selector for major Forex pairs, crypto, metals, commodities, stocks and indices. The chart displays the *loaded dataset's* symbol separately from an edited search symbol to avoid mislabeling old prices while a new instrument is selected.
- Indicator toggles: SMA fast/slow, EMA 20, Bollinger 20/2, RSI 14 subpanel and volume histogram. Calculations stay off the UI thread; the Canvas still bounds work to the visible 320 candles.
- Convert horizontal lines, completed trendlines and price zones into different backtest rule types. Dates drawn as vertical lines can select the beginning/end of the active research window.

### Historical research

- Date presets (7/30/90/180/365 days), inclusive ISO-8601 UTC start/end input, zero-copy binary-search chart filtering; the active range is also used for backtests.
- Export the filtered OHLCV history through the platform-native file save dialog, including an ISO-8601 UTC date column alongside raw epoch timestamps; import remains compatible.
- Statistics screen with candle history pagination (50 per page), OHLCV and timestamps, return distribution, open-to-last return, highest/lowest prices, average volume, up/down candles, per-candle volatility, average candle range and close-to-close drawdown.
- Richer backtest summary: gross profit/loss, profit factor, net expectancy, mean trade return/duration, best/worst trade and win/loss streaks.
- Trendline breakouts cannot activate before both drawn anchors are known; this avoids replaying a hindsight-drawn trendline before it could exist. All signals continue to execute at the next bar's open.
- New automated tests for date filtering, statistics invariants, EMA/Bollinger values and trend/zone rule behavior.

### Limits

- No auto-orders, short/futures, market microstructure or live broker-grade Forex accounting. Historical availability depends on authorized providers and imported CSVs.
- The two-point channel has a fixed visual separation, not an independently draggable third handle. Professional object snapping, comparison charts and a full node graph remain future work.
- Android optimized preview installs under `.preview04` to avoid an in-place update failure when temporary development signing keys differ from the v0.3 builds.

## 0.3.1 — Crash fix for changing chart histories

- Fixed `Index 4240 out of bounds for length 240` when a chart displaying thousands of new candles temporarily reused a 240-candle SMA result from the previous market/history.
- Cached SMA results now carry their input-list identity and selected periods; the renderer ignores stale or incomplete series until the correct result is ready.
- Background SMA calculation clears its previous result on refresh, and shares the computed array when both SMA periods are equal.
- Added a regression test covering the exact 240-to-4,500 candle transition, changes of period, different data with identical length, and malformed series lengths.
- Increased Android versionCode to 4 so the update can be installed over version 0.3.0 when signing identity matches.
- Verification: Desktop compilation and **16 tests passed**; Android debug and minified preview APKs built and their v2 signatures verified; Linux `.deb`, portable `.tar.gz` and AppImage built. Real-device gesture/stability testing is still pending.

## 0.3.0 — Interactive chart workspace

### Added

- Persistent chart drawings: horizontal support/resistance, trend lines, price zones, Fibonacci levels, symmetrical risk/reward regions.
- Touch/mouse gesture editing: horizontal pan, two-finger pinch zoom, drag endpoint/body, select, delete, undo, reset viewport, chart OHLC inspection.
- Create a long-only next-bar price-level-breakout backtest rule from a selected horizontal line.
- Set equal stop-loss and take-profit percentages directly from a selected risk/reward drawing.
- Quick instrument and interval presets for market selection, retaining manual custom symbol entry.
- Network settings screen: system/direct/HTTP/SOCKS5 proxy modes, timeout, host/port, persisted local settings and connectivity test.
- Android `preview` build: production-style R8 code optimization with a **development** signature and a separate `ir.aasoft.patternforge.preview` package ID, so an existing install is untouched.
- Persian usage guide: `docs/CHART_CONTROLS_FA.md`.

### Performance and correctness

- Chart indicators are computed once per dataset/period off the UI thread, rather than rescanning moving-average windows during draw.
- One Canvas draws the current viewport (capped at 320 candles) and annotations, instead of building a composable node per candle.
- Drawing anchors use candle time/price; rendering locates times using binary search, and offscreen shapes are skipped.
- CSV parsing consumes the input sequence without materializing a redundant list of all lines.
- The backtest input check no longer allocates a complete `zipWithNext` pair list.
- Additional tests validate viewport boundaries, saved annotations, proxy settings, level-breakout execution and risk/target conversion.

### Verification

- `desktopTest`: **15 tests passed**.
- Desktop Compose/Kotlin compilation: **passed**.
- Android debug and optimized preview APKs: **built**; APK v2 signatures verified.
- Linux `jpackage` Debian installer, portable distribution and AppImage: **built** on x86-64 Linux.
- The full Windows, Arch, RPM and signed-release GitHub Actions pipelines still require actual CI runs after a repository and release secrets are configured.
- Hardware-specific Android responsiveness and chart touch accuracy still require tests on devices (especially low-memory Redmi A3).

### Trading model caveat

PatternForge remains an educational long-only spot simulator. The drawing tools are annotations unless explicitly converted. Do not interpret backtests as broker-accurate leveraged Forex, CFD, short-sale or futures performance.

## 0.7.0 — Research workspace candidate
- One example-to-consolidation-breakout workflow, chronological calibration/holdout and local overlap audit.
- Shared Kotlin engine and numeric CSV path verified; full Compose and packages remain unverified.

## 0.10.0 — research candidate
- Bounded typed rule blocks, reference revision, calibration-only comparison.
- OANDA Practice historical MID H1 adapter (live request untested), separate cache.
- Fixed spread and delayed hypothetical fills.
- Independent Serv00 and unpublished GitHub draft delivery, manifest validation and per-file summary.
- Full Compose build and device tests not verified.

## 0.10.1 — shared UI build hotfix

- Add missing `RuleBlockEditor` composable with validated draft editing, add/remove, AND/OR and Undo; respect locked research state.
- Give Arch a dedicated workflow job and compile/package inside Arch Linux; native Arch builds do not require Docker.
- Fail Windows immediately on Kotlin compilation errors instead of repeating installer tasks.
- Keep independent Serv00 and draft release publication and the existing Android preview identity.
- Full Compose/Android/Arch container build still requires CI verification.

## 0.11.2 — Research navigation and CircleCI
- Protect frozen example/rule edits and undo; ignore no-op edits; reset drawing/cursor history when installing a different dataset.
- Add ambiguous-exit filter, first/last event navigation, and quick sample access from focused chart. Sample navigation can return from holdout to training. The existing project format is retained; filter index 4 is newly accepted (older versions cannot read projects saved with that filter selected).
- Reuse past-only averages per candidate rather than allocating temporary lists for repeated metrics; cache filtered event positions.
- Add CircleCI native Arch, Android and Windows builds, independent draft and Serv00 delivery, plus failed-job diagnostics collector. GitHub Actions unchanged.

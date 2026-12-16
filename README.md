> **0.11.1 — JVM setter hotfix (source candidate):** see [hotfix verification](docs/VERIFICATION_0.11.1.txt). Base features from 0.11.0: see [راهنمای نسخه](docs/0.11.0_FA.md) and [JVM verification](docs/VERIFICATION_0.11.txt). Compose packaging and UI acceptance remain unverified.

<!-- 0.10.1 hotfix: see docs/0.10.1_Hotfix.md; previous feature guide: docs/0.10.0_FA.md. -->
<!-- 0.9.1 CI hotfix: see docs/SERV00_0.9.1.md. -->
# PatternForge / پترن‌فورج

> **0.9.0 — Persistent Research Workspace source candidate:** 32 standalone verification checks passed, including process termination, cached download interruption and deterministic report recovery. Full Compose build and installation not verified. [راهنمای ۰٫۹](docs/WORKSPACE_0.9_FA.md) · [verification](docs/VERIFICATION_0.9.txt). Older descriptions below are historical.

> **0.7.0 — Research Lab source candidate:** executable shared Kotlin engine verified; full Compose build and Android/desktop UI runtime NOT verified in this environment. See [راهنمای فارسی آزمایشگاه](docs/RESEARCH_WORKSPACE_FA.md) and [measured checks](docs/RESEARCH_VERIFICATION.txt). The older 0.6 status below is historical.
> **0.6.0 source update — not yet a verified full Compose/Android build.** Seven new replay and zoom tests passed using the existing 0.5 core classes and a local Kotlin compiler. Gradle/Android SDK and dependency access were unavailable. All package verification claims below refer to 0.5.0, not this update. Use the new manually triggered **Build Android and Linux testing release** workflow to compile, test and upload a draft prerelease without production signing secrets. See [Persian update guide](docs/UPDATE_0.6_FA.md).


**نسخه پژوهشی ۰.۵.۰ — Kotlin Multiplatform / Compose — فارسی به‌عنوان زبان اصلی**

A local-first trading strategy research application for Android, Windows and Linux. This is an **early working source implementation**, not the promised complete professional terminal yet. It does not trade real money or claim a strategy will be profitable.

## Already implemented in source

- Redesigned adaptive Persian RTL Compose interface: desktop sidebar, mobile bottom navigation, chart-first market dashboard, cleaner dark material surfaces and a matching app icon.
- **Interactive on-chart drawing editor**: pan, pinch zoom, crosshair, horizontal price lines, draggable trend lines, price zones, Fibonacci retracement, risk/reward regions, touch/mouse selection, endpoint and body dragging, delete and undo.
- **Fullscreen workstation**: native fullscreen desktop window and immersive chart view on Android, with exit control; dated UTC axis and OHLCV crosshair inspection.
- **Pro chart UX v0.5**: actual right-hand price scale with live/current-price labels, UTC date marks inside the chart, OHLC/volume/change HUD, and selectable candlestick/OHLC bar/line/area chart representations.
- **Precision controls**: cursor-anchored mousewheel zoom, mouse-hover crosshair, keyboard drawing shortcuts and older/newer/latest-candle navigation; chart price precision adapts to Forex, equities and tiny crypto prices.
- **Drawing workspace**: strong OHLC snapping for endpoints, stay-in-drawing mode, two-point ray and price-range tools, cumulative volume/high-low measurements, undo/redo and on-chart selected-object actions.
- **Object layers**: bounded lazy drawing list with select-and-jump, individual hide/show and lock/unlock states saved alongside annotations, object duplication and removal, plus temporary global hide/lock toggles. Old annotation files still load.
- Chart tool/style/magnet settings and viewport stay intact when moving between fullscreen and standard chart views; changing to a different candle dataset resets only the viewport to its newest candles.
- Additional drawings: vertical date lines, arrows, two-point channels and a percent/time measurement tool. Visual date lines can set the research start/end, and both trendlines and price zones can be converted into executable next-candle backtest rule templates.
- Overlay/panel switches: EMA 20, Bollinger Bands 20/2, RSI 14, volume histogram, existing SMA indicators. Long-history computations run off the UI thread and only the visible viewport is painted.
- Historical start/end inputs in ISO UTC plus 7/30/90/180/365-day presets; the chart and backtest use the same selected data window. A research/statistics screen shows OHLCV date rows with paging, price metrics, volatility and return distribution.
- Backtest statistics include profit factor, gross profit/loss, expectancy, average trade duration/return, streaks, and best/worst P&L.
- Export the selected historical range as CSV with both Unix timestamp and ISO UTC date using native desktop/Android file save dialogs.
- Drawings persist locally per loaded chart dataset. A selected horizontal line can generate a **real level-breakout strategy** backtested on the next candle's open, and a selected risk/reward drawing can set symmetric stop-loss/take-profit percentages (long-only spot model). Other drawings remain annotations and never silently execute trades.
- Predefined Forex, metals, crypto and stocks symbols selectable in the UI, with editable input and the existing authorized provider/CSV workflows.
- Market presets are grouped into Forex, crypto, metals/commodities, and stocks/indices; the chart clearly labels its loaded dataset even if the user changes the symbol field before downloading new data.
- Common connection settings page with system/direct/HTTP/SOCKS5 proxy modes, host/port/timeout, local persistence and an explicit API connectivity check; applies to market-data and AI requests. Proxy authentication is not yet supported.
- Deterministic local synthetic demonstration data, prominently labeled as simulated.
- Real public historical crypto spot candles from Binance's market-data endpoint, subject to provider access and terms.
- Twelve Data connector for authorized multi-market data using the user's own key.
- Selectable 1, 3, 6 and 12-month download windows (subject to API coverage and free-tier limits).
- Native file picker for CSV import on Android and desktop; local cache storage.
- Fail-closed CSV OHLC validation and duplicate timestamp checking.
- Five strategy templates: SMA crossover, RSI thresholds and chart-derived horizontal-level, trendline and price-zone breakouts; editable entry/exit and risk parameters.
- Long-only spot bar backtest: next-bar market order execution, commissions, slippage, allocation, SL/TP, conservative intrabar ordering, equity curve, drawdown, win rate and trade ledger.
- Context-grounded AI educational explanation through user-configured Groq/OpenRouter/NVIDIA APIs, with provider fallback; includes strategy parameters and aggregate backtest metrics, but no automatic trading.
- Linear-time rolling SMA/RSI backtesting, indicator precomputation off the UI thread, Canvas-only chart rendering limited to 320 visible candles, bounded equity-chart downsampling preserving extrema, bounded cadence detection, and file I/O off the UI thread.
- Crash prevention on dataset changes: SMA arrays are used only when their exact candle history and indicator periods match the current chart. This fixes the reported `Index 4240 out of bounds for length 240` error from v0.3.0.
- Unit tests for parsing, strategy determinism, chart viewport/persistence, backwards-compatible drawing flags, anchored zoom, OHLC snapping, precision, range measurements, drawn-level breakout, proxy settings, indicator equivalence, 50,000-candle input and chart sample preservation.
- GitHub Actions workflows for Arch/EndeavourOS (.pkg.tar.zst), Windows (.msi/.exe), and signed Android APK.
- Android **optimized preview build** (`assemblePreview`): R8 minification, non-debuggable and development-key-signed for local performance comparison. Version 0.5 uses `ir.aasoft.patternforge.preview05` to coexist with earlier preview builds and preserve their local data. It is **not** a production-signed APK.

Older UI illustrations: [0.3 desktop chart tools](docs/PatternForge_v0.3_Desktop_Preview.svg) and [0.3 mobile chart tools](docs/PatternForge_v0.3_Mobile_Preview.svg). They predate the new 0.5 controls and are **not runtime screenshots**. See the [updated Persian chart and proxy controls guide](docs/CHART_CONTROLS_FA.md).

## Not yet implemented or not guaranteed

- Full TradingView-level drawing suite, visual node-graph builder, editable chart-pattern-to-rule compiler, strategy portfolio, shorting/futures/options models.
- Brokerage-specific forex bid/ask, rollover/swap and leverage accounting. **Forex CSV can be imported but is currently simulated with a long-only spot pricing model; this limitation is displayed in-app.**
- Historical full coverage of every popular market (providers and licensing vary), provider rights detection, and advanced out-of-sample studies.
- Production UI benchmarking, real-device Android smoke install, Windows build/installer verification, RPM packaging verification, native Arch `makepkg` verification, and stable GitHub publishing.
- A full TradingView-equivalent indicator catalog, configurable per-object styles, a true three-point channel, multi-chart layouts and professional tick-data/order-book plotting.
- Per-symbol drawing workspaces and cloud sync; drawings currently belong to the locally loaded dataset, and are cleared when it is replaced.
- Automatic real-money trading. Not planned for this research application.

## Prerequisites

- JDK 17+
- Gradle 8.14.3 (CI installs it using `gradle/actions/setup-gradle`; the source archive does not currently include a Gradle wrapper JAR)
- Android SDK 35 for APK compilation; development Android Studio or IntelliJ IDEA recommended.
- Internet for Gradle dependency installation and live market/AI APIs.

## Commands

```bash
# Desktop Linux (or Windows)
gradle :composeApp:run

# Desktop tests
gradle :composeApp:desktopTest

# Android debug APK
gradle :composeApp:assembleDebug

# Optimized Android preview APK (test key; use for phone performance testing)
gradle :composeApp:assemblePreview

# Arch / EndeavourOS native package (native Arch, or Linux host with Docker)
bash scripts/build-arch.sh

# Windows installers (on Windows)
gradle :composeApp:packageMsi :composeApp:packageExe

# Android release needs PF_KEYSTORE_PATH, PF_KEYSTORE_PASSWORD,
# PF_KEY_ALIAS and PF_KEY_PASSWORD configured in build environment
gradle :composeApp:assembleRelease
```

## Linux compatibility and distribution

Linux distribution is now limited to Arch Linux and EndeavourOS x86-64. Both Compose desktop compilation and `makepkg` run inside Arch Linux (native Arch locally or an Arch container on a GitHub-hosted Linux Docker host). Ubuntu is only the host in CI, not the desktop build environment. No DEB, RPM, AppImage or standalone tarball is published. Android and Windows targets are unchanged.

Install the generated package with:

```bash
sudo pacman -U ./patternforge-bin-0.11.1-1-x86_64.pkg.tar.zst
patternforge
```

The package bundles the desktop Java runtime. A real Arch/EndeavourOS installation and graphical run still need verification. Older release records below are historical.

### Accepted CSV schema

```csv
timestamp,open,high,low,close,volume
1700000000000,100,105,99,103,120
1700003600000,103,106,100,101,145
1700007200000,101,104,98,102,110
```

The time column accepts UNIX seconds/milliseconds or ISO UTC timestamps. Every OHLC bar must be valid and timestamps unique. Imported user data must be legally available to them. The app can work offline once a dataset is cached.

### Market-data responsibilities

- Do not scrape TradingView or redistribute proprietary market data.
- The Binance Vision archive's data terms are noncommercial by default. Using an exchange API does not make commercial redistribution automatically permissible. Review source and account terms for your intended distribution.
- Twelve Data historical coverage and depth are plan-dependent.
- No forex/CFD/futures/option result should be presented as realistic until its instrument-specific spread, margin, contract and cashflow behavior is implemented.

## GitHub CI and Releases

1. Create a repository (suggested `AASoftIR/patternforge`) and upload this project into its root. This archive does **not** create the repository automatically.
2. Enable GitHub Actions and check the `Verify Kotlin apps` workflow.
3. Configure repository secrets: `PF_ANDROID_KEYSTORE_B64`, `PF_KEYSTORE_PASSWORD`, `PF_KEY_ALIAS`, `PF_KEY_PASSWORD`. Keep the keystore backed up for future update compatibility.
4. Create an environment named `production-release` with required reviewers before the first public release.
5. Tag the validated version `v0.11.1` and push the tag. The release workflow builds each OS package and uploads directly to a **draft GitHub Release**. Each successful platform is uploaded independently to Serv00 and a separate unpublished GitHub draft with SHA-256. Manual review is required to publish a draft.
6. First production CI runs may expose dependency compatibility or platform packaging issues, which must be fixed before claiming that release builds pass.

Release workflow deliberately **does not** call `actions/upload-artifact` to avoid the storage quota problem reported in earlier projects. Production-quality CI should eventually add installer smoke tests, hash manifests, SBOM and version synchronization checks.

## Security and data handling

- AI/provider API keys are user-supplied and in-memory only in this alpha; they are **not persisted** to disk.
- Proxy host, port, mode and timeout are saved locally in `network-settings.txt`; no proxy credentials are stored. For a phone, `127.0.0.1` means the phone itself. Using a proxy running on the computer requires its LAN address and permission to accept LAN clients.
- The question, strategy settings and aggregate report metrics are sent to the selected external AI provider; full price history is not sent.
- No market account login, order-execution or withdrawal permissions are requested.
- Data is cached in Android app-private storage or `~/.patternforge/` on desktop.
- All external provider calls use HTTPS. No private user data is needed for synthetic or CSV backtests.

## License and status

Original project source prepared for AASoftIR; explicit redistribution license has not been chosen. Third-party packages retain their own licenses. Historical financial data rights belong to their providers.

## Locally verified build results

Using Gradle 8.14.3, Amazon Corretto JDK 17.0.21 and Android SDK platform/build-tools 35 on x86-64 Linux:

| Task | Verified status |
|---|---|
| `:composeApp:compileKotlinDesktop` | **Passed in v0.5.0** |
| `:composeApp:desktopTest` | **Passed in v0.5.0** (25 tests; 0 failures, including new drawing/precision/zoom tests) |
| `:composeApp:assembleDebug` | **Passed in v0.5.0** (Android debug APK generated with development signing) |
| `:composeApp:assemblePreview` | **Passed in v0.5.0** (R8-minified nondebuggable APK, `.preview05` package ID, development signing) |
| `:composeApp:packageDeb` | **Passed in v0.5.0** (x86-64 Debian installer) |
| `:composeApp:createDistributable` | **Passed in v0.5.0** (bundled desktop JRE) |
| `scripts/package-linux-portable.sh` | **Passed in v0.5.0**, including repeat builds without nested/stale AppDir content |
| AppImage build via official `appimagetool` | **Passed in v0.5.0** (x86-64 AppImage generated; not GUI smoke-tested) |
| `:composeApp:packageRpm` | Not run locally; CI needs RPM tools |
| `:composeApp:packageMsi / packageExe` | Not run; requires Windows runner |
| `:composeApp:assembleRelease` | Not run; owner signing secrets are needed |

These checks verify compilation, unit tests, and package creation—not on-device behavior, a production signing certificate, or external API availability. Until GitHub has a repository and signing secrets, no GitHub Release assets exist.

Development signing keys are generated per build environment. If Android reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE` while replacing the same app ID across separate build environments, their test certificates differ. The new `preview06` ID can coexist with the old preview, avoiding its data removal. Back up valuable local datasets before uninstalling any previous build; production releases must use the *same* owner-controlled keystore across updates.


### CircleCI (0.11.2)
See [CircleCI delivery and diagnostics](docs/CIRCLECI_0.11.2.md). Use `aasoft-delivery`; `delivery=false` disables remote writes from CircleCI for a test run. Existing GitHub Actions are unchanged.

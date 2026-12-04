# PatternForge: Architecture and delivery roadmap

## Design principles

The application is a **local-first research terminal**, not a broker. One Kotlin Multiplatform module shares parsing, indicators, strategy execution, HTTP market feeds, and a Persian Compose interface between Android and desktop. Desktop outputs use `jpackage` on Linux/Windows. The only platform-specific code is startup and file access.

```
Provider HTTP / User CSV
          |
          v
     Candle validation ----> Data-quality warnings
          |
          v
   Shared strategy engine --> Equity, trade ledger, metrics
          |
          v
    Persian Compose UI ----> Optional user-keyed AI explanation
```

## Implemented in 0.3 source

| Capability | Implementation | Constraint |
|---|---|---|
| Markets | Binance spot, Twelve Data, manual CSV | Depends on authorized endpoint and coverage |
| Historical intervals | 1/3/6/12 month selection | API page and free-tier depth may truncate |
| Strategies | SMA crossover, RSI reversion, horizontal-level breakout from chart | Long-only spot, one position, single instrument |
| Testing | Close-of-previous-bar signal, next-open fill | OHLC intrabar ordering is unknown |
| Risk | Fees, slippage, allocation, fixed stop/take-profit | No financing, spreads, dividends, or leverage |
| UX | Adaptive Persian RTL, desktop/mobile chart toolbar, pan/pinch, candle zoom, drawing selection and dragging, horizontal/trend/zone/Fibonacci/risk-reward tools, undo/delete, saved annotations | No compositional rule graph or full drawing toolkit yet |
| Network | System/direct/HTTP/SOCKS5 modes, timeout, connectivity test, saved non-secret settings | No proxy authentication or per-provider traffic routing |
| Performance | O(n) SMA/RSI series off the main thread, max 320 rendered candles, bounded equity chart, background disk I/O | Still needs Redmi A3 benchmarks and large CSV streaming |
| AI | Groq, OpenRouter, NVIDIA user-keyed requests | Educational text only; provider free tiers fluctuate |
| Releases | GH Actions draft/promote, APK signing, AppImage, Arch package, portable tar, DEB/RPM, Windows installers | Requires repository, signing secrets and CI success |

## Backtest conventions

- No lookahead: signals at close of bar `t-1` can fill no earlier than open of `t`.
- Costs: an adverse configurable slippage rate applies on buy/sell; commissions apply to both legs.
- Trade sizing: percentage of available cash; no borrowed capital or shorting.
- Bar stops: stop-loss has conservative priority when both stop and target lie inside one OHLC candle. Downward open gaps can worsen the stop fill.
- Unclosed positions are marked to the last close and surfaced explicitly.
- Data anomalies are rejected or flagged; missing holidays/weekends cannot be inferred reliably from a generic time series.
- The model is intentionally **not** suitable for interpreting leveraged forex or futures performance; it lacks bid/ask, financing, contract sizes, margin, liquidations and market-hours modeling.

## Historical data strategy

1. User picks symbol, interval and period.
2. Prefer the official/provider-authorized HTTP candle API; paginate chronological results where supported.
3. Normalize timestamps to UTC milliseconds and prices to validated OHLCV candles; reject duplicate timestamps.
4. Cache locally; allow manual CSV import when access is restricted, incomplete, or rate-limited.
5. Show actual provider/source labels; never relabel synthetic data as historical.
6. Before distributing a public/commercial edition, get explicit clearance for data redistribution, retention and terms of each integration.

Do **not** scrape websites or bypass trading-platform restrictions. Free-tier API plans are subject to changing depth, credits, asset coverage and use rights.

## Planned development milestones

### 0.2 — Implemented locally; release quality gate still open

- First complete CI pass on Linux/Windows/Android; publish internal prerelease only after signed APK verification and installation smoke tests.
- Desktop unit tests, Android debug build, Debian package and AppImage generation passed in the authoring environment; Windows/Arch/RPM release jobs still need GitHub runners.
- Reproducible Gradle wrapper, build cache checks, pinned toolchains and dependency-update policy.
- Historical provider retry/backoff with quota visibility, provenance and timestamp freshness checks.
- Persist user-created strategies locally with migration and import/export.

### 0.3 — Interactive chart drawing groundwork (implemented locally)

- Seven modes/tools plus pan: chart handles, undo/delete, persistence, viewport gestures and zoom buttons.
- Convert a selected horizontal annotation into an explicit level-breakout rule, or a risk/reward drawing into equal stop/take-profit percentages; other annotations never silently affect backtests.
- User-selectable HTTP/SOCKS5 proxy and connection check shared between market and AI calls.
- Mobile memory/FPS and touch-gesture validation are still pending on physical hardware.

### 0.4 — Visual strategy composer

- User-created composable conditions (`AND`, `OR`, comparison/crossover) with validation and a native visual rule canvas.
- Multi-indicator overlays, precise drawing snapping, reusable patterns and multi-chart workspaces.
- Explicit long/short, signal priority and exit rules for instruments whose microstructure is supported.

### 0.5 — Research-grade backtesting

- Bid/ask, spread, market sessions, corporate actions, realistic volume/lot sizes, margin/contract models per asset class.
- Walk-forward and out-of-sample splits, robustness/Monte Carlo tests, parameter sweeps, per-trade audit trail.
- Charts/reports export and data revision tracking.

### 1.0 — Release hardening

- Provider licensing review; security/privacy review and signing-key rotation plan.
- Accessibility, Persian typography/font rendering, high-density desktop layouts, Android device-matrix tests.
- Cross-platform installation smoke tests, SBOM, hashes, integrity checks and documented update policy.

## Acceptance criteria before claiming 1.0

1. Linux and Windows installer smoke tests succeed on clean VMs; Android APK signature and installation verified on device/emulator.
2. Financial engine reconciles against a trusted reference on synthetic edge cases, out-of-sample data, and cross-platform identical fixtures.
3. Data ingestion handles missing/out-of-order/duplicate/wrong-tz observations deterministically, with source provenance.
4. No proprietary historical data redistribution or unapproved scraping.
5. The Persian RTL UI can actually build/edit/save a custom strategy visually and produce reproducible backtest reports.

This document distinguishes implemented source from design targets; the 0.3 source still requires complete build/device verification and is **not** an already published production release.

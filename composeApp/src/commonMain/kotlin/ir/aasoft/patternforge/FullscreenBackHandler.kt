package ir.aasoft.patternforge

import androidx.compose.runtime.Composable

/** System back should leave the chart, not close the whole Android activity. */
@Composable
internal expect fun FullscreenBackHandler(enabled: Boolean, onBack: () -> Unit)

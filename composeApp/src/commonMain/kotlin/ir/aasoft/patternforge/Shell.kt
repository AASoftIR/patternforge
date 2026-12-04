package ir.aasoft.patternforge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal object Palette {
    val bg = Color(0xFF091019)
    val panel = Color(0xFF121D29)
    val panelRaised = Color(0xFF192736)
    val border = Color(0xFF29384B)
    val green = Color(0xFF57E8AD)
    val red = Color(0xFFFF7186)
    val text = Color(0xFFF0F6FC)
    val dim = Color(0xFF99A9BB)
    val blue = Color(0xFF8EBBFF)
}

@Composable
internal fun PatternForgeShell(
    screen: Screen,
    busy: Boolean,
    message: String,
    navigate: (Screen) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.green, onPrimary = Palette.bg,
            background = Palette.bg, onBackground = Palette.text,
            surface = Palette.panel, onSurface = Palette.text,
            surfaceVariant = Palette.panelRaised, outline = Palette.border,
            secondary = Palette.blue, error = Palette.red,
        ),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Palette.bg)) {
                val expanded = maxWidth >= 880.dp
                if (screen == Screen.REPLAY) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
                } else if (expanded) {
                    Row(Modifier.fillMaxSize()) {
                        DesktopRail(screen, navigate)
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            WorkspaceHeader(screen, busy, expanded = true, navigate = navigate)
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                                content = {
                                    if (message.isNotBlank()) Notice(message)
                                    content()
                                    Spacer(Modifier.height(18.dp))
                                },
                            )
                        }
                    }
                } else {
                    Scaffold(
                        containerColor = Palette.bg,
                        bottomBar = {
                            NavigationBar(containerColor = Palette.panel, tonalElevation = 0.dp) {
                                listOf(Screen.MARKETS, Screen.STRATEGY, Screen.RESULTS, Screen.ANALYTICS, Screen.REPLAY).forEach { item ->
                                    NavigationBarItem(
                                        selected = item == screen,
                                        onClick = { navigate(item) },
                                        icon = { Text(item.symbol, style = MaterialTheme.typography.titleMedium) },
                                        label = { Text(item.shortTitle, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = Palette.green,
                                            selectedTextColor = Palette.text,
                                            indicatorColor = Palette.panelRaised,
                                            unselectedIconColor = Palette.dim,
                                            unselectedTextColor = Palette.dim,
                                        ),
                                    )
                                }
                            }
                        },
                    ) { inset ->
                        Column(
                            Modifier.fillMaxSize().padding(inset).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            WorkspaceHeader(screen, busy, expanded = false, navigate = navigate)
                            if (message.isNotBlank()) Notice(message)
                            content()
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopRail(screen: Screen, navigate: (Screen) -> Unit) {
    Column(
        Modifier.width(224.dp).fillMaxHeight().background(Palette.panel)
            .border(width = 1.dp, color = Palette.border.copy(alpha = 0.55f))
            .padding(horizontal = 14.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Brand()
        Spacer(Modifier.height(25.dp))
        Text("فضای کار", color = Palette.dim, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp))
        Spacer(Modifier.height(3.dp))
        Screen.entries.forEach { item ->
            val selected = screen == item
            Row(
                Modifier.fillMaxWidth().background(if (selected) Palette.panelRaised else Color.Transparent, RoundedCornerShape(13.dp))
                    .clickable { navigate(item) }.padding(horizontal = 12.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(item.symbol, color = if (selected) Palette.green else Palette.dim, style = MaterialTheme.typography.titleMedium)
                Text(item.title, color = if (selected) Palette.text else Palette.dim, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
            }
        }
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.fillMaxWidth().background(Palette.bg.copy(alpha = 0.55f), RoundedCornerShape(14.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text("●  پژوهش محلی", color = Palette.green, style = MaterialTheme.typography.labelMedium)
            Text("بدون اتصال به حساب معاملاتی", color = Palette.dim, style = MaterialTheme.typography.bodySmall)
            Text("PATTERNFORGE  ·  0.6.0", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(40.dp).background(Palette.green, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Text("P", color = Palette.bg, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
        }
        Column {
            Text("پترن‌فورج", color = Palette.text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text("PATTERNFORGE", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun WorkspaceHeader(screen: Screen, busy: Boolean, expanded: Boolean, navigate: (Screen) -> Unit) {
    val modifier = if (expanded) Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp) else Modifier.fillMaxWidth()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        if (expanded) {
            Column {
                Text(screen.title, color = Palette.text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                Text("محیط تحلیل و آزمون استراتژی‌های معاملاتی", color = Palette.dim, style = MaterialTheme.typography.bodySmall)
            }
        } else Column(Modifier.weight(1f)) {
            Text(screen.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text("PATTERNFORGE", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
        }
        Surface(color = if (busy) Color(0xFF44371F) else Palette.panelRaised, shape = RoundedCornerShape(40.dp)) {
            Text(if (busy) "● در حال پردازش" else "● آزمایشی", color = if (busy) Color(0xFFFFCB72) else Palette.green,
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            var more by remember { mutableStateOf(false) }
            TextButton(onClick = { more = true }) { Text("⋯ بیشتر", color = Palette.green, style = MaterialTheme.typography.labelSmall) }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                listOf(Screen.RESEARCH, Screen.AI, Screen.NETWORK, Screen.ABOUT, Screen.MARKETS).forEach { item ->
                    DropdownMenuItem(text = { Text("${item.symbol} ${item.title}") }, onClick = { more = false; navigate(item) })
                }
            }
        }
    }
}

@Composable
private fun Notice(message: String) {
    Box(
        Modifier.fillMaxWidth().background(
            Brush.horizontalGradient(listOf(Palette.panelRaised, Palette.panel)), RoundedCornerShape(12.dp))
            .border(1.dp, Palette.border, RoundedCornerShape(12.dp)).padding(13.dp),
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = Palette.text)
    }
}

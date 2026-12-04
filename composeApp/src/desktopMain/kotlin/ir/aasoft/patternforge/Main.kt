package ir.aasoft.patternforge

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser

fun main() = application {
    val folder = File(System.getProperty("user.home"), ".patternforge")
    val cache = File(folder, "market-cache.csv")
    val chartFile = File(folder, "chart-drawings.txt")
    val networkFile = File(folder, "network-settings.txt")
    val researchLocks = File(folder, "research-locks-v1.txt")
    val desktopWindowState = rememberWindowState(size = DpSize(1180.dp, 780.dp))
    Window(
        onCloseRequest = ::exitApplication,
        title = "PatternForge | پترن‌فورج",
        icon = painterResource("patternforge.png"),
        state = desktopWindowState,
    ) {
        val uiScope = rememberCoroutineScope()
        PatternForgeApp(
            pickCsv = { callback ->
                val chooser = JFileChooser()
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    val selected = chooser.selectedFile
                    uiScope.launch {
                        val loaded = withContext(Dispatchers.IO) { runCatching { selected.readText() }.getOrNull() }
                        if (loaded != null) callback(loaded)
                    }
                }
            },
            loadCsv = { cache.takeIf { it.exists() }?.readText() },
            saveCsv = { contents -> folder.mkdirs(); cache.writeText(contents) },
            exportCsv = { contents ->
                val chooser = JFileChooser().apply { selectedFile = File("patternforge-history.csv") }
                if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                    val selected = chooser.selectedFile
                    uiScope.launch { withContext(Dispatchers.IO) { selected.writeText(contents) } }
                }
            },
            loadDrawings = { chartFile.takeIf { it.exists() }?.readText() },
            saveDrawings = { contents -> folder.mkdirs(); chartFile.writeText(contents) },
            loadNetwork = { networkFile.takeIf { it.exists() }?.readText() },
            saveNetwork = { contents -> folder.mkdirs(); networkFile.writeText(contents) },
            loadResearchLocks = { researchLocks.takeIf { it.exists() }?.readText().orEmpty() },
            appendResearchLock = { line -> researchLocks.parentFile?.mkdirs(); researchLocks.appendText(line + "\n") },
            nowMillis = { System.currentTimeMillis() },
            onFullscreenChanged = { active ->
                desktopWindowState.placement = if (active) WindowPlacement.Fullscreen else WindowPlacement.Floating
            },
        )
    }
}

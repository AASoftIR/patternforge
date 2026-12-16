package ir.aasoft.patternforge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var fileConsumer: ((String) -> Unit)? = null
    private var pendingExport: String? = null

    private val csvExporter = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val contents = pendingExport
        pendingExport = null
        if (uri != null && contents != null) {
            ioScope.launch {
                runCatching { contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(contents) } }
            }
        }
    }

    private val csvPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val callback = fileConsumer
        fileConsumer = null
        if (uri != null && callback != null) {
            ioScope.launch {
                val data = try {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } catch (_: Exception) { null }
                if (data != null) withContext(Dispatchers.Main) { callback(data) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cache = File(filesDir, "market-cache.csv")
        val chartFile = File(filesDir, "chart-drawings.txt")
        val networkFile = File(filesDir, "network-settings.txt")
    val researchLocks = File(filesDir, "research-locks-v1.txt")
        val researchStore = AtomicResearchStorage(File(filesDir,"research-v1"))
        setContent {
            PatternForgeApp(
                pickCsv = { callback -> fileConsumer = callback; csvPicker.launch(arrayOf("*/*")) },
                loadCsv = { cache.takeIf { it.exists() }?.readText() },
                saveCsv = { data -> atomicText(cache,data) },
                exportCsv = { data -> pendingExport = data; csvExporter.launch("patternforge-history.csv") },
                loadDrawings = { chartFile.takeIf { it.exists() }?.readText() },
                saveDrawings = { data -> atomicText(chartFile,data) },
                loadNetwork = { networkFile.takeIf { it.exists() }?.readText() },
                saveNetwork = { data -> atomicText(networkFile,data) },
                loadResearchLocks = { researchStore.read("audit") ?: researchLocks.takeIf { it.exists() }?.readText().orEmpty() },
            appendResearchLock = { line -> val old = researchStore.read("audit") ?: researchLocks.takeIf { it.exists() }?.readText().orEmpty(); researchStore.write("audit",old.trimEnd()+"\n"+line+"\n") },
            researchStorage = researchStore,
            nowMillis = { System.currentTimeMillis() },
                onFullscreenChanged = { active ->
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    if (active) {
                        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                    } else controller.show(WindowInsetsCompat.Type.systemBars())
                },
            )
        }
    }

    override fun onDestroy() {
        ioScope.cancel()
        super.onDestroy()
    }
}

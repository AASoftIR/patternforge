package ir.aasoft.patternforge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Edits the bounded rule AST. Invalid draft values never enter the research state. */
@Composable
internal fun RuleBlockEditor(
    value: RuleBlocks,
    editable: Boolean,
    onChange: (RuleBlocks) -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit
) {
    var editing by remember(editable) { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text("شروط تکمیلی قانون", style = MaterialTheme.typography.titleMedium)
        Text("شکست سقف شرط پایه است. این بلوک‌ها روی کندل تأیید بررسی می‌شوند؛ میانگین‌ها فقط از کندل‌های قبلی هستند.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !value.any, onClick = { if (value.any) onChange(value.copy(any = false)) }, label = { Text("همه (AND)") }, enabled = editable)
            FilterChip(selected = value.any, onClick = { if (!value.any) onChange(value.copy(any = true)) }, label = { Text("یکی (OR)") }, enabled = editable)
        }
        if (value.blocks.isEmpty()) Text("شرط تکمیلی تعریف نشده است.", style = MaterialTheme.typography.bodySmall)
        value.blocks.forEachIndexed { index, block ->
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${index + 1}. ${block.metric.label}", style = MaterialTheme.typography.titleSmall)
                    Text("${block.compare.label} ${block.value} ${block.metric.unit}")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { editing = index }, enabled = editable) { Text("ویرایش") }
                        TextButton(onClick = { onChange(value.copy(blocks = value.blocks.filterIndexed { i, _ -> i != index })) }, enabled = editable) { Text("حذف") }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { editing = -1 }, enabled = editable && value.blocks.size < 8) { Text("+ شرط جدید") }
            TextButton(onClick = onUndo, enabled = editable && canUndo) { Text("بازگشت") }
            Text("${value.blocks.size}/8", style = MaterialTheme.typography.labelSmall)
        }
        if (!editable) Text("ویرایش در حالت قفل یا اجرای پژوهش غیرفعال است.", style = MaterialTheme.typography.bodySmall)
    }
    val index = editing
    if (editable && index != null && (index == -1 || index in value.blocks.indices)) {
        val original = value.blocks.getOrNull(index)
        var metric by remember(index, original) { mutableStateOf(original?.metric ?: RuleMetric.BODY_PCT) }
        var comparison by remember(index, original) { mutableStateOf(original?.compare ?: RuleCompare.AT_LEAST) }
        var raw by remember(index, original) { mutableStateOf(original?.value?.toString() ?: "1.0") }
        var expanded by remember(index, original) { mutableStateOf(false) }
        val candidate = normalizeResearchNumber(raw).toDoubleOrNull()?.let { RuleBlock(metric, comparison, it) }?.takeIf { it.valid() }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (index == -1) "شرط جدید" else "ویرایش شرط") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("معیار")
                    Box {
                        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(metric.label) }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            RuleMetric.entries.forEach { option ->
                                DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                    metric = option
                                    expanded = false
                                })
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RuleCompare.entries.forEach { option ->
                            FilterChip(selected = comparison == option, onClick = { comparison = option }, label = { Text(option.label) })
                        }
                    }
                    OutlinedTextField(value = raw, onValueChange = { raw = it.take(40) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("آستانه (${metric.unit})") }, singleLine = true, isError = candidate == null,
                        supportingText = { Text("بازه مجاز: ${metric.min} تا ${metric.max}") })
                    if (candidate == null) Text("یک عدد معتبر در محدودهٔ معیار وارد کنید.", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(enabled = candidate != null && (index != -1 || value.blocks.size < 8), onClick = {
                    val block = candidate ?: return@Button
                    val updated = if (index == -1) value.blocks + block else value.blocks.mapIndexed { i, old -> if (i == index) block else old }
                    val next = value.copy(blocks = updated)
                    if (next.valid()) {
                        if (next != value) onChange(next)
                        editing = null
                    }
                }) { Text("ثبت شرط") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("لغو") } }
        )
    }
}

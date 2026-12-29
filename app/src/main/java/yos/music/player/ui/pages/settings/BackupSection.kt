package yos.music.player.ui.pages.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import yos.music.player.R
import yos.music.player.data.libraries.BackupManager
import yos.music.player.ui.widgets.basic.RoundColumn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun toast(message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { destination ->
        if (destination == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val saved = runCatching {
                val bytes = BackupManager.export().toByteArray()
                context.contentResolver.openOutputStream(destination, "wt")?.use { it.write(bytes) }
                    ?: error("openOutputStream returned null")
            }.isSuccess
            withContext(Dispatchers.Main) {
                toast(if (saved) R.string.settings_backup_export_done else R.string.settings_backup_export_failed)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val restored = runCatching {
                val text = context.contentResolver.openInputStream(source)
                    ?.bufferedReader()?.use { it.readText() }
                    ?: error("openInputStream returned null")
                BackupManager.restore(text) { cover ->
                    runCatching {
                        context.contentResolver.openInputStream(Uri.parse(cover))?.use { true } ?: false
                    }.getOrDefault(false)
                }
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                toast(if (restored) R.string.settings_backup_import_done else R.string.settings_backup_import_failed)
            }
        }
    }

    RoundColumn {
        LabelItem(
            title = stringResource(id = R.string.settings_backup_export),
            superLink = true
        ) {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            exportLauncher.launch("music_backup_$timestamp.json")
        }
        Divider()
        LabelItem(
            title = stringResource(id = R.string.settings_backup_import),
            superLink = true
        ) {
            importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
    }
}

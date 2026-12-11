package do_.eki.yo.kisspressure

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Scaffold { padding ->
                    SettingsScreen(Modifier.padding(padding))
                }
            }
        }
    }
}

private data class InstalledApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap,
    val todayMs: Long,
)

private data class PermissionState(
    val usage: Boolean,
    val overlay: Boolean,
    val notifications: Boolean,
    val ankiInstalled: Boolean,
    val anki: Boolean,
) {
    val ready get() = usage && overlay

    companion object {
        fun read(c: Context) =
            PermissionState(
                usage = Permissions.hasUsageAccess(c),
                overlay = Permissions.hasOverlay(c),
                notifications = Permissions.hasNotifications(c),
                ankiInstalled = AnkiStats.isInstalled(c),
                anki = AnkiStats.hasPermission(c),
            )
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    var perms by remember { mutableStateOf(PermissionState.read(context)) }
    var enabled by remember { mutableStateOf(prefs.enabled) }
    var targets by remember { mutableStateOf(prefs.targets) }
    var query by remember { mutableStateOf("") }
    // 画面に戻ってくるたびに増やして、権限・使用時間・Anki を読み直す
    var resumes by remember { mutableIntStateOf(0) }

    LifecycleResumeEffect(Unit) {
        perms = PermissionState.read(context)
        resumes++
        onPauseOrDispose {}
    }

    val requestPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            perms = PermissionState.read(context)
            resumes++
        }

    val anki by produceState<AnkiResult?>(null, resumes) {
        value = withContext(Dispatchers.IO) { AnkiStats.studiedToday(context) }
    }
    val apps by produceState<List<InstalledApp>?>(null, resumes, perms.usage) {
        value = withContext(Dispatchers.IO) { loadApps(context, perms.usage) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Anki プレッシャー", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("権限", fontWeight = FontWeight.Bold)
                    PermissionRow("使用状況へのアクセス（必須）", perms.usage) {
                        context.startActivity(Permissions.usageAccessSettings())
                    }
                    PermissionRow("他のアプリの上に重ねて表示（必須）", perms.overlay) {
                        context.startActivity(Permissions.overlaySettings(context))
                    }
                    if (perms.ankiInstalled) {
                        PermissionRow("AnkiDroid のデータを読む", perms.anki) {
                            requestPermission.launch(AnkiStats.PERMISSION)
                        }
                    } else {
                        Text("⚠️ AnkiDroid が見つかりません。インストールしてください。")
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        PermissionRow("通知（常駐表示用）", perms.notifications) {
                            requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("プレッシャー表示", fontWeight = FontWeight.Bold)
                        Text(
                            when (val a = anki) {
                                null -> "今日の Anki：確認中…"
                                is AnkiResult.Studied -> "今日の Anki：${a.cards}枚"
                                AnkiResult.NotInstalled -> "AnkiDroid 未インストール"
                                AnkiResult.NoPermission -> "AnkiDroid へのアクセスが未許可"
                                is AnkiResult.Failed -> "Anki 読み取りエラー：${a.message}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = enabled,
                        enabled = perms.ready || enabled,
                        onCheckedChange = {
                            enabled = it
                            prefs.enabled = it
                            if (it) PressureService.start(context) else PressureService.stop(context)
                        },
                    )
                }
            }
        }

        item {
            Text("対象アプリ（${targets.size}個選択中）", fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("アプリを検索") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val list = apps
        if (list == null) {
            item { Text("読み込み中…") }
        } else {
            val filtered =
                list
                    .filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
                    // 選択済み → 今日よく使っている順
                    .sortedWith(compareBy<InstalledApp>({ it.packageName !in targets }, { -it.todayMs }, { it.label }))
            items(filtered, key = { it.packageName }) { app ->
                AppRow(app, checked = app.packageName in targets) { checked ->
                    targets = if (checked) targets + app.packageName else targets - app.packageName
                    prefs.targets = targets
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onRequest: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (granted) "✅" else "❌")
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f))
        if (!granted) Button(onClick = onRequest) { Text("許可") }
    }
}

@Composable
private fun AppRow(
    app: InstalledApp,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(app.icon, contentDescription = null, modifier = Modifier.size(36.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label)
            if (app.todayMs > 0) {
                Text("今日 ${formatDuration(app.todayMs)}", style = MaterialTheme.typography.bodySmall)
            }
        }
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun loadApps(
    context: Context,
    withUsage: Boolean,
): List<InstalledApp> {
    val pm = context.packageManager
    val tracker = if (withUsage) ScreenTimeTracker(context).also { it.refresh() } else null
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val iconPx = (36 * context.resources.displayMetrics.density).toInt()
    return pm
        .queryIntentActivities(launcher, 0)
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filter { it.packageName != context.packageName && it.packageName != AnkiStats.PACKAGE }
        .map {
            InstalledApp(
                packageName = it.packageName,
                label = pm.getApplicationLabel(it).toString(),
                icon = pm.getApplicationIcon(it).toBitmap(iconPx, iconPx).asImageBitmap(),
                todayMs = tracker?.usageOf(it.packageName) ?: 0L,
            )
        }
}

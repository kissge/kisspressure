package do_.eki.yo.kisspressure

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 1秒ごとに前面アプリを確認し、対象アプリならオーバーレイを出し続ける常駐サービス。
 */
class PressureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var prefs: Prefs
    private lateinit var tracker: ScreenTimeTracker
    private lateinit var overlay: Overlay
    private var loop: Job? = null

    private var anki: AnkiResult? = null
    private var ankiFetchedAt = 0L
    private var ankiJob: Job? = null
    private var lastForeground: String? = null
    private val labels = HashMap<String, String>()

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        tracker = ScreenTimeTracker(this)
        overlay = Overlay(this)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
        if (loop == null) {
            loop =
                scope.launch {
                    while (isActive) {
                        tick()
                        delay(TICK_MS)
                    }
                }
        }
        return START_STICKY
    }

    private fun tick() {
        if (!Permissions.hasUsageAccess(this)) {
            overlay.hide()
            return
        }
        val now = System.currentTimeMillis()
        tracker.refresh(now)
        val fg = tracker.currentApp
        val entered = fg != lastForeground
        lastForeground = fg

        if (fg == null || fg !in prefs.targets) {
            overlay.hide()
            return
        }
        // 対象アプリに入った瞬間と、開いている間は1分ごとに Anki を読み直す
        if (entered || now - ankiFetchedAt > ANKI_REFRESH_MS) refreshAnki(now)
        overlay.show(labelOf(fg), tracker.usageOf(fg, now), anki)
    }

    private fun refreshAnki(now: Long) {
        if (ankiJob?.isActive == true) return
        ankiFetchedAt = now
        ankiJob =
            scope.launch {
                anki = withContext(Dispatchers.IO) { AnkiStats.studiedToday(this@PressureService) }
            }
    }

    private fun labelOf(pkg: String): String =
        labels.getOrPut(pkg) {
            try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                pkg
            }
        }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "監視中の表示", NotificationManager.IMPORTANCE_LOW),
        )
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return Notification
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Anki プレッシャー稼働中")
            .setContentText("対象アプリを開くと今日の使用時間と Anki の枚数を表示します")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        overlay.hide()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "pressure"
        private const val NOTIFICATION_ID = 1
        private const val TICK_MS = 1000L
        private const val ANKI_REFRESH_MS = 60_000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, PressureService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PressureService::class.java))
        }
    }
}

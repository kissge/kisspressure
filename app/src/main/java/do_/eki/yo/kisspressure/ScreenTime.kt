package do_.eki.yo.kisspressure

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import java.util.Calendar

/** UsageEvents.Event の必要な部分だけ。単体テストで Android なしに組み立てられるようにしている。 */
data class AppEvent(
    val packageName: String?,
    val type: Int,
    val timestamp: Long,
    val className: String? = null,
)

/**
 * 前面アプリの切り替えイベントを順に流し込み、アプリごとの「今日の前面時間」を積み上げる。
 *
 * dayStart より前のイベントも流してよい（日付をまたいで開いていたアプリの開始点を知るため）。
 * 計上は dayStart 以降の分だけ。
 */
class ScreenTimeAccumulator(
    private val dayStart: Long,
) {
    private val totals = HashMap<String, Long>()

    /** いま前面にあるアプリ。画面オフ・ロック中は null。 */
    var current: String? = null
        private set
    private var currentSince = 0L

    // current の中で RESUMED 状態のアクティビティ。アプリ内の画面遷移は
    // PAUSED(A) → RESUMED(B) の順とは限らないので、全部 PAUSED になって初めて「アプリを離れた」とみなす
    private val resumed = HashSet<String?>()

    fun process(event: AppEvent) {
        when (event.type) {
            ACTIVITY_RESUMED -> {
                val pkg = event.packageName ?: return
                if (pkg != current) {
                    close(event.timestamp)
                    current = pkg
                    currentSince = event.timestamp
                }
                resumed += event.className
            }
            ACTIVITY_PAUSED -> {
                if (event.packageName != current) return
                resumed -= event.className
                if (resumed.isEmpty()) close(event.timestamp)
            }
            SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, DEVICE_SHUTDOWN -> close(event.timestamp)
        }
    }

    /** 今日 [pkg] が前面にあった合計ミリ秒（いま開いている分を含む）。 */
    fun usageOf(
        pkg: String,
        now: Long,
    ): Long {
        val running = if (pkg == current) span(currentSince, now) else 0L
        return (totals[pkg] ?: 0L) + running
    }

    private fun close(end: Long) {
        val pkg = current ?: return
        totals[pkg] = (totals[pkg] ?: 0L) + span(currentSince, end)
        current = null
        resumed.clear()
    }

    private fun span(
        start: Long,
        end: Long,
    ): Long = (end - maxOf(start, dayStart)).coerceAtLeast(0L)

    companion object {
        // UsageEvents.Event の定数と同じ値
        const val ACTIVITY_RESUMED = 1
        const val ACTIVITY_PAUSED = 2
        const val SCREEN_NON_INTERACTIVE = 16
        const val KEYGUARD_SHOWN = 17
        const val DEVICE_SHUTDOWN = 26
    }
}

/** UsageStatsManager からイベントを差分で読み、[ScreenTimeAccumulator] を最新に保つ。 */
class ScreenTimeTracker(
    context: Context,
) {
    private val usm = context.getSystemService(UsageStatsManager::class.java)
    private var acc: ScreenTimeAccumulator? = null
    private var dayStart = 0L
    private var lastQuery = 0L
    private var lastRebuild = 0L

    val currentApp: String? get() = acc?.current

    fun refresh(now: Long = System.currentTimeMillis()) {
        val today = startOfDay(now)
        // 日付が変わったとき、または書き込みの遅れたイベントを拾い直すために定期的に作り直す
        if (acc == null || today != dayStart || now - lastRebuild > REBUILD_INTERVAL_MS) {
            dayStart = today
            acc = ScreenTimeAccumulator(today)
            lastRebuild = now
            feed(today - LOOKBACK_MS, now)
        } else {
            feed(lastQuery, now)
        }
        lastQuery = now
    }

    fun usageOf(
        pkg: String,
        now: Long = System.currentTimeMillis(),
    ): Long = acc?.usageOf(pkg, now) ?: 0L

    private fun feed(
        from: Long,
        to: Long,
    ) {
        val target = acc ?: return
        val events = usm.queryEvents(from, to) ?: return
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            target.process(AppEvent(e.packageName, e.eventType, e.timeStamp, e.className))
        }
    }

    companion object {
        private const val REBUILD_INTERVAL_MS = 5 * 60 * 1000L

        // 深夜0時をまたいで開いていたアプリの開始イベントを拾うための遡り幅
        private const val LOOKBACK_MS = 6 * 60 * 60 * 1000L

        fun startOfDay(now: Long): Long =
            Calendar
                .getInstance()
                .apply {
                    timeInMillis = now
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
    }
}

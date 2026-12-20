package do_.eki.yo.kisspressure

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import java.util.Calendar

sealed interface AnkiResult {
    data class Studied(
        val cards: Int,
    ) : AnkiResult

    data object NotInstalled : AnkiResult

    data object NoPermission : AnkiResult

    data class Failed(
        val message: String,
    ) : AnkiResult
}

/**
 * AnkiDroid の ContentProvider API（FlashCardsContract）から今日の学習枚数を数える。
 *
 * Anki 本体の「今日 N 枚学習」は revlog（回答履歴）の行数で、同じカードを何度回答してもその回数だけ数える
 * （手動の日程変更 Manual/Rescheduled は除く。rslib/src/storage/revlog/studied_today.sql）。
 *
 * API に revlog を読む口はないが、notes_v2 URI は selection を
 * `SELECT id as _id FROM notes WHERE <selection>` にそのまま埋め込むので、UNION で revlog を数える。
 * これが使えない AnkiDroid では、Anki 検索で「今日回答したカード」の重複なし枚数を代わりに返す。
 */
object AnkiStats {
    const val PACKAGE = "com.ichi2.anki"
    const val PERMISSION = "com.ichi2.anki.permission.READ_WRITE_DATABASE"

    private const val AUTHORITY = "com.ichi2.anki.flashcards"
    private val NOTES_URI = "content://$AUTHORITY/notes".toUri()
    private val MODELS_URI = "content://$AUTHORITY/models".toUri()
    private val NOTES_V2_URI = "content://$AUTHORITY/notes_v2".toUri()

    // RevlogReviewKind::Manual, RevlogReviewKind::Rescheduled
    private const val REVLOG_MANUAL = 4
    private const val REVLOG_RESCHEDULED = 5
    private const val DEFAULT_ROLLOVER_HOUR = 4

    private const val MODEL_TYPE_CLOZE = 1

    // クローズは c1..cN の上限がノートタイプからわからないので、ここまで数える
    private const val CLOZE_MAX_ORD = 10
    private const val MAX_ORD = 20

    fun isInstalled(context: Context): Boolean =
        try {
            context.packageManager.getPackageInfo(PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** ContentProvider を叩くのでメインスレッド以外から呼ぶ。 */
    fun studiedToday(context: Context): AnkiResult {
        if (!isInstalled(context)) return AnkiResult.NotInstalled
        if (!hasPermission(context)) return AnkiResult.NoPermission
        return try {
            // 0件の検索は null が返り「応答なし」と区別できないので、先にプロバイダへ繋がるか確かめる
            val client =
                context.contentResolver.acquireContentProviderClient(AUTHORITY)
                    ?: return AnkiResult.Failed("AnkiDroid に接続できません")
            client.close()
            val reviews =
                try {
                    countReviewsToday(context)
                } catch (_: IllegalArgumentException) {
                    null
                } catch (_: IllegalStateException) {
                    null
                }
            AnkiResult.Studied(reviews ?: countCardsRatedToday(context))
        } catch (_: SecurityException) {
            AnkiResult.NoPermission
        } catch (e: Exception) {
            AnkiResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Anki 本体と同じ数え方の「今日の学習枚数」。notes_v2 経由で SQL を通せなければ null。 */
    private fun countReviewsToday(context: Context): Int? {
        val rollover = sqlScalar(context, "SELECT CAST(CAST(val AS TEXT) AS INTEGER) FROM config WHERE key = 'rollover'")
        val dayStart = ankiDayStart(System.currentTimeMillis(), rollover?.toInt() ?: DEFAULT_ROLLOVER_HOUR)
        return sqlScalar(
            context,
            "SELECT count() FROM revlog WHERE id > $dayStart AND type NOT IN ($REVLOG_MANUAL, $REVLOG_RESCHEDULED)",
        )?.toInt()
    }

    /** 1行1列を返す SELECT を notes_v2 に通す。結果がなければ null。 */
    private fun sqlScalar(
        context: Context,
        select: String,
    ): Long? =
        context.contentResolver
            .query(NOTES_V2_URI, arrayOf("_id"), "0 UNION ALL $select", null, null)
            ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }

    /** 代替: 今日回答したカードの重複なし枚数（同じカードを何度回答しても1枚）。 */
    private fun countCardsRatedToday(context: Context): Int {
        if (countNotes(context, "rated:1") == 0) return 0
        return (1..maxCardOrdinal(context)).sumOf { countNotes(context, "rated:1 card:$it") }
    }

    private fun countNotes(
        context: Context,
        query: String,
    ): Int =
        // AnkiDroid は検索結果が0件のとき空カーソルではなく null を返す
        context.contentResolver.query(NOTES_URI, arrayOf("_id"), query, null, null)?.use { it.count } ?: 0

    /** 全ノートタイプの中で一番多いカード（テンプレート）数。 */
    private fun maxCardOrdinal(context: Context): Int {
        var max = 1
        context.contentResolver.query(MODELS_URI, null, null, null, null)?.use { c ->
            val numCards = c.getColumnIndex("num_cards")
            val type = c.getColumnIndex("type")
            while (c.moveToNext()) {
                if (type >= 0 && c.getInt(type) == MODEL_TYPE_CLOZE) {
                    max = maxOf(max, CLOZE_MAX_ORD)
                } else if (numCards >= 0) {
                    max = maxOf(max, c.getInt(numCards))
                }
            }
        }
        return max.coerceAtMost(MAX_ORD)
    }
}

/** Anki の「今日」の始まり（ミリ秒）。日付の区切りは端末のタイムゾーンで rollover 時。 */
fun ankiDayStart(
    now: Long,
    rolloverHour: Int,
): Long {
    val cal =
        Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, rolloverHour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    if (cal.timeInMillis > now) cal.add(Calendar.DAY_OF_MONTH, -1)
    return cal.timeInMillis
}

/**
 * [wastedMs] が Anki 何枚分にあたるか。1枚あたりの時間は今日の Anki の使用時間 ÷ 学習枚数。
 * 今日まだ Anki をやっていなくて1枚あたりの時間がわからなければ null。
 */
fun ankiCardEquivalent(
    wastedMs: Long,
    ankiMs: Long,
    ankiCards: Int,
): Int? {
    if (ankiCards <= 0 || ankiMs <= 0) return null
    return Math.round(wastedMs.toDouble() * ankiCards / ankiMs).toInt()
}

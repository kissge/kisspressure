package do_.eki.yo.kisspressure

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 対象アプリの上に出す小さな帯。タッチはすべて下のアプリに素通しする。
 */
class Overlay(
    private val context: Context,
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val background =
        GradientDrawable().apply {
            cornerRadius = dp(14f)
        }
    private val usageText = text(15f)
    private val ankiText = text(15f)
    private val root =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val h = dp(14f).toInt()
            val v = dp(8f).toInt()
            setPadding(h, v, h, v)
            this.background = this@Overlay.background
            addView(usageText)
            addView(ankiText)
        }
    private var attached = false

    private val params =
        WindowManager
            .LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(40f).toInt()
                // Android 12 以降、不透明度 0.8 を超える他アプリのオーバーレイはタッチを素通しさせてもらえない
                alpha = 0.8f
            }

    fun show(
        usageMs: Long,
        ankiCards: Int?,
        anki: AnkiResult?,
    ) {
        val equivalent = if (ankiCards != null) "（Anki${ankiCards}枚分）" else ""
        usageText.text = "📱 今日の雑魚アプリ：${formatDuration(usageMs)}$equivalent"
        ankiText.text =
            when (anki) {
                null -> "📚 Anki：確認中…"
                is AnkiResult.Studied -> "📚 今日のAnki：${anki.cards}枚" + if (anki.cards == 0) "（まだ0枚！）" else ""
                AnkiResult.NotInstalled -> "📚 AnkiDroid が入っていません"
                AnkiResult.NoPermission -> "📚 Anki：アクセス権限がありません"
                is AnkiResult.Failed -> "📚 Anki：読み取れません"
            }
        // まだ1枚もやっていない日は赤で圧をかける
        val slacking = anki is AnkiResult.Studied && anki.cards == 0
        background.setColor(if (slacking) Color.rgb(198, 40, 40) else Color.rgb(33, 33, 33))

        if (!attached && Permissions.hasOverlay(context)) {
            wm.addView(root, params)
            attached = true
        }
    }

    fun hide() {
        if (!attached) return
        wm.removeView(root)
        attached = false
    }

    private fun text(sizeSp: Float) =
        TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics)
}

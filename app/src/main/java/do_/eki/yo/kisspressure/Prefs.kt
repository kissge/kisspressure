package do_.eki.yo.kisspressure

import android.content.Context
import androidx.core.content.edit

class Prefs(
    context: Context,
) {
    private val sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    /** プレッシャー表示を出す対象アプリのパッケージ名。 */
    var targets: Set<String>
        get() = sp.getStringSet(KEY_TARGETS, null)?.toSet() ?: emptySet()
        set(value) = sp.edit { putStringSet(KEY_TARGETS, value) }

    var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, false)
        set(value) = sp.edit { putBoolean(KEY_ENABLED, value) }

    companion object {
        private const val KEY_TARGETS = "targets"
        private const val KEY_ENABLED = "enabled"
    }
}

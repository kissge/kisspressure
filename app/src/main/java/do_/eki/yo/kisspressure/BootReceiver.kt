package do_.eki.yo.kisspressure

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 再起動・アップデート後に、オンにしていたら監視を再開する。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (Prefs(context).enabled) PressureService.start(context)
    }
}

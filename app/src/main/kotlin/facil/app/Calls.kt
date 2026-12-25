package facil.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.TelephonyManager
import kotlinx.coroutines.flow.MutableStateFlow

data class CallNow(val number: String, val ringing: Boolean, val active: Boolean, val since: Long, val speaker: Boolean)

/** The call going on, if Fácil is the phone app. Otherwise the phone's own call screen is used and this stays null. */
object Calls {
    val now = MutableStateFlow<CallNow?>(null)
    internal var service: CallService? = null

    fun place(c: Context, number: String): Boolean {
        val uri = Uri.fromParts("tel", number, null)
        val extras = Bundle().apply { putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true) }
        if (c.may(android.Manifest.permission.CALL_PHONE)) {
            val ok = runCatching { c.getSystemService(TelecomManager::class.java).placeCall(uri, extras) }.isSuccess
            if (ok) return true
        }
        return runCatching { c.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    fun answer() { service?.main()?.answer(VideoProfile.STATE_AUDIO_ONLY) }
    fun end() { service?.main()?.let { if (it.ringing()) it.reject(false, null) else it.disconnect() } }
    fun speaker(on: Boolean) { service?.speaker(on) }
    fun key(c: Char) { service?.main()?.let { it.playDtmfTone(c); it.stopDtmfTone() } }

    fun isPhoneApp(c: Context) = c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage == c.packageName

    /** 911 where it exists, and otherwise 112, which every mobile network understands. */
    fun emergencyNumber(c: Context): String {
        val tm = c.getSystemService(TelephonyManager::class.java)
        return if (runCatching { tm.isEmergencyNumber("911") }.getOrDefault(true)) "911" else "112"
    }
}

@Suppress("DEPRECATION")
internal fun Call.ringing() = state == Call.STATE_RINGING

@Suppress("DEPRECATION")
class CallService : InCallService() {
    private val watch = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = publish()
        override fun onDetailsChanged(call: Call, details: Call.Details) = publish()
    }

    /** A ringing call wins over the one being talked on. */
    fun main() = calls.find { it.ringing() } ?: calls.lastOrNull { it.state != Call.STATE_DISCONNECTED }

    override fun onCallAdded(call: Call) {
        Calls.service = this
        call.registerCallback(watch)
        publish()
        val number = call.details.handle?.schemeSpecificPart ?: ""
        if (call.ringing()) {
            val name = Book(this, Store(this)).load().find { tail(it.number) == tail(number) }?.name ?: number
            Alerts.call(this, name)
        } else speaker(true)
        runCatching { startActivity(Alerts.open(this, "call", number)) }
    }

    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(watch)
        publish()
        if (calls.isEmpty()) Alerts.clear(this, Alerts.CALL)
    }

    override fun onCallAudioStateChanged(s: CallAudioState) = publish()

    override fun onDestroy() { Calls.service = null; Calls.now.value = null; super.onDestroy() }

    /** Holding a phone to the ear is no help in finding buttons, so calls start on the speaker, unless a headset or hearing aid is on. */
    fun speaker(on: Boolean) {
        val routes = callAudioState?.supportedRouteMask ?: CallAudioState.ROUTE_SPEAKER
        val worn = CallAudioState.ROUTE_BLUETOOTH or CallAudioState.ROUTE_WIRED_HEADSET
        if (on && Calls.now.value?.speaker == false && routes and worn != 0 && !asked) { asked = true; return }
        asked = true
        setAudioRoute(if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)
    }
    private var asked = false

    private fun publish() {
        val c = main()
        if (c == null) asked = false
        if (c != null && !c.ringing()) Alerts.clear(this, Alerts.CALL)
        Calls.now.value = c?.let {
            CallNow(it.details.handle?.schemeSpecificPart ?: "", it.ringing(), it.state == Call.STATE_ACTIVE,
                it.details.connectTimeMillis, callAudioState?.route == CallAudioState.ROUTE_SPEAKER)
        }
    }
}

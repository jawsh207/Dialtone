package app.dialtone.phone.screening

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import app.dialtone.phone.vvm.VvmLog

/**
 * Telecom asks the default phone app's screening service about every incoming call before it
 * rings. An app gets only one such service, so everything that decides whether a call rings
 * goes through here:
 *
 *  1. Numbers on the [SendToVoicemail] list are always sent to voicemail.
 *  2. For two days after an emergency call, every other call rings ([EmergencyCalls]).
 *  3. Otherwise the user's [ScreeningSettings] decide, by the rules in [screenCall].
 *
 * "To voicemail" means rejected as if Decline were tapped, so the carrier forwards the caller.
 * The call still appears in the call log, without a missed-call notification.
 *
 * The answer must reach Telecom within 5 seconds, and looking a caller up means asking the
 * contacts and call log providers, so that runs off the main thread. If anything goes wrong
 * the call rings: missing a real call is worse than hearing a spam one.
 */
class DialtoneScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        // Outgoing calls are announced here too, but there is nothing to decide about them.
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, CallResponse.Builder().build())
            return
        }
        Thread {
            val action = runCatching { decide(details) }.getOrDefault(ScreeningAction.Ring)
            respondToCall(details, response(action))
        }.start()
    }

    private fun decide(details: Call.Details): ScreeningAction {
        // Null when the caller hides their number.
        val number = details.handle?.schemeSpecificPart.orEmpty()
        if (number.isNotBlank() && SendToVoicemail.contains(this, number)) {
            VvmLog.i(TAG, "sent an incoming call to voicemail (on the list)")
            return ScreeningAction.Voicemail
        }
        if (EmergencyCalls.recent(this)) return ScreeningAction.Ring

        val verdict = screenCall(
            number = number,
            failedVerification = Build.VERSION.SDK_INT >= 30 &&
                details.callerNumberVerificationStatus == Connection.VERIFICATION_STATUS_FAILED,
            settings = CallScreening.current(this),
            trusted = { KnownCallers.isTrusted(this, number) },
            ownNumbers = { KnownCallers.ownNumbers(this) },
        )
        verdict.suspected?.let { SuspectedCalls.record(this, number, it) }
        if (verdict.suspected != null || verdict.action != ScreeningAction.Ring) {
            VvmLog.i(TAG, "screened a call: ${verdict.action}, suspected spam: ${verdict.suspected ?: "no"}")
        }
        return verdict.action
    }

    private fun response(action: ScreeningAction): CallResponse = when (action) {
        ScreeningAction.Ring -> CallResponse.Builder().build()
        // Still shown on screen and answerable; Telecom just doesn't play the ringtone.
        ScreeningAction.Silence -> CallResponse.Builder().setSilenceCall(true).build()
        ScreeningAction.Voicemail -> CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipNotification(true)
            .setSkipCallLog(false)
            .build()
    }

    private companion object {
        const val TAG = "CallScreening"
    }
}

package app.dialtone.phone.screening

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.CallLog.Calls
import android.provider.ContactsContract.PhoneLookup
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import app.dialtone.phone.util.hasPermission

/**
 * Looks up what call screening needs to know about a caller: whether the user has any
 * connection to them, and the phone's own numbers (to spot lookalikes). Everything is read
 * from the phone; nothing is sent anywhere. These are cross-process lookups, so call them off
 * the main thread.
 */
internal object KnownCallers {

    /**
     * Callers that are never screened: "Not spam" numbers, emergency services, contacts, and
     * numbers the user has called. Contacts are asked for afresh each time (CallerLookup keeps
     * its answers), so someone just added counts straight away. If Android won't say, the
     * caller is trusted: otherwise a missing permission would silence everyone.
     */
    fun isTrusted(context: Context, number: String): Boolean =
        NotSpam.contains(context, number) ||
            isEmergency(context, number) ||
            isContact(context, number) != false ||
            wasDialed(context, number) != false

    /** False if Android can't tell (e.g. the phone radio is off). */
    fun isEmergency(context: Context, number: String): Boolean = runCatching {
        context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number)
    }.getOrDefault(false)

    private fun isContact(context: Context, number: String): Boolean? {
        if (!context.hasPermission(Manifest.permission.READ_CONTACTS)) return null
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return anyRows(context, uri, PhoneLookup._ID, null, null)
    }

    private fun wasDialed(context: Context, number: String): Boolean? {
        if (!context.hasPermission(Manifest.permission.READ_CALL_LOG)) return null
        val uri = Uri.withAppendedPath(Calls.CONTENT_FILTER_URI, Uri.encode(number))
        return anyRows(context, uri, Calls._ID, "${Calls.TYPE} = ?", arrayOf(Calls.OUTGOING_TYPE.toString()))
    }

    private fun anyRows(context: Context, uri: Uri, column: String, where: String?, args: Array<String>?): Boolean? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(column), where, args, null)?.use { it.count > 0 }
        }.getOrNull()

    /** This phone's numbers, one per SIM. Some carriers don't put it on the SIM; then it's empty. */
    @SuppressLint("MissingPermission") // The default phone app holds these; if not, runCatching.
    fun ownNumbers(context: Context): List<String> = runCatching {
        val subscriptions = context.getSystemService(SubscriptionManager::class.java)
        subscriptions.activeSubscriptionInfoList.orEmpty().mapNotNull { sim ->
            @Suppress("DEPRECATION")
            val number = if (Build.VERSION.SDK_INT >= 33) subscriptions.getPhoneNumber(sim.subscriptionId) else sim.number
            number?.takeIf { it.isNotBlank() }
        }
    }.getOrDefault(emptyList())
}

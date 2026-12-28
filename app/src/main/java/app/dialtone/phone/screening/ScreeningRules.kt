package app.dialtone.phone.screening

/**
 * The call screening rules, kept free of Android so they can be unit tested: given what is
 * known about a caller and the user's settings, should the call ring, and does it look like
 * spam? [DialtoneScreeningService] gathers the facts and carries out the answer.
 */

/** What to do with a call, mildest first: when two rules apply, the stricter one wins. */
enum class ScreeningAction(val label: String, /** Fits a third of a row in Settings. */ val shortLabel: String) {
    Ring("Ring", "Ring"),
    Silence("Show without ringing", "Silent"),
    Voicemail("Send to voicemail", "Voicemail"),
}

/** Why a call was labelled "Suspected spam". [id] is what's saved, so don't change it. */
enum class SpamReason(val id: String, val explanation: String) {
    FailedVerification("verification", "The network couldn't verify this number"),
    Lookalike("lookalike", "This number resembles yours"),
}

/** The user's choices. By default every call rings, and suspected spam is only labelled. */
data class ScreeningSettings(
    val detectSpam: Boolean = true,
    /** Off by default: real neighbours and local businesses share these digits too. */
    val flagLookalikes: Boolean = false,
    val spamAction: ScreeningAction = ScreeningAction.Ring,
    val unknownAction: ScreeningAction = ScreeningAction.Ring,
    val hiddenAction: ScreeningAction = ScreeningAction.Ring,
)

internal data class Verdict(val action: ScreeningAction, val suspected: SpamReason? = null)

/**
 * Decides about one incoming call. [number] is blank when the caller hid it. [trusted]
 * (contacts, numbers the user has called, "Not spam") and [ownNumbers] are slow to look up,
 * so they are only asked for when a rule needs them.
 */
internal fun screenCall(
    number: String,
    failedVerification: Boolean,
    settings: ScreeningSettings,
    trusted: () -> Boolean,
    ownNumbers: () -> List<String>,
): Verdict {
    if (number.isBlank()) return Verdict(settings.hiddenAction)
    val suspected = when {
        !settings.detectSpam -> null
        failedVerification -> SpamReason.FailedVerification
        settings.flagLookalikes && ownNumbers().any { looksAlike(number, it) } -> SpamReason.Lookalike
        else -> null
    }
    if (suspected == null && settings.unknownAction == ScreeningAction.Ring) return Verdict(ScreeningAction.Ring)
    if (trusted()) return Verdict(ScreeningAction.Ring)
    // A suspected caller is also an unknown one, so both choices apply.
    val action = if (suspected != null) maxOf(settings.spamAction, settings.unknownAction) else settings.unknownAction
    return Verdict(action, suspected)
}

/**
 * "Neighbour spoofing": scammers fake a number with your area code and next three digits, so
 * it looks local. That pattern belongs to North American numbers; others never match.
 */
internal fun looksAlike(number: String, own: String): Boolean {
    val a = northAmericanDigits(number) ?: return false
    val b = northAmericanDigits(own) ?: return false
    return a.take(6) == b.take(6)
}

/** The ten digits of a US/Canada-style number, or null for any other country's. */
private fun northAmericanDigits(number: String): String? {
    val digits = number.filter { it.isDigit() }
    return when {
        digits.length == 11 && digits.startsWith("1") -> digits.drop(1)
        digits.length == 10 && !number.trim().startsWith("+") -> digits
        else -> null
    }
}

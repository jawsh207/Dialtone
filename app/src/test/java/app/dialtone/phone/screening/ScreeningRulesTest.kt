package app.dialtone.phone.screening

import app.dialtone.phone.screening.ScreeningAction.Ring
import app.dialtone.phone.screening.ScreeningAction.Silence
import app.dialtone.phone.screening.ScreeningAction.Voicemail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which calls ring, and which are labelled suspected spam. */
class ScreeningRulesTest {
    private val caller = "+12125550100"
    private val mine = "+13035551234"

    private fun screen(
        settings: ScreeningSettings,
        number: String = caller,
        failed: Boolean = false,
        trusted: Boolean = false,
    ) = screenCall(number, failed, settings, { trusted }, { listOf(mine) })

    @Test fun byDefaultEverythingRings() {
        val defaults = ScreeningSettings()
        assertEquals(Verdict(Ring), screen(defaults))
        assertEquals(Verdict(Ring), screen(defaults, number = ""))
        assertEquals(Verdict(Ring, SpamReason.FailedVerification), screen(defaults, failed = true))
        // Lookalikes are opt-in.
        assertEquals(Verdict(Ring), screen(defaults, number = "+13035559999"))
    }

    @Test fun trustedCallersAlwaysRingUnlabelled() {
        val strict = ScreeningSettings(true, true, Voicemail, Voicemail, Voicemail)
        assertEquals(Verdict(Ring), screen(strict, trusted = true))
        assertEquals(Verdict(Ring), screen(strict, failed = true, trusted = true))
        assertEquals(Verdict(Ring), screen(strict, number = "+13035559999", trusted = true))
    }

    @Test fun hiddenNumbersFollowTheirOwnChoice() {
        assertEquals(Verdict(Silence), screen(ScreeningSettings(hiddenAction = Silence), number = ""))
        assertEquals(Verdict(Ring), screen(ScreeningSettings(unknownAction = Voicemail), number = ""))
    }

    @Test fun theStricterChoiceWins() {
        assertEquals(
            Verdict(Voicemail, SpamReason.FailedVerification),
            screen(ScreeningSettings(spamAction = Ring, unknownAction = Voicemail), failed = true),
        )
        assertEquals(
            Verdict(Voicemail, SpamReason.FailedVerification),
            screen(ScreeningSettings(spamAction = Voicemail, unknownAction = Silence), failed = true),
        )
        assertEquals(Verdict(Silence), screen(ScreeningSettings(spamAction = Voicemail, unknownAction = Silence)))
    }

    @Test fun detectionOffMeansNoLabelOrSpamAction() {
        val off = ScreeningSettings(detectSpam = false, flagLookalikes = true, spamAction = Voicemail)
        assertEquals(Verdict(Ring), screen(off, failed = true))
        assertEquals(Verdict(Ring), screen(off, number = "+13035559999"))
    }

    @Test fun lookalikesShareAreaCodeAndNextThreeDigits() {
        assertEquals(
            Verdict(Ring, SpamReason.Lookalike),
            screen(ScreeningSettings(flagLookalikes = true), number = "(303) 555-9999"),
        )
        assertTrue(looksAlike("3035550000", mine))
        assertFalse(looksAlike("3035560000", mine))
    }

    @Test fun otherCountriesNeverLookAlike() {
        // Same last ten digits as a lookalike would have, but not a North American number.
        assertFalse(looksAlike("+443035559999", mine))
        assertFalse(looksAlike("+3035559999", mine))
        assertFalse(looksAlike("611", mine))
    }
}

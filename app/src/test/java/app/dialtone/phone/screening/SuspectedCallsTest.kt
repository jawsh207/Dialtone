package app.dialtone.phone.screening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Matching saved "Suspected spam" labels to calls, and saving them. */
class SuspectedCallsTest {
    private val now = 1_800_000_000_000L
    private val calls = listOf(SuspectedCall(now, "5551234567", SpamReason.FailedVerification))

    @Test fun matchesTheSameCallInAnyFormat() {
        assertEquals(SpamReason.FailedVerification, findSuspected(calls, "+1 (555) 123-4567", now - 3_000))
    }

    @Test fun laterCallsFromTheNumberAreNotLabelled() {
        assertNull(findSuspected(calls, "5551234567", now + 3_600_000))
    }

    @Test fun otherAndHiddenNumbersAreNotLabelled() {
        assertNull(findSuspected(calls, "5551234568", now))
        assertNull(findSuspected(calls, "", now))
    }

    @Test fun savesAndReadsBack() {
        val all = calls + SuspectedCall(now - 1, "611", SpamReason.Lookalike)
        assertEquals(all, decodeSuspected(encodeSuspected(all)))
    }

    @Test fun skipsUnreadableLines() {
        assertEquals(calls, decodeSuspected("junk\n" + encodeSuspected(calls) + "\n5|611|gone\n"))
        assertEquals(emptyList<SuspectedCall>(), decodeSuspected(""))
    }
}

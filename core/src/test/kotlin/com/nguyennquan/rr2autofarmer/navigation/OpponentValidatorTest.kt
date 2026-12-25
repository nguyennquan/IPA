package com.nguyennquan.rr2autofarmer.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpponentValidatorTest {
    private val validator = OpponentValidator(OpponentRule(min = 0, max = 500, minConfidence = 0.8f, framesRequired = 3))

    private fun frames(value: Int?, confidence: Float = 0.95f, count: Int = 3) =
        List(count) { OpponentReading(value = value, confidence = confidence, raw = value?.toString().orEmpty(), frameId = it.toLong()) }

    @Test fun `values inside the range are accepted`() {
        for (cup in listOf(0, 1, 100, 499, 500)) {
            assertEquals("cup $cup", OpponentVerdict.Accept(cup), validator.evaluate(frames(cup)))
        }
    }

    @Test fun `values above the range are skipped`() {
        for (cup in listOf(501, 1000)) {
            val verdict = validator.evaluate(frames(cup))
            assertTrue("cup $cup gave $verdict", verdict is OpponentVerdict.Skip && verdict.value == cup)
        }
    }

    @Test fun `values below a raised minimum are skipped`() {
        val v = OpponentValidator(OpponentRule(min = 100, max = 500, minConfidence = 0.8f, framesRequired = 3))
        assertTrue(v.evaluate(frames(99)) is OpponentVerdict.Skip)
        assertEquals(OpponentVerdict.Accept(100), v.evaluate(frames(100)))
    }

    @Test fun `a negative value is a misread and must be read again`() =
        assertEquals(RereadReason.INVALID_VALUE, (validator.evaluate(frames(-1)) as OpponentVerdict.Reread).reason)

    @Test fun `an unknown value never attacks`() {
        assertEquals(RereadReason.NO_READING, (validator.evaluate(emptyList()) as OpponentVerdict.Reread).reason)
        assertEquals(RereadReason.UNREADABLE, (validator.evaluate(frames(null)) as OpponentVerdict.Reread).reason)
    }

    @Test fun `low confidence asks for a new capture even when the value is in range`() =
        assertEquals(RereadReason.LOW_CONFIDENCE, (validator.evaluate(frames(250, confidence = 0.5f)) as OpponentVerdict.Reread).reason)

    @Test fun `too few frames is not enough evidence`() =
        assertEquals(RereadReason.NOT_ENOUGH_FRAMES, (validator.evaluate(frames(250, count = 2)) as OpponentVerdict.Reread).reason)

    @Test fun `frames that disagree are read again`() {
        val mixed = frames(250, count = 2) + OpponentReading(350, 0.95f, "350", 9)
        assertEquals(RereadReason.FRAMES_DISAGREE, (validator.evaluate(mixed) as OpponentVerdict.Reread).reason)
    }

    @Test fun `the same frame seen three times counts once`() {
        val same = List(3) { OpponentReading(250, 0.95f, "250", frameId = 7) }
        assertEquals(RereadReason.NOT_ENOUGH_FRAMES, (validator.evaluate(same) as OpponentVerdict.Reread).reason)
    }

    @Test fun `only the newest frames decide so an old opponent cannot leak in`() {
        val history = frames(900) + List(3) { OpponentReading(120, 0.95f, "120", frameId = 10L + it) }
        assertEquals(OpponentVerdict.Accept(120), validator.evaluate(history))
    }
}

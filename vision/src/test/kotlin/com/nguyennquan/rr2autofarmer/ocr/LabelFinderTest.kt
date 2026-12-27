package com.nguyennquan.rr2autofarmer.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelFinderTest {
    private fun find(vararg lines: TextLine) = LabelFinder.find(lines.toList())
    private fun List<LabelHit>.of(text: GameText) = firstOrNull { it.text == text }

    @Test fun `normalizing removes Vietnamese marks, case and punctuation`() {
        assertEquals("ke thu moi", TextNormalizer.normalize("Kẻ  thù MỚI!"))
        assertEquals("dang tai xuong 45", TextNormalizer.normalize("Đang tải xuống ... (45 %)"))
    }

    @Test fun `labels are found in both languages`() {
        assertTrue(find(line("NEW ENEMY")).of(GameText.NEW_ENEMY) != null)
        assertTrue(find(line("Kẻ thù mới")).of(GameText.NEW_ENEMY) != null)
        assertTrue(find(line("Phòng Vận may")).of(GameText.CHAMBER_TITLE) != null)
    }

    @Test fun `a label merged with a price and another button keeps its own box`() {
        val hits = find(line("NEW ENEMY 250 ATTACK! 38", x = 0, charWidth = 10))
        val next = hits.of(GameText.NEW_ENEMY)!!
        val attack = hits.of(GameText.ATTACK)!!
        assertEquals(0, next.bounds.left); assertEquals(90, next.bounds.right)
        assertTrue("hai nhãn không được chồng nhau", attack.bounds.left > next.bounds.right)
    }

    @Test fun `small OCR mistakes in long labels are tolerated`() {
        assertTrue(find(line("NEW ENENY")).of(GameText.NEW_ENEMY) != null)
        assertTrue(find(line("MAXlMUM REWARD:")).of(GameText.MAXIMUM_REWARD) != null)
        assertTrue(find(line("Server maintenance. We'II be back soon!")).of(GameText.MAINTENANCE) != null)
    }

    @Test fun `short words must match exactly`() {
        assertNull(find(line("NOW")).of(GameText.NO))
        assertNull(find(line("BUS")).of(GameText.BUY))
        assertNull(find(line("sale")).of(GameText.SELL))
    }

    @Test fun `similar labels are not confused`() {
        assertNull(find(line("TRY AGAIN!")).of(GameText.RETRY))
        assertNull(find(line("COLLECT UPGRADE")).of(GameText.COLLECT))
        assertNull(find(line("Server maintenance in 10:00")).of(GameText.MAINTENANCE))
        assertNull(find(line("Treasure Chamber")).of(GameText.CHAMBER_TITLE))
    }

    private fun trust(text: String, label: GameText, ocr: Float) = find(line(text, confidence = ocr)).of(label)!!.confidence

    @Test fun `a label read letter by letter is trusted even when the OCR doubts itself`() {
        assertEquals(1f, trust("NEW ENEMY", GameText.NEW_ENEMY, ocr = 1f), 0.001f)
        for (ocr in listOf(0.5f, 0.64f, 0.79f)) assertTrue("$ocr", trust("NEW ENEMY", GameText.NEW_ENEMY, ocr) >= 0.85f)
    }

    @Test fun `trust falls with the doubt of the OCR and faster with wrong letters`() {
        assertTrue(trust("CONTINUE", GameText.CONTINUE, 0.6f) < trust("CONTINUE", GameText.CONTINUE, 0.9f))
        assertTrue(trust("CONTlNUE", GameText.CONTINUE, 1f) < trust("CONTINUE", GameText.CONTINUE, 0.6f))
        assertTrue("đọc gần như đoán mò thì không đủ để chạm", trust("NEW ENEMY", GameText.NEW_ENEMY, ocr = 0.2f) < 0.8f)
        assertTrue("chữ ngắn sai một ký tự thì không đủ để chạm", trust("ATTACX", GameText.ATTACK, ocr = 0.8f) < 0.8f)
    }

    @Test fun `a phrase split over two lines is still found`() {
        val hits = find(line("Your account has been", y = 100), line("banned for breaking the", y = 130), line("Terms of Service", y = 160))
        assertTrue(hits.of(GameText.BANNED) != null)
    }
}

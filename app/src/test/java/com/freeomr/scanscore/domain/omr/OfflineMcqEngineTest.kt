package com.freeomr.scanscore.domain.omr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMcqEngineTest {

    @Test
    fun `parses numbered and continuous bulk answer key text`() {
        val numbered = OfflineMcqEngine.parseAnswerKeyText("1:A, 2. B, 3-C, 4) D", questionCount = 10, optionCount = 4)
        assertEquals(mapOf(1 to 0, 2 to 1, 3 to 2, 4 to 3), numbered)

        val letters = OfflineMcqEngine.parseAnswerKeyText("dcba e", questionCount = 5, optionCount = 5)
        assertEquals(mapOf(1 to 3, 2 to 2, 3 to 1, 4 to 0, 5 to 4), letters)
    }

    @Test
    fun `multi-set generator preserves correct answers after shuffling`() {
        val bank = OfflineMcqEngine.starterQuestionBank().take(5)
        val bundle = OfflineMcqEngine.generateMultiSetPaper(
            title = "Unit Test",
            subject = "Mixed",
            className = "10",
            questions = bank,
            setCount = 4,
            seed = 12345L
        )
        assertEquals(4, bundle.sets.size)
        for (paperSet in bundle.sets) {
            assertEquals(5, paperSet.items.size)
            for (item in paperSet.items) {
                val orig = bank.first { it.stem == item.stem }
                val expectedCorrectText = orig.options[orig.correctIndex]
                val actualCorrectText = item.options[item.correctOptionIndex]
                assertEquals(expectedCorrectText, actualCorrectText)
                assertEquals(item.correctOptionIndex, paperSet.answerKey[item.setQuestionNumber])
            }
        }
    }
}

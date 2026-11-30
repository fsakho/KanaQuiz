package fr.enssat.kanaquiz.fsakho_damal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class QuizGeneratorTest {
    @Test
    fun everyModeAndQuestionTypeHasTenUnambiguousQuestions() {
        val kana = File("src/main/res/raw/kana_data.json").readText()
        val kanji = parseKanji(File("src/main/res/raw/kanji_jouyou.json").readText())
        for (mode in Mode.entries) {
            val types = when (mode) {
                Mode.KANJI -> QuestionType.entries.drop(2)
                else -> QuestionType.entries.take(2)
            }
            val entries = when (mode) {
                Mode.KANJI -> emptyList()
                else -> parseKana(kana, mode.name.lowercase(Locale.ROOT))
            }
            for (type in types) {
                val grades = if (mode == Mode.KANJI) 1..kanji.mapNotNull { it.grade }.max() else 1..1
                for (grade in grades) {
                    val relation = when (mode) {
                        Mode.KANJI -> kanji.filter { (it.grade ?: 0) >= grade }.associate { item ->
                            item.char to when (type) {
                                QuestionType.CHAR_TO_MEANING, QuestionType.MEANING_TO_CHAR -> item.meanings
                                else -> item.readingsOn + item.readingsKun
                            }
                        }

                        else -> entries.groupBy({ it.char }, { it.romaji })
                    }
                    val reverse = type in setOf(
                        QuestionType.ROMAJI_TO_CHAR,
                        QuestionType.MEANING_TO_CHAR,
                        QuestionType.READING_TO_CHAR
                    )
                    val questions = QuizGenerator.generate(QuizConfig(mode, type, grade), entries, kanji)
                    assertEquals(10, questions.size)
                    assertEquals(10, questions.map { it.question }.distinct().size)
                    for (question in questions) {
                        assertEquals(4, question.choices.distinct().size)
                        assertTrue(question.hint?.isNotBlank() == true)
                        assertTrue(question.speechText?.isNotBlank() == true)
                        val validChoices = question.choices.filter { choice ->
                            val char = if (reverse) choice else question.question
                            val value = if (reverse) question.question else choice
                            relation.getValue(char).any { it.trim().equals(value, ignoreCase = true) }
                        }
                        assertEquals(listOf(question.correctAnswer), validChoices)
                    }
                }
            }
        }
    }
}

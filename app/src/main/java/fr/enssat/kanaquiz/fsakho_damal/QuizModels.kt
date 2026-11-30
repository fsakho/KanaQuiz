package fr.enssat.kanaquiz.fsakho_damal

import java.io.Serializable

enum class QuestionType {
    CHAR_TO_ROMAJI,
    ROMAJI_TO_CHAR,
    CHAR_TO_MEANING,
    MEANING_TO_CHAR,
    CHAR_TO_READING,
    READING_TO_CHAR
}

data class QuizQuestion(
    val question: String,
    val choices: List<String>,
    val correctAnswer: String,
    val hint: String? = null,
    val speechText: String? = null
) : Serializable

data class QuizConfig(
    val mode: Mode,
    val questionType: QuestionType,
    val grade: Int = 1,
    val withHelp: Boolean = false,
    val withTts: Boolean = false
) : Serializable

internal data class QuizSession(
    val id: String,
    val config: QuizConfig,
    val questions: List<QuizQuestion>
) : Serializable

package fr.enssat.kanaquiz.fsakho_damal

import java.util.Locale

object QuizGenerator {
    private data class CharacterAnswers(
        val character: String,
        val answers: List<String>,
        val hint: String? = null
    )

    fun generate(
        config: QuizConfig,
        kanaList: List<Kana>,
        kanjiList: List<Kanji>
    ): List<QuizQuestion> {
        val reverse = config.questionType in setOf(
            QuestionType.ROMAJI_TO_CHAR,
            QuestionType.MEANING_TO_CHAR,
            QuestionType.READING_TO_CHAR
        )
        val characters = when (config.mode) {
            Mode.HIRAGANA, Mode.KATAKANA -> kanaList
                .groupBy { it.char }
                .map { (char, entries) -> CharacterAnswers(char, entries.map { it.romaji }) }

            Mode.KANJI -> kanjiList
                .filter { it.grade != null && it.grade >= config.grade }
                .map { kanji ->
                    when (config.questionType) {
                        QuestionType.CHAR_TO_MEANING, QuestionType.MEANING_TO_CHAR ->
                            CharacterAnswers(kanji.char, kanji.meanings)

                        QuestionType.CHAR_TO_READING, QuestionType.READING_TO_CHAR ->
                            CharacterAnswers(
                                kanji.char,
                                kanji.readingsKun + kanji.readingsOn,
                                kanji.meanings.joinToString(", ").ifBlank { null }
                            )

                        else -> error("Type de question incompatible avec les kanji")
                    }
                }
        }.map { entry ->
            entry.copy(answers = entry.answers.map(String::trim)
                .filter(String::isNotEmpty).distinctBy(::answerKey))
        }.filter { it.answers.isNotEmpty() }

        val charactersByAnswer = characters
            .flatMap { entry -> entry.answers.map { answerKey(it) to entry.character } }
            .groupBy({ it.first }, { it.second })
        val answerPool = characters.flatMap { it.answers }.distinctBy(::answerKey)
        val characterPool = characters.map { it.character }.distinct()

        val questions = characters.shuffled().asSequence().mapNotNull { entry ->
            val validAnswers = entry.answers.map(::answerKey).toSet()
            val answer = if (reverse) entry.character else entry.answers.random()
            val prompt = if (reverse) {
                entry.answers.filter { value ->
                    charactersByAnswer.getValue(answerKey(value)).distinct().size == 1
                }.randomOrNull() ?: return@mapNotNull null
            } else {
                entry.character
            }
            val distractors = if (reverse) {
                characterPool.filter { it != answer }
            } else {
                answerPool.filter { answerKey(it) !in validAnswers }
            }.shuffled().take(3)

            if (distractors.size < 3) return@mapNotNull null

            QuizQuestion(
                question = prompt,
                choices = (distractors + answer).shuffled(),
                correctAnswer = answer,
                hint = entry.hint?.takeIf { !reverse } ?: "Écartez « ${distractors.first()} ».",
                speechText = when (config.questionType) {
                    QuestionType.CHAR_TO_READING -> answer
                    QuestionType.READING_TO_CHAR -> prompt
                    else -> entry.character
                }
            )
        }.take(10).toList()

        require(questions.size == 10) {
            "Il n’y a pas assez de caractères pour générer le quiz."
        }
        return questions
    }

    private fun answerKey(value: String): String = value.lowercase(Locale.ROOT)
}

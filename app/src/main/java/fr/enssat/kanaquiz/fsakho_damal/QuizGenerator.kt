package fr.enssat.kanaquiz.fsakho_damal

object QuizGenerator {

    fun generate(
        config: QuizConfig,
        kanaList: List<Kana>,
        kanjiList: List<Kanji>
    ): List<QuizQuestion> {

        val questions = when (config.mode) {

            Mode.HIRAGANA, Mode.KATAKANA -> {
                kanaList.map { kana ->
                    when (config.questionType) {
                        QuestionType.CHAR_TO_ROMAJI ->
                            kana.char to kana.romaji

                        QuestionType.ROMAJI_TO_CHAR ->
                            kana.romaji to kana.char

                        else -> null
                    }
                }
            }

            Mode.KANJI -> {
                kanjiList
                    .filter { it.grade != null && it.grade >= config.grade }
                    .map { kanji ->

                        val meaning = kanji.meanings.firstOrNull()
                        val reading = (
                                kanji.readingsKun + kanji.readingsOn
                                ).firstOrNull()

                        when (config.questionType) {
                            QuestionType.CHAR_TO_MEANING ->
                                meaning?.let { kanji.char to it }

                            QuestionType.MEANING_TO_CHAR ->
                                meaning?.let { it to kanji.char }

                            QuestionType.CHAR_TO_READING ->
                                reading?.let { kanji.char to it }

                            QuestionType.READING_TO_CHAR ->
                                reading?.let { it to kanji.char }

                            else -> null
                        }
                    }
            }
        }

        val validQuestions = questions
            .filterNotNull()
            .distinctBy { it.first }

        // Une réponse correcte doit désigner une seule question.
        val uniqueAnswers = validQuestions
            .groupBy { it.second }
            .filterValues { it.size == 1 }
            .values
            .map { it.first() }

        require(uniqueAnswers.size >= 10) {
            "Il n'y a pas assez de caractères pour générer le quiz"
        }
        val kanjiHints = kanjiList.associate { kanji ->
            kanji.char to kanji.meanings.joinToString(", ")
        }
        return uniqueAnswers.shuffled().take(10).map { (question, answer) ->

            val wrongAnswers = uniqueAnswers
                .map { it.second }
                .filter { it != answer }
                .shuffled()
                .take(3)

            QuizQuestion(
                question = question,
                choices = (wrongAnswers + answer).shuffled(),
                correctAnswer = answer,
                hint = if (
                    config.mode == Mode.KANJI &&
                    config.questionType == QuestionType.CHAR_TO_READING
                ) {
                    kanjiHints[question]
                } else {
                    null
                },
                speechText = when (config.questionType) {
                    QuestionType.ROMAJI_TO_CHAR,
                    QuestionType.MEANING_TO_CHAR,
                    QuestionType.READING_TO_CHAR -> answer

                    else -> question
                }
            )

        }
    }
}
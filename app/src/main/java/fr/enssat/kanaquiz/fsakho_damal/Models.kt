package fr.enssat.kanaquiz.fsakho_damal

enum class Mode { HIRAGANA, KATAKANA, KANJI }

data class Kana(val char: String, val romaji: String)

data class Kanji(
    val char: String,
    val meanings: List<String>,
    val readingsOn: List<String>,
    val readingsKun: List<String>,
    val grade: Int?
)
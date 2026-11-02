package fr.enssat.kanaquiz.fsakho_damal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RepositoryTest {
    private val kanaRaw = File("src/main/res/raw/kana_data.json").readText()
    private val kanjiRaw = File("src/main/res/raw/kanji_jouyou.json").readText()

    @Test
    fun parseKana_readsAllCharacters() {
        assertEquals(104, parseKana(kanaRaw, "hiragana").size)
        assertEquals(104, parseKana(kanaRaw, "katakana").size)
    }

    @Test
    fun kana_stayInTheirUnicodeBlock() {
        assertTrue(parseKana(kanaRaw, "hiragana").all { k -> k.char.all { it in '぀'..'ゟ' } })
        assertTrue(parseKana(kanaRaw, "katakana").all { k -> k.char.all { it in '゠'..'ヿ' } })
    }

    @Test
    fun parseKanji_readsFieldsAndCleansReadings() {
        val kanji = parseKanji(kanjiRaw)
        assertEquals(2136, kanji.size)

        val one = kanji.first { it.char == "一" }
        assertEquals(1, one.grade)
        assertEquals(listOf("いち", "いつ"), one.readingsOn)
        assertEquals(listOf("ひと", "ひとつ"), one.readingsKun)

        assertTrue(kanji.all { k -> (k.readingsOn + k.readingsKun).none { '.' in it || '-' in it } })
    }
}

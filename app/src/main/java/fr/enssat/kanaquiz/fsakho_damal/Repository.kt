package fr.enssat.kanaquiz.fsakho_damal

import android.content.Context
import androidx.annotation.RawRes
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

fun loadJsonFromRaw(context: Context, @RawRes rawResId: Int): String {
    return context.resources.openRawResource(rawResId).bufferedReader().use {
        it.readText()
    }
}

@Serializable
private data class KanjiDto(
    val meanings: List<String> = emptyList(),
    @SerialName("readings_on") val readingsOn: List<String> = emptyList(),
    @SerialName("readings_kun") val readingsKun: List<String> = emptyList(),
    val grade: Int? = null
)

private val json = Json { ignoreUnknownKeys = true }

// parcourt le json et récupère tous les objets {char, romaji}
private fun collectKana(el: JsonElement, out: MutableList<Kana>) {
    when (el) {
        is JsonArray -> el.forEach { collectKana(it, out) }
        is JsonObject -> {
            val c = el["char"]?.jsonPrimitive?.contentOrNull
            val r = el["romaji"]?.jsonPrimitive?.contentOrNull
            if (c != null && r != null) out.add(Kana(c, r))
            else el.values.forEach { collectKana(it, out) }
        }
        else -> {}
    }
}

fun parseKana(raw: String, key: String): List<Kana> {
    val root = json.parseToJsonElement(raw).jsonObject
    val out = mutableListOf<Kana>()
    root[key]?.let { collectKana(it, out) }
    return out
}

// enlève les marqueurs du fichier : ひと.つ -> ひとつ, ひと- -> ひと
private fun cleanReadings(readings: List<String>): List<String> {
    return readings.map { it.replace(".", "").replace("-", "") }.distinct()
}

fun parseKanji(raw: String): List<Kanji> {
    val map = json.decodeFromString<Map<String, KanjiDto>>(raw)
    return map.map { (k, v) ->
        Kanji(k, v.meanings, cleanReadings(v.readingsOn), cleanReadings(v.readingsKun), v.grade)
    }
}

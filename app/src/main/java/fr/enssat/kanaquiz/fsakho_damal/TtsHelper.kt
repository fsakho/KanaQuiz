package fr.enssat.kanaquiz.fsakho_damal

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

class TtsHelper(context: Context) {
    private var ready = false
    private var slow = false
    private var lastText: String? = null
    private val tts: TextToSpeech = TextToSpeech(context) { status ->
        if (status == TextToSpeech.SUCCESS) {
            val res = tts.setLanguage(Locale.JAPANESE)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("TtS", "Language not supported: $res")
            } else {
                ready = true
                Log.d("TtS", "TTS initialized")
            }
        }
    }

    // alterne vitesse normale / lente à chaque appel, un nouveau texte repart à vitesse normale
    // renvoie false si la vocalisation n'a pas pu être lancée
    fun speak(text: String): Boolean {
        if (!ready) return false
        if (text != lastText) slow = false
        lastText = text
        tts.setSpeechRate(if (slow) 0.5f else 1.0f)
        val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
        Log.d("TtS", "result: $result, slow: $slow")
        slow = !slow
        return result == TextToSpeech.SUCCESS
    }

    fun close() {
        tts.stop()
        tts.shutdown()
    }
}

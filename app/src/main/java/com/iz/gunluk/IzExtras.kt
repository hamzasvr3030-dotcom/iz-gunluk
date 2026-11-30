package com.iz.gunluk

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth

// ============================ Uzun sesli dikte ============================
/**
 * Konuşma durduğunda kapanan tek seferlik tanıma yerine: her cümle bitince metni ekler
 * ve hemen yeniden dinlemeye başlar; kullanıcı durdurana kadar sürer.
 */
class LongDictation(private val ctx: Context, private val onText: (String) -> Unit) {
    var partial by mutableStateOf("")
    var active by mutableStateOf(false)
    private var sr: SpeechRecognizer? = null

    private val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)

    fun start(): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return false
        active = true
        sr = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
                    partial = ""; again()
                }
                override fun onPartialResults(b: Bundle?) { partial = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: "" }
                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { stop(); return }
                    again()   // sessizlik / eşleşme yok: dinlemeye devam
                }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(intent)
        }
        return true
    }

    private fun again() { if (active) runCatching { sr?.cancel(); sr?.startListening(intent) } }

    fun stop() {
        active = false; partial = ""
        runCatching { sr?.stopListening(); sr?.destroy() }; sr = null
    }
}

// ============================ Fotoğraflı anı bildirimi ============================
object MemoryPic {
    /** Girdinin ilk fotoğrafı, bildirim için küçültülmüş. */
    fun of(e: Entry): Bitmap? = runCatching {
        val f = Store.media(e.photos.firstOrNull()?.file ?: return null)
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        var s = 1; while (o.outWidth / (s * 2) >= 1000) s *= 2
        BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()
}

// ============================ Yıllık duygu haritası ============================
/** 12 ay × 31 gün; her kare o günün ruh hâli rengi. */
@Composable
fun MoodYearMap() {
    val c = Iz.c
    var year by remember { mutableIntStateOf(LocalDate.now().year) }
    val byDay = remember(Store.version, year) {
        Store.visible().filter { it.date.year == year && it.mood != null }.groupBy { it.date }.mapValues { (_, es) -> es.maxByOrNull { it.time }?.mood }
    }
    val counts = byDay.values.filterNotNull().groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
    IzCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Duygu haritası", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("${byDay.size} gün işaretli", color = c.sub, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { year-- }) { Icon(Icons.Rounded.ChevronLeft, "Önceki yıl", tint = c.text) }
            Text("$year", color = c.text, style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { if (year < LocalDate.now().year) year++ }) { Icon(Icons.Rounded.ChevronRight, "Sonraki yıl", tint = if (year < LocalDate.now().year) c.text else c.faint) }
        }
        Spacer(Modifier.height(8.dp))
        // gün numaraları
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.width(28.dp))
            (1..31).forEach { d -> Text(if (d % 5 == 1) "$d" else "", fontSize = 8.sp, color = c.faint, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
        }
        val today = LocalDate.now()
        (1..12).forEach { m ->
            val ym = YearMonth.of(year, m)
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Tr.monthsShort[m - 1], fontSize = 10.sp, color = c.sub, modifier = Modifier.width(28.dp))
                (1..31).forEach { d ->
                    val date = if (d <= ym.lengthOfMonth()) ym.atDay(d) else null
                    val mood = date?.let { Moods[byDay[it]] }
                    val col = when {
                        date == null -> Color.Transparent
                        mood != null -> mood.color
                        date.isAfter(today) -> c.card2.copy(alpha = 0.35f)
                        else -> c.card2
                    }
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(0.8.dp).clip(RoundedCornerShape(2.dp)).background(col)
                        .then(if (mood != null) Modifier.clickable {
                            Store.visible().firstOrNull { it.date == date && it.mood != null }?.let { Nav.go(Route.Reader(it.id)) }
                        } else Modifier))
                }
            }
        }
        if (counts.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                counts.forEach { (k, n) ->
                    val md = Moods[k] ?: return@forEach
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(md.color))
                        Text(" ${md.label} $n", fontSize = 11.sp, color = c.sub)
                    }
                }
            }
        }
    }
}

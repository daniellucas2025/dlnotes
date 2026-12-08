package com.daniellucas.dlnotes.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

// ============================================================================
// 1. SONS AMBIENTE DE FOCO OFFLINE (Ruído Marrom, Ruído Branco, Chuva Suave)
// ============================================================================

enum class AmbientSoundType(val label: String, val shortLabel: String) {
    OFF("Desligado", "Off"),
    BROWN("Ruído Marrom", "Marrom"),
    WHITE("Ruído Branco", "Branco"),
    RAIN("Chuva Suave", "Chuva")
}

/**
 * Gerador PCM em tempo real 100% offline via AudioTrack para foco durante o Pomodoro.
 */
class AmbientNoiseEngine {
    private val running = AtomicBoolean(false)
    @Volatile private var currentType: AmbientSoundType = AmbientSoundType.OFF
    @Volatile private var currentVolume: Float = 0.45f
    private var worker: Thread? = null

    fun isPlaying(): Boolean = running.get() && currentType != AmbientSoundType.OFF

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0.05f, 1.0f)
    }

    fun start(type: AmbientSoundType, volume: Float = currentVolume) {
        currentVolume = volume.coerceIn(0.05f, 1.0f)
        if (type == AmbientSoundType.OFF) {
            stop()
            return
        }
        currentType = type
        if (running.get()) return
        running.set(true)
        worker = Thread({
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track.play()

                val chunk = ShortArray(1024)
                val rng = Random()
                var brownLast = 0f
                var rainLp = 0f
                var dropEnv = 0f

                while (running.get()) {
                    val mode = currentType
                    val vol = currentVolume
                    if (mode == AmbientSoundType.OFF) break
                    for (i in chunk.indices) {
                        val white = rng.nextFloat() * 2f - 1f
                        val sample = when (mode) {
                            AmbientSoundType.WHITE -> {
                                // Ruído branco suavizado para conforto auditivo
                                rainLp = rainLp * 0.35f + white * 0.65f
                                rainLp * 0.30f
                            }
                            AmbientSoundType.BROWN -> {
                                brownLast = (brownLast + 0.045f * white).coerceIn(-1f, 1f)
                                brownLast *= 0.996f
                                brownLast * 0.85f
                            }
                            AmbientSoundType.RAIN -> {
                                // Base de chuva constante + gotas esporádicas
                                brownLast = (brownLast + 0.08f * white).coerceIn(-1f, 1f)
                                brownLast *= 0.985f
                                rainLp = rainLp * 0.72f + white * 0.28f
                                if (rng.nextInt(900) == 0) {
                                    dropEnv = 0.45f + rng.nextFloat() * 0.35f
                                }
                                val drop = dropEnv * white * 0.55f
                                dropEnv *= 0.992f
                                (brownLast * 0.48f + rainLp * 0.24f + drop).coerceIn(-1f, 1f)
                            }
                            AmbientSoundType.OFF -> 0f
                        }
                        val scaled = (sample * vol * 26000f).toInt().coerceIn(-32767, 32767)
                        chunk[i] = scaled.toShort()
                    }
                    track.write(chunk, 0, chunk.size)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { track?.stop() }
                runCatching { track?.release() }
                running.set(false)
            }
        }, "DLNotes-AmbientNoise").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        currentType = AmbientSoundType.OFF
        running.set(false)
        worker = null
    }
}

// ============================================================================
// 2. PAINEL DE PROGRESSO DE ESTUDO & SEQUÊNCIA (STREAK)
// ============================================================================

data class DayStudyStat(
    val dateKey: String,
    val dayLabel: String,
    val minutes: Int,
    val reviews: Int
)

data class StudyStatsSnapshot(
    val totalMinutes: Int,
    val totalReviews: Int,
    val todayMinutes: Int,
    val currentStreak: Int,
    val bestStreak: Int,
    val last7Days: List<DayStudyStat>
)

/**
 * Função pura (testável em unit tests) que calcula a sequência atual (streak)
 * e o recorde histórico a partir de um conjunto de datas "yyyy-MM-dd".
 */
fun computeStudyStreak(activeDays: Set<String>, todayKey: String): Pair<Int, Int> {
    if (activeDays.isEmpty()) return 0 to 0
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val parsedDays = activeDays.mapNotNull { key ->
        runCatching { sdf.parse(key)?.time }.getOrNull()?.let { key to it }
    }.sortedBy { it.second }
    if (parsedDays.isEmpty()) return 0 to 0

    // Calcula melhor sequência (bestStreak)
    var best = 1
    var run = 1
    val oneDayMs = 86_400_000L
    for (i in 1 until parsedDays.size) {
        val diffDays = kotlin.math.round((parsedDays[i].second - parsedDays[i - 1].second).toDouble() / oneDayMs).toInt()
        if (diffDays == 1) {
            run++
            if (run > best) best = run
        } else if (diffDays > 1) {
            run = 1
        }
    }

    // Calcula sequência atual contando a partir de hoje (ou ontem, se ainda não estudou hoje)
    val todayMs = runCatching { sdf.parse(todayKey)?.time }.getOrNull() ?: return 0 to best
    val daySetMs = parsedDays.map { kotlin.math.round(it.second.toDouble() / oneDayMs).toLong() }.toSet()
    val todayDayNum = kotlin.math.round(todayMs.toDouble() / oneDayMs).toLong()
    val startDay = when {
        todayDayNum in daySetMs -> todayDayNum
        (todayDayNum - 1L) in daySetMs -> todayDayNum - 1L
        else -> return 0 to best
    }
    var current = 0
    var cursor = startDay
    while (cursor in daySetMs) {
        current++
        cursor--
    }
    return current to max(best, current)
}

object StudyStatsStore {
    private const val PREFS = "dlnotes_study_stats"
    private const val KEY_MINUTES_JSON = "minutes_by_day"
    private const val KEY_REVIEWS_JSON = "reviews_by_day"

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun recordFocusMinutes(context: Context, minutes: Int) {
        if (minutes <= 0) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString(KEY_MINUTES_JSON, "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val key = todayKey()
        obj.put(key, obj.optInt(key, 0) + minutes)
        prefs.edit().putString(KEY_MINUTES_JSON, obj.toString()).apply()
    }

    fun recordReviewSession(context: Context, cardsReviewed: Int = 1) {
        if (cardsReviewed <= 0) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString(KEY_REVIEWS_JSON, "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val key = todayKey()
        obj.put(key, obj.optInt(key, 0) + cardsReviewed)
        prefs.edit().putString(KEY_REVIEWS_JSON, obj.toString()).apply()
    }

    fun loadSnapshot(context: Context): StudyStatsSnapshot {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val minObj = runCatching { JSONObject(prefs.getString(KEY_MINUTES_JSON, "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val revObj = runCatching { JSONObject(prefs.getString(KEY_REVIEWS_JSON, "{}") ?: "{}") }
            .getOrDefault(JSONObject())

        var totalMin = 0
        var totalRev = 0
        val activeDays = mutableSetOf<String>()

        minObj.keys().forEach { k ->
            val v = minObj.optInt(k, 0)
            if (v > 0) {
                totalMin += v
                activeDays += k
            }
        }
        revObj.keys().forEach { k ->
            val v = revObj.optInt(k, 0)
            if (v > 0) {
                totalRev += v
                activeDays += k
            }
        }

        val today = todayKey()
        val (curStreak, bestStreak) = computeStudyStreak(activeDays, today)

        val sdfKey = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val sdfDay = SimpleDateFormat("EEE", Locale.Builder().setLanguage("pt").setRegion("BR").build())
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -6)
        val last7 = (0 until 7).map {
            val k = sdfKey.format(cal.time)
            val label = sdfDay.format(cal.time).replace(".", "").take(3)
                .replaceFirstChar { c -> c.uppercase() }
            val stat = DayStudyStat(
                dateKey = k,
                dayLabel = label,
                minutes = minObj.optInt(k, 0),
                reviews = revObj.optInt(k, 0)
            )
            cal.add(Calendar.DAY_OF_YEAR, 1)
            stat
        }

        return StudyStatsSnapshot(
            totalMinutes = totalMin,
            totalReviews = totalRev,
            todayMinutes = minObj.optInt(today, 0),
            currentStreak = curStreak,
            bestStreak = bestStreak,
            last7Days = last7
        )
    }
}

@Composable
fun StudyProgressDialog(
    context: Context,
    onDismiss: () -> Unit
) {
    val stats = remember { StudyStatsStore.loadSnapshot(context) }
    val maxDayMin = remember(stats) { stats.last7Days.maxOfOrNull { it.minutes }?.coerceAtLeast(10) ?: 10 }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.EmojiEvents, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Progresso de Estudo", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 3 cards principais
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudyMetricCard(
                        title = "Sequência",
                        value = "${stats.currentStreak}d",
                        subtitle = "Recorde: ${stats.bestStreak}d",
                        accent = Color(0xFFEA580C),
                        modifier = Modifier.weight(1f)
                    )
                    StudyMetricCard(
                        title = "Hoje",
                        value = "${stats.todayMinutes}m",
                        subtitle = "Foco total",
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    StudyMetricCard(
                        title = "Revisões",
                        value = "${stats.totalReviews}",
                        subtitle = "Cartões",
                        accent = Color(0xFF059669),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Gráfico de barras dos últimos 7 dias
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Últimos 7 dias (minutos)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Total: ${stats.totalMinutes / 60}h ${stats.totalMinutes % 60}m",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(92.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            stats.last7Days.forEach { day ->
                                val frac = (day.minutes.toFloat() / maxDayMin.toFloat()).coerceIn(0.06f, 1f)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Bottom,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (day.minutes > 0) {
                                        Text(
                                            "${day.minutes}",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(18.dp)
                                            .height((56f * frac).dp)
                                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                            .background(
                                                if (day.minutes > 0) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                            )
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        day.dayLabel,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    "Dica: os minutos do Pomodoro e as sessões de Revisão Ativa (Flashcards) são registrados automaticamente aqui.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )
}

@Composable
private fun StudyMetricCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.10f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = accent)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = accent)
            Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

// ============================================================================
// 3. LEITURA EM VOZ ALTA (TTS — Text-to-Speech)
// ============================================================================

/**
 * Divide o texto da nota em parágrafos não vazios para navegação por trechos no TTS.
 * Função pura testável em unit tests.
 */
fun splitNoteParagraphs(fullText: String): List<String> =
    fullText.split(Regex("\\n+"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }

/**
 * Dado o texto completo e a posição do cursor (em caracteres), retorna:
 * (índice do parágrafo 0-based onde está o cursor, texto a partir desse parágrafo).
 * Função pura testável em unit tests.
 */
fun extractTextFromCursorParagraph(fullText: String, cursorOffset: Int): Pair<Int, String> {
    if (fullText.isBlank()) return 0 to ""
    val safeOffset = cursorOffset.coerceIn(0, fullText.length)
    val lineStart = fullText.lastIndexOf('\n', (safeOffset - 1).coerceAtLeast(0))
        .let { if (it < 0 || safeOffset == 0) 0 else it + 1 }
    val before = fullText.substring(0, lineStart)
    val paragraphIdx = splitNoteParagraphs(before).size
    val remainder = fullText.substring(lineStart).trim()
    return if (remainder.isNotBlank()) paragraphIdx to remainder else 0 to fullText.trim()
}

class TtsReaderController(
    context: Context,
    private val onStateChanged: (isSpeaking: Boolean) -> Unit,
    private val onFinished: () -> Unit = {}
) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null
    private var speechRate: Float = 1.0f
    private var manuallyStopped = false
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale.Builder().setLanguage("pt").setRegion("BR").build())
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { onStateChanged(true) }
                    }
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == "dlnotes_tts_last") {
                            mainHandler.post {
                                onStateChanged(false)
                                if (!manuallyStopped) onFinished()
                            }
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { onStateChanged(false) }
                    }
                })
                ready = true
                pendingText?.let {
                    pendingText = null
                    speak(it, speechRate)
                }
            }
        }
    }

    fun speak(rawText: String, rate: Float = speechRate) {
        val clean = rawText.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) {
            onStateChanged(false)
            return
        }
        manuallyStopped = false
        speechRate = rate.coerceIn(0.75f, 2.0f)
        if (!ready) {
            pendingText = clean
            return
        }
        val engine = tts ?: return
        engine.setSpeechRate(speechRate)
        engine.stop()
        val maxLen = min(3000, TextToSpeech.getMaxSpeechInputLength() - 100).coerceAtLeast(800)
        val chunks = mutableListOf<String>()
        var idx = 0
        while (idx < clean.length) {
            val end = min(clean.length, idx + maxLen)
            val splitAt = if (end < clean.length) {
                val lastSpace = clean.lastIndexOf(' ', end)
                if (lastSpace > idx + 200) lastSpace else end
            } else end
            chunks += clean.substring(idx, splitAt).trim()
            idx = splitAt
        }
        chunks.forEachIndexed { i, chunk ->
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val id = if (i == chunks.lastIndex) "dlnotes_tts_last" else "dlnotes_tts_$i"
            engine.speak(chunk, mode, null, id)
        }
        onStateChanged(true)
    }

    fun setRate(rate: Float, restartText: String? = null) {
        speechRate = rate.coerceIn(0.75f, 2.0f)
        tts?.setSpeechRate(speechRate)
        if (!restartText.isNullOrBlank()) {
            speak(restartText, speechRate)
        }
    }

    fun stop() {
        manuallyStopped = true
        pendingText = null
        runCatching { tts?.stop() }
        onStateChanged(false)
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }
}

/**
 * Calcula quantos pixels a página deve deslizar por frame no modo de rolagem automática do TTS.
 * Base: 28 dp/seg no multiplicador 1.0x (ajustável de 0.3x a 4.0x). Função pura testável.
 */
fun computeAutoScrollDeltaPx(
    speedMultiplier: Float,
    frameMs: Long,
    densityScale: Float
): Float {
    val safeSpeed = speedMultiplier.coerceIn(0.3f, 4.0f)
    val safeFrameSec = (frameMs.coerceIn(8L, 100L)) / 1000f
    val baseDpPerSec = 28f
    return baseDpPerSec * safeSpeed * densityScale.coerceAtLeast(1f) * safeFrameSec
}

@Composable
fun TtsFloatingBar(
    label: String,
    isSpeaking: Boolean,
    rate: Float,
    canPrev: Boolean = false,
    canNext: Boolean = false,
    visiblePagePrompt: String? = null,
    autoScrollEnabled: Boolean = false,
    autoScrollSpeed: Float = 1.0f,
    onToggleAutoScroll: () -> Unit = {},
    onAutoScrollSpeedChange: (Float) -> Unit = {},
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    onJumpToVisiblePage: () -> Unit = {},
    onPickStartPage: (() -> Unit)? = null,
    onTogglePlay: () -> Unit,
    onCycleRate: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showScrollSlider by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.Default.RecordVoiceOver,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 122.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .let { m -> if (onPickStartPage != null) m.clickable(onClick = onPickStartPage) else m }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
                if (canPrev || canNext) {
                    IconButton(onClick = onPrev, enabled = canPrev, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.SkipPrevious, "Anterior", modifier = Modifier.size(18.dp))
                    }
                }
                FilledTonalIconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        if (isSpeaking) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (isSpeaking) "Parar leitura" else "Ouvir",
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (canPrev || canNext) {
                    IconButton(onClick = onNext, enabled = canNext, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.SkipNext, "Próxima", modifier = Modifier.size(18.dp))
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    modifier = Modifier.clickable(onClick = onCycleRate)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.2gx", rate),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
                // Botão de Rolagem Automática (Teleprompter)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (autoScrollEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    modifier = Modifier.clickable {
                        if (!autoScrollEnabled) {
                            onToggleAutoScroll()
                            showScrollSlider = true
                        } else if (!showScrollSlider) {
                            showScrollSlider = true
                        } else {
                            showScrollSlider = false
                            onToggleAutoScroll()
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            Icons.Default.KeyboardDoubleArrowDown,
                            contentDescription = "Rolagem automática",
                            tint = if (autoScrollEnabled) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        if (autoScrollEnabled) {
                            Text(
                                text = String.format(Locale.US, "%.1fx", autoScrollSpeed),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Fechar leitura",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (autoScrollEnabled && showScrollSlider) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 290.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "Descida:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = autoScrollSpeed,
                        onValueChange = onAutoScrollSpeedChange,
                        valueRange = 0.4f..3.0f,
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                    TextButton(
                        onClick = {
                            onToggleAutoScroll()
                            showScrollSlider = false
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(24.dp)
                    ) {
                        Text("Off", fontSize = 11.sp)
                    }
                }
            }
            if (visiblePagePrompt != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onJumpToVisiblePage)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            visiblePagePrompt,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 4. HISTÓRICO DE DESFAZER / REFAZER PARA TEXTO RICO DIGITADO
// ============================================================================

/**
 * Pilha leve de Desfazer / Refazer para edições de texto HTML do editor.
 * Função/classe pura 100% testável em unit tests.
 */
class TextHistoryBuffer(private val maxEntries: Int = 30) {
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var lastCommitted: String? = null

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun reset(initialHtml: String) {
        undoStack.clear()
        redoStack.clear()
        lastCommitted = initialHtml
    }

    fun record(newHtml: String) {
        val prev = lastCommitted
        if (prev == null) {
            lastCommitted = newHtml
            return
        }
        if (newHtml == prev) return
        if (undoStack.size >= maxEntries) undoStack.removeFirst()
        undoStack.addLast(prev)
        redoStack.clear()
        lastCommitted = newHtml
    }

    fun undo(currentHtml: String): String? {
        if (undoStack.isEmpty()) return null
        val prev = undoStack.removeLast()
        if (redoStack.size >= maxEntries) redoStack.removeFirst()
        redoStack.addLast(currentHtml)
        lastCommitted = prev
        return prev
    }

    fun redo(currentHtml: String): String? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        if (undoStack.size >= maxEntries) undoStack.removeFirst()
        undoStack.addLast(currentHtml)
        lastCommitted = next
        return next
    }
}

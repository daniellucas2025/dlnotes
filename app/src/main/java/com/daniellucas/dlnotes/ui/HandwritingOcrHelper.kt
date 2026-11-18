package com.daniellucas.dlnotes.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * Converte traços manuscritos selecionados em texto editável offline via ML Kit Text Recognition.
 */
suspend fun recognizeStrokesText(strokes: List<InkStroke>): String = withContext(Dispatchers.Default) {
    if (strokes.isEmpty()) return@withContext ""
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (s in strokes) {
        for (p in s.points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
    }
    val w = (maxX - minX).coerceAtLeast(16f)
    val h = (maxY - minY).coerceAtLeast(16f)
    val targetScale = (320f / max(w, h)).coerceIn(1.2f, 3.0f)
    val pad = 36f
    val bmpW = ((w * targetScale) + pad * 2f).toInt().coerceIn(96, 1600)
    val bmpH = ((h * targetScale) + pad * 2f).toInt().coerceIn(96, 1600)

    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.WHITE)

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    for (s in strokes) {
        val pts = s.points
        if (pts.isEmpty()) continue
        paint.strokeWidth = (s.width * targetScale).coerceIn(3f, 18f)
        if (pts.size == 1) {
            canvas.drawCircle(
                (pts[0].x - minX) * targetScale + pad,
                (pts[0].y - minY) * targetScale + pad,
                paint.strokeWidth * 0.5f,
                paint
            )
        } else {
            val path = Path()
            path.moveTo((pts[0].x - minX) * targetScale + pad, (pts[0].y - minY) * targetScale + pad)
            for (i in 1 until pts.size) {
                path.lineTo((pts[i].x - minX) * targetScale + pad, (pts[i].y - minY) * targetScale + pad)
            }
            canvas.drawPath(path, paint)
        }
    }

    try {
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bmp, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.text.trim())
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume("")
                }
        }
    } finally {
        bmp.recycle()
    }
}

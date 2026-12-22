package com.adrien.assistant.data.preferences

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class ExtractedPalette(
    val primaryHex: Long,
    val secondaryHex: Long,
    val accentHex: Long,
)

/**
 * Extraction locale (100 % hors ligne, zéro dépendance externe) des 3 couleurs
 * dominantes d'une image importée, avec sous-échantillonnage strict anti-OOM.
 */
object ImageColorExtractor {
    private const val TARGET_MAX_SIDE_PX = 96

    suspend fun extractFromUri(context: Context, uri: Uri): Result<ExtractedPalette> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                } ?: throw IllegalStateException("Image illisible.")

                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                require(maxSide > 0) { "Dimensions d’image invalides." }

                var sampleSize = 1
                while (maxSide / sampleSize > TARGET_MAX_SIDE_PX) {
                    sampleSize *= 2
                }

                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bitmap: Bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                } ?: throw IllegalStateException("Impossible de décoder l’image.")

                try {
                    extractFromBitmap(bitmap)
                } finally {
                    bitmap.recycle()
                }
            }
        }

    private fun extractFromBitmap(bitmap: Bitmap): ExtractedPalette {
        // Regroupement par teinte HSV (24 secteurs de 15°) pondéré par saturation et luminosité équilibrée
        val bucketCounts = FloatArray(24)
        val bucketSumR = FloatArray(24)
        val bucketSumG = FloatArray(24)
        val bucketSumB = FloatArray(24)
        val hsv = FloatArray(3)

        val stepX = maxOf(1, bitmap.width / 48)
        val stepY = maxOf(1, bitmap.height / 48)

        for (y in 0 until bitmap.height step stepY) {
            for (x in 0 until bitmap.width step stepX) {
                val pixel = bitmap.getPixel(x, y)
                if (Color.alpha(pixel) < 128) continue
                Color.colorToHSV(pixel, hsv)
                val sat = hsv[1]
                val value = hsv[2]
                // Écarte le noir pur, le blanc brûlé et le gris neutre
                if (value < 0.16f || value > 0.96f || sat < 0.14f) continue
                val weight = sat * (1f - abs(value - 0.58f))
                val bucket = ((hsv[0] / 15f).toInt()).coerceIn(0, 23)
                bucketCounts[bucket] += weight
                bucketSumR[bucket] += Color.red(pixel) * weight
                bucketSumG[bucket] += Color.green(pixel) * weight
                bucketSumB[bucket] += Color.blue(pixel) * weight
            }
        }

        val ranked = (0 until 24)
            .filter { bucketCounts[it] > 0f }
            .sortedByDescending { bucketCounts[it] }

        if (ranked.isEmpty()) {
            // Repli sobre sur la palette cyan / magenta / indigo
            return ExtractedPalette(
                primaryHex = AccentPreset.NEON_WAVE.primaryHex,
                secondaryHex = AccentPreset.NEON_WAVE.secondaryHex,
                accentHex = AccentPreset.NEON_WAVE.accentHex,
            )
        }

        fun colorOf(bucket: Int): Long {
            val w = bucketCounts[bucket]
            val r = (bucketSumR[bucket] / w).toInt().coerceIn(0, 255)
            val g = (bucketSumG[bucket] / w).toInt().coerceIn(0, 255)
            val b = (bucketSumB[bucket] / w).toInt().coerceIn(0, 255)
            return Color.argb(255, r, g, b).toLong() and 0xFFFFFFFFL
        }

        val primaryIdx = ranked.first()
        val secondaryIdx = ranked.firstOrNull { angularDistance(it, primaryIdx) >= 3 }
            ?: ranked.getOrElse(1) { primaryIdx }
        val accentIdx = ranked.firstOrNull {
            angularDistance(it, primaryIdx) >= 3 && angularDistance(it, secondaryIdx) >= 3
        } ?: ranked.getOrElse(2) { secondaryIdx }

        val p = colorOf(primaryIdx)
        val s = colorOf(secondaryIdx)
        val a = colorOf(accentIdx)
        return ExtractedPalette(primaryHex = p, secondaryHex = s, accentHex = a)
    }

    private fun angularDistance(b1: Int, b2: Int): Int {
        val diff = abs(b1 - b2)
        return minOf(diff, 24 - diff)
    }
}

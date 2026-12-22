package com.adrien.assistant.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class VisionSource(val label: String) {
    PHOTO("Photo"),
    VIDEO("Vidéo"),
    SCREEN("Écran"),
}

data class VisionAnalysisResult(
    val source: VisionSource,
    val summary: String,
    val details: String,
    val dominantHex: Int,
    val sampledFrames: Int,
    val budgetFrames: Int,
    val isProtectedScreenLikely: Boolean = false,
    val keyframeTimestampsMs: List<Long> = emptyList(),
    val thumbnail: Bitmap? = null,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Machine à états explicite du pipeline Vision unifié (9 états).
 */
sealed interface VisionState {
    data object Idle : VisionState
    data object AwaitingConsent : VisionState
    data object CapturingScreen : VisionState
    data class SamplingVideo(val sampled: Int, val budget: Int) : VisionState
    data class Analyzing(val source: VisionSource, val sampledFrames: Int, val budgetFrames: Int) : VisionState
    data class ResultReady(val result: VisionAnalysisResult) : VisionState
    data class Error(val reason: String) : VisionState
    data class PermissionDenied(val reason: String) : VisionState
    data class StoppedBySystem(val reason: String) : VisionState
}

/**
 * Contrat interchangeable pour brancher un futur backend IA serveur
 * sans modifier l'UI ni AdrienViewModel.
 */
interface VisionAnalyzer {
    suspend fun analyzePhoto(context: Context, uri: Uri): Result<VisionAnalysisResult>
    suspend fun analyzeVideo(
        context: Context,
        uri: Uri,
        maxFrames: Int = MAX_VIDEO_FRAMES,
        onProgress: (sampled: Int, budget: Int) -> Unit = { _, _ -> },
    ): Result<VisionAnalysisResult>
    suspend fun analyzeScreenBitmap(bitmap: Bitmap): Result<VisionAnalysisResult>

    companion object {
        const val MAX_VIDEO_FRAMES = 6
        const val MAX_PHOTO_BYTES = 15L * 1024L * 1024L // 15 Mo max
        const val PROTECTED_SCREEN_MESSAGE = "Écran protégé ou capture indisponible"
    }
}

private data class FrameStats(
    val width: Int,
    val height: Int,
    val avgLuminance: Float, // 0..255
    val stdContrast: Float,
    val dominantColor: Int,
    val isNearlyBlankOrProtected: Boolean,
)

/**
 * Analyseur local 100 % hors ligne (prêt pour un futur relais IA serveur).
 * Garde-fous :
 * - Validation MIME (image/*) et taille max 15 Mo avant décodage photo.
 * - Gestion propre des URI révoquées/expirées (SecurityException).
 * - Échantillonnage vidéo borné (max 6 frames) avec horodatages et annulation coopérative.
 * - Détection honnête des écrans protégés (FLAG_SECURE / bitmap vide ou noir).
 */
class LocalOfflineVisionPipeline : VisionAnalyzer {

    override suspend fun analyzePhoto(context: Context, uri: Uri): Result<VisionAnalysisResult> =
        withContext(Dispatchers.IO) {
            try {
                currentCoroutineContext().ensureActive()

                val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                if (mime != null && !mime.startsWith("image/", ignoreCase = true)) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Format non pris en charge ($mime). Sélectionne une image.")
                    )
                }

                val sizeBytes = queryFileSizeBytes(context, uri)
                if (sizeBytes != null && sizeBytes > VisionAnalyzer.MAX_PHOTO_BYTES) {
                    val sizeMb = (sizeBytes / (1024.0 * 1024.0) * 10).roundToInt() / 10.0
                    return@withContext Result.failure(
                        IllegalArgumentException("Photo trop volumineuse (${sizeMb} Mo). Limite : 15 Mo.")
                    )
                }

                val bitmap = decodeSampledBitmap(context, uri, maxDimension = 512)
                    ?: return@withContext Result.failure(
                        IllegalStateException("Impossible de décoder cette photo.")
                    )

                currentCoroutineContext().ensureActive()

                val stats = inspectFrame(bitmap)
                val thumb = createThumbnail(bitmap, maxDimension = 220)
                if (thumb !== bitmap) bitmap.recycle()

                val tone = luminanceLabel(stats.avgLuminance)
                val contrast = contrastLabel(stats.stdContrast)
                val sizeLabel = sizeBytes?.let {
                    val mb = (it / (1024.0 * 1024.0) * 10).roundToInt() / 10.0
                    " · $mb Mo"
                }.orEmpty()
                val summary = "Photo ${stats.width}×${stats.height}$sizeLabel · ambiance $tone, contraste $contrast."
                val details = "Dominante ${formatHex(stats.dominantColor)} · analyse locale hors ligne."

                Result.success(
                    VisionAnalysisResult(
                        source = VisionSource.PHOTO,
                        summary = summary,
                        details = details,
                        dominantHex = stats.dominantColor,
                        sampledFrames = 1,
                        budgetFrames = 1,
                        isProtectedScreenLikely = false,
                        thumbnail = thumb,
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: SecurityException) {
                Result.failure(
                    SecurityException("Accès à la photo expiré ou révoqué. Sélectionne à nouveau le fichier.")
                )
            } catch (err: Exception) {
                Result.failure(err)
            }
        }

    override suspend fun analyzeVideo(
        context: Context,
        uri: Uri,
        maxFrames: Int,
        onProgress: (sampled: Int, budget: Int) -> Unit,
    ): Result<VisionAnalysisResult> = withContext(Dispatchers.IO) {
        val budget = maxFrames.coerceIn(1, VisionAnalyzer.MAX_VIDEO_FRAMES)
        val retriever = MediaMetadataRetriever()
        var midThumb: Bitmap? = null
        try {
            currentCoroutineContext().ensureActive()

            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            if (mime != null && !mime.startsWith("video/", ignoreCase = true)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Format non pris en charge ($mime). Sélectionne une vidéo.")
                )
            }

            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L) ?: 0L

            val count = if (durationMs <= 1_000L) 1 else budget
            val statsList = mutableListOf<FrameStats>()
            val timestampsMs = mutableListOf<Long>()
            var prevSignature: IntArray? = null
            var motionAccum = 0f
            var motionComparisons = 0

            for (i in 0 until count) {
                currentCoroutineContext().ensureActive()

                val timeMs = if (count == 1) {
                    0L
                } else {
                    val ratio = i.toFloat() / (count - 1).toFloat()
                    (durationMs * ratio).toLong()
                }
                val timeUs = timeMs * 1_000L

                val rawFrame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: continue

                val scaled = createThumbnail(rawFrame, maxDimension = 220)
                if (scaled !== rawFrame) rawFrame.recycle()

                statsList.add(inspectFrame(scaled))
                timestampsMs.add(timeMs)

                val sig = frameSignature(scaled)
                prevSignature?.let { prev ->
                    motionAccum += signatureDelta(prev, sig)
                    motionComparisons++
                }
                prevSignature = sig

                if (midThumb == null || i == count / 2) {
                    midThumb?.recycle()
                    midThumb = scaled.copy(Bitmap.Config.ARGB_8888, false)
                }
                scaled.recycle()
                onProgress(statsList.size, budget)
            }

            if (statsList.isEmpty()) {
                midThumb?.recycle()
                return@withContext Result.failure(
                    IllegalStateException("Aucune frame clé lisible dans cette vidéo.")
                )
            }

            val avgLum = statsList.map { it.avgLuminance }.average().toFloat()
            val avgMotion = if (motionComparisons > 0) motionAccum / motionComparisons else 0f
            val motionLabel = when {
                avgMotion < 6f -> "scène quasi fixe"
                avgMotion < 22f -> "mouvement modéré"
                else -> "scène dynamique"
            }
            val sec = (durationMs / 1000.0 * 10).roundToInt() / 10.0
            val dominant = statsList[statsList.size / 2].dominantColor
            val formattedTimes = timestampsMs.joinToString(", ") { formatTimestampMs(it) }

            Result.success(
                VisionAnalysisResult(
                    source = VisionSource.VIDEO,
                    summary = "Vidéo ${sec}s · $motionLabel (${statsList.size}/$budget frames).",
                    details = "Ambiance ${luminanceLabel(avgLum)} · repères [$formattedTimes].",
                    dominantHex = dominant,
                    sampledFrames = statsList.size,
                    budgetFrames = budget,
                    isProtectedScreenLikely = false,
                    keyframeTimestampsMs = timestampsMs,
                    thumbnail = midThumb,
                )
            )
        } catch (ce: CancellationException) {
            midThumb?.recycle()
            throw ce
        } catch (_: SecurityException) {
            midThumb?.recycle()
            Result.failure(
                SecurityException("Accès à la vidéo expiré ou révoqué. Sélectionne à nouveau le fichier.")
            )
        } catch (err: Exception) {
            midThumb?.recycle()
            Result.failure(err)
        } finally {
            runCatching { retriever.release() }
        }
    }

    override suspend fun analyzeScreenBitmap(bitmap: Bitmap): Result<VisionAnalysisResult> =
        withContext(Dispatchers.IO) {
            try {
                currentCoroutineContext().ensureActive()
                if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                    return@withContext Result.success(
                        VisionAnalysisResult(
                            source = VisionSource.SCREEN,
                            summary = VisionAnalyzer.PROTECTED_SCREEN_MESSAGE,
                            details = "Capture vide ou déjà libérée par le système.",
                            dominantHex = Color.BLACK,
                            sampledFrames = 1,
                            budgetFrames = 1,
                            isProtectedScreenLikely = true,
                            thumbnail = null,
                        )
                    )
                }

                val stats = inspectFrame(bitmap)
                val scaled = createThumbnail(bitmap, maxDimension = 240)
                // Garantit une copie autonome : l'appelant recycle toujours `bitmap` après analyse
                val thumb = if (scaled === bitmap) {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    scaled
                }
                if (stats.isNearlyBlankOrProtected) {
                    Result.success(
                        VisionAnalysisResult(
                            source = VisionSource.SCREEN,
                            summary = VisionAnalyzer.PROTECTED_SCREEN_MESSAGE,
                            details = "Android bloque la capture sur certains écrans sensibles (FLAG_SECURE).",
                            dominantHex = Color.BLACK,
                            sampledFrames = 1,
                            budgetFrames = 1,
                            isProtectedScreenLikely = true,
                            thumbnail = thumb,
                        )
                    )
                } else {
                    Result.success(
                        VisionAnalysisResult(
                            source = VisionSource.SCREEN,
                            summary = "Capture écran ${stats.width}×${stats.height} · ${luminanceLabel(stats.avgLuminance)}.",
                            details = "Contraste ${contrastLabel(stats.stdContrast)} · dominante ${formatHex(stats.dominantColor)}.",
                            dominantHex = stats.dominantColor,
                            sampledFrames = 1,
                            budgetFrames = 1,
                            isProtectedScreenLikely = false,
                            thumbnail = thumb,
                        )
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                Result.failure(err)
            }
        }

    private fun queryFileSizeBytes(context: Context, uri: Uri): Long? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        val size = cursor.getLong(idx)
                        if (size >= 0L) return size
                    }
                }
            }
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length >= 0L) afd.length else null
            }
        }.getOrNull()
    }

    private fun decodeSampledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null

        var sampleSize = 1
        while ((w / sampleSize) > maxDimension || (h / sampleSize) > maxDimension) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }

    private fun createThumbnail(src: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide <= maxDimension) return src
        val scale = maxDimension.toFloat() / maxSide.toFloat()
        val targetW = (src.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (src.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, targetW, targetH, true)
    }

    private fun inspectFrame(bitmap: Bitmap): FrameStats {
        val stepX = (bitmap.width / 24).coerceAtLeast(1)
        val stepY = (bitmap.height / 24).coerceAtLeast(1)
        var sumLum = 0.0
        var sumLumSq = 0.0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0

        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val lum = 0.299 * r + 0.587 * g + 0.114 * b
                sumLum += lum
                sumLumSq += lum * lum
                sumR += r
                sumG += g
                sumB += b
                count++
                x += stepX
            }
            y += stepY
        }

        val safeCount = count.coerceAtLeast(1)
        val avgLum = (sumLum / safeCount).toFloat()
        val variance = (sumLumSq / safeCount - avgLum * avgLum).coerceAtLeast(0.0)
        val std = sqrt(variance).toFloat()
        val dominant = Color.rgb(
            (sumR / safeCount).toInt().coerceIn(0, 255),
            (sumG / safeCount).toInt().coerceIn(0, 255),
            (sumB / safeCount).toInt().coerceIn(0, 255),
        )
        // Heuristique FLAG_SECURE : image quasi entièrement noire / uniforme sans contraste
        val protectedLikely = avgLum < 3.5f && std < 2.5f

        return FrameStats(
            width = bitmap.width,
            height = bitmap.height,
            avgLuminance = avgLum,
            stdContrast = std,
            dominantColor = dominant,
            isNearlyBlankOrProtected = protectedLikely,
        )
    }

    private fun frameSignature(bitmap: Bitmap): IntArray {
        val sample = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        val out = IntArray(64)
        for (i in 0 until 64) {
            val px = sample.getPixel(i % 8, i / 8)
            out[i] = (0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)).toInt()
        }
        if (sample !== bitmap) sample.recycle()
        return out
    }

    private fun signatureDelta(a: IntArray, b: IntArray): Float {
        var diff = 0
        val n = minOf(a.size, b.size).coerceAtLeast(1)
        for (i in 0 until n) diff += abs(a[i] - b[i])
        return diff.toFloat() / n.toFloat()
    }

    private fun luminanceLabel(lum: Float): String = when {
        lum < 65f -> "sombre"
        lum < 170f -> "équilibrée"
        else -> "lumineuse"
    }

    private fun contrastLabel(std: Float): String = when {
        std < 28f -> "doux"
        std < 62f -> "équilibré"
        else -> "marqué"
    }

    private fun formatHex(color: Int): String =
        String.format("#%02X%02X%02X", Color.red(color), Color.green(color), Color.blue(color))
}

internal fun formatTimestampMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return String.format("%02d:%02d", minutes, seconds)
}

package com.example.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class FormatOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val type: String, // "video", "audio", "image"
    val extension: String,
    val downloadUrl: String
)

data class ExtractionResult(
    val title: String,
    val options: List<FormatOption>
)

object MediaExtractor {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun analyzeUrl(
        rawUrl: String,
        customEndpoint: String,
        onProgress: suspend (Int) -> Unit
    ): ExtractionResult = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim()
        onProgress(15)

        // 1. Si es un enlace directo multimedia
        val lower = cleanUrl.lowercase().substringBefore("?")
        if (lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mov")) {
            onProgress(100)
            return@withContext ExtractionResult(
                title = cleanUrl.substringAfterLast("/").substringBefore("?").ifBlank { "Video_DownAll.mp4" },
                options = listOf(
                    FormatOption("hd", "Video HD (MP4)", "Calidad Original • MP4", "video", "mp4", cleanUrl)
                )
            )
        }
        if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".ogg")) {
            onProgress(100)
            return@withContext ExtractionResult(
                title = cleanUrl.substringAfterLast("/").substringBefore("?").ifBlank { "Audio_DownAll.mp3" },
                options = listOf(
                    FormatOption("mp3", "Audio mp3", "Alta Fidelidad • MP3", "audio", "mp3", cleanUrl)
                )
            )
        }
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp")) {
            onProgress(100)
            return@withContext ExtractionResult(
                title = cleanUrl.substringAfterLast("/").substringBefore("?").ifBlank { "Imagen_DownAll.png" },
                options = listOf(
                    FormatOption("img", "Picture png / Diapositivas", "Imagen Original • PNG", "image", "png", cleanUrl)
                )
            )
        }

        onProgress(35)

        // 2. Si el usuario configuró un backend propio con yt-dlp
        if (customEndpoint.isNotBlank()) {
            try {
                val payload = JSONObject().put("url", cleanUrl).toString()
                val req = Request.Builder()
                    .url(customEndpoint.trim())
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("Accept", "application/json")
                    .build()

                onProgress(65)
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bodyStr = resp.body?.string().orEmpty()
                        val json = JSONObject(bodyStr)
                        val title = json.optString("title", "Multimedia DownAll")
                        val options = mutableListOf<FormatOption>()

                        val hdUrl = json.optString("video_hd", json.optString("url", ""))
                        val sdUrl = json.optString("video_sd", hdUrl)
                        val audioUrl = json.optString("audio_mp3", hdUrl)
                        val picUrl = json.optString("picture_png", "")

                        if (hdUrl.isNotBlank()) {
                            options.add(FormatOption("hd", "Video HD (MP4)", "1080p / 720p • MP4", "video", "mp4", hdUrl))
                        }
                        if (sdUrl.isNotBlank()) {
                            options.add(FormatOption("sd", "Video SD (MP4)", "480p / 360p • MP4", "video", "mp4", sdUrl))
                        }
                        if (audioUrl.isNotBlank()) {
                            options.add(FormatOption("mp3", "Audio mp3", "128kbps / 320kbps • MP3", "audio", "mp3", audioUrl))
                        }
                        if (picUrl.isNotBlank()) {
                            options.add(FormatOption("pic", "Picture png / Diapositivas", "Carrusel / Portada • PNG", "image", "png", picUrl))
                        }

                        if (options.isNotEmpty()) {
                            onProgress(100)
                            return@withContext ExtractionResult(title, options)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        onProgress(70)

        // 3. Resolución ligera mediante metadatos OpenGraph / HTML público
        var resolvedTitle = "Video_DownAll_${System.currentTimeMillis() / 1000}"
        var ogVideo = ""
        var ogImage = ""

        try {
            val req = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val html = resp.body?.string().orEmpty()
                    val titleMatch = Regex("<title>(.*?)</title>", RegexOption.IGNORE_CASE).find(html)
                    if (titleMatch != null) {
                        resolvedTitle = titleMatch.groupValues[1]
                            .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ _-]"), "")
                            .trim()
                            .take(45)
                            .ifBlank { resolvedTitle }
                    }
                    val vidMatch = Regex("""property=["']og:video(?::secure_url)?["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
                    if (vidMatch != null) ogVideo = vidMatch.groupValues[1].replace("&amp;", "&")

                    val imgMatch = Regex("""property=["']og:image["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
                    if (imgMatch != null) ogImage = imgMatch.groupValues[1].replace("&amp;", "&")
                }
            }
        } catch (_: Exception) {
        }

        onProgress(95)

        val videoTarget = ogVideo.ifBlank { cleanUrl }
        val imageTarget = ogImage.ifBlank { cleanUrl }

        val list = listOf(
            FormatOption("hd", "Video HD (MP4)", "Alta Definición • MP4", "video", "mp4", videoTarget),
            FormatOption("sd", "Video SD (MP4)", "Estándar • MP4", "video", "mp4", videoTarget),
            FormatOption("mp3", "Audio mp3", "Pista de Audio • MP3", "audio", "mp3", videoTarget),
            FormatOption("pic", "Picture png / Diapositivas", "Miniatura / Diapositiva • PNG", "image", "png", imageTarget)
        )

        onProgress(100)
        ExtractionResult(resolvedTitle, list)
    }
}

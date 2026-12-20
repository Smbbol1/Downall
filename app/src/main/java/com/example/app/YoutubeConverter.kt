package com.example.app

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object YoutubeConverter {
    fun isYoutubeUrl(url: String): Boolean {
        val l = url.lowercase()
        return l.contains("youtube.com") || l.contains("youtu.be")
    }

    fun extractVideoId(url: String): String {
        return Regex("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1).orEmpty()
    }

    fun buildWatchUrl(vid: String): String {
        return "https://www." + "youtube" + ".com/watch?v=" + vid
    }

    suspend fun convert(rawUrl: String, onProgress: suspend (Int) -> Unit): ExtractionResult? {
        return withContext(Dispatchers.IO) {
            try {
                val vid = extractVideoId(rawUrl)
                if (vid.isEmpty()) return@withContext null
                val cleanUrl = buildWatchUrl(vid)
                onProgress(20)

                val request = YoutubeDLRequest(cleanUrl)
                request.addOption("--extractor-args", "youtube:player_client=android_vr")
                request.addOption("--no-playlist")
                request.addOption("--no-check-certificates")
                onProgress(45)

                val info = YoutubeDL.getInstance().getInfo(request)
                onProgress(80)

                val title = info.title.orEmpty().ifBlank { "YouTube_$vid" }
                val thumb = info.thumbnail.orEmpty().ifBlank {
                    "https://i." + "ytimg" + ".com/vi/" + vid + "/hqdefault.jpg"
                }

                val opts = mutableListOf(
                    FormatOption(
                        "yt_mp3",
                        "Audio MP3 (320kbps Real)",
                        "Solo Sonido • Convertido con FFmpeg",
                        "audio",
                        "mp3",
                        "ytdl://$vid|audio",
                        "MP3"
                    ),
                    FormatOption(
                        "yt_mp4_720",
                        "Video MP4 HD (720p)",
                        "Video + Audio • Directo YouTube",
                        "video",
                        "mp4",
                        "ytdl://$vid|720",
                        "720p"
                    ),
                    FormatOption(
                        "yt_mp4_480",
                        "Video MP4 (480p)",
                        "Video + Audio • Ligero",
                        "video",
                        "mp4",
                        "ytdl://$vid|480",
                        "480p"
                    )
                )

                onProgress(100)
                ExtractionResult(title, "YouTube • $vid", thumb, opts)
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }

    suspend fun downloadWithYtdl(
        ytdlSpec: String,
        targetFile: File,
        onProgress: suspend (Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val parts = ytdlSpec.removePrefix("ytdl://").split("|")
            val vid = parts.getOrNull(0).orEmpty()
            val mode = parts.getOrNull(1).orEmpty()
            if (vid.isEmpty()) return@withContext false

            val cleanUrl = buildWatchUrl(vid)
            val baseOut = File(targetFile.parentFile, targetFile.nameWithoutExtension + "_yt.%(ext)s")
            targetFile.parentFile?.listFiles()?.filter { it.name.startsWith(targetFile.nameWithoutExtension + "_yt.") }?.forEach { it.delete() }

            val req = YoutubeDLRequest(cleanUrl)
            req.addOption("--extractor-args", "youtube:player_client=android_vr")
            req.addOption("--no-playlist")
            req.addOption("--no-check-certificates")
            req.addOption("--no-part")
            req.addOption("-o", baseOut.absolutePath)

            if (mode == "audio") {
                req.addOption("-f", "bestaudio/best")
                req.addOption("-x")
                req.addOption("--audio-format", "mp3")
                req.addOption("--audio-quality", "0")
            } else {
                val maxH = mode.toIntOrNull() ?: 720
                req.addOption("-f", "best[height<=$maxH][ext=mp4]/best[ext=mp4]/best")
            }

            YoutubeDL.getInstance().execute(req, "ytdl_$vid") { progress, _, _ ->
                val pct = progress.toInt().coerceIn(1, 99)
                kotlinx.coroutines.runBlocking { onProgress(pct) }
            }

            val produced = targetFile.parentFile?.listFiles()
                ?.firstOrNull { it.name.startsWith(targetFile.nameWithoutExtension + "_yt.") && it.length() > 1024 }
                ?: return@withContext false

            produced.copyTo(targetFile, overwrite = true)
            produced.delete()
            onProgress(100)
            targetFile.exists() && targetFile.length() > 1024
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}

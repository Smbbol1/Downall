package com.example.app

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest

object YoutubeConverter {
    fun isYoutubeUrl(url: String): Boolean {
        val l = url.lowercase()
        return l.contains("youtube.com") || l.contains("youtu.be")
    }

    fun extractVideoId(url: String): String {
        return Regex("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1).orEmpty()
    }

    suspend fun convert(rawUrl: String, onProgress: suspend (Int) -> Unit): ExtractionResult? {
        return try {
            val vid = extractVideoId(rawUrl)
            if (vid.isEmpty()) return null
            val cleanUrl = "https://www." + "youtube" + ".com/watch?v=" + vid
            onProgress(25)

            val request = YoutubeDLRequest(cleanUrl)
            request.addOption("--extractor-args", "youtube:player_client=android_vr")
            request.addOption("--no-playlist")
            request.addOption("--no-check-certificates")
            onProgress(45)

            val info = YoutubeDL.getInstance().getInfo(request)
            onProgress(75)

            val title = info.title.orEmpty().ifBlank { "YouTube_$vid" }
            val thumb = info.thumbnail.orEmpty().ifBlank {
                "https://i." + "ytimg" + ".com/vi/" + vid + "/hqdefault.jpg"
            }

            val opts = mutableListOf<FormatOption>()
            val formats = info.formats.orEmpty()

            val bestAudio = formats
                .filter { !it.url.isNullOrBlank() && (it.vcodec == "none" || it.vcodec.isNullOrBlank()) && it.acodec != "none" && !it.acodec.isNullOrBlank() }
                .maxByOrNull { it.abr }
            if (bestAudio != null && !bestAudio.url.isNullOrBlank()) {
                val ext = bestAudio.ext.orEmpty().ifBlank { "m4a" }
                val kbps = if (bestAudio.abr > 0) "${bestAudio.abr.toInt()}kbps" else "Alta"
                opts.add(
                    FormatOption(
                        "yt_audio_best",
                        "Audio MP3 / M4A ($kbps)",
                        "Solo Sonido • Directo YouTube",
                        "audio",
                        ext,
                        bestAudio.url!!,
                        "AUDIO"
                    )
                )
            }

            val videoStreams = formats
                .filter { !it.url.isNullOrBlank() && it.vcodec != "none" && !it.vcodec.isNullOrBlank() && it.acodec != "none" && !it.acodec.isNullOrBlank() }
                .sortedByDescending { it.height }
            for ((idx, vf) in videoStreams.withIndex()) {
                val res = if (vf.height > 0) "${vf.height}p" else vf.formatNote.orEmpty().ifBlank { "HD" }
                val ext = vf.ext.orEmpty().ifBlank { "mp4" }
                opts.add(
                    FormatOption(
                        "yt_vid_$idx",
                        "Video MP4 ($res)",
                        "Video + Audio • Directo YouTube",
                        "video",
                        ext,
                        vf.url!!,
                        res
                    )
                )
            }

            onProgress(100)
            if (opts.isEmpty()) null else ExtractionResult(title, "YouTube • $vid", thumb, opts)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}

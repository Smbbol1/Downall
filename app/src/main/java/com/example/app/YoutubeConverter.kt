package com.example.app

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.ffmpeg.FFmpeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONObject


data class PlaylistVideoItem(val id: String, val title: String, var selected: Boolean = true)
data class PlaylistResult(val title: String, val items: List<PlaylistVideoItem>)

object YoutubeConverter {


    suspend fun mergeAudioFilesToMp3(inputs: List<File>, outputFile: File): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                if (inputs.isEmpty()) return@withContext false
                val listTxt = File(outputFile.parentFile, "concat_${System.currentTimeMillis()}.txt")
                listTxt.writeText(inputs.joinToString("\n") { "file '" + it.absolutePath.replace("'", "'\\''") + "'" })
                val nativeDir = AppController.appContext.applicationInfo.nativeLibraryDir
                val ffmpegBin = File(nativeDir, "libffmpeg.so").absolutePath
                val pb = ProcessBuilder(ffmpegBin, "-y", "-f", "concat", "-safe", "0", "-i", listTxt.absolutePath, "-vn", "-acodec", "libmp3lame", "-b:a", "192k", "-ar", "44100", "-ac", "2", "-write_xing", "1", outputFile.absolutePath)
                pb.environment()["LD_LIBRARY_PATH"] = nativeDir
                pb.redirectErrorStream(true)
                val proc = pb.start()
                proc.inputStream.bufferedReader().readText()
                proc.waitFor()
                listTxt.delete()
                if (outputFile.exists() && outputFile.length() > 0) return@withContext true
                outputFile.outputStream().use { out ->
                    inputs.filter { it.exists() }.forEach { f -> f.inputStream().use { it.copyTo(out) } }
                }
                outputFile.exists() && outputFile.length() > 0
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
    }

    fun extractPlaylistId(url: String): String {
        return Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1).orEmpty()
    }

    fun isPlaylistUrl(url: String): Boolean {
        return isYoutubeUrl(url.lowercase()) && extractPlaylistId(url).isNotBlank()
    }

    suspend fun fetchPlaylist(rawUrl: String, onProgress: suspend (Int) -> Unit): PlaylistResult? {
        return withContext(Dispatchers.IO) {
            try {
                val listId = extractPlaylistId(rawUrl.trim())
                if (listId.isBlank()) return@withContext null
                val cleanPlUrl = "https://www." + "youtube" + ".com/playlist?list=$listId"
                onProgress(20)
                val req = YoutubeDLRequest(cleanPlUrl)
                req.addOption("--flat-playlist")
                req.addOption("--dump-single-json")
                req.addOption("--ignore-errors")
                req.addOption("--no-check-certificates")
                onProgress(50)
                val resp = YoutubeDL.getInstance().execute(req, "ytdl_pl")
                onProgress(85)
                val rawOut = resp.out.orEmpty().trim()
                val jsonLine = rawOut.lines().lastOrNull { it.trim().startsWith("{") } ?: return@withContext null
                val root = JSONObject(jsonLine)
                val plTitle = root.optString("title").ifBlank { "Playlist YouTube" }
                val entries = root.optJSONArray("entries") ?: return@withContext null
                val list = mutableListOf<PlaylistVideoItem>()
                for (i in 0 until entries.length()) {
                    val obj = entries.optJSONObject(i) ?: continue
                    var vid = obj.optString("id").orEmpty()
                    if (vid.length != 11) {
                        val u = obj.optString("url").orEmpty()
                        vid = extractVideoId(u).ifBlank { vid }
                    }
                    val t = obj.optString("title").ifBlank { "Video ${i + 1}" }
                    if (vid.isNotBlank() && !t.contains("Private video", true) && !t.contains("Deleted video", true)) {
                        list.add(PlaylistVideoItem(vid, t, true))
                    }
                }
                onProgress(100)
                if (list.isEmpty()) null else PlaylistResult(plTitle, list)
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }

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
                req.addOption("-f", "bestvideo[height<=$maxH][ext=mp4]+bestaudio[ext=m4a]/best[height<=$maxH][ext=mp4]/best")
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

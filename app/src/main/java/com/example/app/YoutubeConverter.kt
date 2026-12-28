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


    var lastMergeError: String = ""
    var lastDownloadError: String = ""

    suspend fun mergeAudioFilesToMp3(inputs: List<File>, outputFile: File): Boolean = withContext(Dispatchers.IO) {
        lastMergeError = ""
        try {
            val valid = inputs.filter { it.exists() && it.length() > 1024 }
            if (valid.isEmpty()) { lastMergeError = "Sin pistas validas (${inputs.size})"; return@withContext false }
            if (outputFile.exists()) outputFile.delete()
            val ctx = AppController.appContext
            try { FFmpeg.getInstance().init(ctx) } catch (_: Exception) {}
            val nDir = ctx.applicationInfo.nativeLibraryDir
            val roots = listOfNotNull(ctx.noBackupFilesDir, ctx.filesDir, ctx.cacheDir)
            val allFiles = roots.flatMap { r -> r.walkTopDown().toList() }
            val ff = allFiles.firstOrNull { it.isFile && it.name == "ffmpeg" && it.canExecute() } ?: File(nDir, "libffmpeg.so")
            val soDirs = allFiles.filter { it.isFile && (it.name.startsWith("libav") || it.name.startsWith("libsw") || it.name.endsWith(".so")) }.mapNotNull { it.parentFile?.absolutePath }
            val libDirs = (listOfNotNull(nDir, ff.parentFile?.absolutePath) + soDirs).distinct().joinToString(":")
            val tmpDir = File(ctx.cacheDir, "merge_parts_${System.currentTimeMillis()}").apply { mkdirs() }
            val parts = mutableListOf<File>()
            for ((idx, f) in valid.withIndex()) {
                val partOut = File(tmpDir, "part_$idx.mp3")
                val pb1 = ProcessBuilder(listOf(ff.absolutePath, "-y", "-i", f.absolutePath, "-vn", "-c:a", "libmp3lame", "-b:a", "192k", "-ar", "44100", "-ac", "2", partOut.absolutePath)).apply { environment()["LD_LIBRARY_PATH"] = libDirs; redirectErrorStream(true) }
                val pr1 = pb1.start(); val log1 = pr1.inputStream.bufferedReader().readText(); pr1.waitFor()
                if (partOut.exists() && partOut.length() > 1024) parts.add(partOut) else lastMergeError = log1.takeLast(180)
            }
            if (parts.isEmpty()) { tmpDir.deleteRecursively(); return@withContext false }
            val listFile = File(tmpDir, "concat.txt")
            listFile.writeText(parts.joinToString("\n") { "file '" + it.absolutePath.replace("'", "'\\''") + "'" })
            val pb2 = ProcessBuilder(listOf(ff.absolutePath, "-y", "-f", "concat", "-safe", "0", "-i", listFile.absolutePath, "-c", "copy", outputFile.absolutePath)).apply { environment()["LD_LIBRARY_PATH"] = libDirs; redirectErrorStream(true) }
            val pr2 = pb2.start(); val log2 = pr2.inputStream.bufferedReader().readText(); pr2.waitFor()
            tmpDir.deleteRecursively()
            return@withContext if (outputFile.exists() && outputFile.length() > 1024) true else { lastMergeError = log2.takeLast(180); false }
        } catch (e: Exception) { lastMergeError = e.message ?: "Excepcion FFmpeg"; false }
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
                req.addOption("--no-warnings")
                req.addOption("--no-check-certificates")
                req.addOption("--extractor-args", "youtube:player_client=android,web")
                onProgress(50)
                val resp = YoutubeDL.getInstance().execute(req, "ytdl_pl")
                onProgress(85)
                val rawOut = resp.out.orEmpty().trim()
                val jsonLines = rawOut.lines().map { it.trim() }.filter { it.startsWith("{") }
                if (jsonLines.isEmpty()) return@withContext fetchPlaylistDirectHtml(listId)
                var plTitle = "Playlist Youtube"
                val list = mutableListOf<PlaylistVideoItem>()
                val singleRoot = JSONObject(jsonLines.last())
                plTitle = singleRoot.optString("title").ifBlank { plTitle }
                val entries = singleRoot.optJSONArray("entries")
                if (entries != null && entries.length() > 0) {
                    for (idx in 0 until entries.length()) {
                        val obj = entries.optJSONObject(idx) ?: continue
                        var vid = obj.optString("id").orEmpty()
                        if (vid.length != 11) vid = extractVideoId(obj.optString("url").orEmpty()).ifBlank { vid }
                        val t = obj.optString("title").ifBlank { "Video ${idx + 1}" }
                        if (vid.isNotBlank() && !t.contains("Private video", true) && !t.contains("Deleted video", true)) {
                            list.add(PlaylistVideoItem(vid, t, true))
                        }
                    }
                } else {
                    for ((idx, line) in jsonLines.withIndex()) {
                        val obj = JSONObject(line)
                        var vid = obj.optString("id").orEmpty()
                        if (vid.length != 11) vid = extractVideoId(obj.optString("url").orEmpty()).ifBlank { vid }
                        val t = obj.optString("title").ifBlank { "Video ${idx + 1}" }
                        if (vid.length == 11 && !t.contains("Private video", true) && !t.contains("Deleted video", true)) {
                            list.add(PlaylistVideoItem(vid, t, true))
                        }
                    }
                }
                onProgress(100)
                if (list.isEmpty()) fetchPlaylistDirectHtml(listId) else PlaylistResult(plTitle, list)
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }

    suspend fun extractSocialWithYtdl(u: String, pr: suspend (Int)->Unit): ExtractionResult? = withContext(Dispatchers.IO) {
        try { pr(35); val r = YoutubeDLRequest(u); r.addOption("--no-playlist"); r.addOption("--no-check-certificates"); r.addOption("--rm-cache-dir"); r.addOption("--socket-timeout", "15"); r.addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0 Safari/537.36"); val i = YoutubeDL.getInstance().getInfo(r); pr(80); val t = i.title.orEmpty().ifBlank { "Media_DownAll" }; val th = i.thumbnail.orEmpty(); val e = java.net.URLEncoder.encode(u, "UTF-8"); val o = listOf(FormatOption("soc_hd","Video MP4 HD","Calidad Alta","video","mp4","ytdlurl://$e|720","HD"),FormatOption("soc_sd","Video MP4 SD","Calidad Ligera","video","mp4","ytdlurl://$e|480","480p"),FormatOption("soc_mp3","Audio MP3","Solo Sonido","audio","mp3","ytdlurl://$e|audio","MP3")); pr(100); ExtractionResult(t, u, th, o) } catch (_: Exception) { null }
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
            val cf = java.io.File(AppController.appContext.filesDir, "social_cookies.txt"); if (cf.exists()) { if (cf.length() > 20L) request.addOption("--cookies", cf.absolutePath) }
                
                request.addOption("--no-playlist")
                request.addOption("--no-check-certificates")
            request.addOption("--extractor-args", "youtube:player_client=android_vr,ios,android")
            request.addOption("--rm-cache-dir")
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

    private fun fetchPlaylistDirectHtml(listId: String): PlaylistResult? {
        return try {
            val conn = (java.net.URL("https://youtube.com").openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 15000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            }
            if (conn.responseCode !in 200..299) return null
            val html = conn.inputStream.bufferedReader().readText()
            val list = mutableListOf<PlaylistVideoItem>()
            val seen = HashSet<String>()
            var pos = 0
            while (true) {
                val idx = html.indexOf("playlistVideoRenderer", pos)
                if (idx < 0) break
                pos = idx + 21
                val vp = html.indexOf("videoId", pos)
                if (vp < 0 || vp - pos > 80) continue
                val q1 = html.indexOf(34.toChar(), vp + 8)
                val q2 = if (q1 >= 0) html.indexOf(34.toChar(), q1 + 1) else -1
                if (q1 < 0 || q2 <= q1) continue
                val vid = html.substring(q1 + 1, q2)
                if (vid.length == 11 && seen.add(vid)) list.add(PlaylistVideoItem(vid, "Pista ${list.size + 1} ($vid)", true))
            }
            if (list.isEmpty()) null else PlaylistResult("Playlist YouTube", list)
        } catch (_: Exception) { null }
    }

    private fun fetchDirectAudioUrlInnertube(vid: String): String {
        val clients = listOf(
            Triple("TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0", "Mozilla/5.0 (SMART-TV; Linux; Tizen 5.0) AppleWebKit/537.36"),
            Triple("IOS", "19.29.1", "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X;)")
        )
        for ((cName, cVer, ua) in clients) {
            try {
                val conn = (java.net.URL("https://youtube.com").openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", ua)
                }
                val body = JSONObject().put("videoId", vid).put("context", JSONObject().put("client", JSONObject().put("clientName", cName).put("clientVersion", cVer).put("hl", "es").put("gl", "US"))).toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) continue
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val formats = json.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats") ?: continue
                var bestUrl = ""
                var bestBitrate = -1
                for (i in 0 until formats.length()) {
                    val f = formats.optJSONObject(i) ?: continue
                    val mime = f.optString("mimeType")
                    val u = f.optString("url")
                    if (mime.startsWith("audio/") && u.startsWith("http")) {
                        val br = f.optInt("bitrate", 0)
                        if (br > bestBitrate) { bestBitrate = br; bestUrl = u }
                    }
                }
                if (bestUrl.isNotEmpty()) return bestUrl
            } catch (_: Exception) {}
        }
        return ""
    }

    suspend fun downloadWithYtdl(
        ytdlSpec: String,
        targetFile: File,
        onProgress: suspend (Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        lastDownloadError = ""
        val isDir = ytdlSpec.startsWith("ytdlurl://"); val parts = ytdlSpec.removePrefix("ytdlurl://").removePrefix("ytdl://").split("|")
        val vid = parts.getOrNull(0).orEmpty()
        val mode = parts.getOrNull(1).orEmpty()
        if (vid.isEmpty()) return@withContext false

        val cleanUrl = if (isDir) java.net.URLDecoder.decode(vid, "UTF-8") else buildWatchUrl(vid)
        val plans = if (isDir) listOf("Social" to "") else listOf(
            "PlanA:tv_downgraded,web_safari,web_embedded" to "tv_downgraded,web_safari,web_embedded",
            "PlanB:mweb,tv" to "mweb,tv"
        )
        val errs = mutableListOf<String>()

        for ((label, clientArg) in plans) {
            try {
                val baseOut = File(targetFile.parentFile, targetFile.nameWithoutExtension + "_yt.%(ext)s")
                targetFile.parentFile?.listFiles()?.filter { it.name.startsWith(targetFile.nameWithoutExtension + "_yt.") }?.forEach { it.delete() }

                val req = YoutubeDLRequest(cleanUrl)
            val cf = java.io.File(AppController.appContext.filesDir, "social_cookies.txt"); if (cf.exists()) { if (cf.length() > 20L) req.addOption("--cookies", cf.absolutePath) }
                req.addOption("--no-playlist")
                req.addOption("--no-check-certificates")
                req.addOption("--no-part")
                req.addOption("--rm-cache-dir")
                if (!isDir) req.addOption("--extractor-args", "youtube:player_client=$clientArg")
                req.addOption("-o", baseOut.absolutePath)

                if (mode == "audio") {
                    req.addOption("-f", "bestaudio/best")
                } else {
                    val maxH = mode.toIntOrNull() ?: 720
                    req.addOption("-f", "bestvideo[height<=$maxH][ext=mp4]+bestaudio[ext=m4a]/best[height<=$maxH][ext=mp4]/best[height<=$maxH]/best")
                }

                YoutubeDL.getInstance().execute(req, "ytdl_${vid.hashCode()}_$label") { progress, _, _ ->
                    kotlinx.coroutines.runBlocking { onProgress(progress.toInt().coerceIn(1, 90)) }
                }

                val produced = targetFile.parentFile?.listFiles()
                    ?.firstOrNull { it.name.startsWith(targetFile.nameWithoutExtension + "_yt.") && it.length() > 1024 }
                if (produced == null) {
                    errs.add("$label: sin archivo")
                    continue
                }

                val okOut = if (mode == "audio" && targetFile.extension.equals("mp3", true) && !produced!!.extension.equals("mp3", true)) {
                    val conv = mergeAudioFilesToMp3(listOf(produced!!), targetFile)
                    if (!conv) errs.add("FFmpeg: $lastMergeError")
                    conv
                } else {
                    produced!!.copyTo(targetFile, overwrite = true)
                    true
                }
                produced.delete()
                if (okOut && targetFile.exists() && targetFile.length() > 1024) {
                    onProgress(100)
                    return@withContext true
                }
            } catch (e: Exception) {
                errs.add("$label: ${e.message?.take(120)}")
            }
        }

        if (mode == "audio") {
            try {
                val directUrl = fetchDirectAudioUrlInnertube(vid)
                if (directUrl.isNotEmpty()) {
                    val rawTmp = File(targetFile.parentFile, targetFile.nameWithoutExtension + "_raw.m4a")
                    val conn = (java.net.URL(directUrl).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 30000
                        setRequestProperty("User-Agent", "Mozilla/5.0")
                        setRequestProperty("Referer", "https://www.youtube.com/")
                    }
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { inp -> rawTmp.outputStream().use { out -> inp.copyTo(out) } }
                        if (rawTmp.exists() && rawTmp.length() > 1024) {
                            val okC = if (targetFile.extension.equals("mp3", true)) mergeAudioFilesToMp3(listOf(rawTmp), targetFile) else { rawTmp.copyTo(targetFile, true); true }
                            rawTmp.delete()
                            if (okC && targetFile.exists() && targetFile.length() > 1024) {
                                onProgress(100)
                                return@withContext true
                            }
                        }
                    } else {
                        errs.add("PlanC HTTP ${conn.responseCode}")
                    }
                    rawTmp.delete()
                } else {
                    errs.add("PlanC: sin stream Innertube")
                }
            } catch (e: Exception) {
                errs.add("PlanC: ${e.message?.take(120)}")
            }
        }

        lastDownloadError = errs.joinToString(" | ")
        false
    }
}

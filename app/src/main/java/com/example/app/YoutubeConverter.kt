package com.example.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object YoutubeConverter {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun isYoutubeUrl(url: String): Boolean {
        val l = url.lowercase()
        return l.contains("youtube.com") || l.contains("youtu.be")
    }

    fun extractVideoId(url: String): String {
        return Regex("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1).orEmpty()
    }

    suspend fun convert(rawUrl: String, onProgress: suspend (Int) -> Unit): ExtractionResult? {
        val vid = extractVideoId(rawUrl)
        if (vid.isEmpty()) return null
        val cleanUrl = "https://youtube.com"
        val thumb = "https://ytimg.com"

        onProgress(25)
        val innertube = tryInnertubeMultiClient(vid, thumb)
        if (innertube != null) { onProgress(100); return innertube }

        onProgress(55)
        val cobalt = tryCobalt(cleanUrl, vid, thumb)
        if (cobalt != null) { onProgress(100); return cobalt }

        onProgress(80)
        val invidious = tryInvidiousProxy(vid, thumb)
        if (invidious != null) { onProgress(100); return invidious }

        return null
    }

    private fun tryInnertubeMultiClient(vid: String, thumb: String): ExtractionResult? {
        val clients = listOf(
            Triple("IOS", "19.29.1", "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X;)"),
            Triple("ANDROID_VR", "1.56.21", "com.google.android.apps.youtube.vr.oculus/1.56.21 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip")
        )
        val api = "https://youtube.com"
        for ((cName, cVer, ua) in clients) {
            try {
                val bodyJson = "{\"videoId\":\"$vid\",\"context\":{\"client\":{\"clientName\":\"$cName\",\"clientVersion\":\"$cVer\",\"hl\":\"es\",\"gl\":\"US\"}}}"
                val req = Request.Builder()
                    .url(api)
                    .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("User-Agent", ua)
                    .header("X-YouTube-Client-Name", if (cName == "IOS") "5" else "28")
                    .header("X-YouTube-Client-Version", cVer)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val j = JSONObject(resp.body?.string().orEmpty())
                    val status = j.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
                    if (status != "OK") return@use
                    val title = j.optJSONObject("videoDetails")?.optString("title").orEmpty().ifBlank { "YouTube_$vid" }
                    val sd = j.optJSONObject("streamingData") ?: return@use
                    val opts = mutableListOf<FormatOption>()

                    val afmts = sd.optJSONArray("adaptiveFormats")
                    if (afmts != null) {
                        for (i in 0 until afmts.length()) {
                            val f = afmts.getJSONObject(i)
                            val u = f.optString("url")
                            val mime = f.optString("mimeType")
                            if (u.startsWith("http") && mime.contains("audio/mp4")) {
                                opts.add(FormatOption("it_mp3_$i", "Audio MP3 / M4A (Alta Calidad)", "Solo Sonido • Directo", "audio", "m4a", u, "AUDIO"))
                                break
                            }
                        }
                    }

                    val fmts = sd.optJSONArray("formats")
                    if (fmts != null) {
                        for (i in 0 until fmts.length()) {
                            val f = fmts.getJSONObject(i)
                            val u = f.optString("url")
                            val q = f.optString("qualityLabel", "HD")
                            if (u.startsWith("http")) {
                                opts.add(FormatOption("it_mp4_$i", "Video MP4 ($q)", "Video + Audio • MP4", "video", "mp4", u, q))
                            }
                        }
                    }
                    if (opts.isNotEmpty()) return ExtractionResult(title, "YouTube • $vid", thumb, opts)
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun tryCobalt(cleanUrl: String, vid: String, thumb: String): ExtractionResult? {
        val apis = listOf("https://cobalt.tools", "https://kwiatekmiki.com")
        for (api in apis) {
            try {
                val opts = mutableListOf<FormatOption>()
                for ((mode, fmt, id, title, desc) in listOf(
                    listOf("audio", "mp3", "yt_mp3", "YouTube Audio MP3", "Solo Sonido • 320kbps MP3"),
                    listOf("auto", "mp4", "yt_mp4", "YouTube Video MP4", "Video HD • MP4 con Audio")
                )) {
                    val body = "{\"url\":\"$cleanUrl\",\"downloadMode\":\"$mode\",\"audioFormat\":\"mp3\",\"videoQuality\":\"720\"}"
                    val req = Request.Builder()
                        .url(api)
                        .post(body.toRequestBody("application/json".toMediaType()))
                        .header("Accept", "application/json")
                        .header("Content-Type", "application/json")
                        .header("User-Agent", "Mozilla/5.0")
                        .build()
                    client.newCall(req).execute().use { r ->
                        val j = JSONObject(r.body?.string().orEmpty())
                        val dl = j.optString("url")
                        if (dl.startsWith("http")) {
                            opts.add(FormatOption(id, title, desc, mode, fmt, dl, if (fmt == "mp3") "MP3" else "HD"))
                        }
                    }
                }
                if (opts.isNotEmpty()) return ExtractionResult("YouTube_$vid", "YouTube • $vid", thumb, opts)
            } catch (_: Exception) {}
        }
        return null
    }

    private fun tryInvidiousProxy(vid: String, thumb: String): ExtractionResult? {
        val hosts = listOf("inv.nadeko.net", "invidious.nerdvpn.de", "invidious.jing.rocks", "yt.artemislena.eu")
        for (h in hosts) {
            try {
                val req = Request.Builder()
                    .url("https://$h/api/v1/videos/$vid")
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val j = JSONObject(r.body?.string().orEmpty())
                    val title = j.optString("title").ifBlank { "YouTube_$vid" }
                    val opts = mutableListOf<FormatOption>()
                    val af = j.optJSONArray("adaptiveFormats")
                    if (af != null) {
                        for (i in 0 until af.length()) {
                            val f = af.getJSONObject(i)
                            val u = f.optString("url")
                            if (u.startsWith("http") && f.optString("type").contains("audio")) {
                                opts.add(FormatOption("inv_a_$i", "Audio M4A", "Solo Sonido • Directo", "audio", "m4a", u, "M4A"))
                                break
                            }
                        }
                    }
                    val fmts = j.optJSONArray("formatStreams")
                    if (fmts != null) {
                        for (i in 0 until fmts.length()) {
                            val f = fmts.getJSONObject(i)
                            val u = f.optString("url")
                            val q = f.optString("qualityLabel", "Video")
                            if (u.startsWith("http")) {
                                opts.add(FormatOption("inv_v_$i", "Video MP4 ($q)", "MP4 con Audio", "video", "mp4", u, q))
                            }
                        }
                    }
                    if (opts.isNotEmpty()) return ExtractionResult(title, "YouTube • $vid", thumb, opts)
                }
            } catch (_: Exception) {}
        }
        return null
    }
}

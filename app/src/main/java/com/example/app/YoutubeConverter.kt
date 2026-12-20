package com.example.app


import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object YoutubeConverter {
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).followRedirects(true).build()

    fun isYoutubeUrl(url: String): Boolean {
        val l = url.lowercase()
        return l.contains("youtube.com") || l.contains("youtu.be")
    }

    fun extractVideoId(url: String): String {
        return Regex("(?:v=|youtu\\.be/|shorts/|embed/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1).orEmpty()
    }

        val vid = extractVideoId(rawUrl)
        if (vid.isEmpty()) return null
        val cleanUrl = "https://www.youtube." + "com/watch?v=" + vid
        val thumb = "https://i.ytimg." + "com/vi/" + vid + "/hqdefault.jpg"
        onProgress(35)
        val cob = tryCobalt(cleanUrl, vid, thumb)
        if (cob != null) { onProgress(100); return cob }
        onProgress(65)
        val inv = tryInvidiousProxy(vid, thumb)
        if (inv != null) { onProgress(100); return inv }
        onProgress(85)
        return tryInnertube(vid, thumb)
    }

        val apis = listOf("https://api.cobalt." + "tools/", "https://cobalt-api.kwiatekmiki." + "com/")
        for (api in apis) {
            try {
                for ((mode, fmt, id, title, desc) in listOf(
                    listOf("audio", "mp3", "yt_mp3", "YouTube Audio MP3", "Solo Sonido • 320kbps MP3"),
                    listOf("auto", "mp4", "yt_mp4", "YouTube Video MP4", "Video HD • MP4 con Audio")
                )) {
                    val body = "{\"url\":\"$cleanUrl\",\"downloadMode\":\"$mode\",\"audioFormat\":\"mp3\",\"videoQuality\":\"720\"}"
                    val req = Request.Builder().url(api).post(body.toRequestBody("application/json".toMediaType())).header("Accept", "application/json").header("Content-Type", "application/json").header("User-Agent", "Mozilla/5.0").build()
                    client.newCall(req).execute().use { r ->
                        val j = JSONObject(r.body?.string().orEmpty())
                        val dl = j.optString("url")
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

        val hosts = listOf("inv.nadeko." + "net", "invidious.nerdvpn." + "de", "invidious.jing." + "rocks")
        for (h in hosts) {
            try {
                val base = "https://" + h
                val req = Request.Builder().url(base + "/api/v1/videos/" + vid).header("User-Agent", "Mozilla/5.0").build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    val j = JSONObject(r.body?.string().orEmpty())
                    val title = j.optString("title").ifBlank { "YouTube_" + vid }
                    val opts = mutableListOf(
                    )
                }
            } catch (_: Exception) {}
        }
        return null
    }

        return try {
            val bodyJson = "{\"videoId\":\"$vid\",\"context\":{\"client\":{\"clientName\":\"ANDROID_TESTSUITE\",\"clientVersion\":\"1.9\"}}}"
            val api = "https://www.youtube." + "com/youtubei/v1/player?prettyPrint=false"
            val req = Request.Builder().url(api).post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType())).header("User-Agent", "com.google.android.youtube/1.9 (Linux; U; Android 14)").build()
            client.newCall(req).execute().use { resp ->
                val j = JSONObject(resp.body?.string().orEmpty())
                val title = j.optJSONObject("videoDetails")?.optString("title").orEmpty().ifBlank { "YouTube_" + vid }
                val sd = j.optJSONObject("streamingData") ?: return null
                val afmts = sd.optJSONArray("adaptiveFormats")
                if (afmts != null) {
                    for (i in 0 until afmts.length()) {
                        val f = afmts.getJSONObject(i)
                        val u = f.optString("url")
                    }
                }
                val fmts = sd.optJSONArray("formats")
                if (fmts != null) {
                    for (i in 0 until fmts.length()) {
                        val f = fmts.getJSONObject(i)
                        val u = f.optString("url")
                        val q = f.optString("qualityLabel", "Video")
                    }
                }
                if (opts.isEmpty()) return null
                ExtractionResult(title, "YouTube • " + vid, thumb, opts)
            }
        } catch (_: Exception) { null }
    }
}

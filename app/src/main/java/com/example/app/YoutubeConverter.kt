package com.example.app

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.concurrent.TimeUnit

object YoutubeConverter {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private var initialized = false

    private fun ensureInit() {
        if (initialized) return
        NewPipe.init(object : Downloader() {
            override fun execute(request: NpRequest): NpResponse {
                val rb = Request.Builder().url(request.url())
                request.headers().forEach { (k, vals) ->
                    vals.forEach { v -> rb.addHeader(k, v) }
                }
                if (rb.build().header("User-Agent") == null) {
                    rb.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                }
                val bodyBytes = request.dataToSend()
                if (bodyBytes != null) {
                    rb.method(request.httpMethod(), bodyBytes.toRequestBody(null))
                } else if (request.httpMethod() == "POST") {
                    rb.post(ByteArray(0).toRequestBody(null))
                } else {
                    rb.method(request.httpMethod(), null)
                }
                client.newCall(rb.build()).execute().use { resp ->
                    val respHeaders = mutableMapOf<String, MutableList<String>>()
                    for (i in 0 until resp.headers.size) {
                        val name = resp.headers.name(i)
                        val value = resp.headers.value(i)
                        respHeaders.getOrPut(name) { mutableListOf() }.add(value)
                    }
                    return NpResponse(
                        resp.code,
                        resp.message,
                        respHeaders,
                        resp.body?.string().orEmpty(),
                        resp.request.url.toString()
                    )
                }
            }
        }, Localization("es", "US"))
        initialized = true
    }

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
            val cleanUrl = "https://" + "www.youtube.com/watch?v=" + vid
            onProgress(20)
            ensureInit()
            onProgress(45)
            val info = StreamInfo.getInfo(ServiceList.YouTube, cleanUrl)
            onProgress(75)

            val title = info.name.orEmpty().ifBlank { "YouTube_$vid" }
            val thumb = info.thumbnails.maxByOrNull { it.width }?.url
                ?: ("https://i." + "ytimg.com" + vid + "/hqdefault.jpg")

            val opts = mutableListOf<FormatOption>()

            val bestAudio = info.audioStreams
                .filter { !it.content.isNullOrBlank() }
                .maxByOrNull { it.averageBitrate }
            if (bestAudio != null) {
                val ext = bestAudio.format?.suffix ?: "m4a"
                val kbps = if (bestAudio.averageBitrate > 0) "${bestAudio.averageBitrate}kbps" else "Alta"
                opts.add(
                    FormatOption(
                        "yt_audio_best",
                        "Audio MP3 / M4A ($kbps)",
                        "Solo Sonido • Directo YouTube",
                        "audio",
                        ext,
                        bestAudio.content,
                        "AUDIO"
                    )
                )
            }

            val videoStreams = info.videoStreams
                .filter { !it.content.isNullOrBlank() && !it.isVideoOnly }
                .sortedByDescending { it.height }
            for ((idx, vs) in videoStreams.withIndex()) {
                val res = vs.resolution.ifBlank { "${vs.height}p" }
                val ext = vs.format?.suffix ?: "mp4"
                opts.add(
                    FormatOption(
                        "yt_vid_$idx",
                        "Video MP4 ($res)",
                        "Video + Audio • Directo YouTube",
                        "video",
                        ext,
                        vs.content,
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

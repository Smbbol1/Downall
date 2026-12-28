package com.example.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class FormatOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val type: String,
    val extension: String,
    val downloadUrl: String,
    val badge: String = "HD"
)

data class ExtractionResult(
    val title: String,
    val description: String,
    val thumbnailUrl: String,
    val options: List<FormatOption>
)

object MediaExtractor {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun loadBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        try {
            val req = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val bytes = resp.body?.bytes() ?: return@withContext null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadFileWithProgress(
        url: String,
        destFile: File,
        onProgress: suspend (Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                val ct=(resp.header("Content-Type")?: "").lowercase()
                if (!resp.isSuccessful || ct.contains("text/html")) return@withContext false
                val body = resp.body ?: return@withContext false
                val total = body.contentLength()
                var downloaded = 0L
                var lastPct = -1
                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buf = ByteArray(8192)
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            output.write(buf, 0, read)
                            downloaded += read
                            val pct = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(1, 99) else 50
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(100)
                destFile.exists() && destFile.length() > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun extractInstagramEmbed(u:String,baseP:String):ExtractionResult?{return try{val m=Regex("/(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)").find(u)?:return null;val code=m.groupValues[1];val r=Request.Builder().url(baseP+code+"/embed/captioned/").header("User-Agent","Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0 Safari/537.36").build();client.newCall(r).execute().use{resp->if(!resp.isSuccessful)return null;val h=resp.body?.string().orEmpty();val vm=Regex("video_url\"\s*:\s*\"([^\"]+)").find(h);val vRaw=vm?.groupValues?.get(1)?.replace("\u0026","&")?.replace("\/","/").orEmpty();if(vRaw.isBlank())return null;val im=Regex("display_url\"\s*:\s*\"([^\"]+)").find(h);val iRaw=im?.groupValues?.get(1)?.replace("\u0026","&")?.replace("\/","/").orEmpty();ExtractionResult("Instagram_"+code,u,iRaw,listOf(FormatOption("hd","Video HD","MP4","video","mp4",vRaw,"HD"),FormatOption("mp3","Audio mp3","MP3","audio","mp3",vRaw,"MP3")))}}catch(_:Exception){null}}

    private fun extractInstagramEmbed(u:String,baseP:String):ExtractionResult?{return try{val m=Regex("/(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)").find(u)?:return null;val code=m.groupValues[1];val r=Request.Builder().url(baseP+code+"/embed/captioned/").header("User-Agent","Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0 Safari/537.36").build();client.newCall(r).execute().use{resp->if(!resp.isSuccessful)return null;val h=resp.body?.string().orEmpty();val vm=Regex("video_url\"\s*:\s*\"([^\"]+)").find(h);val vRaw=vm?.groupValues?.get(1)?.replace("\u0026","&")?.replace("\/","/").orEmpty();if(vRaw.isBlank())return null;val im=Regex("display_url\"\s*:\s*\"([^\"]+)").find(h);val iRaw=im?.groupValues?.get(1)?.replace("\u0026","&")?.replace("\/","/").orEmpty();ExtractionResult("Instagram_"+code,u,iRaw,listOf(FormatOption("hd","Video HD","MP4","video","mp4",vRaw,"HD"),FormatOption("mp3","Audio mp3","MP3","audio","mp3",vRaw,"MP3")))}}catch(_:Exception){null}}

    private fun extractInstagramEmbed(u:String,baseP:String):ExtractionResult?{return try{val m=Regex("/(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)").find(u)?:return null;val code=m.groupValues[1];val r=Request.Builder().url(baseP+code+"/embed/captioned/").header("User-Agent","Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0 Safari/537.36").build();client.newCall(r).execute().use{resp->if(!resp.isSuccessful)return null;val h=resp.body?.string().orEmpty();val vm=Regex("video_url\"\s*:\s*\"([^\"]+)").find(h);val vRaw=vm?.groupValues?.get(1)?.replace("\u0026","&")?.replace("\/","/").orEmpty();if(vRaw.isBlank())return null;val im=Regex("display_url\"\s*:\s*\"([^\"]+)").find(h);val iRaw=im?.groupValues?.get(1)?.replace("\u0026","&")?.replace("\/","/").orEmpty();ExtractionResult("Instagram_"+code,u,iRaw,listOf(FormatOption("hd","Video HD","MP4","video","mp4",vRaw,"HD"),FormatOption("mp3","Audio mp3","MP3","audio","mp3",vRaw,"MP3")))}}catch(_:Exception){null}}

    private fun resolveSocialUrl(u:String):String{var cur=u;val lo=u.lowercase();if(lo.contains("face"+"book.com")||lo.contains("fb."+"watch")||lo.contains("insta"+"gram"+".com"+"/share/")){try{val rb=Request.Builder().url(u).header("User-Agent","Mozilla/5.0");val cf=java.io.File(AppController.instance.filesDir,"social_cookies.txt");if(cf.exists()){val cks=cf.readLines().filter{!it.startsWith("#")&&it.contains("	")}.mapNotNull{val ps=it.split("	");if(ps.size>=7)ps[5]+"="+ps[6] else null}.joinToString("; ");if(cks.isNotBlank())rb.header("Cookie",cks)};client.newCall(rb.build()).execute().use{resp->val fu=resp.request.url.toString();if(fu.isNotBlank()&&!fu.contains("/login"))cur=fu}}catch(_:Exception){};cur=cur.replace("://m.face"+"book.","://www.face"+"book.").replace("://mbasic.face"+"book.","://www.face"+"book.")};return cur}

    suspend fun analyzeUrl(
        rawUrl: String,
        customEndpoint: String,
        onProgress: suspend (Int) -> Unit
    ): ExtractionResult = withContext(Dispatchers.IO) {
        val cleanUrl = resolveSocialUrl(rawUrl.trim())
        onProgress(15)

        val lower = cleanUrl.lowercase().substringBefore("?")
        if (lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mov")) {
            onProgress(100)
            val name = cleanUrl.substringAfterLast("/").substringBefore("?").ifBlank { "Video_DownAll" }
            return@withContext ExtractionResult(
                title = name,
                description = "Enlace directo de video • MP4",
                thumbnailUrl = "",
                options = listOf(
                    FormatOption("hd", "Video HD", "Calidad Original • MP4", "video", "mp4", cleanUrl, "HD")
                )
            )
        }

        if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".ogg")) {
            onProgress(100)
            val name = cleanUrl.substringAfterLast("/").substringBefore("?").ifBlank { "Audio_DownAll" }
            return@withContext ExtractionResult(
                title = name,
                description = "Enlace directo de audio • MP3",
                thumbnailUrl = "",
                options = listOf(
                    FormatOption("mp3", "Audio mp3", "Alta Fidelidad • MP3", "audio", "mp3", cleanUrl, "MP3")
                )
            )
        }

        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp")) {
            onProgress(100)
            val name = cleanUrl.substringAfterLast("/").substringBefore("?").ifBlank { "Imagen_DownAll" }
            return@withContext ExtractionResult(
                title = name,
                description = "Enlace directo de imagen • PNG",
                thumbnailUrl = cleanUrl,
                options = listOf(
                    FormatOption("pic", "Picture png", "Imagen Original • PNG", "image", "png", cleanUrl, "PNG")
                )
            )
        }

        onProgress(35)

        if (customEndpoint.isNotBlank()) {
            try {
                val payload = JSONObject().put("url", cleanUrl).toString()
                val req = Request.Builder()
                    .url(customEndpoint.trim())
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("Accept", "application/json")
                    .build()
                onProgress(60)
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val title = json.optString("title", "Multimedia DownAll")
                        val desc = json.optString("description", title)
                        val thumb = json.optString("thumbnail", json.optString("picture_png", ""))
                        val options = mutableListOf<FormatOption>()
                        val hdUrl = json.optString("video_hd", json.optString("url", ""))
                        val sdUrl = json.optString("video_sd", hdUrl)
                        val audioUrl = json.optString("audio_mp3", hdUrl)
                        val picUrl = json.optString("picture_png", thumb)
                        if (hdUrl.isNotBlank()) options.add(FormatOption("hd", "Video HD", "1080p / 720p • MP4", "video", "mp4", hdUrl, "HD"))
                        if (sdUrl.isNotBlank()) options.add(FormatOption("sd", "Video SD", "480p / 360p • MP4", "video", "mp4", sdUrl, "SD"))
                        if (audioUrl.isNotBlank()) options.add(FormatOption("mp3", "Audio mp3", "128kbps / 320kbps • MP3", "audio", "mp3", audioUrl, "MP3"))
                        if (picUrl.isNotBlank()) options.add(FormatOption("pic", "Picture png", "Portada • PNG", "image", "png", picUrl, "PNG"))
                        if (options.isNotEmpty()) {
                            onProgress(100)
                            return@withContext ExtractionResult(title, desc, thumb, options)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (YoutubeConverter.isYoutubeUrl(cleanUrl)) {
            val yt = YoutubeConverter.convert(cleanUrl, onProgress)
            if (yt != null) return@withContext yt
        }
        if (false) {
            val vid = Regex("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})").find(cleanUrl)?.groupValues?.get(1).orEmpty()
            if (vid.isNotEmpty()) {
                val r = extractYoutube(vid, onProgress)
                if (r != null) return@withContext r
            }
        }
        if (lower.contains("tiktok.com")) {
            try {
                onProgress(55)
                val encoded = URLEncoder.encode(cleanUrl, "UTF-8")
                val req = Request.Builder()
                    .url("https://tikwm." + "com/api/?url=" + encoded + "&hd=1")
                    .header("Referer", "https://www.tiktok." + "com/")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val data = root.optJSONObject("data")
                        if (data != null) {
                            val rawTitle = data.optString("title", "").trim()
                            val author = data.optJSONObject("author")?.optString("nickname", "").orEmpty()
                            val title = author.ifBlank { rawTitle.take(32).ifBlank { "TikTok_Video" } }
                            val desc = rawTitle.ifBlank { "Video de TikTok sin marca de agua" }
                            val cover = data.optString("cover", data.optString("origin_cover", ""))
                            val hdPlay = data.optString("hdplay", data.optString("play", ""))
                            val sdPlay = data.optString("play", hdPlay)
                            val musicUrl = data.optString("music", "")
                            val options = mutableListOf<FormatOption>()
                            if (hdPlay.isNotBlank()) options.add(FormatOption("hd", "Video HD", "Sin marca de agua • MP4", "video", "mp4", hdPlay, "HD"))
                            if (sdPlay.isNotBlank()) options.add(FormatOption("sd", "Video SD", "Estándar • MP4", "video", "mp4", sdPlay, "SD"))
                            if (musicUrl.isNotBlank()) options.add(FormatOption("mp3", "Audio mp3", "Audio original • MP3", "audio", "mp3", musicUrl, "MP3"))
                            if (cover.isNotBlank()) options.add(FormatOption("pic", "Picture png", "Miniatura • PNG", "image", "png", cover, "PNG"))
                            if (options.isNotEmpty()) {
                                onProgress(100)
                                return@withContext ExtractionResult(title, desc, cover, options)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        val soc = YoutubeConverter.extractSocialWithYtdl(cleanUrl, onProgress)
        if (soc != null) return@withContext soc
        if (cleanUrl.lowercase().contains("insta"+"gram.com")) {
            val igRes = extractInstagramEmbed(cleanUrl, "https://www.insta"+"https://gram.com")
            if (igRes != null) { onProgress(100); return@withContext igRes }
        }
        onProgress(75)
        var resolvedTitle = "Video_DownAll_${System.currentTimeMillis() / 1000}"
        var resolvedDesc = cleanUrl
        var ogVideo = ""
        var ogImage = ""

        try {
            val uaFb = if(cleanUrl.contains("face"+"book.com")) "face"+"bookexternalhit/1.1" else "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"
            val req = Request.Builder().url(cleanUrl).header("User-Agent", uaFb)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val html = resp.body?.string().orEmpty()
                    val titleMatch = Regex("<title>(.*?)</title>", RegexOption.IGNORE_CASE).find(html)
                    if (titleMatch != null) {
                        resolvedTitle = titleMatch.groupValues[1]
                            .replace(Regex("[^a-zA-Z0-9_áéíóúÁÉÍÓÚñÑ -]"), "")
                            .trim()
                            .take(45)
                            .ifBlank { resolvedTitle }
                        resolvedDesc = resolvedTitle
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
        val videoTarget = ogVideo
        val imageTarget = ogImage.ifBlank { cleanUrl }

        val list = mutableListOf<FormatOption>()
        if (ogVideo.isNotBlank()) { list.add(FormatOption("hd","Video HD","MP4","video","mp4",ogVideo,"HD")); list.add(FormatOption("mp3","Audio mp3","MP3","audio","mp3",ogVideo,"MP3")) }
        if (ogImage.isNotBlank()) list.add(FormatOption("pic","Picture png","PNG","image","png",ogImage,"PNG"))
        if (list.isEmpty()) throw Exception("Sin medios extraibles (enlace privado o no soportado)")
        onProgress(100)
        ExtractionResult(resolvedTitle, resolvedDesc, ogImage, list)
    }
    private suspend fun extractYoutube(vid: String, onProgress: suspend (Int) -> Unit): ExtractionResult? {
        val cleanYt = "https://www.youtube." + "com/watch?v=" + vid
        val thumb = "https://i.ytimg." + "com/vi/" + vid + "/hqdefault.jpg"
        onProgress(50)
        val piped = tryPiped(vid, thumb)
        if (piped != null) { onProgress(100); return piped }
        onProgress(75)
        val emb = tryYoutubeClient(vid, thumb, "IOS", "19.29.1", "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15")
        if (emb != null) { onProgress(100); return emb }
        return tryYoutubeClient(vid, thumb, "TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0", "Mozilla/5.0 (SmartHub; SMART-TV; U; Linux/SmartTV) AppleWebKit/537.42")
    }

    private fun tryPiped(vid: String, thumb: String): ExtractionResult? {
        val hosts = listOf("pipedapi.kavin." + "rocks", "pipedapi.adminforge." + "de", "api.piped." + "yt")
        for (h in hosts) {
            try {
                val req = Request.Builder().url("https://" + h + "/streams/" + vid).header("User-Agent", "Mozilla/5.0").build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val j = JSONObject(resp.body?.string().orEmpty())
                    val title = j.optString("title").ifBlank { "YouTube_" + vid }
                    val opts = mutableListOf<FormatOption>()
                    val ast = j.optJSONArray("audioStreams")
                    if (ast != null && ast.length() > 0) {
                        val u = ast.getJSONObject(0).optString("url")
                        if (u.isNotBlank()) opts.add(FormatOption("yt_mp3", "Audio MP3 / M4A", "Solo Sonido • Alta Calidad", "audio", "mp3", u, "MP3"))
                    }
                    val vst = j.optJSONArray("videoStreams")
                    if (vst != null) {
                        for (i in 0 until vst.length()) {
                            val v = vst.getJSONObject(i)
                            val u = v.optString("url")
                            val q = v.optString("quality", "Video")
                            if (u.isNotBlank() && !v.optBoolean("videoOnly", true)) opts.add(FormatOption("yt_v_" + i, "Video " + q, q + " • MP4", "video", "mp4", u, q))
                        }
                    }
                    if (opts.isNotEmpty()) return ExtractionResult(title, "YouTube • " + vid, thumb, opts)
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun tryYoutubeClient(vid: String, thumb: String, cName: String, cVer: String, ua: String): ExtractionResult? {
        return try {
            val bodyJson = "{\"videoId\":\"" + vid + "\",\"context\":{\"client\":{\"clientName\":\"" + cName + "\",\"clientVersion\":\"" + cVer + "\"},\"thirdParty\":{\"embedUrl\":\"https://www.youtube." + "com/\"}}}"
            val api = "https://www.youtube." + "com/youtubei/v1/player?prettyPrint=false"
            val req = Request.Builder().url(api).post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType())).header("User-Agent", ua).build()
            client.newCall(req).execute().use { resp ->
                val j = JSONObject(resp.body?.string().orEmpty())
                val title = j.optJSONObject("videoDetails")?.optString("title").orEmpty().ifBlank { "YouTube_" + vid }
                val sd = j.optJSONObject("streamingData") ?: return null
                val opts = mutableListOf<FormatOption>()
                val afmts = sd.optJSONArray("adaptiveFormats")
                if (afmts != null) {
                    for (i in 0 until afmts.length()) {
                        val f = afmts.getJSONObject(i)
                        val u = f.optString("url")
                        if (u.isNotBlank() && f.optString("mimeType").startsWith("audio/mp4")) { opts.add(FormatOption("yt_a_" + i, "Audio MP3 / M4A", "Solo Sonido • Alta Calidad", "audio", "mp3", u, "MP3")); break }
                    }
                }
                val fmts = sd.optJSONArray("formats")
                if (fmts != null) {
                    for (i in 0 until fmts.length()) {
                        val f = fmts.getJSONObject(i)
                        val u = f.optString("url")
                        val q = f.optString("qualityLabel", "Video")
                        if (u.isNotBlank() && f.optString("mimeType").contains("mp4")) opts.add(FormatOption("yt_v_" + i, "Video " + q, q + " • MP4", "video", "mp4", u, q))
                    }
                }
                if (opts.isEmpty()) return null
                ExtractionResult(title, "YouTube • " + vid, thumb, opts)
            }
        } catch (_: Exception) { null }
    }

}

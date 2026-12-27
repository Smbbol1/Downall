package com.example.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PlaylistAuditManager {
    fun runFullAudit(context: Context, rawUrl: String) {
        val sb = StringBuilder()
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        sb.appendLine("=== AUDITOR PLAYLIST & DOWNLOADER ===")
        sb.appendLine("Fecha: $now")
        sb.appendLine("Equipo: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT})")

        val dlg = AlertDialog.Builder(context)
            .setTitle("Auditando Playlist y Descarga")
            .setMessage("Probando motor yt-dlp, lectura de playlist, descarga de pistas y union MP3...")
            .setCancelable(false)
            .show()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                try { YoutubeDL.getInstance().init(context.applicationContext) } catch (_: Throwable) {}
                try { FFmpeg.getInstance().init(context.applicationContext) } catch (_: Throwable) {}

                val ver = runCatching { YoutubeDL.getInstance().version(context.applicationContext) }.getOrElse { "ERR: ${it.message}" }
                sb.appendLine("yt-dlp version: $ver")

                val roots = listOfNotNull(context.noBackupFilesDir, context.filesDir, File(context.applicationInfo.nativeLibraryDir))
                val foundLibs = roots.flatMap { r -> r.walkTopDown().filter { it.isFile && (it.name.contains("ffmpeg") || it.name.startsWith("libav")) }.toList() }
                sb.appendLine("Binarios/Libs FFmpeg encontrados: ${foundLibs.size}")
                foundLibs.take(6).forEach { sb.appendLine("  - ${it.name} (${it.parentFile?.name})") }
                sb.appendLine()

                val targetUrl = rawUrl.trim().ifBlank { "https://youtube.com" }
                val listId = YoutubeConverter.extractPlaylistId(targetUrl)
                sb.appendLine("--- 1. LECTURA DE PLAYLIST ---")
                sb.appendLine("URL: $targetUrl")
                sb.appendLine("List ID: ${listId.ifBlank { "NO DETECTADO" }}")

                val t0 = System.currentTimeMillis()
                val pl = if (listId.isNotBlank()) YoutubeConverter.fetchPlaylist(targetUrl) {} else null
                val tPl = System.currentTimeMillis() - t0

                val testItems = if (pl == null || pl.items.isEmpty()) {
                    sb.appendLine("Estado Playlist: FALLO en ${tPl}ms (usando 2 pistas de respaldo)")
                    listOf(PlaylistVideoItem("GX1v8jOtIDI", "Fell by Twilight - No place like Home"), PlaylistVideoItem("XdQ2A_U4M90", "Fell by Twilight - Promise"))
                } else {
                    sb.appendLine("Estado Playlist: OK en ${tPl}ms")
                    sb.appendLine("Titulo: ${pl.title}")
                    sb.appendLine("Total videos: ${pl.items.size}")
                    pl.items.take(5).forEachIndexed { i, v -> sb.appendLine("  ${i + 1}. [${v.id}] ${v.title}") }
                    pl.items.take(2)
                }
                sb.appendLine()
                run {
                    sb.appendLine("--- 2. DESCARGA REAL (2 PISTAS) ---")
                    val auditDir = File(context.cacheDir, "audit_pl_${System.currentTimeMillis()}").apply { mkdirs() }
                    val okFiles = mutableListOf<File>()
                    testItems.forEachIndexed { idx, item ->
                        val outFile = File(auditDir, "track_${idx + 1}_${item.id}.mp3")
                        val td0 = System.currentTimeMillis()
                        val ok = YoutubeConverter.downloadWithYtdl("ytdl://${item.id}|audio", outFile) {}
                        val td = System.currentTimeMillis() - td0
                        val szKb = if (outFile.exists()) outFile.length() / 1024L else 0L
                        sb.appendLine("Pista ${idx + 1} [${item.id}]: ok=$ok | ${szKb} KB | ${td}ms")
                        if (!ok && YoutubeConverter.lastDownloadError.isNotBlank()) sb.appendLine("  Err: ${YoutubeConverter.lastDownloadError}")
                        if (ok && outFile.exists() && outFile.length() > 1024) okFiles.add(outFile)
                    }
                    sb.appendLine()

                    sb.appendLine("--- 3. COMPACTACION MP3 (FFMPEG) ---")
                    if (okFiles.isEmpty()) {
                        sb.appendLine("Omitido: no hay pistas descargadas validas.")
                    } else {
                        val merged = File(auditDir, "merged_audit.mp3")
                        val tm0 = System.currentTimeMillis()
                        val mOk = YoutubeConverter.mergeAudioFilesToMp3(okFiles, merged)
                        val tm = System.currentTimeMillis() - tm0
                        val mKb = if (merged.exists()) merged.length() / 1024L else 0L
                        sb.appendLine("Merge MP3: ok=$mOk | ${mKb} KB | ${tm}ms")
                        if (!mOk) sb.appendLine("Detalle error FFmpeg: ${YoutubeConverter.lastMergeError}")
                    }
                    auditDir.deleteRecursively()
                sb.appendLine()
                sb.appendLine("--- 4. PRUEBA INTERNA MULTI-RED ---")
                val nets = mutableListOf("TikTok" to "https://tiktok.com", "Facebook" to "https://facebook.com", "Instagram" to "https://instagram.com", "X_Twitter" to "https://x.com", "Pinterest" to "https://pinterest.com", "YouTube" to "https://youtube.com")
                if (rawUrl.isNotBlank() && !YoutubeConverter.isPlaylistUrl(rawUrl)) nets.add(0, "Link_Usuario" to rawUrl.trim())
                for ((name, u) in nets) { val ts = System.currentTimeMillis(); val res = runCatching { MediaExtractor.analyzeUrl(u, "") {} }.getOrNull(); val dt = System.currentTimeMillis() - ts; val okN = res != null && res.options.any { it.downloadUrl.isNotBlank() }; sb.appendLine("$name: ok=$okN | opts=${res?.options?.size ?: 0} | ${dt}ms | ${res?.title?.take(28) ?: "ERR"}") }
                sb.appendLine()
                sb.appendLine("--- 4. PRUEBA INTERNA MULTI-RED ---")
                val nets = mutableListOf("TikTok" to "https://tiktok.com", "Facebook" to "https://facebook.com", "Instagram" to "https://instagram.com", "X_Twitter" to "https://x.com", "Pinterest" to "https://pinterest.com", "YouTube" to "https://youtube.com")
                if (rawUrl.isNotBlank() && !YoutubeConverter.isPlaylistUrl(rawUrl)) nets.add(0, "Link_Usuario" to rawUrl.trim())
                for ((name, u) in nets) { val ts = System.currentTimeMillis(); val res = runCatching { MediaExtractor.analyzeUrl(u, "") {} }.getOrNull(); val dt = System.currentTimeMillis() - ts; val okN = res != null && res.options.any { it.downloadUrl.isNotBlank() }; sb.appendLine("$name: ok=$okN | opts=${res?.options?.size ?: 0} | ${dt}ms | ${res?.title?.take(28) ?: "ERR"}") }
                }
            } catch (e: Throwable) {
                sb.appendLine("EXCEPCION GENERAL: ${e.javaClass.simpleName}: ${e.message}")
            }

            val report = sb.toString()
            withContext(Dispatchers.Main) {
                if (dlg.isShowing) dlg.dismiss()
                showReport(context, report)
            }
        }
    }

    private fun showReport(context: Context, text: String) {
        val scroll = ScrollView(context).apply {
            setPadding(36, 24, 36, 24)
            setBackgroundColor(Color.parseColor("#111827"))
        }
        val tv = TextView(context).apply {
            this.text = text
            setTextColor(Color.parseColor("#E5E7EB"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        scroll.addView(tv)
        AlertDialog.Builder(context)
            .setTitle("Resultado Auditoria Playlist")
            .setView(scroll)
            .setPositiveButton("Copiar") { _, _ ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Playlist Audit", text))
                Toast.makeText(context, "Reporte copiado", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }
}

package com.example.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object YoutubeAuditor {
    fun runAudit(context: Context, rawInputUrl: String) {
        val sb = StringBuilder()
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        sb.appendLine("=== AUDITOR INTERNO YOUTUBE ===")
        sb.appendLine("Fecha: $now")
        sb.appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("ABIs soportadas: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        sb.appendLine("nativeLibraryDir: ${context.applicationInfo.nativeLibraryDir}")
        val nativeFiles = File(context.applicationInfo.nativeLibraryDir).listFiles()?.map { it.name }.orEmpty()
        sb.appendLine("Librerias nativas (.so): ${nativeFiles.joinToString(", ").ifBlank { "NINGUNA" }}")
        sb.appendLine()

        val progressDialog = AlertDialog.Builder(context)
            .setTitle("Ejecutando Auditoria YouTube...")
            .setMessage("Analizando motor yt-dlp, FFmpeg, red y extraccion. Espera 10-20 segundos...")
            .setCancelable(false)
            .show()

        CoroutineScope(Dispatchers.IO).launch {
            // Paso 1: Inicializacion YoutubeDL y FFmpeg
            sb.appendLine("--- PASO 1: INICIALIZACION ---")
            try {
                YoutubeDL.getInstance().init(context.applicationContext)
                sb.appendLine("YoutubeDL.init: OK")
            } catch (e: Throwable) {
                sb.appendLine("YoutubeDL.init: ERROR -> ${stackTraceStr(e)}")
            }

            try {
                FFmpeg.getInstance().init(context.applicationContext)
                sb.appendLine("FFmpeg.init: OK")
            } catch (e: Throwable) {
                sb.appendLine("FFmpeg.init: ERROR -> ${stackTraceStr(e)}")
            }

            try {
                val ver = YoutubeDL.getInstance().version(context.applicationContext)
                sb.appendLine("Version yt-dlp actual: $ver")
            } catch (e: Throwable) {
                sb.appendLine("Version yt-dlp: ERROR -> ${e.message}")
            }
            sb.appendLine()

            // Paso 2: Actualizacion yt-dlp
            sb.appendLine("--- PASO 2: ACTUALIZACION YT-DLP ---")
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel._STABLE)
                val verAfter = YoutubeDL.getInstance().version(context.applicationContext)
                sb.appendLine("UpdateStatus: $status | Version post-update: $verAfter")
            } catch (e: Throwable) {
                sb.appendLine("UpdateYoutubeDL ERROR -> ${stackTraceStr(e)}")
            }
            sb.appendLine()

            // Paso 3 y 4: Diagnostico real Playlist + Compactacion MP3
                sb.appendLine("--- PASO 3: DIAGNOSTICO PLAYLIST Y COMPACTACION ---")
                val inputTrim = rawInputUrl.trim()
                val plId = YoutubeConverter.extractPlaylistId(inputTrim)
                sb.appendLine("Input: $inputTrim")
                sb.appendLine("Playlist ID extraido: ${plId.ifBlank { "NINGUNO (no es playlist)" }}")
                if (plId.isNotBlank()) {
                    val plRes = YoutubeConverter.fetchPlaylist(inputTrim) {}
                    if (plRes == null) {
                        sb.appendLine("fetchPlaylist: NULL (Lista privada, vacia o bloqueada)")
                    } else {
                        sb.appendLine("Playlist titulo: ${plRes.title} | Videos: ${plRes.items.size}")
                        plRes.items.take(3).forEachIndexed { idx, it -> sb.appendLine("  ${idx+1}. [${it.id}] ${it.title}") }
                        val testDir = File(context.cacheDir, "audit_pl").apply { deleteRecursively(); mkdirs() }
                        val dlFiles = mutableListOf<File>()
                        for ((idx, item) in plRes.items.take(2).withIndex()) {
                            val outTpl = File(testDir, "p_$idx.%(ext)s").absolutePath
                            val r = YoutubeDLRequest(YoutubeConverter.buildWatchUrl(item.id)).apply {
                                addOption("--no-playlist"); addOption("--no-check-certificates")
                                addOption("--extractor-args", "youtube:player_client=android,ios")
                                addOption("-f", "bestaudio/best"); addOption("-o", outTpl)
                            }
                            try {
                                val resp = YoutubeDL.getInstance().execute(r, "aud_pl_$idx")
                                val f = testDir.listFiles()?.firstOrNull { it.name.startsWith("p_$idx.") && it.length() > 1024 }
                                sb.appendLine("Pista ${idx+1} exit=${resp.exitCode} file=${f?.name ?: "NULL"} (${f?.length() ?: 0} B)")
                                if (f != null) dlFiles.add(f)
                            } catch (e: Throwable) { sb.appendLine("Pista ${idx+1} ERR: ${e.message}") }
                        }
                        val mergedOut = File(testDir, "compacto_test.mp3")
                        val ok = YoutubeConverter.mergeAudioFilesToMp3(dlFiles, mergedOut)
                        sb.appendLine("Resultado mergeAudioFilesToMp3: $ok | Size: ${mergedOut.length()} B")
                        if (!ok) sb.appendLine("lastMergeError: ${YoutubeConverter.lastMergeError}")
                    }
                } else {
                    sb.appendLine("Pega un enlace con list=... arriba para auditar playlist y compactacion.")
                }

                val fullReport = sb.toString()
            withContext(Dispatchers.Main) {
                progressDialog.dismiss()
                showReportDialog(context, fullReport)
            }
        }
    }

    private fun stackTraceStr(t: Throwable): String {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        return sw.toString().take(900)
    }

    private fun showReportDialog(context: Context, report: String) {
        val scroll = ScrollView(context).apply {
            setPadding(36, 24, 36, 24)
            setBackgroundColor(Color.parseColor("#111827"))
        }
        val tv = TextView(context).apply {
            text = report
            setTextColor(Color.parseColor("#E5E7EB"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        scroll.addView(tv)

        AlertDialog.Builder(context)
            .setTitle("Reporte Auditoria YouTube")
            .setView(scroll)
            .setPositiveButton("Copiar Reporte") { _, _ ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Reporte Auditor YouTube", report))
                Toast.makeText(context, "Reporte copiado al portapapeles", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }
}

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

            // Paso 3: Validacion URL y Extraccion getInfo
            sb.appendLine("--- PASO 3: EXTRACCION DE METADATOS ---")
            val inputTrim = rawInputUrl.trim()
            val extractedId = YoutubeConverter.extractVideoId(inputTrim)
            val testVid = extractedId.ifBlank { "dQw4w9WgXcQ" }
            val testUrl = YoutubeConverter.buildWatchUrl(testVid)
            sb.appendLine("Input usuario: ${inputTrim.ifBlank { "(Vacio - usando video prueba dQw4w9WgXcQ)" }}")
            sb.appendLine("ID extraido: $extractedId | URL final prueba: $testUrl")

            try {
                val infoReq = YoutubeDLRequest(testUrl)
                infoReq.addOption("--extractor-args", "youtube:player_client=android_vr")
                infoReq.addOption("--no-playlist")
                infoReq.addOption("--no-check-certificates")
                val info = YoutubeDL.getInstance().getInfo(infoReq)
                sb.appendLine("getInfo: OK")
                sb.appendLine("Titulo: ${info.title}")
                sb.appendLine("Duracion (s): ${info.duration}")
                val fmts = info.formats.orEmpty()
                sb.appendLine("Total formatos detectados: ${fmts.size}")
                fmts.take(6).forEach { f ->
                    sb.appendLine("  * id=${f.formatId} ext=${f.ext} vcodec=${f.vcodec} acodec=${f.acodec} h=${f.height} abr=${f.abr}")
                }
            } catch (e: Throwable) {
                sb.appendLine("getInfo ERROR -> ${stackTraceStr(e)}")
            }
            sb.appendLine()

            // Paso 4: Prueba real de descarga + conversion MP3
            sb.appendLine("--- PASO 4: PRUEBA REAL DESCARGA MP3 ---")
            val testOutDir = File(context.cacheDir, "audit_test")
            testOutDir.mkdirs()
            testOutDir.listFiles()?.forEach { it.delete() }
            val outTemplate = File(testOutDir, "prueba_audio.%(ext)s").absolutePath
            try {
                val dlReq = YoutubeDLRequest(testUrl)
                dlReq.addOption("--extractor-args", "youtube:player_client=android_vr")
                dlReq.addOption("--no-playlist")
                dlReq.addOption("--no-check-certificates")
                dlReq.addOption("-f", "bestaudio/best")
                dlReq.addOption("-x")
                dlReq.addOption("--audio-format", "mp3")
                dlReq.addOption("--audio-quality", "5")
                dlReq.addOption("-o", outTemplate)

                val resp = YoutubeDL.getInstance().execute(dlReq, "audit_mp3") { pct, _, line ->
                    if (pct >= 99f) sb.appendLine("Progreso final: $pct% ($line)")
                }
                sb.appendLine("ExitCode: ${resp.exitCode}")
                if (resp.out.isNotBlank()) sb.appendLine("STDOUT: ${resp.out.takeLast(500)}")
                if (resp.err.isNotBlank()) sb.appendLine("STDERR: ${resp.err.takeLast(500)}")
                val files = testOutDir.listFiles().orEmpty()
                sb.appendLine("Archivos generados en cache: ${files.joinToString { "${it.name} (${it.length()} bytes)" }.ifBlank { "NINGUNO" }}")
            } catch (e: Throwable) {
                sb.appendLine("Execute MP3 ERROR -> ${stackTraceStr(e)}")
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

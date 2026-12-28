package com.example.app

import android.app.Dialog
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.widget.CheckBox
import android.widget.RadioButton
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

data class GalleryItem(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeKb: Long
)

class MainActivity : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var etLinkInput: EditText
    private lateinit var btnPaste: TextView
    private lateinit var viewHome: View
    private lateinit var viewGallery: View
    private lateinit var rvGallery: RecyclerView
    private lateinit var tvGalleryEmpty: TextView
    private var lastAutoClipUrl = ""
    private val attachLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) handleAttachedFile(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<android.view.View>(R.id.btnYoutubeAudit)?.setOnClickListener { PlaylistAuditManager.runFullAudit(this, findViewById<android.widget.EditText>(R.id.etLinkInput)?.text?.toString().orEmpty()) }

        drawerLayout = findViewById(R.id.drawerLayout)
        etLinkInput = findViewById(R.id.etLinkInput)
        btnPaste = findViewById(R.id.btnPaste)
        viewHome = findViewById(R.id.viewHome)
        viewGallery = findViewById(R.id.viewGallery)
        rvGallery = findViewById(R.id.rvGallery)
        tvGalleryEmpty = findViewById(R.id.tvGalleryEmpty)

        rvGallery.layoutManager = LinearLayoutManager(this)

        val prefs = getSharedPreferences("downall_prefs", Context.MODE_PRIVATE)
        val etCustomApiUrl = findViewById<EditText>(R.id.etCustomApiUrl)
        etCustomApiUrl.setText(prefs.getString("api_url", ""))

        findViewById<ImageButton>(R.id.btnDrawerMenu).setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        findViewById<TextView>(R.id.btnSaveApiUrl).setOnClickListener {
            prefs.edit().putString("api_url", etCustomApiUrl.text.toString().trim()).apply()
            Toast.makeText(this, "Endpoint guardado", Toast.LENGTH_SHORT).show()
            drawerLayout.closeDrawer(GravityCompat.START)
        }
        val tvCk = ((findViewById(R.id.tvCookieStatus) as TextView) as TextView)
        val cf = File(filesDir, "social_cookies.txt")
        if (cf.exists()) { if (cf.length() > 20L) { tvCk.text = "Sesión activa (cookies listas)"; tvCk.setTextColor(Color.parseColor("#34D399")) } }
        ((findViewById(R.id.btnLoginIg) as TextView) as TextView).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); openSocialLoginDialog("https://www.insta"+"gram"+".com/accounts/login/", "Instagram", tvCk) }
        ((findViewById(R.id.btnLoginFb) as TextView) as TextView).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); openSocialLoginDialog("https://m.face"+"book"+".com/login/", "Facebook", tvCk) }        ((findViewById(R.id.btnLoginFb) as TextView) as TextView).setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START); openSocialLoginDialog("https://m.face"+"book"+".com/login/", "Facebook", tvCk) }

        etLinkInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updatePasteOrClearButton()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        updatePasteOrClearButton()

        findViewById<LinearLayout>(R.id.btnAttachFile)?.setOnClickListener { attachLauncher.launch(arrayOf("text/plain", "video/*", "audio/*")) }
        findViewById<LinearLayout>(R.id.btnYoutubePlaylist)?.setOnClickListener {
            val u = etLinkInput.text.toString().trim()
            if (u.isEmpty() || !YoutubeConverter.isPlaylistUrl(u)) {
                Toast.makeText(this, "Pega un enlace de Playlist de YouTube (list=...)", Toast.LENGTH_LONG).show()
            } else {
                startPlaylistFlow(u)
            }
        }
        findViewById<LinearLayout>(R.id.btnYoutubeConvert)?.setOnClickListener { val u=etLinkInput.text.toString().trim(); if(u.isEmpty()){Toast.makeText(this,"Pega un enlace de YouTube",Toast.LENGTH_SHORT).show()}else if (YoutubeConverter.isPlaylistUrl(u)){startPlaylistFlow(u)} else{startAnalysisFlow(u,"")} }
        btnPaste.setOnClickListener {
            if (etLinkInput.text.toString().isNotBlank()) {
                etLinkInput.setText("")
            } else {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                if (clipText.isNotBlank()) {
                    etLinkInput.setText(clipText)
                    etLinkInput.setSelection(clipText.length)
                } else {
                    Toast.makeText(this, "Portapapeles vacío", Toast.LENGTH_SHORT).show()
                }
            }
        }

        findViewById<LinearLayout>(R.id.btnDownloadMain).setOnClickListener {
            val url = etLinkInput.text.toString().trim()
            if (url.isBlank() || !Patterns.WEB_URL.matcher(url).matches()) {
                Toast.makeText(this, "Por favor pega un enlace válido", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (YoutubeConverter.isPlaylistUrl(url)) startPlaylistFlow(url) else startAnalysisFlow(url, prefs.getString("api_url", "").orEmpty())
        }

        viewHome.visibility = View.VISIBLE
        viewGallery.visibility = View.GONE
        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.selectedItemId = R.id.nav_home
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    viewHome.visibility = View.VISIBLE
                    viewGallery.visibility = View.GONE
                    true
                }
                R.id.nav_gallery -> {
                    viewHome.visibility = View.GONE
                    viewGallery.visibility = View.VISIBLE
                    loadGalleryFiles()
                    true
                }
                else -> false
            }
        }

        handleSharedIntent(intent)
    }

    private fun updatePasteOrClearButton() {
        if (etLinkInput.text.toString().isNotBlank()) {
            btnPaste.text = "✕"
            btnPaste.setBackgroundColor(Color.parseColor("#1AFF0055"))
        } else {
            btnPaste.setText(R.string.btn_paste)
            btnPaste.setBackgroundResource(R.drawable.bg_card_outline)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSharedIntent(intent)
    }

    private fun handleSharedIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            val match = Regex("https?://\\S+").find(shared)
            val link = match?.value ?: shared
            if (link.isNotBlank()) {
                etLinkInput.setText(link)
                etLinkInput.setSelection(link.length)
            }
        }
    }

    private fun startAnalysisFlow(url: String, customEndpoint: String) {
        val progressDialog = Dialog(this)
        progressDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        progressDialog.setContentView(R.layout.dialog_progress)
        progressDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        progressDialog.setCancelable(false)

        val progressBar = progressDialog.findViewById<ProgressBar>(R.id.progressBarLinear)
        val tvPercent = progressDialog.findViewById<TextView>(R.id.tvProgressPercent)

        progressDialog.show()
        progressDialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        lifecycleScope.launch {
            try {
                val result = MediaExtractor.analyzeUrl(url, customEndpoint) { pct ->
                    withContext(Dispatchers.Main) {
                        progressBar.progress = pct
                        tvPercent.text = "$pct%"
                    }
                }
                val thumbBitmap = MediaExtractor.loadBitmap(result.thumbnailUrl)
                delay(120)
                if (progressDialog.isShowing) progressDialog.dismiss()
                showFormatSelectionDialog(result, thumbBitmap)
            } catch (e: Exception) {
                if (progressDialog.isShowing) progressDialog.dismiss()
                Toast.makeText(this@MainActivity, e.message ?: "Sin medios extraibles", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showFormatSelectionDialog(result: ExtractionResult, thumbBitmap: Bitmap?) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_formats)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val tvMediaTitle = dialog.findViewById<TextView>(R.id.tvMediaTitle)
        val btnClose = dialog.findViewById<ImageButton>(R.id.btnCloseFormats)
        val rvFormats = dialog.findViewById<RecyclerView>(R.id.rvFormats)
        val btnSave = dialog.findViewById<TextView>(R.id.btnSaveSelected)

        tvMediaTitle.text = result.title
        btnClose.setOnClickListener { dialog.dismiss() }

        var selectedOption: FormatOption? = null
        rvFormats.layoutManager = LinearLayoutManager(this)
        rvFormats.adapter = FormatAdapter(result.options, thumbBitmap) { chosen ->
            selectedOption = chosen
            btnSave.visibility = View.VISIBLE
        }

        btnSave.setOnClickListener {
            val option = selectedOption ?: return@setOnClickListener
            dialog.dismiss()
            startRealDownloadWithProgress(result, option, thumbBitmap)
        }

        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun startRealDownloadWithProgress(
        result: ExtractionResult,
        option: FormatOption,
        thumbBitmap: Bitmap?
    ) {
        val progressDialog = Dialog(this)
        progressDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        progressDialog.setContentView(R.layout.dialog_progress)
        progressDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        progressDialog.setCancelable(false)

        val progressBar = progressDialog.findViewById<ProgressBar>(R.id.progressBarLinear)
        val tvPercent = progressDialog.findViewById<TextView>(R.id.tvProgressPercent)
        progressBar.progress = 0
        tvPercent.text = "0%"

        progressDialog.show()
        progressDialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        lifecycleScope.launch {
            val safeName = result.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "DownAll_Media" }
            try {
            val fileName = "${safeName}_${System.currentTimeMillis() % 10000}.${option.extension}"
            val tempFile = File(cacheDir, fileName)

            val ok = if (option.downloadUrl.startsWith("ytdl://") || option.downloadUrl.startsWith("ytdlurl://")) {
                YoutubeConverter.downloadWithYtdl(option.downloadUrl, tempFile) { pct ->
                    withContext(Dispatchers.Main) {
                        progressBar.progress = pct
                        tvPercent.text = "$pct%"
                    }
                }
            } else {
                MediaExtractor.downloadFileWithProgress(option.downloadUrl, tempFile) { pct ->
                withContext(Dispatchers.Main) {
                    progressBar.progress = pct
                    tvPercent.text = "$pct%"
                }
            }
            }

            if (!ok) {
                if (progressDialog.isShowing) progressDialog.dismiss()
                Toast.makeText(this@MainActivity, "No se pudo descargar este enlace", Toast.LENGTH_LONG).show()
                return@launch
            }

            val savedUri = saveTempFileToDownloads(tempFile, fileName, option)
            tempFile.delete()

            if (progressDialog.isShowing) progressDialog.dismiss()
            if (savedUri != null) {
                showDownloadCompletedDialog(result, option, savedUri, thumbBitmap)
            } else {
                Toast.makeText(this@MainActivity, "Error al guardar en Descargas", Toast.LENGTH_LONG).show()
            }
            } catch (e: Exception) {
                if (progressDialog.isShowing) progressDialog.dismiss()
                Toast.makeText(this@MainActivity, e.message ?: "Error de descarga", Toast.LENGTH_LONG).show()
            }
        }
    }

    private suspend fun saveTempFileToDownloads(
        tempFile: File,
        fileName: String,
        option: FormatOption
    ): Uri? = withContext(Dispatchers.IO) {
        val mime = when (option.type) {
            "audio" -> "audio/mpeg"
            "image" -> "image/png"
            else -> "video/mp4"
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DownAll")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
                contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tempFile).use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
                uri
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "DownAll")
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, fileName)
                tempFile.copyTo(outFile, overwrite = true)
                Uri.fromFile(outFile)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun showDownloadCompletedDialog(
        result: ExtractionResult,
        option: FormatOption,
        savedUri: Uri,
        thumbBitmap: Bitmap?
    ) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_completed)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val btnClose = dialog.findViewById<ImageButton>(R.id.btnCloseCompleted)
        val ivThumb = dialog.findViewById<ImageView>(R.id.ivCompletedThumb)
        val tvBadge = dialog.findViewById<TextView>(R.id.tvCompletedBadge)
        val tvTitle = dialog.findViewById<TextView>(R.id.tvCompletedTitle)
        val tvDesc = dialog.findViewById<TextView>(R.id.tvCompletedDesc)
        val btnPlay = dialog.findViewById<LinearLayout>(R.id.btnCompletedPlay)
        val btnShare = dialog.findViewById<LinearLayout>(R.id.btnCompletedShare)
        val btnDelete = dialog.findViewById<LinearLayout>(R.id.btnCompletedDelete)

        if (thumbBitmap != null) {
            ivThumb.setPadding(0, 0, 0, 0)
            ivThumb.setImageBitmap(thumbBitmap)
        }
        tvBadge.text = option.badge
        tvTitle.text = result.title
        tvDesc.text = result.description

        val mime = when (option.type) {
            "audio" -> "audio/*"
            "image" -> "image/*"
            else -> "video/*"
        }

        btnClose.setOnClickListener { dialog.dismiss() }

        btnPlay.setOnClickListener {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(savedUri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, "Reproducir archivo"))
            } catch (_: Exception) {
                Toast.makeText(this, "No hay reproductor compatible", Toast.LENGTH_SHORT).show()
            }
        }

        btnShare.setOnClickListener {
            try {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, savedUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, "Compartir archivo"))
            } catch (_: Exception) {
                Toast.makeText(this, "No se pudo compartir", Toast.LENGTH_SHORT).show()
            }
        }

        btnDelete.setOnClickListener {
            try {
                contentResolver.delete(savedUri, null, null)
                Toast.makeText(this, "Archivo eliminado", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                if (viewGallery.visibility == View.VISIBLE) loadGalleryFiles()
            } catch (_: Exception) {
                Toast.makeText(this, "No se pudo eliminar", Toast.LENGTH_SHORT).show()
            }
        }

        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.90).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun loadGalleryFiles() {
        lifecycleScope.launch(Dispatchers.IO) {
            val items = mutableListOf<GalleryItem>()
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Files.getContentUri("external")
            }

            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATA
            )

            try {
                contentResolver.query(
                    collection,
                    projection,
                    null,
                    null,
                    "${MediaStore.MediaColumns.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)

                    while (cursor.moveToNext()) {
                        val path = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                        val name = cursor.getString(nameCol).orEmpty()
                        if (path.contains("DownAll", ignoreCase = true) || name.contains("DownAll", ignoreCase = true)) {
                            val id = cursor.getLong(idCol)
                            val mime = cursor.getString(mimeCol) ?: "*/*"
                            val sizeKb = cursor.getLong(sizeCol) / 1024L
                            val contentUri = ContentUris.withAppendedId(collection, id)
                            items.add(GalleryItem(contentUri, name, mime, sizeKb))
                        }
                    }
                }
            } catch (_: Exception) {
            }

            withContext(Dispatchers.Main) {
                if (items.isEmpty()) {
                    tvGalleryEmpty.visibility = View.VISIBLE
                    rvGallery.visibility = View.GONE
                } else {
                    tvGalleryEmpty.visibility = View.GONE
                    rvGallery.visibility = View.VISIBLE
                    rvGallery.adapter = GalleryAdapter(items) { item ->
                        openMediaFile(item)
                    }
                }
            }
        }
    }

    private fun openMediaFile(item: GalleryItem) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(item.uri, item.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Abrir archivo"))
        } catch (_: Exception) {
            Toast.makeText(this, "No hay aplicación instalada para abrir este archivo", Toast.LENGTH_SHORT).show()
        }
    }

    inner class FormatAdapter(
        private val list: List<FormatOption>,
        private val thumbBitmap: Bitmap?,
        private val onSelect: (FormatOption) -> Unit
    ) : RecyclerView.Adapter<FormatAdapter.Holder>() {

        private var selectedPos = -1

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val root: LinearLayout = view.findViewById(R.id.rowFormatRoot)
            val thumb: ImageView = view.findViewById(R.id.ivFormatThumb)
            val typeBadge: ImageView = view.findViewById(R.id.ivFormatTypeBadge)
            val label: TextView = view.findViewById(R.id.tvFormatLabel)
            val sub: TextView = view.findViewById(R.id.tvFormatSub)
            val action: ImageView = view.findViewById(R.id.ivFormatAction)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_format, parent, false)
            return Holder(v)
        }

        override fun getItemCount(): Int = list.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = list[position]
            holder.label.text = item.label
            holder.sub.text = item.subtitle

            if (thumbBitmap != null) {
                holder.thumb.setPadding(0, 0, 0, 0)
                holder.thumb.setImageBitmap(thumbBitmap)
            } else {
                holder.thumb.setPadding(24, 24, 24, 24)
                holder.thumb.setImageResource(R.drawable.ic_media_video)
            }

            val iconRes = when (item.type) {
                "audio" -> R.drawable.ic_media_audio
                "image" -> R.drawable.ic_media_image
                else -> R.drawable.ic_media_video
            }
            holder.typeBadge.setImageResource(iconRes)

            val isSelected = position == selectedPos
            if (isSelected) {
                holder.action.setBackgroundResource(R.drawable.bg_gradient_pink)
                holder.action.setImageResource(R.drawable.ic_download)
                holder.label.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.pink_primary))
            } else {
                holder.action.setBackgroundResource(R.drawable.bg_input_box)
                holder.action.setImageResource(R.drawable.ic_download_dark)
                holder.label.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_dark))
            }

            holder.root.setOnClickListener {
                val prev = selectedPos
                selectedPos = holder.adapterPosition
                if (prev != -1) notifyItemChanged(prev)
                notifyItemChanged(selectedPos)
                onSelect(item)
            }
        }
    }

    inner class GalleryAdapter(
        private val items: List<GalleryItem>,
        private val onOpen: (GalleryItem) -> Unit
    ) : RecyclerView.Adapter<GalleryAdapter.Holder>() {

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.ivGalleryIcon)
            val name: TextView = view.findViewById(R.id.tvGalleryName)
            val meta: TextView = view.findViewById(R.id.tvGalleryMeta)
            val btnOpen: TextView = view.findViewById(R.id.btnGalleryOpen)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_gallery, parent, false)
            return Holder(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.name.text = item.name
            holder.meta.text = "${item.sizeKb} KB • ${item.mimeType}"
            val iconRes = when {
                item.mimeType.startsWith("audio") -> R.drawable.ic_media_audio
                item.mimeType.startsWith("image") -> R.drawable.ic_media_image
                else -> R.drawable.ic_media_video
            }
            holder.icon.setImageResource(iconRes)
            holder.btnOpen.setOnClickListener { onOpen(item) }
        }
    }
    private fun handleAttachedFile(uri: Uri) {
        val mime = contentResolver.getType(uri) ?: ""
        if (mime.startsWith("text/") || uri.toString().endsWith(".txt", true)) {
            val urls = contentResolver.openInputStream(uri)?.bufferedReader()?.useLines { l -> l.map { it.trim() }.filter { it.startsWith("http") }.toList() }.orEmpty()
            if (urls.isEmpty()) { Toast.makeText(this, "Sin enlaces validos en el archivo", Toast.LENGTH_SHORT).show(); return }
            etLinkInput.setText(urls.first())
            Toast.makeText(this, "Encontrados ${urls.size} enlace(s). Iniciando primero...", Toast.LENGTH_LONG).show()
            startAnalysisFlow(urls.first(), getSharedPreferences("downall_prefs", Context.MODE_PRIVATE).getString("api_url", "").orEmpty())
        } else {
            val i = Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime.ifEmpty { "*/*" }); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            startActivity(Intent.createChooser(i, "Abrir archivo multimedia"))
        }
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        val raw = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        val m = Regex("https?://\\S+").find(raw)?.value ?: return
        if (m == lastAutoClipUrl || m == etLinkInput.text.toString().trim()) return
        lastAutoClipUrl = m
        etLinkInput.setText(m)
        Toast.makeText(this, "Enlace detectado del portapapeles", Toast.LENGTH_SHORT).show()
        startAnalysisFlow(m, getSharedPreferences("downall_prefs", Context.MODE_PRIVATE).getString("api_url", "").orEmpty())
    }


    private fun startPlaylistFlow(url: String) {
        val progressDialog = Dialog(this)
        progressDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        progressDialog.setContentView(R.layout.dialog_progress)
        progressDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        progressDialog.setCancelable(false)
        val progressBar = progressDialog.findViewById<ProgressBar>(R.id.progressBarLinear)
        val tvPercent = progressDialog.findViewById<TextView>(R.id.tvProgressPercent)
        progressDialog.show()
        progressDialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.88).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)

        lifecycleScope.launch {
            val pl = YoutubeConverter.fetchPlaylist(url) { pct ->
                withContext(Dispatchers.Main) {
                    progressBar.progress = pct
                    tvPercent.text = "$pct%"
                }
            }
            if (progressDialog.isShowing) progressDialog.dismiss()
            if (pl != null) {
                showPlaylistSelectionDialog(pl)
            } else {
                Toast.makeText(this@MainActivity, "No se pudo leer la playlist", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showPlaylistSelectionDialog(pl: PlaylistResult) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_playlist)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val tvTitle = dialog.findViewById<TextView>(R.id.tvPlaylistTitle)
        val btnClose = dialog.findViewById<ImageButton>(R.id.btnClosePlaylist)
        val rbMp3 = dialog.findViewById<RadioButton>(R.id.rbFormatMp3)
        val cbAll = dialog.findViewById<CheckBox>(R.id.cbSelectAllPlaylist)
        val rv = dialog.findViewById<RecyclerView>(R.id.rvPlaylistItems)
        val btnDown = dialog.findViewById<TextView>(R.id.btnDownloadPlaylist)

        pl.items.forEach { it.selected = true }
        cbAll.isChecked = true
        tvTitle.text = "${pl.title} (${pl.items.size})"
        btnClose.setOnClickListener { dialog.dismiss() }

        rv.layoutManager = LinearLayoutManager(this)
        val adapter = PlaylistAdapter(pl.items)
        rv.adapter = adapter

        cbAll.setOnCheckedChangeListener { _, isChecked ->
            pl.items.forEach { it.selected = isChecked }
            adapter.notifyDataSetChanged()
        }

        btnDown.setOnClickListener {
            val chosen = pl.items.filter { it.selected }
            if (chosen.isEmpty()) {
                Toast.makeText(this, "Marca al menos un video", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val isMp3 = rbMp3.isChecked
            dialog.dismiss()
            startPlaylistBatchDownload(chosen, isMp3)
        }

        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun startPlaylistBatchDownload(items: List<PlaylistVideoItem>, isMp3: Boolean) {
        val progressDialog = Dialog(this)
        progressDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        progressDialog.setContentView(R.layout.dialog_progress)
        progressDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        progressDialog.setCancelable(false)

        val progressBar = progressDialog.findViewById<ProgressBar>(R.id.progressBarLinear)
        val tvPercent = progressDialog.findViewById<TextView>(R.id.tvProgressPercent)
        progressDialog.show()
        progressDialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.88).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)

        lifecycleScope.launch {
            val downloaded = mutableListOf<Pair<File, String>>()
            val ext = if (isMp3) "mp3" else "mp4"
            val mode = if (isMp3) "audio" else "720"
            val type = if (isMp3) "audio" else "video"
            val opt = FormatOption("pl_$ext", ext.uppercase(), "", type, ext, "", ext.uppercase())

            items.forEachIndexed { idx, item ->
                val step = "${idx + 1}/${items.size}"
                withContext(Dispatchers.Main) {
                    progressBar.progress = 0
                    tvPercent.text = "[$step] 0%"
                }
                val safe = item.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "YT_${item.id}" }
                val fileName = "${safe}_${System.currentTimeMillis() % 10000}.$ext"
                val tempFile = File(cacheDir, fileName)
                val ok = YoutubeConverter.downloadWithYtdl("ytdl://${item.id}|$mode", tempFile) { pct ->
                    withContext(Dispatchers.Main) {
                        progressBar.progress = pct
                        tvPercent.text = "[$step] $pct%"
                    }
                }
                if (ok && tempFile.exists()) {
                    downloaded.add(Pair(tempFile, fileName))
                }
            }
            if (progressDialog.isShowing) progressDialog.dismiss()
            if (downloaded.isEmpty()) {
                Toast.makeText(this@MainActivity, "No se pudo descargar ningun archivo", Toast.LENGTH_LONG).show()
                return@launch
            }
            showPlaylistFinishChoiceDialog(downloaded, opt)
        }
    }

    private fun showPlaylistFinishChoiceDialog(files: List<Pair<File, String>>, opt: FormatOption) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Playlist descargada (${files.size} archivos)")
            .setMessage("¿Cómo deseas guardar el resultado?")
            .setCancelable(false)
            .setPositiveButton("Individual") { _, _ ->
                lifecycleScope.launch {
                    var okCount = 0
                    for ((f, name) in files) {
                        if (saveTempFileToDownloads(f, name, opt) != null) okCount++
                        f.delete()
                    }
                    val uLast=files.lastOrNull()?.second?:"Playlist";val opt0=opt;if(okCount>0){val q=contentResolver.query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,arrayOf(android.provider.MediaStore.MediaColumns._ID),null,null,"_id DESC");var uRes:Uri?=null;if(q!=null&&q.moveToFirst()){uRes=android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,q.getLong(0));q.close()};if(uRes!=null)showDownloadCompletedDialog(ExtractionResult(uLast,"Playlist completada ($okCount archivos)","",listOf(opt0)),opt0,uRes,null)}
                    if (viewGallery.visibility == View.VISIBLE) loadGalleryFiles()
                }
            }
            .setNegativeButton("Compacto (1 MP3)") { _, _ ->
                val pDialog = Dialog(this)
                pDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
                pDialog.setContentView(R.layout.dialog_progress)
                pDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                pDialog.setCancelable(false)
                val pBar = pDialog.findViewById<ProgressBar>(R.id.progressBarLinear)
                val tvPct = pDialog.findViewById<TextView>(R.id.tvProgressPercent)
                pBar.isIndeterminate = true
                tvPct.text = "Uniendo en MP3..."
                pDialog.show()
                pDialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.88).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)

                lifecycleScope.launch {
                    val mergedName = "Playlist_Compacto_${System.currentTimeMillis() % 100000}.mp3"
                    val mergedTemp = File(cacheDir, mergedName)
                    val mergedOk = YoutubeConverter.mergeAudioFilesToMp3(files.map { it.first }, mergedTemp)
                    files.forEach { it.first.delete() }
                    if (pDialog.isShowing) pDialog.dismiss()
                    if (mergedOk && mergedTemp.exists() && mergedTemp.length() > 0) {
                                    val mp3Opt = FormatOption("pl_mp3", "MP3", "", "audio", "mp3", "", "MP3")
                                    var uRes2 = saveTempFileToDownloads(mergedTemp, mergedName, mp3Opt)
                                    if (uRes2 == null) {
                                        try {
                                            val dlDir = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "DownAll")
                                            if (!dlDir.exists()) dlDir.mkdirs()
                                            val outF = File(dlDir, mergedName)
                                            mergedTemp.copyTo(outF, overwrite = true)
                                            android.media.MediaScannerConnection.scanFile(this@MainActivity, arrayOf(outF.absolutePath), arrayOf("audio/mpeg"), null)
                                            uRes2 = Uri.fromFile(outF)
                                        } catch (_: Exception) {}
                                    }
                                    if (uRes2 != null) {
                                        mergedTemp.delete()
                                        showDownloadCompletedDialog(ExtractionResult(mergedName, "Playlist compactada (${files.size} pistas)", "", listOf(mp3Opt)), mp3Opt, uRes2, null)
                                        if (viewGallery.visibility == View.VISIBLE) loadGalleryFiles()
                                    } else {
                                        Toast.makeText(this@MainActivity, "Error al guardar el MP3 en Descargas", Toast.LENGTH_LONG).show()
                                    }
                                } else {
                        Toast.makeText(this@MainActivity, "Error al compactar: ${YoutubeConverter.lastMergeError.take(90)}", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    inner class PlaylistAdapter(private val list: List<PlaylistVideoItem>) : RecyclerView.Adapter<PlaylistAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val cb: CheckBox = v.findViewById(R.id.cbPlaylistItem)
            val tv: TextView = v.findViewById(R.id.tvPlaylistItemTitle)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH =
            VH(LayoutInflater.from(p.context).inflate(R.layout.item_playlist, p, false))
        override fun getItemCount(): Int = list.size
        override fun onBindViewHolder(h: VH, pos: Int) {
            val item = list[pos]
            h.cb.setOnCheckedChangeListener(null)
            h.cb.isChecked = item.selected
            h.tv.text = "${pos + 1}. ${item.title}"
            h.cb.setOnCheckedChangeListener { _, checked -> item.selected = checked }
            h.itemView.setOnClickListener { h.cb.isChecked = !h.cb.isChecked }
        }
    }

    private fun openSocialLoginDialog(loginUrl: String, name: String, statusTv: TextView) {
        val d = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(24, 20, 24, 20); setBackgroundColor(Color.parseColor("#141414")) }
        val btnClose = TextView(this).apply { text = "Cerrar"; setTextColor(Color.WHITE); textSize = 14f; setPadding(16, 12, 24, 12); setOnClickListener { d.dismiss() } }
        val title = TextView(this).apply { text = "Inicia sesión en " + name; setTextColor(Color.WHITE); textSize = 15f; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        val btnSave = TextView(this).apply { text = "Guardar Sesión ✓"; setTextColor(Color.parseColor("#34D399")); textSize = 14f }
        bar.addView(btnClose); bar.addView(title); bar.addView(btnSave)
        val wv = android.webkit.WebView(this).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            webViewClient = android.webkit.WebViewClient()
            loadUrl(loginUrl)
        }
        btnSave.setOnClickListener {
            val cm = android.webkit.CookieManager.getInstance()
            cm.flush()
            val doms = listOf(".insta"+"gram"+".com", ".face"+"book"+".com")
            val sb = StringBuilder("# Netscape HTTP Cookie File\n")
            for (dom in doms) {
                val raw = cm.getCookie("https://www" + dom).orEmpty()
                for (pair in raw.split(";")) {
                    val kv = pair.trim().split("=", limit = 2)
                    if (kv.size == 2) { if (kv[0].isNotBlank()) sb.append(dom).append("\tTRUE\t/\tTRUE\t2592000000\t").append(kv[0]).append("\t").append(kv[1]).append("\n") }
                }
            }
            File(filesDir, "social_cookies.txt").writeText(sb.toString())
            statusTv.text = "Sesión activa (cookies listas)"; statusTv.setTextColor(Color.parseColor("#34D399"))
            Toast.makeText(this, "Sesión de " + name + " guardada", Toast.LENGTH_SHORT).show()
            d.dismiss()
        }
        root.addView(bar); root.addView(wv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        d.setContentView(root); d.show()
    }
}

package com.example.app

import android.app.Dialog
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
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

data class GalleryItem(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeKb: Long
)

class MainActivity : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var etLinkInput: EditText
    private lateinit var viewHome: View
    private lateinit var viewGallery: View
    private lateinit var rvGallery: RecyclerView
    private lateinit var tvGalleryEmpty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        drawerLayout = findViewById(R.id.drawerLayout)
        etLinkInput = findViewById(R.id.etLinkInput)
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

        findViewById<TextView>(R.id.btnPaste).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
            if (clipText.isNotBlank()) {
                etLinkInput.setText(clipText)
                etLinkInput.setSelection(clipText.length)
            } else {
                Toast.makeText(this, "Portapapeles vacío", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<LinearLayout>(R.id.btnDownloadMain).setOnClickListener {
            val url = etLinkInput.text.toString().trim()
            if (url.isBlank() || !Patterns.WEB_URL.matcher(url).matches()) {
                Toast.makeText(this, "Por favor pega un enlace válido", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            startAnalysisFlow(url, prefs.getString("api_url", "").orEmpty())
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
            val result = MediaExtractor.analyzeUrl(url, customEndpoint) { pct ->
                withContext(Dispatchers.Main) {
                    progressBar.progress = pct
                    tvPercent.text = "$pct%"
                }
            }
            delay(180)
            if (progressDialog.isShowing) progressDialog.dismiss()
            showFormatSelectionDialog(result)
        }
    }

    private fun showFormatSelectionDialog(result: ExtractionResult) {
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
        rvFormats.adapter = FormatAdapter(result.options) { chosen ->
            selectedOption = chosen
            btnSave.visibility = View.VISIBLE
        }

        btnSave.setOnClickListener {
            val option = selectedOption ?: return@setOnClickListener
            enqueueSystemDownload(result.title, option)
            dialog.dismiss()
        }

        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun enqueueSystemDownload(baseTitle: String, option: FormatOption) {
        try {
            val safeName = baseTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(40).ifBlank { "DownAll_Media" }
            val fileName = "${safeName}_${System.currentTimeMillis() % 10000}.${option.extension}"

            val request = DownloadManager.Request(Uri.parse(option.downloadUrl))
                .setTitle(fileName)
                .setDescription("Descargando con DownAll")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "DownAll/$fileName")

            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)

            Toast.makeText(this, "Descargando en Downloads/DownAll/$fileName", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "No se pudo iniciar la descarga: ${e.message}", Toast.LENGTH_LONG).show()
        }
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
        private val onSelect: (FormatOption) -> Unit
    ) : RecyclerView.Adapter<FormatAdapter.Holder>() {

        private var selectedPos = -1

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val root: LinearLayout = view.findViewById(R.id.rowFormatRoot)
            val thumb: ImageView = view.findViewById(R.id.ivFormatThumb)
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

            val iconRes = when (item.type) {
                "audio" -> R.drawable.ic_media_audio
                "image" -> R.drawable.ic_media_image
                else -> R.drawable.ic_media_video
            }
            holder.thumb.setImageResource(iconRes)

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
}

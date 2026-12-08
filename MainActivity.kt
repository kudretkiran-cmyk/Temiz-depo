package com.temizdepo.app

import android.Manifest
import android.app.Activity
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: LinearLayout
    private lateinit var pbStorageRing: ProgressBar
    private lateinit var tvRingPct: TextView
    private lateinit var tvDetectedCapacity: TextView
    private lateinit var tvReclaimableSize: TextView
    private lateinit var tvFoundCount: TextView
    private lateinit var tvScanStatusBanner: TextView
    private lateinit var btnScanPhotos: Button
    private lateinit var btnDeleteSelected: Button
    private lateinit var btnSelectAllToggle: Button
    private lateinit var btnThemeToggle: Button
    private lateinit var rvPhotos: RecyclerView
    private lateinit var adapter: DuplicatePhotoAdapter

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var duplicates: MutableList<DuplicatePhotoItem> = mutableListOf()
    private var isDark = false

    private var totalStorageBytes: Long = 0L
    private var usedStorageBytes: Long = 0L

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val granted = grants.values.any { it }
            if (granted) {
                refreshDeviceStorageStats()
                startRealScan()
            } else {
                Toast.makeText(
                    this,
                    "Galeri kopyalarını taramak için fotoğraf erişim izni gerekli.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    private val deleteRequestLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                Toast.makeText(this, "Seçilen kopya fotoğraflar silindi.", Toast.LENGTH_SHORT).show()
                refreshDeviceStorageStats()
                startRealScan()
            } else {
                Toast.makeText(this, "Silme işlemi iptal edildi.", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rootLayout = findViewById(R.id.rootLayout)
        pbStorageRing = findViewById(R.id.pbStorageRing)
        tvRingPct = findViewById(R.id.tvRingPct)
        tvDetectedCapacity = findViewById(R.id.tvDetectedCapacity)
        tvReclaimableSize = findViewById(R.id.tvReclaimableSize)
        tvFoundCount = findViewById(R.id.tvFoundCount)
        tvScanStatusBanner = findViewById(R.id.tvScanStatusBanner)
        btnScanPhotos = findViewById(R.id.btnScanPhotos)
        btnDeleteSelected = findViewById(R.id.btnDeleteSelected)
        btnSelectAllToggle = findViewById(R.id.btnSelectAllToggle)
        btnThemeToggle = findViewById(R.id.btnThemeToggle)
        rvPhotos = findViewById(R.id.rvDuplicatePhotos)

        adapter = DuplicatePhotoAdapter(
            items = duplicates,
            isDarkMode = { isDark },
            onSelectionChanged = { updateSummaryUi() },
            onItemClick = { item -> showPhotoPreviewDialog(item) }
        )

        rvPhotos.layoutManager = LinearLayoutManager(this)
        rvPhotos.adapter = adapter

        btnScanPhotos.setOnClickListener {
            checkPermissionAndScan()
        }

        btnDeleteSelected.setOnClickListener {
            confirmAndDeleteSelected()
        }

        btnSelectAllToggle.setOnClickListener {
            if (duplicates.isEmpty()) {
                Toast.makeText(this, "Önce kopya taraması yap.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val shouldSelectAll = duplicates.any { !it.selected }
            duplicates.forEach { it.selected = shouldSelectAll }
            adapter.notifyDataSetChanged()
            updateSummaryUi()
        }

        btnThemeToggle.setOnClickListener {
            isDark = !isDark
            rootLayout.setBackgroundColor(
                if (isDark) Color.parseColor("#0B1220") else Color.parseColor("#F1F6FB")
            )
            adapter.notifyDataSetChanged()
            updateSummaryUi()
        }

        refreshDeviceStorageStats()
        updateSummaryUi()
    }

    override fun onResume() {
        super.onResume()
        refreshDeviceStorageStats()
        updateSummaryUi()
    }

    private fun refreshDeviceStorageStats() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val statsManager = getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
                val total = statsManager.getTotalBytes(StorageManager.UUID_DEFAULT)
                val free = statsManager.getFreeBytes(StorageManager.UUID_DEFAULT)
                if (total > 0L) {
                    totalStorageBytes = total
                    usedStorageBytes = (total - free).coerceAtLeast(0L)
                    return
                }
            }
        } catch (_: Exception) {
            // Cihaz üreticisi kısıtlamasında StatFs yedeğine düş
        }

        val statFs = StatFs(Environment.getDataDirectory().path)
        val total = statFs.totalBytes
        val avail = statFs.availableBytes
        totalStorageBytes = total.coerceAtLeast(1L)
        usedStorageBytes = (total - avail).coerceAtLeast(0L)
    }

    private fun estimateNominalCapacityGb(rawTotalBytes: Long): Int {
        val gib = rawTotalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val tiers = listOf(16, 32, 64, 128, 256, 512, 1024)
        for (tier in tiers) {
            if (gib <= tier * 1.05) {
                return tier
            }
        }
        return gib.roundToInt().coerceAtLeast(1)
    }

    private fun checkPermissionAndScan() {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        val allGranted = required.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

        if (allGranted) {
            refreshDeviceStorageStats()
            startRealScan()
        } else {
            permissionLauncher.launch(required)
        }
    }

    private fun startRealScan() {
        btnScanPhotos.isEnabled = false
        tvScanStatusBanner.text = "Cihazdaki gerçek fotoğraflar ve SHA-256 kopyaları taranıyor..."

        ioExecutor.execute {
            val scanner = RealPhotoScanner(contentResolver)
            val found = scanner.findDuplicatePhotos().toMutableList()

            runOnUiThread {
                duplicates = found
                adapter.updateItems(duplicates)
                btnScanPhotos.isEnabled = true
                tvScanStatusBanner.text = if (duplicates.isEmpty()) {
                    "Tarama tamamlandı: cihaz galerisinde birebir kopya fotoğraf bulunamadı."
                } else {
                    "Tarama tamamlandı: ${duplicates.size} kopya fotoğraf bulundu. İncelemek için karta dokun."
                }
                updateSummaryUi()
            }
        }
    }

    private fun showPhotoPreviewDialog(item: DuplicatePhotoItem) {
        val imageView = ImageView(this).apply {
            setImageURI(item.uri)
            adjustViewBounds = true
            maxHeight = 700
        }

        AlertDialog.Builder(this)
            .setTitle(item.displayName)
            .setMessage("Konum: ${item.relativePath}\nKorunan Orijinal: ${item.originalName}")
            .setView(imageView)
            .setPositiveButton("Tamam", null)
            .show()
    }

    private fun confirmAndDeleteSelected() {
        val selectedItems = duplicates.filter { it.selected }
        if (selectedItems.isEmpty()) return

        val namesPreview = selectedItems.take(5).joinToString("\n") { "• ${it.displayName}" }
        val extra = if (selectedItems.size > 5) "\n...ve ${selectedItems.size - 5} dosya daha" else ""

        AlertDialog.Builder(this)
            .setTitle("Silinecek Kopya Fotoğraflar (${selectedItems.size})")
            .setMessage("Şu dosyalar kalıcı olarak silinecek:\n$namesPreview$extra")
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Onayla ve Sil") { _, _ ->
                deleteUrisSafely(selectedItems.map { it.uri })
            }
            .show()
    }

    private fun deleteUrisSafely(uris: List<android.net.Uri>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pendingIntent = MediaStore.createDeleteRequest(contentResolver, uris)
            val request = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
            deleteRequestLauncher.launch(request)
        } else {
            ioExecutor.execute {
                var deletedCount = 0
                for (uri in uris) {
                    deletedCount += contentResolver.delete(uri, null, null)
                }
                runOnUiThread {
                    Toast.makeText(this, "$deletedCount fotoğraf silindi.", Toast.LENGTH_SHORT).show()
                    refreshDeviceStorageStats()
                    startRealScan()
                }
            }
        }
    }

    private fun updateSummaryUi() {
        val totalBytes = duplicates.sumOf { it.sizeBytes }
        val selectedCount = duplicates.count { it.selected }

        val pct = if (totalStorageBytes > 0L) {
            ((usedStorageBytes * 100.0) / totalStorageBytes).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

        val nominalGb = estimateNominalCapacityGb(totalStorageBytes)
        val usedGib = usedStorageBytes / (1024.0 * 1024.0 * 1024.0)
        val totalGib = totalStorageBytes / (1024.0 * 1024.0 * 1024.0)

        pbStorageRing.progress = pct
        tvRingPct.text = "%$pct"
        tvDetectedCapacity.text = String.format("Cihaz: %d GB (%.1f/%.1f GiB)", nominalGb, usedGib, totalGib)

        val mb = totalBytes / (1024.0 * 1024.0)
        tvReclaimableSize.text = if (mb >= 1024.0) {
            String.format("%.2f GB", mb / 1024.0)
        } else {
            String.format("%.1f MB", mb)
        }

        tvFoundCount.text = "${duplicates.size} kopya fotoğraf · $selectedCount seçili"
        btnDeleteSelected.isEnabled = selectedCount > 0
        btnSelectAllToggle.text = if (duplicates.isNotEmpty() && duplicates.all { it.selected }) "☐ Kaldır" else "☑️ Tümü"
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdown()
    }
}

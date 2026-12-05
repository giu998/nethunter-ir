package com.giu998.nethunterir

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.giu998.nethunterir.data.IndexResult
import com.giu998.nethunterir.data.IrRepository
import com.giu998.nethunterir.data.SearchNormalizer
import com.giu998.nethunterir.data.UserDataStore
import com.giu998.nethunterir.ir.IrDevice
import com.giu998.nethunterir.ir.IrTransmitter
import com.giu998.nethunterir.ui.Haptics
import com.giu998.nethunterir.ui.RemoteActivity
import com.giu998.nethunterir.ui.UniversalPowerActivity

class MainActivity : Activity() {
    private lateinit var searchInput: EditText
    private lateinit var categorySpinner: Spinner
    private lateinit var brandSpinner: Spinner
    private lateinit var remoteList: ListView
    private lateinit var remoteAdapter: RemoteAdapter
    private lateinit var resultCount: TextView
    private lateinit var warningCount: TextView
    private lateinit var scanStatus: TextView
    private lateinit var scanProgress: ProgressBar
    private lateinit var selectFolderButton: Button
    private lateinit var changeFolderLink: TextView
    private lateinit var universalPowerButton: Button
    private lateinit var emptyState: LinearLayout
    private lateinit var emptyMessage: TextView
    private lateinit var signalStatus: TextView
    private lateinit var allFilterButton: TextView
    private lateinit var favoritesFilterButton: TextView
    private lateinit var recentFilterButton: TextView

    private lateinit var userData: UserDataStore
    private var listMode = ListMode.ALL

    private val allDevices = mutableListOf<IrDevice>()
    private val searchIndex = HashMap<String, String>()
    private var currentTreeUri: Uri? = null
    private var updatingFilters = false
    private var isScanning = false
    private val haptics by lazy { Haptics(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        searchInput = findViewById(R.id.searchInput)
        categorySpinner = findViewById(R.id.categorySpinner)
        brandSpinner = findViewById(R.id.brandSpinner)
        remoteList = findViewById(R.id.remoteList)
        resultCount = findViewById(R.id.resultCount)
        warningCount = findViewById(R.id.warningCount)
        scanStatus = findViewById(R.id.scanStatus)
        scanProgress = findViewById(R.id.scanProgress)
        selectFolderButton = findViewById(R.id.selectFolderButton)
        changeFolderLink = findViewById(R.id.changeFolderLink)
        universalPowerButton = findViewById(R.id.universalPowerButton)
        emptyState = findViewById(R.id.emptyState)
        emptyMessage = findViewById(R.id.emptyMessage)
        signalStatus = findViewById(R.id.signalStatus)
        allFilterButton = findViewById(R.id.allFilterButton)
        favoritesFilterButton = findViewById(R.id.favoritesFilterButton)
        recentFilterButton = findViewById(R.id.recentFilterButton)
        userData = UserDataStore(this)

        remoteAdapter = RemoteAdapter()
        remoteList.adapter = remoteAdapter
        remoteList.divider = ColorDrawable(Color.TRANSPARENT)
        remoteList.dividerHeight = dp(8)
        categorySpinner.adapter = spinnerAdapter(mutableListOf(getString(R.string.filter_all_categories)))
        brandSpinner.adapter = spinnerAdapter(mutableListOf(getString(R.string.filter_all_brands)))
        categorySpinner.onItemSelectedListener = FilterSelectionListener()
        brandSpinner.onItemSelectedListener = FilterSelectionListener()
        allFilterButton.setOnClickListener {
            haptics.tap(allFilterButton)
            setListMode(ListMode.ALL)
        }
        favoritesFilterButton.setOnClickListener {
            haptics.tap(favoritesFilterButton)
            setListMode(ListMode.FAVORITES)
        }
        recentFilterButton.setOnClickListener {
            haptics.tap(recentFilterButton)
            setListMode(ListMode.RECENT)
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = applyFilters()
        })

        selectFolderButton.setOnClickListener {
            if (currentTreeUri == null) {
                openFolderPicker()
            } else {
                scanIndex(force = true)
            }
        }
        changeFolderLink.setOnClickListener {
            haptics.tap(changeFolderLink)
            openFolderPicker()
        }
        universalPowerButton.setOnClickListener {
            if (allDevices.isEmpty()) {
                Toast.makeText(this, R.string.universal_requires_database, Toast.LENGTH_SHORT).show()
            } else {
                haptics.tap(universalPowerButton)
                startActivity(Intent(this, UniversalPowerActivity::class.java))
            }
        }

        currentTreeUri = IrRepository.savedTreeUri(this)
        updateSelectButtonLabel()
        updateEmitterStatus()
        scanIndex()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_TREE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val readFlag = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
        val persistFlags = readFlag.takeIf { it != 0 } ?: Intent.FLAG_GRANT_READ_URI_PERMISSION
        try {
            contentResolver.takePersistableUriPermission(uri, persistFlags)
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.saf_permission_error, Toast.LENGTH_LONG).show()
        }
        IrRepository.saveTreeUri(this, uri)
        currentTreeUri = uri
        updateSelectButtonLabel()
        scanIndex(force = true)
    }

    private fun openFolderPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                currentTreeUri?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
            }
        }
        try {
            startActivityForResult(intent, REQUEST_TREE)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.saf_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    private fun scanIndex(force: Boolean = false) {
        if (isScanning) return
        isScanning = true
        scanProgress.visibility = View.VISIBLE
        scanProgress.isIndeterminate = true
        scanStatus.visibility = View.VISIBLE
        scanStatus.text = getString(R.string.scanning)
        selectFolderButton.isEnabled = false
        changeFolderLink.isEnabled = false
        universalPowerButton.isEnabled = false

        IrRepository.scan(
            context = this,
            treeUri = currentTreeUri,
            force = force,
            onProgress = { scanned, total ->
                if (!isFinishing && !isDestroyed && total > 0) {
                    scanProgress.isIndeterminate = false
                    scanProgress.max = total
                    scanProgress.progress = scanned
                    scanStatus.text = getString(R.string.scanning_progress, scanned, total)
                }
            },
        ) { result ->
            if (isFinishing || isDestroyed) return@scan
            isScanning = false
            scanProgress.visibility = View.GONE
            selectFolderButton.isEnabled = true
            changeFolderLink.isEnabled = true
            allDevices.clear()
            allDevices.addAll(result.devices)
            rebuildSearchIndex()
            updateAfterIndex(result)
        }
    }

    private fun updateAfterIndex(result: IndexResult) {
        rebuildFilterOptions()
        val warningTotal = result.errors + result.warnings
        warningCount.visibility = if (warningTotal > 0) View.VISIBLE else View.GONE
        warningCount.text = getString(R.string.scan_warnings, warningTotal)

        val summary = getString(
            R.string.scan_result,
            result.filesScanned,
            result.devices.size,
            result.devices.sumOf { it.commands.size },
        )
        scanStatus.visibility = View.VISIBLE
        scanStatus.text = getString(R.string.scan_idle, "$summary · ${result.sourceLabel}")
        universalPowerButton.isEnabled = allDevices.isNotEmpty()
        updateEmitterStatus()
    }

    private fun setListMode(mode: ListMode) {
        listMode = if (listMode == mode && mode != ListMode.ALL) ListMode.ALL else mode
        allFilterButton.isSelected = listMode == ListMode.ALL
        favoritesFilterButton.isSelected = listMode == ListMode.FAVORITES
        recentFilterButton.isSelected = listMode == ListMode.RECENT
        applyFilters()
    }

    private fun updateEmitterStatus() {
        val hasEmitter = try {
            IrTransmitter(this).hasEmitter
        } catch (_: RuntimeException) {
            false
        }
        signalStatus.setText(if (hasEmitter) R.string.main_signal_ready else R.string.main_signal_missing)
        signalStatus.setTextColor(
            getColor(if (hasEmitter) R.color.neon_green else R.color.danger),
        )
    }

    private fun updateSelectButtonLabel() {
        val hasTree = currentTreeUri != null
        selectFolderButton.setText(
            if (hasTree) R.string.rescan_folder else R.string.select_folder,
        )
        changeFolderLink.visibility = if (hasTree) View.VISIBLE else View.GONE
    }

    private fun rebuildFilterOptions() {
        updatingFilters = true
        val oldCategory = categorySpinner.selectedItem as? String
        val oldBrand = brandSpinner.selectedItem as? String

        val categories = allDevices.map { it.category }.filter { it.isNotBlank() }.distinct()
            .sortedBy { SearchNormalizer.normalize(it) }
        val categoryAdapter = spinnerAdapter(
            mutableListOf(getString(R.string.filter_all_categories)).apply { addAll(categories) },
        )
        categorySpinner.adapter = categoryAdapter
        oldCategory?.let { value ->
            val index = categories.indexOfFirst { it.equals(value, ignoreCase = true) }
            if (index >= 0) categorySpinner.setSelection(index + 1)
        }

        val selectedCategory = oldCategory
        val allCategories = getString(R.string.filter_all_categories)
        val brands = allDevices
            .filter {
                selectedCategory == null ||
                    selectedCategory == allCategories ||
                    it.category.equals(selectedCategory, ignoreCase = true)
            }
            .map { it.brand }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedBy { SearchNormalizer.normalize(it) }
        val brandAdapter = spinnerAdapter(
            mutableListOf(getString(R.string.filter_all_brands)).apply { addAll(brands) },
        )
        brandSpinner.adapter = brandAdapter
        oldBrand?.let { value ->
            val index = brands.indexOfFirst { it.equals(value, ignoreCase = true) }
            if (index >= 0) brandSpinner.setSelection(index + 1)
        }

        updatingFilters = false
        applyFilters()
    }

    private fun rebuildSearchIndex() {
        searchIndex.clear()
        allDevices.forEach { device ->
            val haystack = buildString {
                append(device.category).append(' ')
                    .append(device.brand).append(' ')
                    .append(device.model)
                device.commands.forEach { append(' ').append(it.name) }
            }
            searchIndex[device.id] = SearchNormalizer.normalize(haystack)
        }
    }

    private fun applyFilters() {
        if (updatingFilters) return
        val category = categorySpinner.selectedItem as? String
        val brand = brandSpinner.selectedItem as? String
        val query = SearchNormalizer.normalize(searchInput.text?.toString().orEmpty())
        val allCategories = getString(R.string.filter_all_categories)
        val allBrands = getString(R.string.filter_all_brands)

        var filtered = allDevices.filter { device ->
            val categoryMatches = category == null || category == allCategories ||
                device.category.equals(category, ignoreCase = true)
            val brandMatches = brand == null || brand == allBrands ||
                device.brand.equals(brand, ignoreCase = true)
            val queryMatches = query.isEmpty() ||
                searchIndex[device.id]?.contains(query) == true
            categoryMatches && brandMatches && queryMatches
        }

        filtered = when (listMode) {
            ListMode.ALL -> filtered
            ListMode.FAVORITES -> filtered.filter { userData.isFavoriteDevice(it.favoriteKey) }
            ListMode.RECENT -> {
                val byKey = filtered.associateBy { it.favoriteKey }
                userData.recentDevices().mapNotNull { byKey[it] }
            }
        }

        remoteAdapter.submit(filtered)
        resultCount.text = getString(R.string.remote_count, filtered.size)
        val isEmpty = filtered.isEmpty()
        emptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
        remoteList.visibility = if (isEmpty) View.GONE else View.VISIBLE
        if (isEmpty) {
            emptyMessage.setText(
                when {
                    allDevices.isEmpty() -> R.string.empty_database
                    listMode == ListMode.FAVORITES -> R.string.empty_favorites
                    listMode == ListMode.RECENT -> R.string.empty_recent
                    else -> R.string.empty_filter
                },
            )
        }
    }

    private fun spinnerAdapter(values: MutableList<String>): ArrayAdapter<String> =
        ArrayAdapter(this, R.layout.item_spinner, values).apply {
            setDropDownViewResource(R.layout.item_spinner)
        }

    private fun updateBrandOptions() {
        if (updatingFilters) return
        val selectedCategory = categorySpinner.selectedItem as? String
        val allCategories = getString(R.string.filter_all_categories)
        val previousBrand = brandSpinner.selectedItem as? String
        val brands = allDevices
            .filter {
                selectedCategory == null || selectedCategory == allCategories ||
                    it.category.equals(selectedCategory, ignoreCase = true)
            }
            .map { it.brand }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedBy { SearchNormalizer.normalize(it) }

        updatingFilters = true
        val adapter = spinnerAdapter(
            mutableListOf(getString(R.string.filter_all_brands)).apply { addAll(brands) },
        )
        brandSpinner.adapter = adapter
        previousBrand?.let { value ->
            val index = brands.indexOfFirst { it.equals(value, ignoreCase = true) }
            if (index >= 0) brandSpinner.setSelection(index + 1)
        }
        updatingFilters = false
        applyFilters()
    }

    private inner class FilterSelectionListener : android.widget.AdapterView.OnItemSelectedListener {
        override fun onItemSelected(
            parent: android.widget.AdapterView<*>?,
            view: View?,
            position: Int,
            id: Long,
        ) {
            if (updatingFilters) return
            if (parent === categorySpinner) {
                updateBrandOptions()
            } else {
                applyFilters()
            }
        }

        override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
    }

    private inner class RemoteAdapter : BaseAdapter() {
        private val items = mutableListOf<IrDevice>()

        fun submit(devices: List<IrDevice>) {
            items.clear()
            items.addAll(devices)
            notifyDataSetChanged()
        }

        override fun getCount(): Int = items.size

        override fun getItem(position: Int): IrDevice = items[position]

        override fun getItemId(position: Int): Long = items[position].id.hashCode().toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view: View
            val holder: RemoteViewHolder
            if (convertView == null) {
                view = layoutInflater.inflate(R.layout.item_remote, parent, false)
                holder = RemoteViewHolder(
                    model = view.findViewById(R.id.remoteModel),
                    category = view.findViewById(R.id.categoryBadge),
                    brand = view.findViewById(R.id.brandBadge),
                    source = view.findViewById(R.id.sourceBadge),
                    summary = view.findViewById(R.id.commandSummary),
                    favorite = view.findViewById(R.id.remoteFavorite),
                )
                view.tag = holder
            } else {
                view = convertView
                holder = convertView.tag as RemoteViewHolder
            }
            val device = getItem(position)
            holder.model.text = device.model
            holder.category.text = device.category
            holder.brand.text = device.brand
            holder.source.text =
                getString(if (device.source.isAsset) R.string.source_asset else R.string.source_document)
            holder.summary.text = getString(
                R.string.remote_command_count,
                device.commands.size,
                device.supportedCount,
            )
            val favorite = userData.isFavoriteDevice(device.favoriteKey)
            holder.favorite.text = getString(
                if (favorite) R.string.favorite_star_filled else R.string.favorite_star_outline,
            )
            holder.favorite.setTextColor(
                getColor(if (favorite) R.color.neon_green else R.color.text_secondary),
            )
            holder.favorite.contentDescription = getString(
                if (favorite) R.string.favorite_remove else R.string.favorite_add,
            )
            holder.favorite.setOnClickListener {
                haptics.tap(holder.favorite)
                userData.toggleFavoriteDevice(device.favoriteKey)
                applyFilters()
            }
            view.setOnClickListener {
                haptics.tap(view)
                userData.recordRecentDevice(device.favoriteKey)
                startActivity(
                    Intent(this@MainActivity, RemoteActivity::class.java)
                        .putExtra(RemoteActivity.EXTRA_DEVICE, device),
                )
            }
            return view
        }
    }

    private class RemoteViewHolder(
        val model: TextView,
        val category: TextView,
        val brand: TextView,
        val source: TextView,
        val summary: TextView,
        val favorite: TextView,
    )

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        if (listMode == ListMode.RECENT) applyFilters()
    }

    private enum class ListMode { ALL, FAVORITES, RECENT }

    companion object {
        private const val REQUEST_TREE = 41
    }
}

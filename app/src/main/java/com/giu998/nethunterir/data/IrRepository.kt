package com.giu998.nethunterir.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import com.giu998.nethunterir.R
import com.giu998.nethunterir.ir.IrDevice
import com.giu998.nethunterir.ir.IrParseResult
import com.giu998.nethunterir.ir.IrParser
import com.giu998.nethunterir.ir.IrSource
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class IndexResult(
    val devices: List<IrDevice>,
    val filesScanned: Int,
    val errors: Int,
    val warnings: Int,
    val sourceLabel: String,
) : Serializable

/**
 * Indicizza in background gli asset inclusi e, se presente, l'albero SAF scelto.
 * L'indice viene serializzato su disco per rendere immediati gli avvii successivi;
 * la riscansione esplicita rilegge il database e aggiorna la cache.
 */
object IrRepository {
    private const val PREFS = "cyberdeck_ir"
    private const val KEY_TREE_URI = "selected_tree_uri"
    private const val CACHE_FILE = "irdb_index_cache.bin"
    private const val CACHE_VERSION = 1
    private const val SCAN_THREADS = 6
    const val ASSET_ROOT = "irdb"

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger(0)

    @Volatile
    private var currentDevices: List<IrDevice> = emptyList()

    fun devices(): List<IrDevice> = currentDevices

    fun findDevice(id: String): IrDevice? = currentDevices.firstOrNull { it.id == id }

    fun savedTreeUri(context: Context): Uri? {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TREE_URI, null)
            .orEmpty()
        return value.takeIf { it.isNotEmpty() }?.let(Uri::parse)
    }

    fun saveTreeUri(context: Context, uri: Uri) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TREE_URI, uri.toString())
            .apply()
    }

    fun scan(
        context: Context,
        treeUri: Uri?,
        force: Boolean = false,
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> },
        callback: (IndexResult) -> Unit,
    ) {
        val appContext = context.applicationContext
        val requestGeneration = generation.incrementAndGet()
        executor.execute {
            if (!force) {
                val cached = readCache(appContext, treeUri)
                if (cached != null && requestGeneration == generation.get()) {
                    currentDevices = cached.devices
                    mainHandler.post { callback(cached) }
                    return@execute
                }
            }

            val accumulator = ScanAccumulator()
            scanAssets(appContext, accumulator)
            if (treeUri != null) scanDocuments(appContext, treeUri, accumulator, onProgress)

            val sorted = accumulator.devices
                .distinctBy { it.id }
                .sortedWith(
                    compareBy<IrDevice>(
                        { it.category.lowercase(Locale.ROOT) },
                        { it.brand.lowercase(Locale.ROOT) },
                        { it.model.lowercase(Locale.ROOT) },
                    ),
                )
            val result = IndexResult(
                devices = sorted,
                filesScanned = accumulator.files,
                errors = accumulator.errors,
                warnings = accumulator.warnings,
                sourceLabel = accumulator.treeLabel ?: "Solo database incluso",
            )
            writeCache(appContext, treeUri, result)

            if (requestGeneration == generation.get()) {
                currentDevices = sorted
                mainHandler.post { callback(result) }
            }
        }
    }

    private fun readCache(context: Context, treeUri: Uri?): IndexResult? {
        val file = File(context.filesDir, CACHE_FILE)
        if (!file.isFile) return null
        return try {
            val cache = ObjectInputStream(BufferedInputStream(FileInputStream(file))).use {
                it.readObject() as? IndexCache
            } ?: return null
            if (cache.version != CACHE_VERSION || cache.treeUri != treeUri?.toString()) {
                return null
            }
            cache.result
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    private fun writeCache(context: Context, treeUri: Uri?, result: IndexResult) {
        val file = File(context.filesDir, CACHE_FILE)
        val temp = File(context.filesDir, "$CACHE_FILE.tmp")
        try {
            ObjectOutputStream(BufferedOutputStream(FileOutputStream(temp))).use { output ->
                output.writeObject(IndexCache(CACHE_VERSION, treeUri?.toString(), result))
            }
            temp.copyTo(file, overwrite = true)
            temp.delete()
        } catch (_: Exception) {
            temp.delete()
        }
    }

    private fun scanAssets(context: Context, accumulator: ScanAccumulator) {
        val assets = context.assets
        val stack = ArrayDeque<Pair<String, List<String>>>()
        stack.addLast(ASSET_ROOT to emptyList())

        while (stack.isNotEmpty()) {
            val (assetPath, relativeSegments) = stack.removeLast()
            val children = try {
                assets.list(assetPath).orEmpty()
            } catch (_: Exception) {
                accumulator.errors++
                continue
            }
            children.forEach { child ->
                val childPath = "$assetPath/$child"
                if (child.endsWith(".ir", ignoreCase = true)) {
                    try {
                        val text = assets.open(childPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                        addParsedText(
                            accumulator,
                            IrSource(IrSource.Kind.ASSET, childPath),
                            relativeSegments + child,
                            text,
                        )
                    } catch (_: Exception) {
                        accumulator.errors++
                    }
                } else {
                    stack.addLast(childPath to (relativeSegments + child))
                }
            }
        }
    }

    private fun scanDocuments(
        context: Context,
        treeUri: Uri,
        accumulator: ScanAccumulator,
        onProgress: (scanned: Int, total: Int) -> Unit,
    ) {
        val resolver = context.contentResolver
        accumulator.treeLabel = queryDisplayName(context, treeUri)
            ?: context.getString(R.string.selected_folder)
        val rootId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            accumulator.errors++
            return
        }

        val pending = mutableListOf<PendingDocument>()
        val visited = mutableSetOf<String>()
        val stack = ArrayDeque<DocumentNode>()
        stack.addLast(DocumentNode(rootId, emptyList()))

        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            if (!visited.add(node.documentId)) continue

            val childUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, node.documentId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            try {
                resolver.query(childUri, projection, null, null, null)?.use { cursor ->
                    val idIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (cursor.moveToNext()) {
                        val childId = cursor.getString(idIndex) ?: continue
                        val name = cursor.getString(nameIndex) ?: continue
                        val mime = cursor.getString(mimeIndex)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            stack.addLast(DocumentNode(childId, node.path + name))
                        } else if (name.endsWith(".ir", ignoreCase = true)) {
                            val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            pending += PendingDocument(
                                source = IrSource(IrSource.Kind.DOCUMENT, documentUri.toString()),
                                pathSegments = node.path + name,
                                uri = documentUri,
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                accumulator.errors++
            }
        }

        val total = pending.size
        if (total == 0) {
            mainHandler.post { onProgress(0, 0) }
            return
        }

        mainHandler.post { onProgress(0, total) }
        val threadCount = minOf(SCAN_THREADS, Runtime.getRuntime().availableProcessors())
            .coerceAtLeast(1)
        val pool = Executors.newFixedThreadPool(threadCount)
        val completion = ExecutorCompletionService<ParsedDocument?>(pool)
        pending.forEach { document ->
            completion.submit(Callable { parseDocument(resolver, document) })
        }

        var done = 0
        var lastProgressAt = 0L
        repeat(total) {
            val parsed = try {
                completion.take().get()
            } catch (_: Exception) {
                null
            }
            if (parsed == null) {
                accumulator.errors++
            } else {
                addParsedResult(accumulator, parsed.source, parsed.pathSegments, parsed.result)
            }
            done++
            val now = System.currentTimeMillis()
            if (done == total || now - lastProgressAt >= 200) {
                lastProgressAt = now
                val current = done
                mainHandler.post { onProgress(current, total) }
            }
        }
        pool.shutdown()
    }

    private fun parseDocument(resolver: ContentResolver, document: PendingDocument): ParsedDocument? {
        return try {
            val text = resolver.openInputStream(document.uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).use { reader -> reader.readText() }
            } ?: return null
            ParsedDocument(
                source = document.source,
                pathSegments = document.pathSegments,
                result = IrParser.parse(text),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun addParsedText(
        accumulator: ScanAccumulator,
        source: IrSource,
        rawPathSegments: List<String>,
        text: String,
    ) {
        addParsedResult(accumulator, source, rawPathSegments, IrParser.parse(text))
    }

    private fun addParsedResult(
        accumulator: ScanAccumulator,
        source: IrSource,
        rawPathSegments: List<String>,
        result: IrParseResult,
    ) {
        val segments = stripIrdbPrefix(rawPathSegments)
        if (segments.isEmpty()) {
            accumulator.errors++
            return
        }
        val fileName = segments.last()
        val parent = segments.dropLast(1)
        val category = when {
            segments.size >= 3 -> parent.dropLast(1).firstOrNull().orEmpty()
            parent.isNotEmpty() -> parent.first()
            else -> "Varie"
        }.ifBlank { "Varie" }
        val brand = when {
            segments.size >= 3 -> parent.last()
            parent.size >= 2 -> parent.last()
            else -> "Senza marca"
        }.ifBlank { "Senza marca" }

        val device = IrDevice(
            source = source,
            relativePath = segments.joinToString("/"),
            category = category.replace('_', ' '),
            brand = brand.replace('_', ' '),
            model = fileName.removeSuffixIgnoreCase(".ir").replace('_', ' ').trim(),
            commands = result.commands,
        )
        accumulator.devices += device
        accumulator.files++
        accumulator.warnings += result.warnings.size
    }

    private fun stripIrdbPrefix(segments: List<String>): List<String> {
        if (segments.size > 1) {
            val first = segments.first().lowercase(Locale.ROOT)
            if (first == "flipper-irdb" || first == "flipper_irdb" || first == "irdb") {
                return segments.drop(1)
            }
        }
        return segments
    }

    private fun queryDisplayName(context: Context, treeUri: Uri): String? {
        return try {
            val documentId = DocumentsContract.getTreeDocumentId(treeUri)
            val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
            context.contentResolver.query(
                documentUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun String.removeSuffixIgnoreCase(suffix: String): String =
        if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this

    private data class DocumentNode(val documentId: String, val path: List<String>)

    private data class PendingDocument(
        val source: IrSource,
        val pathSegments: List<String>,
        val uri: Uri,
    )

    private data class ParsedDocument(
        val source: IrSource,
        val pathSegments: List<String>,
        val result: IrParseResult,
    )

    private data class IndexCache(
        val version: Int,
        val treeUri: String?,
        val result: IndexResult,
    ) : Serializable

    private class ScanAccumulator {
        val devices = mutableListOf<IrDevice>()
        var files = 0
        var errors = 0
        var warnings = 0
        var treeLabel: String? = null
    }
}

/** Normalizza testo per ricerche senza distinzione fra maiuscole, underscore e accenti. */
object SearchNormalizer {
    fun normalize(value: String): String {
        val decomposed = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .replace('_', ' ')
            .trim()
    }
}

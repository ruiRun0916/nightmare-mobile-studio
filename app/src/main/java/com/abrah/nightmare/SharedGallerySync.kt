package com.abrah.nightmare

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.io.File

/**
 * Single-Source-of-Truth shared gallery backed by `Pictures/Nightmare/` (the exact
 * public MediaStore folder that official Nightmare writes to via [ImageSaver]).
 *
 * Capabilities:
 * 1. Lists images created by both official Nightmare and Nightmare Mod (via MediaStore
 *    AND direct directory scan when All Files Access is granted, so HyperOS MediaStore
 *    lag never hides newly generated images).
 * 2. Verifies each entry's physical file existence on every scan so any image deleted
 *    by the official app or file manager is pruned immediately.
 * 3. Watches MediaStore via [ContentObserver] and the directory via [FileObserver]
 *    (when readable) so changes trigger automatic UI refresh.
 * 4. Deleting an item removes both the MediaStore record and the disk file.
 */
data class SharedGalleryItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val relativePath: String,
    val absolutePath: String?,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val dateAddedMs: Long,
    val mimeType: String,
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) (width.toFloat() / height.toFloat()).coerceIn(0.45f, 2.2f) else 1f
}

object SharedGallerySync {

    val PUBLIC_DIR: File
        get() = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            ImageSaver.FOLDER,
        )

    const val RELATIVE_PREFIX = "Pictures/${ImageSaver.FOLDER}"

    private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp")

    /** Whether this app currently has permission to read images created by the official app. */
    fun hasPermission(context: Context): Boolean = ModelStorage.hasMediaReadAccess(context)

    /**
     * Queries MediaStore for all images in `Pictures/Nightmare/` AND (when All Files
     * Access is granted) supplements with direct filesystem scan so HyperOS MediaStore
     * indexing delays or cross-app filtering never hide images.
     *
     * Call off the main thread.
     */
    fun scan(context: Context): List<SharedGalleryItem> {
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.MIME_TYPE,
        )
        val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$RELATIVE_PREFIX%")
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        val out = mutableListOf<SharedGalleryItem>()
        val seenPaths = HashSet<String>()
        val staleIds = mutableListOf<Long>()
        val allFiles = ModelStorage.hasAccess()

        runCatching {
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val relCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
                val dataCol = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                    if (path != null && allFiles && !File(path).isFile) {
                        staleIds += id
                        continue
                    }

                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue

                    val width = cursor.getInt(wCol)
                    val height = cursor.getInt(hCol)
                    if (path != null) seenPaths += path

                    out += SharedGalleryItem(
                        id = id,
                        uri = uri,
                        name = cursor.getString(nameCol) ?: "image_$id.png",
                        relativePath = cursor.getString(relCol) ?: "$RELATIVE_PREFIX/",
                        absolutePath = path,
                        width = width,
                        height = height,
                        sizeBytes = size,
                        dateAddedMs = cursor.getLong(dateCol) * 1000L,
                        mimeType = cursor.getString(mimeCol) ?: "image/png",
                    )
                }
            }
        }

        // Direct filesystem fallback when All Files Access is granted (catches files
        // written by the official app even before MediaStore finishes indexing).
        if (allFiles) {
            val dir = PUBLIC_DIR
            if (dir.isDirectory) {
                dir.listFiles().orEmpty()
                    .filter { it.isFile && it.extension.lowercase() in IMAGE_EXTS && it.length() > 0L }
                    .forEach { file ->
                        if (file.absolutePath in seenPaths) return@forEach
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
                        val syntheticId = -(file.absolutePath.hashCode().toLong() and 0x7FFFFFFFL) - 1L
                        out += SharedGalleryItem(
                            id = syntheticId,
                            uri = Uri.fromFile(file),
                            name = file.name,
                            relativePath = "$RELATIVE_PREFIX/",
                            absolutePath = file.absolutePath,
                            width = bounds.outWidth.coerceAtLeast(0),
                            height = bounds.outHeight.coerceAtLeast(0),
                            sizeBytes = file.length(),
                            dateAddedMs = file.lastModified(),
                            mimeType = when (file.extension.lowercase()) {
                                "jpg", "jpeg" -> "image/jpeg"
                                "webp" -> "image/webp"
                                else -> "image/png"
                            },
                        )
                    }
            }
        }

        // Best-effort cleanup of orphaned MediaStore rows whose disk file vanished.
        for (id in staleIds) {
            runCatching {
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                resolver.delete(uri, null, null)
            }
        }

        return out.sortedByDescending { it.dateAddedMs }
    }

    /**
     * Decodes a memory-bounded thumbnail for a shared gallery item.
     * Call off the main thread.
     */
    fun decodeThumbnail(context: Context, item: SharedGalleryItem, maxEdge: Int = 512): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (item.uri.scheme == "file" && item.absolutePath != null) {
                BitmapFactory.decodeFile(item.absolutePath, bounds)
                val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (longest / sample > maxEdge) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(item.absolutePath, opts)
            } else {
                context.contentResolver.openInputStream(item.uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (longest / sample > maxEdge) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                context.contentResolver.openInputStream(item.uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }
        }.getOrNull()
    }

    /**
     * Deletes [item] from MediaStore and removes the underlying file on disk if accessible.
     * Returns true if at least one deletion succeeded.
     */
    fun delete(context: Context, item: SharedGalleryItem): Boolean {
        val resolverDeleted = if (item.uri.scheme == "content") {
            runCatching { context.contentResolver.delete(item.uri, null, null) > 0 }.getOrDefault(false)
        } else false
        val fileDeleted = item.absolutePath?.let { path ->
            runCatching {
                val f = File(path)
                !f.exists() || f.delete()
            }.getOrDefault(false)
        } ?: false
        return resolverDeleted || fileDeleted
    }

    /**
     * Registers both a MediaStore [ContentObserver] and (when readable) a [FileObserver]
     * on `Pictures/Nightmare/` to notify [onChanged] whenever the official app or a
     * file manager adds/removes images.
     */
    fun watch(context: Context, onChanged: () -> Unit): Watcher {
        val handler = Handler(Looper.getMainLooper())
        val debounced = Runnable { onChanged() }
        fun schedule() {
            handler.removeCallbacks(debounced)
            handler.postDelayed(debounced, 350L)
        }

        val contentObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                schedule()
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                contentObserver,
            )
        }

        val dir = PUBLIC_DIR
        val fileObserver = if (dir.isDirectory) {
            runCatching {
                object : FileObserver(dir, CREATE or DELETE or MOVED_FROM or MOVED_TO or CLOSE_WRITE) {
                    override fun onEvent(event: Int, path: String?) {
                        schedule()
                    }
                }.apply { startWatching() }
            }.getOrNull()
        } else null

        return Watcher {
            handler.removeCallbacks(debounced)
            runCatching { context.contentResolver.unregisterContentObserver(contentObserver) }
            runCatching { fileObserver?.stopWatching() }
        }
    }

    fun interface Watcher : AutoCloseable {
        override fun close()
    }
}

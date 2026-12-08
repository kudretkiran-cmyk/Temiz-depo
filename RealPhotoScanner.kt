package com.temizdepo.app

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import java.io.InputStream
import java.security.MessageDigest

data class DuplicatePhotoItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val originalName: String,
    var selected: Boolean = false
)

class RealPhotoScanner(private val contentResolver: ContentResolver) {

    fun findDuplicatePhotos(): List<DuplicatePhotoItem> {
        data class RawPhoto(
            val id: Long,
            val uri: Uri,
            val name: String,
            val path: String,
            val size: Long
        )

        val allPhotos = mutableListOf<RawPhoto>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.SIZE
        )

        contentResolver.query(
            collection,
            projection,
            "${MediaStore.Images.Media.SIZE} > 0",
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol) ?: "foto_$id.jpg"
                val path = cursor.getString(pathCol) ?: "Pictures/"
                val size = cursor.getLong(sizeCol)
                val uri = ContentUris.withAppendedId(collection, id)
                allPhotos.add(RawPhoto(id, uri, name, path, size))
            }
        }

        val sameSizeGroups = allPhotos.groupBy { it.size }.filterValues { it.size > 1 }
        val keptOriginals = mutableMapOf<String, String>()
        val duplicates = mutableListOf<DuplicatePhotoItem>()

        for ((_, group) in sameSizeGroups) {
            for (photo in group) {
                val hash = computeSha256(photo.uri) ?: continue
                val original = keptOriginals[hash]
                if (original == null) {
                    keptOriginals[hash] = "${photo.name} (${photo.path})"
                } else {
                    duplicates.add(
                        DuplicatePhotoItem(
                            id = photo.id,
                            uri = photo.uri,
                            displayName = photo.name,
                            relativePath = photo.path,
                            sizeBytes = photo.size,
                            sha256 = hash,
                            originalName = original,
                            selected = false
                        )
                    )
                }
            }
        }

        return duplicates
    }

    private fun computeSha256(uri: Uri): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            contentResolver.openInputStream(uri)?.use { stream: InputStream ->
                val buffer = ByteArray(64 * 1024)
                var read: Int
                while (stream.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }
}

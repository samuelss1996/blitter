package es.soutullo.blitter.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import es.soutullo.blitter.app.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class PhotoFiles(private val context: Context) : Photos {
    private val folder get() = File(context.filesDir, "photos").apply { mkdirs() }

    override suspend fun load(name: String): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching { BitmapFactory.decodeFile(File(folder, name).path)?.asImageBitmap() }.getOrNull()
    }

    override fun deleteAllBut(names: Set<String>) {
        // The ones just taken may not be in a bill yet.
        val old = System.currentTimeMillis() - 60 * 60 * 1000
        folder.listFiles()?.filter { it.name !in names && it.lastModified() < old }?.forEach { it.delete() }
    }

    fun deleteAll() { folder.listFiles()?.forEach { it.delete() } }

    fun save(photo: Bitmap): String {
        val name = "${UUID.randomUUID()}.jpg"
        File(folder, name).outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return name
    }

    /** Opens an image of another app, upright and not bigger than needed. */
    fun open(uri: Uri): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, size) }
        var sample = 1
        while (maxOf(size.outWidth, size.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bitmap = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val degrees = runCatching { resolver.openInputStream(uri)!!.use { ExifInterface(it).rotationDegrees } }.getOrDefault(0)
        bitmap.upright(degrees)
    }.getOrNull()

    companion object {
        /** Enough to read small letters without filling the phone. */
        const val MAX_SIDE = 3000
    }
}

fun Bitmap.upright(degrees: Int): Bitmap {
    val turned = if (degrees == 0) this else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
    val side = maxOf(turned.width, turned.height)
    return if (side <= PhotoFiles.MAX_SIDE) turned
    else turned.scale(turned.width * PhotoFiles.MAX_SIDE / side, turned.height * PhotoFiles.MAX_SIDE / side)
}

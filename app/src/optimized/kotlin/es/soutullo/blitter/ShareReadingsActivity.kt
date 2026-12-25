package es.soutullo.blitter

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.FileProvider
import es.soutullo.blitter.android.ReadingLog
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Shares what the camera has read, to repeat it in the tests. */
class ShareReadingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val files = ReadingLog.folder(this).listFiles()?.filter { it.length() > 0 }.orEmpty()
        if (files.isEmpty()) Toast.makeText(this, "Aún no hay lecturas", Toast.LENGTH_LONG).show() else share(files)
        finish()
    }

    private fun share(files: List<File>) {
        val zip = File(File(cacheDir, "images").apply { mkdirs() }, "lecturas.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            for (file in files) { out.putNextEntry(ZipEntry(file.name)); file.inputStream().use { it.copyTo(out) }; out.closeEntry() }
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", zip)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newUri(contentResolver, zip.name, uri)
        startActivity(Intent.createChooser(send, null))
    }
}

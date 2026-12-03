package shifa.doctor.utils

import androidx.compose.runtime.Composable

expect class FileSaver() {
    /** Writes the file where the platform keeps downloads; the result is the saved file's name, never a path or URI. */
    fun saveFile(
        fileName: String,
        fileBytes: ByteArray,
    ): Result<String>
}

@Composable
expect fun rememberFileSaver(): FileSaver

/** A file name any file system takes. */
fun safeFileName(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\r\n]"), "_").trim().ifEmpty { "document" }

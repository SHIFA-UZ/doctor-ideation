package shifa.doctor.utils

import androidx.compose.runtime.Composable
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * A photo ready to upload (flow 08/02 §4): JPEG at quality [PHOTO_JPEG_QUALITY], upright, the longest side at most
 * [PHOTO_MAX_SIDE]; HEIC and PNG come out as JPEG. Copied from the patient app's picker and given that size rule.
 */
class PickedImage(
    val fileName: String,
    val bytes: ByteArray,
)

/**
 * A picked photo's name: the source file's name as JPEG (it is re-encoded). Only an image extension is dropped: iOS
 * names come without one and may hold dots ("… at 10.15.32"). Without a real name (a capture, or Android's photo
 * picker, which hides it and gives the media id: "26") it is "photo_<date>_<time>.jpg", so photos stay distinguishable.
 */
fun jpegName(
    source: String? = null,
    now: LocalDateTime = currentInstant().toLocalDateTime(TimeZone.currentSystemDefault()),
): String {
    val name = source?.replace(IMAGE_EXTENSION, "")?.trim()
    if (!name.isNullOrEmpty() && !name.all(Char::isDigit)) return "$name.jpg"
    return with(now) { "photo_$year${two(monthNumber)}${two(dayOfMonth)}_${two(hour)}${two(minute)}${two(second)}.jpg" }
}

private val IMAGE_EXTENSION = Regex("""\.(jpe?g|png|heic|heif|gif|webp|bmp|tiff?|dng)$""", RegexOption.IGNORE_CASE)

const val PHOTO_MAX_SIDE = 1600
const val PHOTO_JPEG_QUALITY = 85

/** The photo library (no permission needed on either platform). Null when cancelled or unreadable. */
@Composable
expect fun rememberImagePickerLauncher(onPicked: (PickedImage?) -> Unit): () -> Unit

/**
 * The camera; asks for the camera permission first. [onTaken] gets null when cancelled or there's no camera;
 * [onDenied] runs when the permission is refused (now or earlier), so the screen can point to the OS settings.
 */
@Composable
expect fun rememberCameraLauncher(
    onTaken: (PickedImage?) -> Unit,
    onDenied: () -> Unit,
): () -> Unit

/** The app's page in the OS settings (permissions). */
expect fun openAppSettings()

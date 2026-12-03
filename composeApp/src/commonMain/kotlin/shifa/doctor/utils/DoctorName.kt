package shifa.doctor.utils

import androidx.compose.runtime.Composable
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.drMedPrefix

/**
 * The doctor's display name (08 §4.4, Flutter `formatDoctorMedName`): "Dr. med. First Last", trimmed; without the
 * prefix, "First Last". No name gives "" (not a lone prefix), so the caller can show "Your name" / "Not set" (flow
 * 08/01 §4). The prefix is passed in (a string resource) so this stays plain.
 */
fun doctorDisplayName(
    first: String?,
    last: String?,
    prefix: String?,
): String {
    val name = listOfNotNull(first?.trim(), last?.trim()).filter { it.isNotEmpty() }.joinToString(" ")
    if (name.isEmpty()) return ""
    return listOfNotNull(prefix?.trim()?.ifEmpty { null }, name).joinToString(" ")
}

/**
 * [doctorDisplayName] with the app's "Dr. med." title. The title is part of the name, so like a name it is never
 * transliterated: Ўзбекча shows "Dr. med." as Russian does, not "Др. мед." (flow 08/01).
 */
@Composable
fun doctorDisplayName(
    first: String?,
    last: String?,
): String = doctorDisplayName(first, last, stringOf(Res.string.drMedPrefix))

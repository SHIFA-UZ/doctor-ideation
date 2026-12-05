package shifa.doctor.data.storage

import com.russhwolf.settings.Settings

/**
 * The Shifa AI notes whose sections were already put into a visit's SOAP fields on this device (D-21): a field the
 * doctor emptied afterwards is then not filled again when the visit is opened again. The last [KEEP] notes are
 * remembered; older visits are long closed. Never cleared on logout (the ids say nothing about a patient).
 */
class ScribeFillStorage(
    settings: () -> Settings = { Settings() },
) {
    // Without a store (a unit test outside Robolectric) the notes are remembered for this run only.
    private val store by lazy { runCatching(settings).getOrNull() }
    private var ids: List<Long>? = null

    private fun all(): List<Long> {
        ids?.let { return it }
        val saved = store?.getStringOrNull(KEY).orEmpty()
        return saved.split(',').mapNotNull { it.trim().toLongOrNull() }.also { ids = it }
    }

    fun has(noteId: Long): Boolean = noteId in all()

    fun add(noteId: Long) {
        if (has(noteId)) return
        val next = (all() + noteId).takeLast(KEEP)
        ids = next
        store?.putString(KEY, next.joinToString(","))
    }

    private companion object {
        const val KEY = "visit_scribe_fills"
        const val KEEP = 200
    }
}

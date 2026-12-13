package shifa.doctor.data

import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.update

/**
 * The last successful reads of a few records, in memory only (patient data is never written to the device), so a
 * screen opened again shows what it showed last while it reads afresh. [clear] at the end of a session also keeps a
 * read that was still under way from coming back into the next one.
 */
class RecentReads<K, V>(
    private val max: Int = 12,
) {
    private val session = atomic(0)
    private val kept = atomic(emptyMap<K, V>())

    operator fun get(key: K): V? = kept.value[key]

    /** [read], remembered under [key] when it succeeds in the session it began in. */
    suspend fun reading(
        key: K,
        read: suspend () -> Result<V>,
    ): Result<V> {
        val began = session.value
        return read().onSuccess { value ->
            // The newest last; the oldest goes when there are more than [max].
            if (session.value == began) kept.update { ((it - key) + (key to value)).toList().takeLast(max).toMap() }
        }
    }

    fun clear() {
        session.incrementAndGet()
        kept.value = emptyMap()
    }
}

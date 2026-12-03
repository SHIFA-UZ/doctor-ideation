package shifa.doctor.data.auth

import shifa.doctor.utils.currentInstant

/**
 * The 60 s resend wait per e-mail address and purpose (flow 01/04 §5; the backend keeps sign-in and reset codes
 * apart), kept while the app runs so going back and asking again within the minute doesn't send a second code. In
 * memory only: a restart may send again, which the backend's own rate limit (10 a minute) still bounds.
 */
class OtpCooldown(
    private val nowMs: () -> Long = { currentInstant().toEpochMilliseconds() },
) {
    private val until = mutableMapOf<String, Long>()

    // SMS sign-in: the keys whose last code went to the account's e-mail instead of the phone.
    private val emailed = mutableSetOf<String>()

    /** Whether the code still running for [email] went to the account's e-mail ([start]'s flag). */
    fun toAccountEmail(
        email: String,
        purpose: String,
    ): Boolean = secondsLeft(email, purpose) > 0 && key(email, purpose) in emailed

    /** Whole seconds left before [email] may get another code for [purpose]; 0 when it may. */
    fun secondsLeft(
        email: String,
        purpose: String,
    ): Int {
        val left = ((until[key(email, purpose)] ?: 0L) - nowMs()).coerceAtLeast(0L)
        return ((left + MS_PER_SECOND - 1) / MS_PER_SECOND).toInt()
    }

    fun start(
        email: String,
        purpose: String,
        toAccountEmail: Boolean = false,
    ) {
        until[key(email, purpose)] = nowMs() + COOLDOWN_MS
        if (toAccountEmail) emailed += key(email, purpose) else emailed -= key(email, purpose)
    }

    private fun key(
        email: String,
        purpose: String,
    ) = "$purpose:${email.trim().lowercase()}"

    private companion object {
        const val COOLDOWN_MS = 60_000L
        const val MS_PER_SECOND = 1_000L
    }
}

val otpCooldown by lazy { OtpCooldown() }

package com.wanderwildwood.ibasho.ui.join

import com.wanderwildwood.ibasho.family.InviteLink

/**
 * Decisions of the join kept free of Android, for tests. See [JoinRun].
 */
object JoinLogic {

    /**
     * Whether the server's [status] is a sure answer about the request itself: a 4xx it gives
     * for this name, password or token (name taken, bad token). No answer (null), a server error
     * (5xx: the server may fail after it has made the account, or a proxy may time out after
     * the server made it; hunt 6), "too many requests" (429), a request timeout (408) and a
     * locked account (423) tell nothing for sure.
     *
     * A join without a sure answer starts over (decided 12-05): nothing of it is kept, and the
     * person is told to try again. The phone no longer keeps a password to log in with later.
     */
    fun sureAnswer(status: Int?): Boolean =
        status != null && status in 400..499 && status !in NOT_SURE_4XX

    private val NOT_SURE_4XX = setOf(408, 423, 429)

    /** The shortest password the person may type (as everywhere else in the app). */
    const val MIN_PASSWORD = 8

    /** The longest name shown to the family. */
    const val SHOWN_NAME_MAX = 40

    enum class PasswordProblem { EMPTY, TOO_SHORT, SAME_AS_NAME }

    /**
     * Why the password the person typed cannot be used, or null when it can (decided 12-05:
     * the person types their own password; the phone no longer makes one). At least
     * [MIN_PASSWORD] characters, and not the name itself.
     */
    fun passwordProblem(password: String, name: String): PasswordProblem? = when {
        password.isEmpty() -> PasswordProblem.EMPTY
        password.length < MIN_PASSWORD -> PasswordProblem.TOO_SHORT
        password.trim().equals(name.trim(), ignoreCase = true) -> PasswordProblem.SAME_AS_NAME
        else -> null
    }

    /** What was typed as a name, split into the two names it becomes (decided 12-05). */
    data class Names(
        /** What the family sees, as typed: "Ada Whitlock". */
        val shown: String,
        /** The one-word account name the server keeps: "Ada-Whitlock". */
        val account: String,
    )

    /**
     * The shown name keeps what was typed (spaces, accents), tidied: inner runs of spaces
     * become one, and it is cut to [SHOWN_NAME_MAX]. The account name is the server's one
     * word ([InviteLink.cleanName]). Null when no usable account name is left.
     */
    fun names(typed: String): Names? {
        val account = InviteLink.cleanName(typed) ?: return null
        val shown = typed.trim().replace(Regex("\\s+"), " ").take(SHOWN_NAME_MAX).trim()
        return Names(shown.ifEmpty { account }, account)
    }
}

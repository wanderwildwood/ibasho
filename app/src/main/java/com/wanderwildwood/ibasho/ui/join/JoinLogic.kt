package com.wanderwildwood.ibasho.ui.join

/**
 * Decisions of the join kept free of Android, for tests. See [JoinRun].
 */
object JoinLogic {

    /** What a login with the join's own name and password found, after a join with no answer. */
    enum class Lost {
        /** The server made the account and the answer was lost: the join worked. */
        JOINED,

        /** The server answered and has no such account (or not with this password): not made. */
        NOT_MADE,

        /** No answer again: whether the account exists is still unknown. */
        UNKNOWN,
    }

    /**
     * Whether the server's [status] is a sure answer about the request itself: a 4xx it gives
     * for this name, password or token (name taken, bad token, no such account, wrong password).
     * No answer (null), a server error (5xx: the server may fail after it has made the account,
     * or a proxy may time out after the server made it; hunt 6), "too many requests" (429), a
     * request timeout (408) and a locked account (423: it exists) tell nothing for sure.
     */
    fun sureAnswer(status: Int?): Boolean =
        status != null && status in 400..499 && status !in NOT_SURE_4XX

    private val NOT_SURE_4XX = setOf(408, 423, 429)

    /**
     * A join request that got no sure answer (a timeout, a dropped connection, a server error)
     * may still have made the account, which then holds the password only this phone made.
     * Logging in with that password tells: [loggedIn] it was made; a sure answer without a login
     * ([status] 404 no such account, 401/403 not with this password; see [sureAnswer]) means it
     * was not; no answer or a server error leaves it unknown.
     */
    fun afterLostAnswer(loggedIn: Boolean, status: Int?): Lost = when {
        loggedIn -> Lost.JOINED
        sureAnswer(status) -> Lost.NOT_MADE
        else -> Lost.UNKNOWN
    }

    /**
     * Whether a join attempt stays kept once the calls are over. It is kept before each call, so
     * an app stopped mid-call leaves it behind; here it is let go when the join [failed] not
     * at all, when the server gave a sure answer [status] (the name taken, a bad token: this
     * password made nothing; see [sureAnswer]), or when a login after a lost answer found no
     * such account. A failure with no sure answer and no word from such a login ([lost]
     * unknown) keeps it.
     */
    fun keepAttempt(failed: Boolean, status: Int?, lost: Lost?): Boolean =
        failed && !sureAnswer(status) && lost != Lost.NOT_MADE

    /** Whether a join attempt kept after a lost answer is the one being tried again now. */
    fun sameAttempt(kept: Triple<String, String, String>?, server: String, name: String): Boolean =
        kept != null && kept.first == server && kept.second == name
}

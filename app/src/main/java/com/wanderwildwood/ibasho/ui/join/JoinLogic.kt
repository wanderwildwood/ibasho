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
     * A join request that went out and got no answer (a timeout, a dropped connection) may still
     * have made the account, which then holds the password only this phone made. Logging in with
     * that password tells: [loggedIn] it was made; any answer from the server without a login
     * ([status] 404 no such account, 401/403 not with this password) means it was not; no answer
     * ([status] null) leaves it unknown.
     */
    fun afterLostAnswer(loggedIn: Boolean, status: Int?): Lost = when {
        loggedIn -> Lost.JOINED
        status != null -> Lost.NOT_MADE
        else -> Lost.UNKNOWN
    }

    /**
     * Whether a join attempt stays kept once the calls are over. It is kept before each call, so
     * an app stopped mid-call leaves it behind; here it is let go when the join [failed] not
     * at all, when the server answered with a [status] (the name taken, a bad token: this
     * password made nothing), or when a login after a lost answer found no such account.
     * Only a failure with no answer and no word from such a login ([lost] unknown) keeps it.
     */
    fun keepAttempt(failed: Boolean, status: Int?, lost: Lost?): Boolean =
        failed && status == null && lost != Lost.NOT_MADE

    /** Whether a join attempt kept after a lost answer is the one being tried again now. */
    fun sameAttempt(kept: Triple<String, String, String>?, server: String, name: String): Boolean =
        kept != null && kept.first == server && kept.second == name
}

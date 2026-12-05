package com.wanderwildwood.ibasho.ui.join

import android.content.Context
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.EncryptedSettingsRepository
import com.wanderwildwood.ibasho.data.RegistrationTokenRepository
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.FamilyNotes
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.InviteLink
import com.wanderwildwood.ibasho.net.FMD_SERVER_PROTO_V2
import com.wanderwildwood.ibasho.net.FmdServerApiV2RepoSpec
import com.wanderwildwood.ibasho.net.FmdServerApiV2Repository
import com.wanderwildwood.ibasho.net.ServerError
import com.wanderwildwood.ibasho.push.PushChoice
import com.wanderwildwood.ibasho.services.ServerConnectivityCheckService
import com.wanderwildwood.ibasho.utils.log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The join itself, run outside any screen. Leaving the wizard or turning the screen while
 * "Joining…" shows must not cut it in half: once the server has made the account, the password
 * the phone made is the only way into it, so everything after the call is written whatever
 * happens to the screen that started it.
 */
object JoinRun {

    sealed interface State {
        data object Idle : State
        data object Busy : State
        data object Joined : State
        data class Failed(val why: String) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** Makes the account; one at a time. The result arrives in [state]. */
    fun start(context: Context, server: String, token: String, name: String) {
        if (_state.value == State.Busy) return
        _state.value = State.Busy
        val app = context.applicationContext
        scope.launch {
            val why = withContext(NonCancellable) { register(app, server, token, name) }
            _state.value = if (why == null) State.Joined else State.Failed(why)
        }
    }

    /** The screen has acted on a result. */
    fun seen() {
        if (_state.value != State.Busy) _state.value = State.Idle
    }

    /** True while the account is made but the wizard's last page has not been reached. */
    fun unfinished(context: Context): Boolean {
        val settings = SettingsRepository.getInstance(context)
        return settings.serverAccountExists() && settings.get(Settings.SET_JOIN_UNFINISHED) as Boolean
    }

    fun finished(context: Context) {
        SettingsRepository.getInstance(context).set(Settings.SET_JOIN_UNFINISHED, false)
        keepAttempt(context, null)
    }

    /**
     * An account set up by hand (the server screen's Log in or Register): the person typed its
     * password, so a join stopped earlier has nothing more to say. Its "not finished yet" and
     * its made-up password would otherwise be taken for this account's: "Finish setting up"
     * on the main screen, and the join's password under Show password (hunt 12-05 round 5).
     */
    fun forgetAttempt(context: Context) {
        SettingsRepository.getInstance(context).set(Settings.SET_JOIN_UNFINISHED, false)
        EncryptedSettingsRepository.getInstance(context).setAccountPassword(null)
        keepAttempt(context, null)
    }

    /**
     * Makes the account with a password the phone makes itself, and keeps that password. Returns
     * null when it worked, or the words saying why not.
     */
    private suspend fun register(context: Context, server: String, token: String, name: String): String? {
        val settings = SettingsRepository.getInstance(context)
        val enc = EncryptedSettingsRepository.getInstance(context)
        // The same name on the same server after a join that got no answer: that join may have
        // made the account, with the password kept from it.
        val kept = keptAttempt(context).takeIf { JoinLogic.sameAttempt(it, server, name) }
        val password = kept?.third ?: InviteLink.makePassword()
        // A family left in this run of the app is not carried into the new account.
        FamilyRepository.getInstance(context).forget()
        // The API reads the address from settings, as the server screen sets it. The password,
        // the protocol and "not finished yet" go in before the call, so an account the server
        // makes is never left without them. All are put back if joining fails, so a later setup
        // without an invite starts from what was there.
        val before = Before(
            settings.get(Settings.SET_FMDSERVER_URL) as String,
            enc.getAccountPassword(),
            settings.get(Settings.SET_FMD_CRYPT_PROTO),
        )
        settings.set(Settings.SET_FMDSERVER_URL, server)
        enc.setAccountPassword(password)
        settings.set(Settings.SET_FMD_CRYPT_PROTO, FMD_SERVER_PROTO_V2)
        settings.set(Settings.SET_JOIN_UNFINISHED, true)
        // The attempt (server, name, password) is kept before every call that may make the
        // account, so a join cut off anywhere (no answer, or the app stopped mid-call) is
        // tried again by logging in first, never met with "name taken" by its own account
        // (hunt 12-05 rounds 4 and 5). It is let go once the server has answered for sure.
        val attempt = Triple(server, name, password)
        suspend fun registerKept(): ServerError? {
            keepAttempt(context, attempt)
            return registerOnce(context, name, password, token)
        }
        // A kept attempt is tried first: if its account is there, this is the join.
        var registered = false
        var lost: JoinLogic.Lost? = null
        var error: ServerError? = if (kept != null) {
            lost = loginAfterLostAnswer(context, name, password)
            when (lost) {
                JoinLogic.Lost.JOINED -> null
                JoinLogic.Lost.NOT_MADE -> {
                    lost = null
                    registered = true
                    registerKept()
                }
                JoinLogic.Lost.UNKNOWN -> ServerError(null, null, "no answer")
            }
        } else {
            registered = true
            registerKept()
        }
        if (error != null && !JoinLogic.sureAnswer(error.statusCode) && registered) {
            // The request went out and no sure answer came back (none, or a server error: the
            // server can fail after it has made the account, hunt 6). It may have made the account
            // all the same, and then only this password opens it (hunt 12-05): ask it by logging
            // in, before anything is put back.
            context.log().w("Join", "No sure answer to joining (${error.statusCode}); checking whether the account was made")
            lost = loginAfterLostAnswer(context, name, password)
            if (lost == JoinLogic.Lost.JOINED) error = null
        }
        // Still unknown: the attempt stays kept, so trying again with the same name logs in to
        // the account if it was made, instead of hearing "name taken".
        if (!JoinLogic.keepAttempt(error != null, error?.statusCode, lost)) keepAttempt(context, null)
        if (error != null) {
            context.log().w("Join", "Joining failed: ${error.statusCode} ${error.message}")
            before.restore(context)
            return when {
                error.statusCode == 401 -> context.getString(R.string.join_error_token)
                // The server answers a name it already has (or cannot take) with 400; the app's own
                // request is otherwise always well formed.
                error.statusCode == 400 ->
                    context.getString(R.string.join_error_name, name)
                error.statusCode == null -> context.getString(R.string.join_error_reach, InviteLink.hostOf(server))
                else -> context.getString(R.string.join_error_other, error.statusCode)
            }
        }
        if (!settings.serverAccountExists()) {
            before.restore(context)
            return context.getString(R.string.server_login_no_user_id)
        }
        // The token made an account, so it is good: kept for this phone's own invites.
        RegistrationTokenRepository.getInstance(context).set(server, token)
        afterJoining(context)
        return null
    }

    private suspend fun registerOnce(context: Context, name: String, password: String, token: String): ServerError? =
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { cont ->
                FmdServerApiV2Repository.getInstance(FmdServerApiV2RepoSpec(context)).register(
                    name, password, token,
                    { cont.resume(null) },
                    { cont.resume(it) },
                )
            }
        }

    /**
     * Logs in with the join's own name and password, a few times while there is no answer. A
     * login that works stores the account's keys and token as the join would have, and the
     * account counts as made here now ("joined", for the gentler words; see register).
     */
    private suspend fun loginAfterLostAnswer(context: Context, name: String, password: String): JoinLogic.Lost {
        var outcome = JoinLogic.Lost.UNKNOWN
        for (wait in LOST_ANSWER_WAITS_MILLIS) {
            delay(wait)
            val error: ServerError? = withContext(Dispatchers.IO) {
                suspendCancellableCoroutine { cont ->
                    FmdServerApiV2Repository.getInstance(FmdServerApiV2RepoSpec(context)).login(
                        name, password,
                        { cont.resume(null) },
                        { cont.resume(it) },
                    )
                }
            }
            outcome = JoinLogic.afterLostAnswer(error == null, error?.statusCode)
            context.log().i("Join", "Login after a lost answer: $outcome")
            if (outcome != JoinLogic.Lost.UNKNOWN) break
        }
        if (outcome == JoinLogic.Lost.JOINED) {
            SettingsRepository.getInstance(context).set(Settings.SET_FAMILY_JOINED_MILLIS, System.currentTimeMillis())
        }
        return outcome
    }

    /** A join whose answer was lost: server, name and the password made for it. */
    private fun keptAttempt(context: Context): Triple<String, String, String>? {
        val s = EncryptedSettingsRepository.getInstance(context).getString(KEY_LOST_JOIN)
        val parts = s.split('\n')
        return if (parts.size == 3) Triple(parts[0], parts[1], parts[2]) else null
    }

    private fun keepAttempt(context: Context, attempt: Triple<String, String, String>?) {
        EncryptedSettingsRepository.getInstance(context).putString(
            KEY_LOST_JOIN,
            attempt?.let { "${it.first}\n${it.second}\n${it.third}" },
        )
    }

    private const val KEY_LOST_JOIN = "KEY_JOIN_LOST_ANSWER"

    /** Waits before each login try after a lost answer: at once, then twice more. */
    private val LOST_ANSWER_WAITS_MILLIS = listOf(0L, 3_000L, 10_000L)

    private class Before(val url: String, val password: String, val proto: Any) {
        fun restore(context: Context) {
            val settings = SettingsRepository.getInstance(context)
            settings.set(Settings.SET_FMDSERVER_URL, url)
            EncryptedSettingsRepository.getInstance(context).setAccountPassword(password.ifEmpty { null })
            settings.set(Settings.SET_FMD_CRYPT_PROTO, proto)
            settings.set(Settings.SET_JOIN_UNFINISHED, false)
        }
    }

    /**
     * What a registration through the server screen sets up, without its nudges. Safe to run
     * twice: the wizard runs it again when it picks up an account whose join was stopped midway.
     */
    fun afterJoining(context: Context) {
        val settings = SettingsRepository.getInstance(context)
        settings.set(Settings.SET_FMD_CRYPT_PROTO, FMD_SERVER_PROTO_V2)
        settings.set(Settings.SET_FMD_SERVER_LAST_CONNECTIVITY_UNIX_TIME, System.currentTimeMillis())
        settings.set(Settings.SET_SETUP_MODE, Settings.VAL_SETUP_SERVER)
        settings.set(Settings.SET_SETUP_GUIDE_DONE, true)
        // A phone in a family already talks to its server every half hour, so the daily-ish check
        // that the server is still there costs no privacy; on by default here, unlike a plain setup.
        if ((settings.get(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS) as Number).toLong() <= 0L) {
            settings.set(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS, CONNECTIVITY_CHECK_HOURS)
        }
        ServerConnectivityCheckService.scheduleJob(context)
        if (PushChoice.get(context) == PushChoice.BUILT_IN) PushChoice.useBuiltIn(context)
        // Notes left on from an account logged out in this run come back with the new one.
        FamilyNotes.sync(context)
    }

    /** True when [afterJoining] has not run for this account (the app stopped mid-join). */
    fun needsAfterJoining(context: Context): Boolean {
        val settings = SettingsRepository.getInstance(context)
        return settings.get(Settings.SET_SETUP_MODE) != Settings.VAL_SETUP_SERVER ||
            !(settings.get(Settings.SET_SETUP_GUIDE_DONE) as Boolean)
    }

    /** How often a joined phone checks that its server is still there. */
    private const val CONNECTIVITY_CHECK_HOURS = 12L
}

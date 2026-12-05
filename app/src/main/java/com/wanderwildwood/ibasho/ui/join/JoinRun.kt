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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The join itself, run outside any screen. Leaving the wizard or turning the screen while
 * "Joining…" shows must not cut it in half: once the server has made the account, everything
 * after the call is written whatever happens to the screen that started it.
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

    /**
     * Makes the account [name] with the [password] the person typed; [shown] is the name the
     * family sees ("Ada Whitlock"). One at a time. The result arrives in [state].
     */
    fun start(context: Context, server: String, token: String, name: String, shown: String, password: String) {
        if (_state.value == State.Busy) return
        _state.value = State.Busy
        val app = context.applicationContext
        scope.launch {
            val why = withContext(NonCancellable) { register(app, server, token, name, shown, password) }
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
    }

    /**
     * An account set up by hand (the server screen's Log in or Register): a join stopped earlier
     * has nothing more to say, and its "not finished yet" would otherwise be taken for this
     * account's ("Finish setting up" on the main screen; hunt 12-05 round 5). Also drops what
     * older test builds kept of a join (a made password, a lost attempt).
     */
    fun forgetAttempt(context: Context) {
        SettingsRepository.getInstance(context).set(Settings.SET_JOIN_UNFINISHED, false)
        val enc = EncryptedSettingsRepository.getInstance(context)
        enc.setAccountPassword(null)
        enc.putString(KEY_LOST_JOIN, null)
    }

    /**
     * Makes the account with the password the person typed. Returns null when it worked, or the
     * words saying why not. Nothing of a join that failed is kept: one with no sure answer
     * (no answer, a server error, "busy") starts over (decided 12-05).
     */
    private suspend fun register(
        context: Context,
        server: String,
        token: String,
        name: String,
        shown: String,
        password: String,
    ): String? {
        val settings = SettingsRepository.getInstance(context)
        // A family left in this run of the app is not carried into the new account.
        FamilyRepository.getInstance(context).forget()
        // The API reads the address from settings, as the server screen sets it. The protocol
        // and "not finished yet" go in before the call, so an account the server makes is never
        // left without them. All are put back if joining fails, so a later setup without an
        // invite starts from what was there.
        val before = Before(
            settings.get(Settings.SET_FMDSERVER_URL) as String,
            settings.get(Settings.SET_FMD_CRYPT_PROTO),
        )
        settings.set(Settings.SET_FMDSERVER_URL, server)
        settings.set(Settings.SET_FMD_CRYPT_PROTO, FMD_SERVER_PROTO_V2)
        settings.set(Settings.SET_JOIN_UNFINISHED, true)
        val error = registerOnce(context, name, password, token)
        if (error != null) {
            context.log().w("Join", "Joining failed: ${error.statusCode} ${error.message}")
            before.restore(context)
            return when {
                error.statusCode == 401 -> context.getString(R.string.join_error_token)
                // The server answers a name it already has (or cannot take) with 400; the app's own
                // request is otherwise always well formed.
                error.statusCode == 400 -> context.getString(R.string.join_error_name, name)
                error.statusCode == null -> context.getString(R.string.join_error_reach, InviteLink.hostOf(server))
                // A server error or "busy": the account may or may not be there. The join starts
                // over; nothing is kept to log in with (12-05).
                !JoinLogic.sureAnswer(error.statusCode) -> context.getString(R.string.join_error_unsure)
                else -> context.getString(R.string.join_error_other, error.statusCode)
            }
        }
        if (!settings.serverAccountExists()) {
            before.restore(context)
            return context.getString(R.string.server_login_no_user_id)
        }
        // The token made an account, so it is good: kept for this phone's own invites.
        RegistrationTokenRepository.getInstance(context).set(server, token)
        // The name the family sees, sealed inside each shared place (FamilyRepository).
        FamilyRepository.getInstance(context).setMyShownName(shown)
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

    /** Where older test builds kept a join whose answer was lost; only cleared now. */
    private const val KEY_LOST_JOIN = "KEY_JOIN_LOST_ANSWER"

    private class Before(val url: String, val proto: Any) {
        fun restore(context: Context) {
            val settings = SettingsRepository.getInstance(context)
            settings.set(Settings.SET_FMDSERVER_URL, url)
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

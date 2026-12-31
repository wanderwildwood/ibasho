package com.wanderwildwood.ibasho.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.wanderwildwood.ibasho.ui.common.EInkAlertDialogBuilder
import com.wanderwildwood.ibasho.ui.common.closeOnlyWhen
import com.wanderwildwood.ibasho.ui.common.showDialogError
import com.wanderwildwood.ibasho.BuildConfig
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.RegistrationTokenRepository
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.net.FmdServerApiService
import com.wanderwildwood.ibasho.net.FmdServerApiV1RepoSpec
import com.wanderwildwood.ibasho.net.FmdServerApiV1Repository
import com.wanderwildwood.ibasho.net.FmdServerApiV2RepoSpec
import com.wanderwildwood.ibasho.net.FmdServerApiV2Repository
import com.wanderwildwood.ibasho.net.FmdServerRepository
import com.wanderwildwood.ibasho.net.MinRequiredVersionResult
import com.wanderwildwood.ibasho.net.ProtoVersion
import com.wanderwildwood.ibasho.net.ServerError
import com.wanderwildwood.ibasho.net.isMinRequiredVersion
import com.wanderwildwood.ibasho.services.ServerConnectivityCheckService
import com.wanderwildwood.ibasho.services.ServerLocationUploadService
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.UiUtil.Companion.setupEdgeToEdgeAppBar
import com.wanderwildwood.ibasho.ui.UiUtil.Companion.setupEdgeToEdgeScrollView
import com.wanderwildwood.ibasho.utils.CypherUtils.MIN_PASSWORD_LENGTH
import com.wanderwildwood.ibasho.utils.Utils.Companion.copyToClipboard
import com.wanderwildwood.ibasho.utils.Utils.Companion.openUrl
import com.wanderwildwood.ibasho.utils.log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.apache.maven.artifact.versioning.ComparableVersion
import java.util.Calendar
import java.util.TimeZone

class AddAccountActivity : FmdActivity(), TextWatcher {

    private val TAG = AddAccountActivity::class.simpleName

    private lateinit var editTextServerUrl: EditText
    private lateinit var textViewServerVersion: TextView
    private lateinit var btnLogin: Button
    private lateinit var btnRegister: View
    private lateinit var textViewRegisterNeeds: TextView
    private lateinit var subPages: SubPages

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var fmdServerRepo: FmdServerApiService
    private lateinit var registrationTokensRepo: RegistrationTokenRepository

    private var loadingDialog: AlertDialog? = null

    /** The register or login form while its request is out: closed on success, left open with its entries on a refusal. */
    private var formDialog: AlertDialog? = null

    private var lastTextChangedMillis: Long = 0

    private var serverVersion = ""

    /**
     * The registration token of the register request that is out, kept only once the server has
     * made the account with it. Saved at OK before, it was kept as good even when the server
     * refused it, and Invite then sent that wrong token with every invite (hunt 12-05).
     */
    private var tokenInFlight: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_account)

        setupEdgeToEdgeAppBar(findViewById(R.id.appBar))
        setupEdgeToEdgeScrollView(findViewById(R.id.scrollView))

        settingsRepo = SettingsRepository.getInstance(this)
        fmdServerRepo = FmdServerRepository(this).getApiService()
        registrationTokensRepo = RegistrationTokenRepository.getInstance(this)

        if (settingsRepo.serverAccountExists()) {
            val fmdServerIntent = Intent(this, FMDServerActivity::class.java)
            finish()
            startActivity(fmdServerIntent)
        }

        subPages = SubPages(this, R.string.Settings_FMDServer_AddAccount)
        subPages.add(R.id.rowAbout, R.id.pageAbout, R.string.server_about)
        subPages.asButtons(R.id.buttonRegister, R.id.buttonOpenFmdServerWebsite)
        subPages.restore(savedInstanceState)

        val btnOpenWebsite = findViewById<View>(R.id.buttonOpenFmdServerWebsite)
        btnOpenWebsite.setOnClickListener { _ ->
            openUrl(this, "https://fmd-foss.org/docs/fmd-server/overview")
        }

        editTextServerUrl = findViewById(R.id.editTextServerUrl)
        editTextServerUrl.addTextChangedListener(this)

        textViewServerVersion = findViewById(R.id.textViewServerVersion)

        btnLogin = findViewById(R.id.buttonLogin)
        btnLogin.setOnClickListener { view: View -> this.onLoginClicked(view) }

        textViewRegisterNeeds = findViewById(R.id.textViewRegisterNeeds)
        textViewRegisterNeeds.setText(R.string.server_register_needs_address)
        btnRegister = findViewById(R.id.buttonRegister)
        btnRegister.setOnClickListener { view: View -> this.onRegisterClicked(view) }

        var lastKnownServerUrl = settingsRepo.get(Settings.SET_FMDSERVER_URL) as String

        // TODO Remove at some point
        // Currently needed for devices that have saved an invalid url in 0.15.0
        // and can't open AddAccount Activity
        if (!URLUtil.isValidUrl(lastKnownServerUrl)) {
            settingsRepo.remove(Settings.SET_FMDSERVER_URL)
            lastKnownServerUrl = ""
        }

        // This must be after btnRegister and btnLogin are assigned,
        // because it causes a call to afterTextChanged, which then accesses btnRegister.
        editTextServerUrl.setText(lastKnownServerUrl)

        getAndShowServerVersion(this, lastKnownServerUrl)
    }

    override fun onResume() {
        super.onResume()
        subPages.takeArrow()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        subPages.save(outState)
    }

    /** The register row stays in view; while it cannot be used it says what it is waiting for. */
    private fun setCanRegister(can: Boolean) {
        btnRegister.isEnabled = can
        textViewRegisterNeeds.visibility = if (can) View.GONE else View.VISIBLE
    }

    private fun prefillRegistrationToken(editText: EditText) {
        val serverUrl = settingsRepo.get(Settings.SET_FMDSERVER_URL) as String
        val cachedToken = registrationTokensRepo.get(serverUrl)
        editText.setText(cachedToken)
    }

    private fun cacheRegistrationToken(token: String) {
        val serverUrl = settingsRepo.get(Settings.SET_FMDSERVER_URL) as String
        registrationTokensRepo.set(serverUrl, token)
    }

    private fun onRegisterClicked(view: View) {
        val context = view.context
        val registerLayout = layoutInflater.inflate(R.layout.dialog_register, null)

        val usernameInput = registerLayout.findViewById<EditText>(R.id.editTextUsername)
        val passwordInput = registerLayout.findViewById<EditText>(R.id.editTextPassword)
        val registrationTokenInput =
            registerLayout.findViewById<EditText>(R.id.editTextRegistrationToken)

        prefillRegistrationToken(registrationTokenInput)

        val registerDialog = EInkAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.Settings_FMDServer_Register))
            .setView(registerLayout)
            .setCancelable(false)
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.Ok), null)
            .create()

        // A wrong entry keeps the dialog open, with what was typed and the reason in it.
        registerDialog.closeOnlyWhen {
            val username = usernameInput.text.toString()
            val password = passwordInput.text.toString()
            val registrationToken = registrationTokenInput.text.toString()

            val problem = if (username.isEmpty() || password.isEmpty()) {
                R.string.Settings_FMDServer_Error_id_or_pw_empty
            } else if (password.length < MIN_PASSWORD_LENGTH) {
                R.string.password_error_min_length
            } else {
                null
            }
            registerLayout.showDialogError(problem)
            if (problem == null) {
                formDialog = registerDialog
                tokenInFlight = registrationToken
                showLoadingIndicator(context)
                // Key generation and password hashing is expensive-ish, so we don't want
                // to do it on the UI thread (e.g., it would block the loading indicator).
                lifecycleScope.launch(Dispatchers.IO) {
                    val fmdServerRepo = getTemporaryApiService()
                    fmdServerRepo.register(
                        username,
                        password,
                        registrationToken,
                        this@AddAccountActivity::onRegisterOrLoginSuccess,
                        this@AddAccountActivity::onRegisterOrLoginError,
                    )
                }
            }
            false
        }
        showPrivacyPolicyThenDialog(context, registerDialog)
    }

    private fun onLoginClicked(view: View) {
        val context = view.context
        val loginLayout = layoutInflater.inflate(R.layout.dialog_login, null)

        val idInput = loginLayout.findViewById<EditText>(R.id.editTextFMDID)
        idInput.setText(settingsRepo.get(Settings.SET_FMDSERVER_ID) as String) // cached for convenience

        val passwordInput = loginLayout.findViewById<EditText>(R.id.editTextPassword)

        val loginDialog = EInkAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.Settings_FMDServer_Login))
            .setView(loginLayout)
            .setCancelable(false)
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.Ok), null)
            .create()

        loginDialog.closeOnlyWhen {
            val id = idInput.text.toString()
            val password = passwordInput.text.toString()
            val ok = id.isNotEmpty() && password.isNotEmpty()
            loginLayout.showDialogError(if (ok) null else R.string.Settings_FMDServer_Error_id_or_pw_empty)
            if (ok) {
                formDialog = loginDialog
                tokenInFlight = null
                showLoadingIndicator(context)
                lifecycleScope.launch(Dispatchers.IO) {
                    val fmdServerRepo = getTemporaryApiService()
                    fmdServerRepo.login(
                        id,
                        password,
                        this@AddAccountActivity::onRegisterOrLoginSuccess,
                        this@AddAccountActivity::onRegisterOrLoginError,
                    )
                }
            }
            false
        }
        showPrivacyPolicyThenDialog(context, loginDialog)
    }

    /**
     * The server's own privacy policy is shown before its login or registration, and Accept works
     * only once the page has really been shown: a failed load, a missing WebView or an address that
     * is not https says so in words and leaves Accept off, so nobody accepts a policy they never saw.
     */
    private fun showPrivacyPolicyThenDialog(
        context: Context,
        dialogToShowAfterAccepting: AlertDialog
    ) {
        val url = privacyPolicyUrl(editTextServerUrl.text.toString())
        val status = TextView(context).apply {
            setTextColor(android.graphics.Color.BLACK)
            textSize = 16f
            setPadding(0, 0, 0, 12)
        }
        val box = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(status)
        }

        var accept: Button? = null
        var failed = false
        var loaded = false
        var shownOn: WebView? = null
        // Accept comes on only once the page has loaded into a view that has room to show it.
        fun acceptIfShown() {
            val view = shownOn ?: return
            if (!failed && loaded && view.height > 0) accept?.isEnabled = true
        }
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        fun fail(message: Int) {
            failed = true
            status.setText(message)
            status.visibility = View.VISIBLE
            accept?.isEnabled = false
        }

        if (url == null) {
            fail(R.string.setup_page_not_https)
        } else {
            val webView = try {
                WebView(context)
            } catch (e: RuntimeException) {
                // No WebView provider on this phone.
                null
            }
            if (webView == null) {
                fail(R.string.setup_page_unavailable)
            } else {
                webView.clearCache(true) // make sure to load the latest policy

                @SuppressLint("SetJavaScriptEnabled")
                webView.settings.apply {
                    // JS is needed because the website is a React app
                    javaScriptEnabled = true
                    // DOM Storage is needed for the "follow system theme" of the React app to work
                    domStorageEnabled = true
                }
                status.setText(R.string.setup_page_loading)
                webView.webViewClient = object : android.webkit.WebViewClient() {
                    // Only the policy page itself loads here; any other address goes to a real browser.
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: android.webkit.WebResourceRequest,
                    ): Boolean {
                        val target = request.url
                        if (target.scheme == "https" && target.host == android.net.Uri.parse(url).host) return false
                        val address = target.toString()
                        com.wanderwildwood.ibasho.ui.openLink(
                            context,
                            address,
                            getString(R.string.about_no_browser_address, address.removePrefix("https://")),
                        )
                        return true
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: android.webkit.WebResourceRequest,
                        error: android.webkit.WebResourceError,
                    ) {
                        if (request.isForMainFrame) fail(R.string.setup_page_unavailable)
                    }

                    override fun onReceivedHttpError(
                        view: WebView,
                        request: android.webkit.WebResourceRequest,
                        errorResponse: android.webkit.WebResourceResponse,
                    ) {
                        if (request.isForMainFrame && errorResponse.statusCode >= 400) fail(R.string.setup_page_unavailable)
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (failed) return
                        handler.removeCallbacksAndMessages(null)
                        status.visibility = View.GONE
                        loaded = true
                        acceptIfShown()
                    }
                }
                // A real height: the dialog's panel wraps its content, and a WebView given 0 and a
                // weight there was measured at 0 px and never grew, so the policy was never seen
                // while Accept still came on (hunt 12-05). Half the screen leaves room for the
                // title and the buttons; the page scrolls inside it.
                box.addView(webView, android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    resources.displayMetrics.heightPixels / 2))
                // Accept follows the page being both loaded and laid out with room to show it.
                webView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> acceptIfShown() }
                shownOn = webView
                webView.loadUrl(url)
                // A page that never answers is told as such rather than left blank.
                handler.postDelayed({ fail(R.string.setup_page_unavailable) }, 20_000)
            }
        }

        val dialog = EInkAlertDialogBuilder(context)
            .setTitle(getString(R.string.Settings_FMDServer_Alert_PrivacyPolicy_Title))
            .setView(box)
            .setPositiveButton(getString(R.string.accept)) { _, _ ->
                val shown = dialogToShowAfterAccepting
                shown.show()
                // Pan the dialog so the focused field stays visible when the keyboard
                // is up. ADJUST_RESIZE collapses the dialog to a sliver here; without
                // either, the registration token sits under the keyboard and the
                // dialog will not scroll far enough to bring it out.
                @Suppress("DEPRECATION")
                shown.window?.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                )
            }
            .setNegativeButton(getString(R.string.cancel)) { _, _ -> handler.removeCallbacksAndMessages(null) }
            .setCancelable(false)
            .create()
        dialog.setOnDismissListener { handler.removeCallbacksAndMessages(null) }
        dialog.show()
        accept = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        accept?.isEnabled = false
    }

    private fun showLoadingIndicator(context: Context) {
        val loadingLayout = layoutInflater.inflate(R.layout.dialog_loading, null)
        loadingDialog =
            EInkAlertDialogBuilder(context).setView(loadingLayout).setCancelable(false).create()
        loadingDialog?.show()
    }

    override fun beforeTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {
        // unused
    }

    override fun onTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {
        // unused
    }

    override fun afterTextChanged(editable: Editable) {
        if (editable === editTextServerUrl.text) {
            onNewUrlEntered(editTextServerUrl.text.toString().removeSuffix("/"))
        }
    }

    private fun onNewUrlEntered(url: String) {
        if (!URLUtil.isValidUrl(url)) {
            textViewServerVersion.text = getString(R.string.invalid_url)
            setCanRegister(false)
            btnLogin.isEnabled = false
            return
        }

        settingsRepo.set(Settings.SET_FMDSERVER_URL, url)
        if (url.isEmpty()) {
            setCanRegister(false)
            btnLogin.isEnabled = false
        } else {
            setCanRegister(true)
            btnLogin.isEnabled = true
        }
        getAndShowServerVersionWithDelay(this, url)
    }

    private fun onRegisterOrLoginSuccess(protoVersion: ProtoVersion) {
        runOnUiThread {
            val context = applicationContext
            loadingDialog?.cancel()
            formDialog?.dismiss()
            formDialog = null

            if (!settingsRepo.serverAccountExists()) {
                tokenInFlight = null
                com.wanderwildwood.ibasho.ui.Notices.say(context, R.string.server_login_no_user_id)
                return@runOnUiThread
            }
            // An account set up by hand: a join stopped earlier leaves nothing of its own behind.
            com.wanderwildwood.ibasho.ui.join.JoinRun.forgetAttempt(context)
            // The server made an account with this token: it is good, and Invite may use it.
            tokenInFlight?.let { cacheRegistrationToken(it) }
            tokenInFlight = null

            settingsRepo.set(Settings.SET_FMD_CRYPT_PROTO, protoVersion)

            settingsRepo.set(
                Settings.SET_FMD_SERVER_LAST_CONNECTIVITY_UNIX_TIME,
                System.currentTimeMillis()
            )

            ServerLocationUploadService.scheduleRecurring(context)
            ServerConnectivityCheckService.scheduleJob(context)
            ServerConnectivityCheckService.notifyAboutConnectivityCheck(context)
            // Arrive and leave notes stay switched on across a log-out; with an account again
            // their background look is scheduled again (before, only an app restart did it).
            com.wanderwildwood.ibasho.family.FamilyNotes.sync(context)

            val fmdServerActivityIntent = Intent(context, FMDServerActivity::class.java)
            fmdServerActivityIntent.putExtra(FMDServerActivity.EXTRA_NEW_ACCOUNT, true)
            startActivity(fmdServerActivityIntent)
            finish()
        }
    }

    private fun onRegisterOrLoginError(error: ServerError) {
        runOnUiThread {
            loadingDialog?.cancel()
            tokenInFlight = null

            var message = listOf(
                getString(R.string.label_value, getString(R.string.request_failed_status_code), "${error.statusCode}"),
                getString(R.string.label_value, getString(R.string.request_failed_response_body), "${error.body}"),
                getString(R.string.label_value, getString(R.string.request_failed_exception), "${error.message}"),
            ).joinToString("\n")

            if (error.statusCode == 401) {
                message = getString(R.string.server_registration_token_error)
            }

            val builder: AlertDialog.Builder = EInkAlertDialogBuilder(this)
            builder.setTitle(R.string.request_failed_title)
            builder.setMessage(message)
            builder.setNeutralButton(R.string.copy) { _, _ ->
                copyToClipboard(this, getString(R.string.request_failed_title), message)
            }
            builder.setPositiveButton(R.string.Ok) { dialog: DialogInterface, _ -> dialog.dismiss() }
            builder.show()
        }
    }

    private fun getAndShowServerVersionWithDelay(context: Context, serverBaseUrl: String) {
        val DELAY_MILLIS: Long = 1500
        this.lastTextChangedMillis = Calendar.getInstance(TimeZone.getTimeZone("UTC")).timeInMillis

        // Only send the request to the URL if there has been no change within the last DELAY ms.
        // This prevents spamming the server with every keystroke.
        lifecycleScope.launch {
            delay(DELAY_MILLIS)
            val now = Calendar.getInstance(TimeZone.getTimeZone("UTC")).timeInMillis
            if (now - lastTextChangedMillis > DELAY_MILLIS) {
                getAndShowServerVersion(context, serverBaseUrl)
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun getAndShowServerVersion(context: Context, serverBaseUrl: String) {
        if (serverBaseUrl.isEmpty()) {
            textViewServerVersion.text = ""
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            isMinRequiredVersion(context, serverBaseUrl) { result ->
                runOnUiThread {
                    when (result) {
                        is MinRequiredVersionResult.Success -> {
                            serverVersion = result.actualVersion
                            textViewServerVersion.text = context.getString(
                                R.string.label_value,
                                context.getString(R.string.server_version),
                                result.actualVersion,
                            )
                        }

                        is MinRequiredVersionResult.ServerOutdated -> {
                            serverVersion = result.actualVersion

                            var warningText =
                                context.getString(R.string.server_version_error_low_version)
                            warningText = warningText.replace(
                                "{MIN}", result.minRequiredVersion
                            )
                            warningText = warningText.replace("{CURRENT}", result.actualVersion)
                            textViewServerVersion.text = warningText
                        }

                        is MinRequiredVersionResult.Error -> {
                            textViewServerVersion.text = context.getString(
                                R.string.label_value,
                                context.getString(R.string.server_version_error),
                                result.message,
                            )
                        }
                    }
                }
            }
        }
    }

    // During registration/login, use the highest possible API version, as indicated by the server version.
    private fun getTemporaryApiService(): FmdServerApiService {
        val minRequired = ComparableVersion("0.17.0")
        val currentVersion = ComparableVersion(serverVersion)

        if (currentVersion >= minRequired) {
            log().i(TAG, "Server version $currentVersion, using APIv2")
            val spec = FmdServerApiV2RepoSpec(this@AddAccountActivity)
            return FmdServerApiV2Repository.getInstance(spec)
        } else {
            log().i(TAG, "Server version $currentVersion, using APIv1")
            val spec = FmdServerApiV1RepoSpec(this@AddAccountActivity)
            return FmdServerApiV1Repository.getInstance(spec)
        }
    }
}

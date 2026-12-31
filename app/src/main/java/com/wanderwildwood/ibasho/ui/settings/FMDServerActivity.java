package com.wanderwildwood.ibasho.ui.settings;

import static com.wanderwildwood.ibasho.net.FmdServerRepositoryKt.FMD_SERVER_PROTO_V2;
import static com.wanderwildwood.ibasho.services.UnifiedPushServiceKt.unregisterWithUnifiedPush;
import static com.wanderwildwood.ibasho.ui.UiUtil.setupEdgeToEdgeAppBar;
import static com.wanderwildwood.ibasho.ui.UiUtil.setupEdgeToEdgeScrollView;
import static com.wanderwildwood.ibasho.utils.CypherUtils.MIN_PASSWORD_LENGTH;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.wanderwildwood.ibasho.ui.common.EInkAlertDialogBuilder;

import org.apache.maven.artifact.versioning.ComparableVersion;
import org.unifiedpush.android.connector.UnifiedPush;
import org.unifiedpush.android.connector.data.ResolvedDistributor;

import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

import com.wanderwildwood.ibasho.R;
import com.wanderwildwood.ibasho.data.BackgroundLocationType;
import com.wanderwildwood.ibasho.data.Settings;
import com.wanderwildwood.ibasho.data.SettingsRepository;
import com.wanderwildwood.ibasho.net.FmdServerApiService;
import com.wanderwildwood.ibasho.net.FmdServerRepository;
import com.wanderwildwood.ibasho.net.ServerCommandDownloader;
import com.wanderwildwood.ibasho.services.FmdBatteryLowService;
import com.wanderwildwood.ibasho.services.ServerConnectivityCheckService;
import com.wanderwildwood.ibasho.services.ServerLocationUploadService;
import com.wanderwildwood.ibasho.ui.FmdActivity;
import com.wanderwildwood.ibasho.ui.access.FmdPermissionDialogFragment;
import com.wanderwildwood.ibasho.ui.protov2wizard.ProtoV2WizardActivity;
import com.wanderwildwood.ibasho.ui.common.ArmedButtonKt;
import com.wanderwildwood.ibasho.utils.Notifications;
import com.wanderwildwood.ibasho.utils.UnregisterUtil;
import com.wanderwildwood.ibasho.utils.Utils;
import com.wanderwildwood.ibasho.push.PushChoice;
import kotlin.Unit;

public class FMDServerActivity extends FmdActivity implements CompoundButton.OnCheckedChangeListener, TextWatcher, FmdPermissionDialogFragment.Listener {

    private static final String TAG = FMDServerActivity.class.getSimpleName();

    public static final String EXTRA_NEW_ACCOUNT = "EXTRA_NEW_ACCOUNT";

    private final Handler handler = new Handler(Looper.getMainLooper());

    private FmdServerViewModel viewModel;
    private SettingsRepository settings;
    private FmdServerApiService fmdServerRepo;

    private EditText editTextCheckInterval;
    private EditText editTextNotifyAfterTime;
    private EditText editTextFMDServerUpdateTime;

    private CheckBox checkBoxFMDServerFused;
    private CheckBox checkBoxFMDServerGPS;
    private CheckBox checkBoxFMDServerCell;

    private CheckBox checkBoxLowBat;

    private AlertDialog loadingDialog;
    private DialogFragment permissionDialog;
    private SubPages subPages;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_f_m_d_server);

        setupEdgeToEdgeAppBar(findViewById(R.id.appBar));
        setupEdgeToEdgeScrollView(findViewById(R.id.scrollView));

        viewModel = new ViewModelProvider(this, FmdServerViewModel.Companion.getFactory()).get(FmdServerViewModel.class);
        settings = SettingsRepository.Companion.getInstance(this);
        fmdServerRepo = new FmdServerRepository(this).getApiService();

        TextView textViewServerUrl = findViewById(R.id.textViewServerUrl);
        TextView textViewUserId = findViewById(R.id.textViewUserId);
        textViewServerUrl.setText((String) settings.get(Settings.SET_FMDSERVER_URL));
        textViewUserId.setText((String) settings.get(Settings.SET_FMDSERVER_ID));
        TextView textViewServerUrlFull = findViewById(R.id.textViewServerUrlFull);
        TextView textViewUserIdFull = findViewById(R.id.textViewUserIdFull);
        textViewServerUrlFull.setText((String) settings.get(Settings.SET_FMDSERVER_URL));
        textViewUserIdFull.setText((String) settings.get(Settings.SET_FMDSERVER_ID));

        TextView textViewFingerprint = findViewById(R.id.textViewFingerprint);
        textViewFingerprint.setText(fmdServerRepo.getKeyFingerprint());

        findViewById(R.id.buttonOpenWebClient).setOnClickListener(this::onOpenWebClientClicked);
        findViewById(R.id.buttonCopyServerUrl).setOnClickListener(this::onCopyServerUrlClicked);
        findViewById(R.id.buttonCopyUserId).setOnClickListener(this::onCopyUserIdClicked);
        findViewById(R.id.buttonCopyFingerprint).setOnClickListener(this::onCopyFingerprintClicked);

        findViewById(R.id.buttonChangePermissions).setOnClickListener(this::onChangePermissionsClicked);
        findViewById(R.id.buttonChangePassword).setOnClickListener(this::onChangePasswordClicked);
        // Both ask in their own face rather than opening a dialog: a dialog is
        // two full-panel repaints to ask one question, and the answer belongs
        // where the button is.
        ArmedButtonKt.armThenRun(findViewById(R.id.buttonLogout),
                R.string.Settings_FMDServer_Logout_Button,
                R.string.Settings_FMDServer_Logout_Armed,
                this::runLogout);
        ArmedButtonKt.armThenRun(findViewById(R.id.buttonDeleteData),
                R.string.Settings_FMDServer_Delete_Account,
                R.string.Settings_FMDServer_Delete_Account_Armed,
                this::runDelete);

        findViewById(R.id.buttonOpenPushDistributor).setOnClickListener(this::onOpenPushDistributorClicked);
        findViewById(R.id.buttonCopyPushDistributor).setOnClickListener(this::onCopyPushDistributorClicked);
        findViewById(R.id.buttonCopyPushUrl).setOnClickListener(this::onCopyPushUrlClicked);
        findViewById(R.id.buttonEditPushSource).setOnClickListener(this::onEditPushSourceClicked);
        findViewById(R.id.buttonRegisterPush).setOnClickListener(this::onRegisterPushClicked);
        findViewById(R.id.buttonOpenUnifiedPush).setOnClickListener(this::onOpenUnifiedPushClicked);

        editTextCheckInterval = findViewById(R.id.editTextCheckInterval);
        editTextCheckInterval.setText(settings.get(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS).toString());
        editTextCheckInterval.addTextChangedListener(this);

        editTextNotifyAfterTime = findViewById(R.id.editTextNotifyAfterTime);
        editTextNotifyAfterTime.setText(settings.get(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_NOTIFY_AFTER_HOURS).toString());
        editTextNotifyAfterTime.addTextChangedListener(this);

        editTextFMDServerUpdateTime = findViewById(R.id.editTextFMDServerUpdateTime);
        editTextFMDServerUpdateTime.setText(settings.get(Settings.SET_FMDSERVER_UPDATE_TIME).toString());
        editTextFMDServerUpdateTime.addTextChangedListener(this);

        checkBoxFMDServerFused = findViewById(R.id.checkBoxFMDServerFused);
        checkBoxFMDServerGPS = findViewById(R.id.checkBoxFMDServerGPS);
        checkBoxFMDServerCell = findViewById(R.id.checkBoxFMDServerCell);

        int locTypeInt = ((Number) settings.get(Settings.SET_FMDSERVER_LOCATION_TYPE)).intValue();
        BackgroundLocationType locType = new BackgroundLocationType(locTypeInt);

        checkBoxFMDServerFused.setChecked(locType.getFused());
        checkBoxFMDServerGPS.setChecked(locType.getGps());
        checkBoxFMDServerCell.setChecked(locType.getCell());

        checkBoxFMDServerFused.setOnCheckedChangeListener(this);
        checkBoxFMDServerGPS.setOnCheckedChangeListener(this);
        checkBoxFMDServerCell.setOnCheckedChangeListener(this);

        checkBoxLowBat = findViewById(R.id.checkBoxFMDServerLowBatUpload);
        checkBoxLowBat.setChecked((Boolean) settings.get(Settings.SET_FMD_LOW_BAT_SEND));
        checkBoxLowBat.setOnCheckedChangeListener(this);
        if ((Boolean) settings.get(Settings.SET_FMD_LOW_BAT_SEND)) {
            FmdBatteryLowService.scheduleJobNow(this);
        }

        subPages = new SubPages(this, R.string.Settings_FMDServer);
        subPages.add(R.id.rowServer, R.id.pageServer, R.string.Settings_FMDServer_Server_Url);
        subPages.add(R.id.rowAccount, R.id.pageAccount, R.string.server_username);
        subPages.add(R.id.rowMigration, R.id.pageMigration, R.string.proto_v2_start_title);
        subPages.add(R.id.rowPush, R.id.pagePush, R.string.Settings_FMDServer_Push_Title);
        subPages.add(R.id.rowAccess, R.id.pageAccess, R.string.Settings_Access_Control);
        subPages.add(R.id.rowCheck, R.id.pageCheck, R.string.server_check_row);
        subPages.add(R.id.rowUpload, R.id.pageUpload, R.string.server_upload_row);
        subPages.asButtons(R.id.buttonChangePassword, R.id.buttonEditPushSource, R.id.buttonOpenUnifiedPush);
        subPages.setOnMain(this::updateSummaries);
        subPages.restore(savedInstanceState);

        viewModel.getServerVersion().observe(this, this::onNewServerVersion);
    }

    @Override
    protected void onResume() {
        super.onResume();
        subPages.takeArrow();
        updateSummaries();

        viewModel.queryServerVersion();
        checkConnection();
        updatePushSection();
        new ServerCommandDownloader(this).download();

        // If the user comes from the registration/login screen,
        // try to register with UnifiedPush automatically, to complete the initial setup.
        Intent intent = getIntent();
        if (intent != null) {
            boolean isNewAccount = intent.getBooleanExtra(EXTRA_NEW_ACCOUNT, false);
            if (isNewAccount) {
                registerWithUnifiedPush();

                // Avoid re-consuming this intent
                setIntent(null);
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        subPages.save(outState);
    }

    /** What the first page's rows say their settings are. */
    private void updateSummaries() {
        int checkHours = ((Number) settings.get(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS)).intValue();
        TextView textCheck = findViewById(R.id.textCheckSummary);
        textCheck.setText(checkHours > 0
                ? getResources().getQuantityString(R.plurals.server_check_every, checkHours, checkHours)
                : getString(R.string.server_off));

        BackgroundLocationType locType = new BackgroundLocationType(
                ((Number) settings.get(Settings.SET_FMDSERVER_LOCATION_TYPE)).intValue());
        StringJoiner sources = new StringJoiner(", ");
        if (locType.getFused()) sources.add(getString(R.string.Fused));
        if (locType.getGps()) sources.add(getString(R.string.GPS));
        if (locType.getCell()) sources.add(getString(R.string.Cell));

        TextView textUpload = findViewById(R.id.textUploadSummary);
        if (!locType.isEmpty()) {
            int minutes = ((Number) settings.get(Settings.SET_FMDSERVER_UPDATE_TIME)).intValue();
            String every = getResources().getQuantityString(R.plurals.server_upload_every, minutes, minutes);
            textUpload.setText(getString(R.string.label_value, every, sources.toString()));
        } else if ((Boolean) settings.get(Settings.SET_FMD_LOW_BAT_SEND)) {
            textUpload.setText(R.string.server_upload_low_battery_only);
        } else {
            textUpload.setText(R.string.server_off);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }

    @Override
    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
        if (buttonView == checkBoxFMDServerFused
                || buttonView == checkBoxFMDServerGPS
                || buttonView == checkBoxFMDServerCell) {

            BackgroundLocationType locType = BackgroundLocationType.Companion.fromEmpty();
            locType.setFused(checkBoxFMDServerFused.isChecked());
            locType.setGps(checkBoxFMDServerGPS.isChecked());
            locType.setCell(checkBoxFMDServerCell.isChecked());
            settings.set(Settings.SET_FMDSERVER_LOCATION_TYPE, locType.encode());

            if (!locType.isEmpty()) {
                ServerLocationUploadService.scheduleRecurring(this);
            } else {
                ServerLocationUploadService.cancelJob(this);
            }
            // The upload after a move rides on the regular one: off with it, back with it.
            com.wanderwildwood.ibasho.family.SteadySharing.INSTANCE.sync(this);
        } else if (buttonView == checkBoxLowBat) {
            settings.set(Settings.SET_FMD_LOW_BAT_SEND, isChecked);
            // Whereabouts: the job stays either way; it is also the upload watchdog, and it
            // reads this setting before sending on low battery.
            FmdBatteryLowService.scheduleJobNow(this);
        }
    }

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        // unused
    }

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {
        // unused
    }

    @Override
    public void afterTextChanged(Editable edited) {
        String string = edited.toString();
        if (string.isEmpty()) {
            return;
        }

        long value;
        try {
            // The EditText's inputType shouldn't allow non-numbers, but catch the exception anyway.
            value = Long.parseLong(string);
        } catch (NumberFormatException e) {
            return;
        }

        if (edited == editTextCheckInterval.getText()) {
            settings.set(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS, value);

            if (value > 0) {
                Notifications.dismiss(this, Notifications.ID_SERVER_NUDGE_CONNECTIVITY_CHECK);
                ServerConnectivityCheckService.scheduleJob(this);
            } else {
                ServerConnectivityCheckService.cancelJob(this);
            }
        } else if (edited == editTextNotifyAfterTime.getText()) {
            settings.set(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_NOTIFY_AFTER_HOURS, value);
        } else if (edited == editTextFMDServerUpdateTime.getText()) {
            settings.set(Settings.SET_FMDSERVER_UPDATE_TIME, value);

            // Reschedule with new interval
            if (checkBoxFMDServerGPS.isChecked() || checkBoxFMDServerCell.isChecked()) {
                ServerLocationUploadService.scheduleJob(this, value);
            }
        }
    }

    private void onOpenWebClientClicked(View view) {
        String url = (String) settings.get(Settings.SET_FMDSERVER_URL);
        Utils.openUrl(this, url);
    }

    private void onCopyServerUrlClicked(View view) {
        String label = getString(R.string.Settings_FMDServer_Server_Url);
        String text = (String) settings.get(Settings.SET_FMDSERVER_URL);
        Utils.copyToClipboard(this, label, text);
    }

    private void onCopyUserIdClicked(View view) {
        String label = getString(R.string.server_username);
        String text = (String) settings.get(Settings.SET_FMDSERVER_ID);
        Utils.copyToClipboard(this, label, text);
    }

    private void onCopyFingerprintClicked(View view) {
        String label = getString(R.string.Settings_FMD_Server_Fingerprint);
        Utils.copyToClipboard(this, label, fmdServerRepo.getKeyFingerprint());
    }

    private void runLogout() {
        fmdServerRepo.logout();
        settings.removeServerAccount(false);
        ServerLocationUploadService.cancelJob(this);
        ServerConnectivityCheckService.cancelJob(this);
        unregisterWithUnifiedPush(this);
        // The notes and the move listener stop inside removeServerAccount.
        finish();
    }

    private void onChangePermissionsClicked(View view) {
        long initialPermission = (long) settings.get(Settings.SET_FMDSERVER_PERMISSIONS);
        permissionDialog = FmdPermissionDialogFragment.Companion.newInstance(initialPermission);
        permissionDialog.show(getSupportFragmentManager(), "FmdPermissionDialogFragment");
    }

    @Override
    public void onPermissionCancelClicked() {
        permissionDialog.dismiss();
    }

    @Override
    public void onPermissionSaveClicked(long newValue) {
        settings.set(Settings.SET_FMDSERVER_PERMISSIONS, newValue);
        permissionDialog.dismiss();
    }

    private void onChangePasswordClicked(View view) {
        LayoutInflater inflater = getLayoutInflater();
        final AlertDialog.Builder alert = new EInkAlertDialogBuilder(this);
        alert.setTitle(getString(R.string.Settings_FMDServer_Change_Password_Button));
        alert.setCancelable(false);

        View registerLayout = inflater.inflate(R.layout.dialog_password_change, null);
        alert.setView(registerLayout);

        EditText oldPasswordInput = registerLayout.findViewById(R.id.editTextFMDOldPassword);
        EditText passwordInput = registerLayout.findViewById(R.id.editTextPassword);
        alert.setView(registerLayout);

        alert.setPositiveButton(getString(R.string.Ok), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int whichButton) {
                String oldPassword = oldPasswordInput.getText().toString();
                String password = passwordInput.getText().toString();

                if (password.isEmpty() || oldPassword.isEmpty()) {
                    com.wanderwildwood.ibasho.ui.Notices.say(view.getContext(), R.string.pw_change_empty);
                } else if (password.length() < MIN_PASSWORD_LENGTH) {
                    com.wanderwildwood.ibasho.ui.Notices.say(view.getContext(), R.string.password_min_length);
                } else {
                    runChangePassword(oldPassword, password);
                }
            }
        });

        alert.setNegativeButton(R.string.cancel, (dialog, whichButton) -> {
        });
        alert.show();
    }

    private void showLoadingIndicator(Context context) {
        View loadingLayout = getLayoutInflater().inflate(R.layout.dialog_loading, null);
        loadingDialog = new EInkAlertDialogBuilder(context).setView(loadingLayout).setCancelable(false).create();
        loadingDialog.show();
    }

    private void onOpenPushDistributorClicked(View view) {
        String packageName = UnifiedPush.getAckDistributor(this);
        Utils.openApp(this, packageName);
    }

    private void onCopyPushDistributorClicked(View view) {
        String text = UnifiedPush.getAckDistributor(this);
        Utils.copyToClipboard(this, "Push Distributor", text);
    }

    private void onCopyPushUrlClicked(View view) {
        String text = (String) settings.get(Settings.SET_FMDSERVER_PUSH_URL);
        Utils.copyToClipboard(this, "Push URL", text);
    }

    private void onOpenUnifiedPushClicked(View view) {
        Utils.openUrl(this, "https://fmd-foss.org/docs/fmd-android/push");
    }

    private void runChangePassword(String oldPassword, String newPassword) {
        showLoadingIndicator(this);

        // do expensive async crypto and hashing in a background thread (not on the UI thread)
        new Thread(() -> {
            fmdServerRepo.changePassword(oldPassword, newPassword,
                    (response -> runOnUiThread(() -> {
                        loadingDialog.cancel();
                        com.wanderwildwood.ibasho.ui.Notices.say(this, R.string.pw_change_success);
                    })),
                    (error -> runOnUiThread(() -> {
                        loadingDialog.cancel();
                        if (Objects.equals(error.getMessage(), "WRONG_PASSWORD")) {
                            com.wanderwildwood.ibasho.ui.Notices.say(this, R.string.pw_change_wrong_password);
                        } else {
                            com.wanderwildwood.ibasho.ui.Notices.say(this, R.string.pw_change_network_failed);
                        }
                    }))
            );
        }).start();
    }

    private void runDelete() {
        Context context = this;
        showLoadingIndicator(context);
        ServerLocationUploadService.cancelJob(context);
        ServerConnectivityCheckService.cancelJob(context);
        unregisterWithUnifiedPush(context);
        fmdServerRepo.unregister(
                response -> {
                    loadingDialog.cancel();
                    com.wanderwildwood.ibasho.ui.Notices.say(context, R.string.Settings_FMDServer_Unregister_Success);
                    finish();
                }, error -> {
                    loadingDialog.cancel();
                    UnregisterUtil.showUnregisterFailedDialog(context, error, this::finish);
                }
        );
    }

    private void checkConnection() {
        TextView textViewConnectionStatus = findViewById(R.id.textViewConnectionStatus);

        fmdServerRepo.checkConnection(
                response -> {
                    settings.set(
                            Settings.SET_FMD_SERVER_LAST_CONNECTIVITY_UNIX_TIME,
                            System.currentTimeMillis()
                    );

                    textViewConnectionStatus.setText(R.string.Settings_FMD_Server_Connection_Status_Success);
                    textViewConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.md_theme_primary));
                    textViewConnectionStatus.setOnClickListener(v -> {
                    });
                },
                error -> {
                    // In words here; a tap copies the full error, for a report.
                    String message;
                    if (error.getStatusCode() == null) {
                        String url = (String) settings.get(Settings.SET_FMDSERVER_URL);
                        message = getString(R.string.join_error_reach, url);
                    } else if (error.getStatusCode() != 404) {
                        message = getString(R.string.server_connection_error_code, error.getStatusCode());
                    } else {
                        String userName = (String) settings.get(Settings.SET_FMDSERVER_ID);
                        message = getString(R.string.server_apparently_deleted_text, userName);
                    }

                    textViewConnectionStatus.setText(message);
                    textViewConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.md_theme_error));
                    textViewConnectionStatus.setOnClickListener(v -> {
                        Utils.copyToClipboard(this, "", error.toString());
                    });
                }
        );
    }

    @SuppressLint("SetTextI18n")
    private void onNewServerVersion(String version) {
        TextView serverVersion = findViewById(R.id.serverVersion);
        updateProtocolMigration(version == null ? "" : version);

        if (version == null || version.isEmpty()) {
            // The connection status already shows why there is no version
            serverVersion.setVisibility(View.GONE);
            return;
        }
        serverVersion.setText(getString(R.string.label_value, getString(R.string.server_version), version));
        serverVersion.setVisibility(View.VISIBLE);
    }

    private void updateProtocolMigration(String version) {
        int protoVersion = ((Number) settings.get(Settings.SET_FMD_CRYPT_PROTO)).intValue();
        ComparableVersion minRequired = new ComparableVersion("0.17.0");
        ComparableVersion currentVersion = new ComparableVersion(version);

        View row = findViewById(R.id.rowMigration);
        TextView textMigrationV2 = findViewById(R.id.textMigrationV2);
        Button buttonMigrationV2 = findViewById(R.id.buttonMigrationV2);
        buttonMigrationV2.setOnClickListener(this::onMigrationV2Clicked);

        // Shown only where the move can be made: an account already on v2 (every phone that
        // joined by invite) or a server too old for it would get a dead button (STYLE.md: a row
        // the reader cannot use is not shown; hunt 12-05).
        if (protoVersion != FMD_SERVER_PROTO_V2 && currentVersion.compareTo(minRequired) >= 0) {
            textMigrationV2.setText(R.string.proto_v2_start_text);
            buttonMigrationV2.setEnabled(true);
            row.setVisibility(View.VISIBLE);
        } else {
            row.setVisibility(View.GONE);
            // Moved while its page was open: nothing left to do there.
            if (protoVersion == FMD_SERVER_PROTO_V2 && subPages.isOpen(R.id.pageMigration)) {
                subPages.show(R.id.pageMain);
            }
        }
    }

    private void onMigrationV2Clicked(View v) {
        Intent intent = new Intent(v.getContext(), ProtoV2WizardActivity.class);
        startActivity(intent);
    }

    private void updatePushSection() {
        LinearLayout sectionPushDistributor = findViewById(R.id.sectionPushDistributor);
        TextView textPushDistributor = findViewById(R.id.textPushDistributor);
        View buttonOpenPushDistributor = findViewById(R.id.buttonOpenPushDistributor);
        LinearLayout sectionPushUrl = findViewById(R.id.sectionPushUrl);
        TextView textPushUrl = findViewById(R.id.textPushUrl);
        TextView textPushSource = findViewById(R.id.textPushSource);
        TextView textPushStatus = findViewById(R.id.textPushStatus);
        Button buttonRegister = findViewById(R.id.buttonRegisterPush);

        boolean builtIn = PushChoice.BUILT_IN.equals(PushChoice.INSTANCE.get(this));
        textPushSource.setText(getString(R.string.push_source, getString(
                builtIn ? R.string.push_source_built_in : R.string.push_source_another_app)));

        String distributor = UnifiedPush.getAckDistributor(this);
        String url = (String) settings.get(Settings.SET_FMDSERVER_PUSH_URL);

        if (distributor != null && !distributor.isEmpty() && !url.isEmpty()) {
            boolean isSelf = distributor.equals(getPackageName());
            sectionPushDistributor.setVisibility(View.VISIBLE);
            String name = isSelf ? getString(R.string.push_distributor_built_in) : appLabel(distributor);
            textPushDistributor.setText(getString(R.string.Settings_FMDServer_Push_Distributor, name));
            buttonOpenPushDistributor.setVisibility(isSelf ? View.GONE : View.VISIBLE);

            sectionPushUrl.setVisibility(View.VISIBLE);
            textPushUrl.setText(getString(R.string.Settings_FMDServer_Push_Url, url));

            textPushStatus.setVisibility(View.GONE);
            buttonRegister.setText(R.string.Settings_FMDServer_Push_Register_Again);
        } else {
            sectionPushDistributor.setVisibility(View.GONE);
            sectionPushUrl.setVisibility(View.GONE);

            int status;
            if (builtIn) {
                status = R.string.push_built_in_waiting;
            } else if (PushChoice.INSTANCE.otherApps(this).isEmpty()) {
                status = R.string.push_no_other_app;
            } else {
                status = R.string.push_another_app_not_chosen;
            }
            textPushStatus.setText(status);
            textPushStatus.setVisibility(View.VISIBLE);
            buttonRegister.setText(R.string.Settings_FMDServer_Push_Register);
        }

        // The row on the first page: the service, and under it why it is not working yet.
        TextView textPushSummary = findViewById(R.id.textPushSummary);
        String source = getString(builtIn ? R.string.push_source_built_in : R.string.push_source_another_app);
        textPushSummary.setText(textPushStatus.getVisibility() == View.VISIBLE
                ? source + "\n" + textPushStatus.getText()
                : source);
    }

    private String appLabel(String packageName) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }

    private void onEditPushSourceClicked(View view) {
        boolean builtIn = PushChoice.BUILT_IN.equals(PushChoice.INSTANCE.get(this));
        int checked = builtIn ? 0 : 1;
        String[] options = {
                getString(R.string.push_source_built_in),
                getString(R.string.push_source_another_app),
        };
        new EInkAlertDialogBuilder(this)
                .setTitle(R.string.push_source_title)
                .setSingleChoiceItems(options, checked, (dialog, idx) -> {
                    dialog.dismiss();
                    if (idx == checked) {
                        return;
                    }
                    if (idx == 0) {
                        useBuiltInPush();
                    } else {
                        useAnotherPushApp();
                    }
                })
                .show();
    }

    private void onRegisterPushClicked(View view) {
        // Force re-registration, to refresh the push URL
        registerWithUnifiedPush();
    }

    private void registerWithUnifiedPush() {
        if (PushChoice.BUILT_IN.equals(PushChoice.INSTANCE.get(this))) {
            useBuiltInPush();
        } else {
            useAnotherPushApp();
        }
    }

    private void useBuiltInPush() {
        PushChoice.INSTANCE.useBuiltIn(this);
        updatePushSection();
        handler.postDelayed(this::updatePushSection, 1500L);
    }

    /**
     * One other app is simply used. Of several, the connector's own picker chooses, when
     * they offer one; apps too old for it get a plain list. None is said so, plainly, and
     * the built-in distributor is not quietly used instead.
     */
    private void useAnotherPushApp() {
        Context context = this;
        List<String> others = PushChoice.INSTANCE.otherApps(context);

        if (others.isEmpty()) {
            PushChoice.INSTANCE.useAnotherApp(context, null);
            updatePushSection();
            new EInkAlertDialogBuilder(context)
                    .setTitle(R.string.push_source_another_app)
                    .setMessage(R.string.push_no_other_app)
                    .setPositiveButton(R.string.Ok, null)
                    .show();
            return;
        }

        if (others.size() == 1) {
            usePushApp(others.get(0));
            return;
        }

        if (UnifiedPush.resolveDefaultDistributor(context) instanceof ResolvedDistributor.NoneAvailable) {
            // None of them has the connector's picker: list them.
            String[] labels = new String[others.size()];
            for (int i = 0; i < others.size(); i++) {
                labels[i] = appLabel(others.get(i));
            }
            new EInkAlertDialogBuilder(context)
                    .setTitle(R.string.push_pick_app_title)
                    .setItems(labels, (dialog, idx) -> usePushApp(others.get(idx)))
                    .show();
            return;
        }

        UnifiedPush.tryPickDistributor(this, (success) -> {
            String picked = UnifiedPush.getSavedDistributor(context);
            if (success && picked != null && !picked.equals(getPackageName())) {
                usePushApp(picked);
            }
            return Unit.INSTANCE;
        });
    }

    private void usePushApp(String packageName) {
        PushChoice.INSTANCE.useAnotherApp(this, packageName);
        updatePushSection();
        handler.postDelayed(this::updatePushSection, 1500L);
    }

}

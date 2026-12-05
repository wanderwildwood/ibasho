package com.wanderwildwood.ibasho.ui;

import static com.wanderwildwood.ibasho.net.ServerRequiredVersionCheckKt.isMinRequiredVersion;
import static com.wanderwildwood.ibasho.ui.SetupWarningsActivityKt.shouldShowSetupWarnings;
import static com.wanderwildwood.ibasho.ui.UiUtil.setupEdgeToEdgeAppBar;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.NonNull;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.wanderwildwood.ibasho.ui.common.EInkAlertDialogBuilder;
import com.google.android.material.navigation.NavigationBarView;

import com.wanderwildwood.ibasho.BuildConfig;
import com.wanderwildwood.ibasho.R;
import com.wanderwildwood.ibasho.ui.setup.SetupGuideActivity;
import com.wanderwildwood.ibasho.data.Settings;
import com.wanderwildwood.ibasho.data.SettingsRepository;
import com.wanderwildwood.ibasho.net.MinRequiredVersionResult;
import com.wanderwildwood.ibasho.net.ServerCommandDownloader;
import com.wanderwildwood.ibasho.ui.home.CommandListFragment;
import com.wanderwildwood.ibasho.ui.home.TransportListFragment;
import com.wanderwildwood.ibasho.ui.settings.FMDServerActivity;
import com.wanderwildwood.ibasho.ui.settings.SettingsFragment;
import com.wanderwildwood.ibasho.push.PushChoice;
import com.wanderwildwood.ibasho.warnings.PushWarningsKt;
import kotlin.Unit;


/**
 * Finding this phone: the commands it answers, the channels they come by, and its Settings tab.
 * It was the first screen until Family took that place (2026-12-05); it is now opened from
 * Settings, and from the notifications about commands. The Settings tab was taken out in hunt
 * round 5 and put back at David's word (12-05); inside this screen it leaves out the row that
 * opens this screen. The checks made when the app opens (crash
 * report, setup guide, server version, waiting commands, push) moved to MainActivity with it.
 */
public class ThisPhoneActivity extends FmdActivity {

    private static final String KEY_ACTIVE_FRAGMENT_TAG = "activeFragmentTag";

    SettingsRepository settings;

    private TaggedFragment commandsFragment, transportFragment, settingsFragment;
    private TaggedFragment activeFragment;

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        // for some reason, getTag() returns null, so we need to use getStaticTag()
        outState.putString(KEY_ACTIVE_FRAGMENT_TAG, activeFragment.getStaticTag());

        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setOnMenuItemClickListener(this::onOptionsItemSelected);

        // Make 3-button navigation bar transparent
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
        }

        setupEdgeToEdgeAppBar(findViewById(R.id.appBar));
        setupEdgeToEdgeAppBar(findViewById(R.id.fragment_container)); // shift the container down, too

        settings = SettingsRepository.Companion.getInstance(this);
        toolbar.setTitle(R.string.this_phone_title);

        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setOnItemSelectedListener(navListener);

        // Back from Channels or Settings goes to Commands; only Back from Commands leaves the screen.
        getOnBackPressedDispatcher().addCallback(this, toFirstTab);

        commandsFragment = new CommandListFragment();
        transportFragment = new TransportListFragment();
        settingsFragment = new SettingsFragment();

        if (savedInstanceState == null) {
            activeFragment = commandsFragment;
        } else {
            String tag = savedInstanceState.getString(KEY_ACTIVE_FRAGMENT_TAG);
            if (tag != null && tag.equals(transportFragment.getStaticTag())) {
                activeFragment = transportFragment;
            } else if (tag != null && tag.equals(settingsFragment.getStaticTag())) {
                activeFragment = settingsFragment;
            } else {
                activeFragment = commandsFragment;
            }
        }

        toFirstTab.setEnabled(activeFragment != commandsFragment);

    }

    @Override
    protected void onResume() {
        super.onResume();
        // The connection's switch, turned on or off from the tile or notification meanwhile.
        MaterialToolbar connectionBar = findViewById(R.id.toolbar);
        if (connectionBar != null) showConnectionItem(connectionBar.getMenu());
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragment_container, activeFragment, activeFragment.getStaticTag())
                .commit();

        invalidateOptionsMenu();
    }

    private final androidx.activity.OnBackPressedCallback toFirstTab =
            new androidx.activity.OnBackPressedCallback(false) {
                @Override
                public void handleOnBackPressed() {
                    BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
                    bottomNav.setSelectedItemId(R.id.nav_commands);
                }
            };

    private final NavigationBarView.OnItemSelectedListener navListener = (item) -> {
        int itemId = item.getItemId();
        if (itemId == R.id.nav_commands) {
            activeFragment = commandsFragment;
        } else if (itemId == R.id.nav_transports) {
            activeFragment = transportFragment;
        } else if (itemId == R.id.nav_settings) {
            activeFragment = settingsFragment;
        }
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragment_container, activeFragment)
                .commit();
        toFirstTab.setEnabled(activeFragment != commandsFragment);
        return true;
    };

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        if (shouldShowSetupWarnings(this)) {
            toolbar.inflateMenu(R.menu.main_app_bar_warnings);
        } else {
            toolbar.inflateMenu(R.menu.main_app_bar);
        }
        showConnectionItem(toolbar.getMenu());
        return true;
    }

    /**
     * The connection's switch in the title bar, as Tailscale keeps one: off closes the
     * connection and stops the server jobs, on puts them back. See ConnectionPause. Only
     * offered with a server account, since without one there is nothing open.
     */
    private void showConnectionItem(Menu menu) {
        MenuItem item = menu.findItem(R.id.menuItemConnection);
        if (item == null) return;
        boolean account = com.wanderwildwood.ibasho.data.SettingsRepository.Companion.getInstance(this).serverAccountExists();
        item.setVisible(account);
        if (!account || item.getActionView() == null) return;
        com.google.android.material.materialswitch.MaterialSwitch toggle =
                item.getActionView().findViewById(R.id.connectionSwitch);
        // Its word beside it, except when the warning triangle is there too: then the three do
        // not fit beside the title, which was cut to "This p..." (the switch keeps its spoken name).
        MenuItem warnings = menu.findItem(R.id.menuItemSetupWarnings);
        boolean warned = warnings != null && warnings.isVisible();
        toggle.setText(warned ? null : getString(R.string.connection_switch_label));
        toggle.setOnCheckedChangeListener(null);
        toggle.setChecked(!com.wanderwildwood.ibasho.push.ConnectionPause.INSTANCE.isPaused(this));
        toggle.setOnCheckedChangeListener((button, on) -> {
            com.wanderwildwood.ibasho.push.ConnectionPause.INSTANCE.setPaused(this, !on);
            com.wanderwildwood.ibasho.ui.Notices.say(this, on ? R.string.connection_turned_on : R.string.connection_turned_off);
        });
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.menuItemSetupWarnings) {
            Intent intent = new Intent(this, SetupWarningsActivity.class);
            startActivity(intent);
        }
        return super.onOptionsItemSelected(item);
    }
}

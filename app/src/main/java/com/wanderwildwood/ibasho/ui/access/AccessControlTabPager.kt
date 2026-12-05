package com.wanderwildwood.ibasho.ui.access

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.ui.theme.StoneTabs
import com.wanderwildwood.ibasho.ui.common.FmdTopAppBar
import com.wanderwildwood.ibasho.ui.common.LoadingDialog
import com.wanderwildwood.ibasho.ui.theme.AppTheme

private data class TabItem(
    @StringRes val title: Int,
)

private val TABS = listOf(
    TabItem(R.string.access_tab_phone_number),
    TabItem(R.string.access_tab_sms_password),
    TabItem(R.string.access_tab_notification_password),
)

interface AccessControlFuns {
    fun onAddContactClicked()
    fun onAddPhoneNumberClicked()

    fun onAddSmsPasswordClicked()

    fun onAddNotificationPasswordClicked()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessControlTabsScreen(
    onBackClicked: () -> Unit,
    accessFuns: AccessControlFuns,
    initialPage: Int = 0,
    viewModel: AccessControlViewModel = viewModel(factory = AccessControlViewModel.Factory),
) {
    AppTheme {
        Scaffold(
            topBar = { FmdTopAppBar(R.string.Settings_Access_Control, onBackClicked) }
        ) { innerPadding ->
            val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
            if (isLoading) {
                LoadingDialog()
            }

            Column(
                modifier = Modifier.padding(innerPadding),
            ) {
                // StoneTabs, the house's tabs, and no pager: a swipe between tabs slid the
                // page across, a full repaint and a smear on e-ink. A tab press shows its page.
                var page by rememberSaveable { mutableIntStateOf(initialPage) }
                StoneTabs(
                    labels = TABS.map { stringResource(it.title) },
                    selected = page,
                    onSelect = { page = it },
                )

                Column(modifier = Modifier.fillMaxSize()) {
                    when (page) {
                        0 -> {
                            val numbers by viewModel.phoneNumbers
                                .collectAsStateWithLifecycle(emptyList())
                            AccessControlTab(
                                ACCESS_PHONE_NUMBER,
                                numbers,
                                { accessFuns.onAddContactClicked() },
                                { accessFuns.onAddPhoneNumberClicked() },
                            )
                        }

                        1 -> {
                            val smsPasswords by viewModel.smsPasswords
                                .collectAsStateWithLifecycle(emptyList())
                            AccessControlTab(
                                ACCESS_SMS_PASS,
                                smsPasswords,
                                { accessFuns.onAddSmsPasswordClicked() },
                                null,
                            )
                        }

                        2 -> {
                            val notificationPasswords by viewModel.notificationPasswords
                                .collectAsStateWithLifecycle(emptyList())
                            AccessControlTab(
                                ACCESS_NOTIF_PASS,
                                notificationPasswords,
                                { accessFuns.onAddNotificationPasswordClicked() },
                                null,
                            )
                        }
                    }
                }
            }
        }
    }
}

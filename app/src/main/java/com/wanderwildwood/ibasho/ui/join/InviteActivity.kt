package com.wanderwildwood.ibasho.ui.join

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.text_field.TextFieldMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.RegistrationTokenRepository
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.InviteLink
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.PagedColumn
import com.wanderwildwood.ibasho.ui.common.FmdTopAppBar
import com.wanderwildwood.ibasho.ui.family.CheckRow
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import kotlinx.coroutines.launch

/**
 * Invite someone: one message with one link, sent through whatever the phone sends messages
 * with (Signal, texts). The link carries this server's address, its registration token and
 * this account's name; on the new phone it opens the join wizard with all of it filled in.
 */
class InviteActivity : FmdActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Scaffold(topBar = { FmdTopAppBar(R.string.invite_title) { finish() } }) { pad ->
                    Box(modifier = Modifier.padding(pad).imePadding()) { InviteScreen() }
                }
            }
        }
    }

    companion object {
        /** The invite as one message, ready for the share sheet. */
        fun message(context: Context, invite: InviteLink.Invite): String =
            context.getString(R.string.invite_message, invite.from, InviteLink.build(invite))
    }
}

@Composable
private fun InviteScreen() {
    val context = LocalContext.current
    val settings = remember { SettingsRepository.getInstance(context) }
    val tokens = remember { RegistrationTokenRepository.getInstance(context) }
    val repo = remember { FamilyRepository.getInstance(context) }
    val scope = rememberCoroutineScope()

    val server = (settings.get(Settings.SET_FMDSERVER_URL) as String).trimEnd('/')
    val me = settings.get(Settings.SET_FMDSERVER_ID) as String
    if (!settings.serverAccountExists() || !InviteLink.isHttpsAddress(server)) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            TextMMD(stringResource(R.string.invite_no_server), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }

    // The token is known when this phone registered itself; a phone that only logged in is
    // asked for it once and keeps it.
    val known = remember { tokens.get(server) }
    var token by rememberSaveable { mutableStateOf(known) }
    var everyone by remember { mutableStateOf(repo.isSharing && repo.sharesWithAll) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun setEveryone(on: Boolean) {
        busy = true
        failed = false
        scope.launch {
            try {
                repo.setSharesWithAll(on)
                if (on && !repo.isSharing) repo.setSharing(true)
            } catch (e: Exception) {
                failed = true
            }
            everyone = repo.isSharing && repo.sharesWithAll
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        PagedColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Body(stringResource(R.string.invite_text)) }
            if (known.isEmpty()) {
                item {
                    TextFieldMMD(
                        modifier = Modifier.fillMaxWidth(),
                        value = token,
                        onValueChange = { token = it.trim() },
                        label = { TextMMD(stringResource(R.string.invite_token_field)) },
                        singleLine = true,
                    )
                }
                item { Body(stringResource(R.string.invite_token_note)) }
            }
            item {
                CheckRow(
                    text = stringResource(R.string.invite_share_everyone),
                    checked = everyone,
                    enabled = !busy,
                    onChange = { setEveryone(it) },
                )
            }
            item {
                Body(
                    stringResource(
                        when {
                            failed -> R.string.family_change_failed
                            everyone -> R.string.invite_share_on
                            else -> R.string.invite_share_off
                        }
                    )
                )
            }
            // One item, so the heading turns the page with its text rather than sit alone at the foot.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextMMD(
                        stringResource(R.string.invite_iphone_title),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Body(stringResource(R.string.invite_iphone_text))
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ButtonMMD(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = token.isNotBlank(),
                onClick = {
                    tokens.set(server, token)
                    val text = InviteActivity.message(context, InviteLink.Invite(server, token, me))
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, context.getString(R.string.invite_share)))
                },
            ) { TextMMD(stringResource(R.string.invite_share)) }
        }
    }
}

@Composable
private fun Body(text: String) = TextMMD(text, style = MaterialTheme.typography.bodyLarge)

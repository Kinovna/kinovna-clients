package cz.kinovna.mobile.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.kinovna.core.R
import cz.kinovna.core.i18n.ErrorTexts
import cz.kinovna.core.ui.LoginViewModel
import cz.kinovna.core.ui.ServerViewModel

/** Server selection. */
@Composable
fun ServerScreen(viewModel: ServerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FormScreen(title = stringResource(R.string.server_title), subtitle = stringResource(R.string.server_subtitle)) {
        OutlinedTextField(
            value = state.address,
            onValueChange = viewModel::onAddressChange,
            label = { Text(stringResource(R.string.server_address)) },
            placeholder = { Text(stringResource(R.string.server_address_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Dns, null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { viewModel.connect() }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("server_address"),
        )
        ErrorMessage(
            when {
                state.needsSetup -> stringResource(R.string.server_needs_setup)
                else -> state.error?.text()
            },
        )
        PrimaryButton(
            text = stringResource(if (state.checking) R.string.server_checking else R.string.server_connect),
            onClick = viewModel::connect,
            enabled = state.address.isNotBlank(),
            loading = state.checking,
            modifier = Modifier.testTag("server_connect"),
        )
    }
}

/** Login with username and password. */
@Composable
fun LoginScreen(
    server: String,
    signedOutReason: String?,
    onChangeServer: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showPassword by rememberSaveable { mutableStateOf(false) }
    FormScreen(title = stringResource(R.string.login_title), subtitle = server.removeSuffix("/")) {
        // We show the logout reason (e.g. a reused refresh token) until the user enters anything.
        val reason = ErrorTexts.forCode(signedOutReason)?.takeIf { state.username.isEmpty() && state.error == null }
        ErrorMessage(state.error?.text() ?: reason?.text())
        OutlinedTextField(
            value = state.username,
            onValueChange = viewModel::onUsernameChange,
            label = { Text(stringResource(R.string.login_username)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("login_username"),
        )
        OutlinedTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            label = { Text(stringResource(R.string.login_password)) },
            singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(
                            if (showPassword) R.string.login_hide_password else R.string.login_show_password,
                        ),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { viewModel.submit() }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("login_password"),
        )
        PrimaryButton(
            text = stringResource(R.string.login_submit),
            onClick = viewModel::submit,
            enabled = state.canSubmit,
            loading = state.submitting,
            icon = Icons.Rounded.Login,
            modifier = Modifier.testTag("login_submit"),
        )
        TextButton(onClick = onChangeServer, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.server_change))
        }
    }
}

/** The server is not responding: Retry / Change server. */
@Composable
fun OfflineScreen(server: String, onRetry: () -> Unit, onChangeServer: () -> Unit, onDownloads: (() -> Unit)? = null) {
    FormScreen(
        title = stringResource(R.string.offline_title),
        subtitle = stringResource(R.string.offline_text, server.removeSuffix("/")),
    ) {
        Icon(Icons.Rounded.CloudOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        PrimaryButton(text = stringResource(R.string.action_retry), onClick = onRetry, icon = Icons.Rounded.Refresh)
        // Without a server you can still play what is downloaded on the phone.
        if (onDownloads != null) {
            OutlinedButton(onClick = onDownloads, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Download, null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.downloads_open))
            }
        }
        OutlinedButton(onClick = onChangeServer, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.server_change))
        }
    }
}

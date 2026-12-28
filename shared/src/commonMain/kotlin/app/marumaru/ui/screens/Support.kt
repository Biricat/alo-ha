package app.marumaru.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import app.marumaru.config.Brand
import app.marumaru.features.Target
import app.marumaru.i18n.uiText
import app.marumaru.model.Network
import app.marumaru.ui.components.ActionDialog
import app.marumaru.ui.components.TextButton
import app.marumaru.ui.platform.rememberOpenExternally
import app.marumaru.ui.state.publicRecommendation
import app.marumaru.ui.theme.Ix

private val mailbox = Regex("""[a-zA-Z0-9._+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z0-9-]+""")

/** One configured recipient. Never construct mail headers, recipients or body from a post. */
internal fun contactUri(contact: String = Brand.CONTACT): String? = when {
    contact.startsWith("https://") && contact.none { it.isWhitespace() || it.isISOControl() || it == '\\' } &&
        contact.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#')
            .let { it.isNotBlank() && '@' !in it } -> contact
    mailbox.matches(contact) -> "mailto:$contact"
    else -> null
}

/** A fork's own moderators may receive a request for help. Other private communities have their own admins. */
internal fun manualReportUri(
    target: Target,
    contact: String = Brand.CONTACT,
    ownServer: String = Brand.PRIVATE_SERVER,
): String? {
    if (target.network == Network.Private) {
        if (ownServer.isBlank() || target.host != ownServer) return null
    } else if (target.post?.publicRecommendation() == false) return null
    return contactUri(contact)
}

/** Keep the address visible and selectable even when the phone has no mail app configured. */
@Composable
internal fun SupportDialog(
    uri: String,
    title: String = uiText.contactSupport,
    hint: String = uiText.contactSupportHint,
    onDismiss: () -> Unit,
) {
    val open = rememberOpenExternally()
    ActionDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Ix.Messages, null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(hint)
                SelectionContainer {
                    Text(uri.removePrefix("mailto:"), style = MaterialTheme.typography.titleSmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open(uri) }) {
                Text(if (uri.startsWith("mailto:")) uiText.openEmailApp else uiText.openInBrowser)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(uiText.close) } },
    )
}

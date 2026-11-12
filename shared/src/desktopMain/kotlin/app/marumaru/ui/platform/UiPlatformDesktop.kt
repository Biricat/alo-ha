package app.marumaru

import androidx.compose.runtime.Composable

// Desktop notifications need no permission.
@Composable
actual fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit = { onResult(true) }

actual fun appVersion(): String = AppConfig::class.java.`package`?.implementationVersion.orEmpty()

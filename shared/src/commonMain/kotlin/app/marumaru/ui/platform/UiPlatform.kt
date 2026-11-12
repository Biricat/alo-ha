package app.marumaru

import androidx.compose.runtime.Composable

/** Asks the system for permission to show notifications where it needs asking; [onResult] hears whether it's allowed. */
@Composable
expect fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit

/** The app's version as people see it ("0.3.2"). */
expect fun appVersion(): String

/** "14:05" in the person's own clock style. */
expect fun clockLabel(epochMs: Long): String

/** "12 Nov" in the person's own language. */
expect fun dayLabel(epochMs: Long): String

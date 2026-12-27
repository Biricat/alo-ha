package app.marumaru.ui.components

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.marumaru.i18n.uiText
import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.theme.Ix

/** Indeterminate progress has the same accessible label with or without motion. */
@Composable
internal fun ActivityIndicator(
    modifier: Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    label: String = uiText.loading,
) {
    val status = modifier.semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }
    if (reduceMotion()) Icon(Ix.Clock, null, status, tint = color)
    else CircularProgressIndicator(status, color = color, strokeWidth = 2.dp, trackColor = Color.Transparent)
}

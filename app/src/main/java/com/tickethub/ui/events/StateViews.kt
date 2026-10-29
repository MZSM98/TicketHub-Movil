package com.tickethub.ui.events

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tickethub.R
import com.tickethub.ui.auth.asString

@Composable
internal fun CenteredLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
internal fun CenteredMessage(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center)
        if (action != null) Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(action) }
    }
}

/** Retry when it can help; otherwise a way back. */
@Composable
internal fun ErrorMessage(error: LoadState.Error, onRetry: () -> Unit, onBack: (() -> Unit)? = null) {
    when {
        error.canRetry -> CenteredMessage(error.text.asString(), stringResource(R.string.action_retry), onRetry)
        onBack != null -> CenteredMessage(error.text.asString(), stringResource(R.string.action_back), onBack)
        else -> CenteredMessage(error.text.asString())
    }
}

/** Stands in for `posterUrl` until an image loader is approved (no new dependencies). */
@Composable
internal fun PosterPlaceholder(height: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(height).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.event_poster_placeholder), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

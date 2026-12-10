package com.tickethub.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tickethub.R

/**
 * Official TicketHub logo with wordmark (`tickethub_logo.png`).
 */
@Composable
fun TicketHubLogo(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val height: Dp = if (compact) 32.dp else 56.dp
    Image(
        painter = painterResource(R.drawable.tickethub_logo),
        contentDescription = stringResource(R.string.app_name),
        contentScale = ContentScale.Fit,
        modifier = modifier.height(height),
    )
}

/**
 * Official TicketHub icon mark without text (`tickethub_mark.png`).
 */
@Composable
fun TicketHubMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    Image(
        painter = painterResource(R.drawable.tickethub_mark),
        contentDescription = stringResource(R.string.app_name),
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C16)
@Composable
private fun TicketHubLogoPreview() {
    TicketHubTheme {
        TicketHubLogo()
    }
}

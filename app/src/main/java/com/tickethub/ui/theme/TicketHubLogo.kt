package com.tickethub.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Stylized dual-ticket TicketHub brand mark matching the dark/cyan prototype.
 */
@Composable
fun TicketHubLogo(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val iconSize: Dp = if (compact) 28.dp else 44.dp
    val textSize = if (compact) 20.sp else 30.sp
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        TicketStubMark(Modifier.size(iconSize))
        Text(
            text = "TicketHub",
            fontSize = textSize,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            style = MaterialTheme.typography.headlineMedium,
        )
    }
}

@Composable
private fun TicketStubMark(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Back ticket (lighter cyan accent, tilted)
        rotate(degrees = -12f, pivot = Offset(w * 0.45f, h * 0.5f)) {
            drawTicketStub(
                topLeft = Offset(w * 0.08f, h * 0.14f),
                stubSize = Size(w * 0.68f, h * 0.46f),
                fill = CyanAccent,
                notchColor = NightBackground,
            )
        }

        // Front ticket (primary cyan)
        rotate(degrees = 6f, pivot = Offset(w * 0.58f, h * 0.58f)) {
            drawTicketStub(
                topLeft = Offset(w * 0.24f, h * 0.36f),
                stubSize = Size(w * 0.68f, h * 0.48f),
                fill = CyanPrimary,
                notchColor = NightBackground,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTicketStub(
    topLeft: Offset,
    stubSize: Size,
    fill: Color,
    notchColor: Color,
) {
    val radius = stubSize.height * 0.18f
    drawRoundRect(
        color = fill,
        topLeft = topLeft,
        size = stubSize,
        cornerRadius = CornerRadius(radius, radius),
    )
    // Side semi-circular ticket notches
    val notchRadius = stubSize.height * 0.18f
    drawCircle(
        color = notchColor,
        radius = notchRadius,
        center = Offset(topLeft.x, topLeft.y + stubSize.height / 2f),
    )
    drawCircle(
        color = notchColor,
        radius = notchRadius,
        center = Offset(topLeft.x + stubSize.width, topLeft.y + stubSize.height / 2f),
    )
    // Perforation line
    val dashX = topLeft.x + stubSize.width * 0.32f
    drawLine(
        color = notchColor.copy(alpha = 0.45f),
        start = Offset(dashX, topLeft.y + stubSize.height * 0.18f),
        end = Offset(dashX, topLeft.y + stubSize.height * 0.82f),
        strokeWidth = stubSize.height * 0.06f,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C16)
@Composable
private fun TicketHubLogoPreview() {
    TicketHubTheme {
        TicketHubLogo()
    }
}

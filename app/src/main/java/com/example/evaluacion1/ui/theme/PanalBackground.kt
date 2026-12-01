package com.example.evaluacion1.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.evaluacion1.R

@Composable
fun PanalBackground(content: @Composable () -> Unit) {
    val surface = MaterialTheme.colorScheme.background
    val dark = surface.luminance() < 0.5f
    val cat = painterResource(R.drawable.login_cat)
    Box(Modifier.fillMaxSize().drawWithCache {
        val width = minOf(size.minDimension * 0.60f, 280.dp.toPx())
        val stamp = Size(width, width * cat.intrinsicSize.height / cat.intrinsicSize.width)
        val vignette = Brush.radialGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = if (dark) 0.36f else 0.13f)),
            center = Offset(size.width * 0.5f, size.height * 0.46f),
            radius = size.maxDimension * 0.66f
        )
        val opacity = if (dark) 0.26f else 0.19f
        onDrawBehind {
            drawRect(surface)
            translate(-width * 0.15f, (size.height - stamp.height) * 0.24f) {
                with(cat) { draw(stamp, alpha = opacity) }
            }
            translate(size.width - width * 0.88f, (size.height - stamp.height) * 0.86f) {
                with(cat) { draw(stamp, alpha = opacity) }
            }
            drawRect(vignette)
        }
    }) { content() }
}

@Composable
fun panalCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.48f),
    contentColor = MaterialTheme.colorScheme.onSurface
)

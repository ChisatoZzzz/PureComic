package com.purecomic.reader.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.purecomic.core.network.coil.CoilImageLoaderFactory
import com.purecomic.reader.ui.theme.pureColors

const val COVER_ASPECT_RATIO = 0.75f

@Composable
fun ComicCoverImage(
    url: String,
    headers: Map<String, String> = emptyMap(),
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    cornerRadius: Dp = 0.dp,
    showBorder: Boolean = false,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius)
    val shapedModifier = modifier
        .let { if (cornerRadius > 0.dp) it.clip(shape) else it }
        .let {
            if (showBorder) it.border(0.5.dp, MaterialTheme.pureColors.cardBorder, shape) else it
        }

    if (url.isBlank()) {
        CoverFallback(modifier = shapedModifier, isError = false)
        return
    }
    val request = remember(url, headers) {
        CoilImageLoaderFactory.createSourceImageRequest(
            context = context,
            url = url,
            headers = headers,
        )
    }
    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = shapedModifier,
        contentScale = contentScale,
        loading = { CoverShimmerPlaceholder(Modifier.fillMaxSize()) },
        error = { CoverFallback(Modifier.fillMaxSize(), isError = true) },
    )
}

@Composable
private fun CoverShimmerPlaceholder(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "cover_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cover_alpha",
    )
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.pureColors.textTertiary.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun CoverFallback(modifier: Modifier, isError: Boolean) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isError) Icons.Outlined.BrokenImage else Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.pureColors.textTertiary,
        )
    }
}

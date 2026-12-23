package com.nabil.ponslauncher.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nabil.ponslauncher.data.EarningsPoint
import com.nabil.ponslauncher.data.LaunchStatus
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.MonoSmallStyle
import com.nabil.ponslauncher.ui.theme.MonoTextStyle
import com.nabil.ponslauncher.ui.theme.tabular

@Composable
fun TokenLogo(
    ticker: String,
    logoResId: Int? = null,
    logoUri: String? = null,
    logoUrl: String? = null,
    fallbackColorHex: Long = 0xFF008A20,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.28f)
    val imageModel = logoUri?.takeIf { it.isNotBlank() } ?: logoUrl?.takeIf { it.isNotBlank() }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color(fallbackColorHex))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            imageModel != null -> {
                AsyncImage(
                    model = imageModel,
                    contentDescription = "$ticker logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            logoResId != null -> {
                Image(
                    painter = painterResource(id = logoResId),
                    contentDescription = "$ticker logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Text(
                    text = ticker.take(2).uppercase().ifBlank { "TK" },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.34f).sp
                )
            }
        }
    }
}

@Composable
fun StatusBadge(
    status: LaunchStatus,
    modifier: Modifier = Modifier
) {
    val sc = LocalStatusColors.current
    val (bg, fg, dot) = when (status) {
        LaunchStatus.CONFIRMED -> Triple(sc.confirmedContainer, sc.onConfirmedContainer, sc.confirmed)
        LaunchStatus.QUEUED,
        LaunchStatus.HELD_FOR_GAS,
        LaunchStatus.SUBMITTED -> Triple(sc.pendingContainer, sc.onPendingContainer, sc.pending)
        LaunchStatus.FAILED -> Triple(sc.failedContainer, sc.onFailedContainer, sc.failed)
        LaunchStatus.EXPIRED -> Triple(sc.expiredContainer, sc.onExpiredContainer, sc.expired)
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
fun CopyableMonoChip(
    value: String,
    label: String? = null,
    prefixLen: Int = 6,
    suffixLen: Int = 4,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onCopy)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            if (label != null) {
                Text(
                    text = "$label ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = middleEllipsis(value, prefixLen, suffixLen),
                style = if (label != null) MonoSmallStyle else MonoTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = "Copy ${label ?: value}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
fun PairMiniBadge(
    symbol: String,
    colorHex: Long,
    iconUrl: String? = null,
    size: Dp = 28.dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(colorHex)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol.take(2).uppercase(),
            color = Color.White,
            fontSize = (size.value * 0.34f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        if (!iconUrl.isNullOrBlank()) {
            AsyncImage(
                model = iconUrl,
                contentDescription = "$symbol icon",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun MoneyValue(
    assetAmount: Double,
    assetSymbol: String,
    usdValue: Double?,
    large: Boolean = false,
    alignment: Alignment.Horizontal = Alignment.End
) {
    Column(horizontalAlignment = alignment) {
        Text(
            text = formatAsset(assetAmount, assetSymbol),
            style = (if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall).tabular(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(
            text = usdValue?.let { formatUsd(it) } ?: "No price yet",
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
fun EarningsAreaChart(
    points: List<EarningsPoint>,
    modifier: Modifier = Modifier,
    allowSubDollar: Boolean = false,
    lineColorOverride: Color? = null,
    emptyMessage: String = "No chart data yet"
) {
    val lineColor = lineColorOverride ?: MaterialTheme.colorScheme.primary
    val fillTop = lineColor.copy(alpha = 0.28f)
    val fillBottom = lineColor.copy(alpha = 0.0f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)

    if (points.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
        ) {
            val rawMax = points.maxOf { it.usdValue }
            val rawMin = points.minOf { it.usdValue }
            val maxVal = if (allowSubDollar) rawMax else rawMax.coerceAtLeast(1.0)
            val minVal = if (allowSubDollar) {
                (rawMin * 0.96).coerceAtLeast(0.0)
            } else {
                (rawMin * 0.85).coerceAtLeast(0.0)
            }
            val range = if (allowSubDollar) {
                (maxVal - minVal).coerceAtLeast(maxVal * 0.05).coerceAtLeast(1e-9)
            } else {
                (maxVal - minVal).coerceAtLeast(1.0)
            }

            val padTop = 10.dp.toPx()
            val padBottom = 10.dp.toPx()
            val chartH = size.height - padTop - padBottom

            // Horizontal guide lines
            for (i in 0..2) {
                val y = padTop + chartH * (i / 2f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val coords = points.mapIndexed { idx, pt ->
                val x = (idx.toFloat() / (points.size - 1)) * size.width
                val norm = ((pt.usdValue - minVal) / range).toFloat()
                val y = padTop + chartH * (1f - norm)
                Offset(x, y)
            }

            val linePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 1 until coords.size) {
                    val prev = coords[i - 1]
                    val curr = coords[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(coords.last().x, size.height)
                lineTo(coords.first().x, size.height)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(listOf(fillTop, fillBottom))
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Endpoint dot
            drawCircle(
                color = lineColor,
                radius = 4.5.dp.toPx(),
                center = coords.last()
            )
            drawCircle(
                color = Color.White,
                radius = 2.dp.toPx(),
                center = coords.last()
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            points.forEach { pt ->
                Text(
                    text = pt.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translate by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_offset"
    )
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlight = MaterialTheme.colorScheme.surfaceContainerHighest
    val brush = Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(translate - 400f, 0f),
        end = Offset(translate, 200f)
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(brush)
    )
}

@Composable
fun LoadingTokenListSkeleton(count: Int = 4) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        repeat(count) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    ShimmerBox(modifier = Modifier.size(44.dp), cornerRadius = 12.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        ShimmerBox(modifier = Modifier.fillMaxWidth(0.55f).height(16.dp), cornerRadius = 6.dp)
                        Spacer(Modifier.height(8.dp))
                        ShimmerBox(modifier = Modifier.fillMaxWidth(0.38f).height(12.dp), cornerRadius = 6.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        ShimmerBox(modifier = Modifier.width(68.dp).height(16.dp), cornerRadius = 6.dp)
                        Spacer(Modifier.height(8.dp))
                        ShimmerBox(modifier = Modifier.width(44.dp).height(12.dp), cornerRadius = 6.dp)
                    }
                }
            }
        }
    }
}

@Composable
fun PlainErrorCard(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sc = LocalStatusColors.current
    Surface(
        color = sc.failedContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = sc.failed,
                modifier = Modifier.size(32.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = sc.onFailedContainer,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = sc.onFailedContainer.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Button(onClick = onAction) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(actionLabel)
            }
        }
    }
}

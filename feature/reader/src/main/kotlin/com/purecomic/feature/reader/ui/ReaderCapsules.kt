package com.purecomic.feature.reader.ui

import android.content.Context
import android.os.BatteryManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
internal fun AutoReadControlCapsule(
    speed: Int,
    onAdjustSpeed: (Int) -> Unit,
    onPause: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ReaderPalette.CapsuleBg,
        border = BorderStroke(0.5.dp, ReaderPalette.BrandDark.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 2.dp, end = 4.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(ReaderPalette.BrandDark),
            )
            Icon(
                imageVector = Icons.Outlined.Remove,
                contentDescription = "减速",
                tint = ReaderPalette.HudTextPrimary,
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable { onAdjustSpeed(-1) }
                    .padding(2.dp),
            )
            Text(
                text = "自动 ${speed}x",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.SemiBold,
                ),
                color = ReaderPalette.BrandDark,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = "加速",
                tint = ReaderPalette.HudTextPrimary,
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable { onAdjustSpeed(1) }
                    .padding(2.dp),
            )
            Box(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(ReaderPalette.BrandSoftDark)
                    .clickable(onClick = onPause)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "暂停",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ReaderPalette.BrandDark,
                )
            }
        }
    }
}

@Composable
internal fun ReaderStatusCapsule(
    chapterTitle: String,
    pageIndex: Int,
    pageCount: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var clockText by remember { mutableStateOf(currentTimeFormatted()) }
    var batteryPct by remember { mutableIntStateOf(readBatteryPercent(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = currentTimeFormatted()
            batteryPct = readBatteryPercent(context)
            delay(30_000L)
        }
    }

    val batterySuffix = if (batteryPct in 0..100) " · $batteryPct%" else ""
    val shortTitle = chapterTitle.take(12)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = ReaderPalette.CapsuleBg,
        border = BorderStroke(0.5.dp, ReaderPalette.CapsuleBorder),
    ) {
        Text(
            text = "$shortTitle · ${pageIndex + 1}/$pageCount · $clockText$batterySuffix",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = ReaderPalette.HudTextPrimary.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

private fun currentTimeFormatted(): String =
    runCatching { LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) }.getOrDefault("")

private fun readBatteryPercent(context: Context): Int = runCatching {
    val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
}.getOrDefault(-1)

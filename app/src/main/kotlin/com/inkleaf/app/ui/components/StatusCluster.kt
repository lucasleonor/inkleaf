package com.inkleaf.app.ui.components

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Date

/**
 * Replaces the (now superfluous) Top-Title the Top-Level-Tabs: compact
 * vertical Block  -  **Time top, Battery bottom**. Compact held
 * (≤ 50 dp), so it not higher as the remaining Top-Elements (Search) is.
 * Before came this Info out the System-Status, the in Fullscreen hidden are.
 */
@Composable
fun StatusCluster(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var time by remember { mutableStateOf(currentTime(ctx)) }
    var battery by remember { mutableIntStateOf(batteryPercent(ctx)) }

    // Every update  -  on E-Ink suffices the, no BroadcastReceiver-Life necessary.
    LaunchedEffect(Unit) {
        while (true) {
            time = currentTime(ctx)
            battery = batteryPercent(ctx)
            delay(30_000)
        }
    }

    // ~25% larger as the Material-Label-Styles for better E-Ink-Readability (Weight comes
    // out the SemiBold-EinkTypography).
    val timeStyle = MaterialTheme.typography.labelMedium.let {
        it.copy(fontSize = it.fontSize * 1.25f, lineHeight = it.lineHeight * 1.25f)
    }
    val batteryStyle = MaterialTheme.typography.labelSmall.let {
        it.copy(fontSize = it.fontSize * 1.25f, lineHeight = it.lineHeight * 1.25f)
    }
    Column(
        modifier = modifier.heightIn(max = 50.dp),
        verticalArrangement = Arrangement.Center,
        // Time centered over the Battery-Percentage → symmetric Block.
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(time, style = timeStyle, maxLines = 1)
        Text("$battery %", style = batteryStyle, maxLines = 1)
    }
}

private fun currentTime(ctx: Context): String =
    DateFormat.getTimeFormat(ctx).format(Date())

private fun batteryPercent(ctx: Context): Int {
    val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    return if (level >= 0 && scale > 0) level * 100 / scale else 0
}

package com.inkleaf.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkleaf.ui.theme.EinkTokens
import com.inkleaf.ui.theme.LocalDesignTokens

/** A Tab the Bottom-Menubar. */
data class BottomNavItem(
    val icon: ImageVector,
    val label: String,
    /** true = small dirty dot on the icon (e.g. update available). */
    val badge: Boolean = false,
)

/**
 * Onyx-Look Bottom-Menubar: same wide Items, Icon over Label.
 * Active Item gets a short black Accent-Bar over the Icon
 * and a bold Label. Flat, no Material-Indicator-Pill, no Animation.
 */
@Composable
fun EinkBottomBar(
    items: List<BottomNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Smaller visible Rand to Screen (not aligned), all rounded
    // black Frame  -  floating Menubar.
    val barShape = RoundedCornerShape(14.dp)
    Box(modifier.fillMaxWidth().padding(start = 5.dp, end = 5.dp, top = 1.dp, bottom = 6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(barShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(EinkTokens.strongBorder, MaterialTheme.colorScheme.outline, barShape)
                // Padding reduces, so the Bar despite larger Icons/Labels same high remains.
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEachIndexed { index, item ->
                NavCell(
                    item = item,
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavCell(
    item: BottomNavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Active-Accent comes out the Skin-Tokens: mono = Schwarz/Knows (how so), Kaleido/LCD = Accent.
    // The Mechanism (Bar, no Material-Indicator, no Animation) remains over all Classes same.
    val accent = LocalDesignTokens.current.accent
    val tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Accent-Bar over the active Item
        Box(
            Modifier
                .padding(bottom = 4.dp)
                .height(3.dp)
                .width(24.dp)
                .then(
                    if (selected) {
                        Modifier.background(
                            accent,
                            RoundedCornerShape(2.dp),
                        )
                    } else {
                        Modifier
                    },
                ),
        )
        Box {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                modifier = Modifier.size(EinkTokens.navIcon),
                tint = tint,
            )
            if (item.badge) {
                BadgeDot(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.label,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            // Also unselected mind. Medium  -  on E-Ink are thin Fonts heavy readable.
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint,
        )
    }
}

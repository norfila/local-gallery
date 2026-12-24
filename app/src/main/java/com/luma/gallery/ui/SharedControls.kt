package com.luma.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Small text that may shrink to fit its place, down to 9 dp however large the system text is. */
@Composable
internal fun shrinkingText(): TextAutoSize = TextAutoSize.StepBased(minFontSize = minOf(with(LocalDensity.current) { 9.dp.toSp() }.value, 12f).sp, maxFontSize = 12.sp, stepSize = .25.sp)

/** One option of a [SegmentedChoice], where there is room with an icon. */
internal class Segment<T>(val value: T, val label: String, val icon: ImageVector?, val tag: String)

/** A few options side by side in one rounded bar, one of them chosen. With [shrink], large system text gets smaller instead of losing its end. */
@Composable
internal fun <T> SegmentedChoice(segments: List<Segment<T>>, chosen: T, onChoose: (T) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shrink: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(CircleShape).background(colors.outlineVariant.copy(alpha = .45f)).padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        segments.forEach { segment ->
            val selected = segment.value == chosen
            val color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            Row(Modifier.weight(1f).clip(CircleShape).background(if (selected) colors.primaryContainer else Color.Transparent)
                .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = { onChoose(segment.value) })
                .testTag(segment.tag).heightIn(min = 40.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                if (segment.icon != null) Icon(segment.icon, null, Modifier.size(16.dp), tint = color)
                Text(segment.label, color = color, style = MaterialTheme.typography.bodySmall, fontSize = 12.sp, maxLines = 1,
                    autoSize = if (shrink) shrinkingText() else null)
            }
        }
    }
}

/** The round mark of a folder that can be ticked: a check when it is, a plus when a tap would add it. */
@Composable
internal fun TickMark(ticked: Boolean, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(size).clip(CircleShape)
        .then(if (ticked) Modifier.background(colors.primary) else Modifier.background(colors.surface).border(2.dp, colors.outline, CircleShape)),
        contentAlignment = Alignment.Center) {
        if (ticked) Icon(Icons.Outlined.Check, null, Modifier.size(size * .64f), tint = colors.onPrimary)
        else Icon(Icons.Outlined.Add, null, Modifier.size(size * .57f), tint = colors.onSurfaceVariant)
    }
}

/** The one button at the bottom of a page, across its width. */
@Composable
internal fun FooterButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, labelModifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Button(onClick = onClick, modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).heightIn(min = 46.dp), enabled = enabled, shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)) {
        Text(label, labelModifier, textAlign = TextAlign.Center)
    }
}

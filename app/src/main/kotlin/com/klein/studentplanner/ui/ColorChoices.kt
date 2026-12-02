package com.klein.studentplanner.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.klein.studentplanner.R
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.presentation.PickerColor
import com.klein.studentplanner.presentation.standardColors

private val colorLabels = listOf(
    R.string.color_white, R.string.color_mint, R.string.color_blue, R.string.color_amber, R.string.color_pink,
)

@Composable
internal fun ColorChoices(
    standardColor: AssignmentColor,
    customColor: PickerColor?,
    usesCustomColor: Boolean,
    onStandardColor: (AssignmentColor) -> Unit,
    onCustomColor: () -> Unit,
    onOpenPicker: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.editor_color), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            standardColors.forEachIndexed { index, color ->
                StandardColorSquare(
                    color = color,
                    isSelected = !usesCustomColor && color == standardColor,
                    label = stringResource(colorLabels[index]),
                    onClick = { onStandardColor(color) },
                )
            }
            CustomColorSquare(customColor, usesCustomColor, onCustomColor, onOpenPicker)
        }
        Text(
            stringResource(R.string.color_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StandardColorSquare(color: AssignmentColor, isSelected: Boolean, label: String, onClick: () -> Unit) {
    val swatch = Color(color.toArgb())
    ColorSquare(
        brush = SolidColor(swatch), selectedColor = swatch.takeIf { isSelected },
        modifier = Modifier.testTag("color-${color.toHex()}").selectable(isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
    )
}

@Composable
private fun CustomColorSquare(color: PickerColor?, isSelected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val assignmentColor = color?.let { AssignmentColor(it.toRgb()) }
    val swatch = assignmentColor?.let { Color(it.toArgb()) }
    val label = if (assignmentColor == null) stringResource(R.string.color_custom)
    else stringResource(R.string.color_custom_value, assignmentColor.toHex())
    val editLabel = stringResource(R.string.color_edit)
    ColorSquare(
        brush = if (swatch == null) Brush.horizontalGradient(hueStops(1f)) else SolidColor(swatch),
        selectedColor = swatch.takeIf { isSelected },
        modifier = Modifier.testTag("color-custom")
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClickLabel = editLabel, onLongClick = onLongClick)
            .semantics { contentDescription = label; selected = isSelected },
    )
}

@Composable
private fun ColorSquare(brush: Brush, selectedColor: Color?, modifier: Modifier) {
    Box(modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(36.dp)) {
            drawRect(brush)
            val border = 1.5.dp.toPx()
            drawRect(Color.Black, Offset(border / 2, border / 2), Size(size.width - border, size.height - border), style = Stroke(border))
            if (selectedColor != null) {
                // Black and white meet at this relative luminance in the contrast ratio.
                val ink = if (selectedColor.luminance() > .179f) Color.Black else Color.White
                val middle = Offset(size.width * .44f, size.height * .63f)
                drawLine(ink, Offset(size.width * .27f, size.height * .47f), middle, 2.5.dp.toPx(), StrokeCap.Round)
                drawLine(ink, middle, Offset(size.width * .72f, size.height * .35f), 2.5.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Preview(name = "Стандартные и свои цвета", widthDp = 320, showBackground = true)
@Composable
private fun ColorChoicesPreview() = PlannerTheme {
    ColorChoices(standardColors[2], PickerColor(315f, .8f, .7f), false, {}, {}, {})
}

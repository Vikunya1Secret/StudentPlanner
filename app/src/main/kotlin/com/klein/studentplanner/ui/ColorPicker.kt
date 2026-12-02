package com.klein.studentplanner.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.klein.studentplanner.R
import com.klein.studentplanner.presentation.PickerColor
import kotlin.math.roundToInt

private fun PickerColor.asColor(): Color = Color(toRgb() or 0xFF000000.toInt())

internal fun hueStops(brightness: Float): List<Color> = (0..6).map { PickerColor(it * 60f, 1f, brightness).asColor() }

/** Displays the supplied HSV value and emits every new value. The caller owns confirmation and state. */
@Composable
internal fun ColorPicker(color: PickerColor, onColorChange: (PickerColor) -> Unit, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Box(Modifier.fillMaxSize().testTag("color-picker").verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.color_custom), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorSample(color)
                    BrightnessControl(color.brightness) { onColorChange(color.copy(brightness = it)) }
                    ColorPalette(color, onColorChange, Modifier.align(Alignment.CenterHorizontally))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onCancel, modifier = Modifier.testTag("picker-cancel")) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(onClick = onConfirm, modifier = Modifier.testTag("picker-confirm")) {
                    Text(stringResource(R.string.action_confirm))
                }
            }
        }
    }
}

@Composable
private fun ColorSample(color: PickerColor) {
    val hex = "#" + color.toRgb().toString(16).padStart(6, '0').uppercase()
    val description = stringResource(R.string.color_sample, hex)
    val shape = RoundedCornerShape(12.dp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(52.dp).background(color.asColor(), shape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .semantics { contentDescription = description },
        )
        Text(hex, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("picker-hex"))
    }
}

@Composable
private fun BrightnessControl(brightness: Float, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.color_brightness), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.color_brightness_percent, (brightness * 100).roundToInt()))
        }
        val label = stringResource(R.string.color_brightness)
        Slider(
            value = brightness, onValueChange = onChange,
            modifier = Modifier.testTag("brightness").semantics { contentDescription = label },
        )
    }
}

@Composable
private fun ColorPalette(color: PickerColor, onColorChange: (PickerColor) -> Unit, modifier: Modifier) {
    val currentColor by rememberUpdatedState(color)
    val onChange by rememberUpdatedState(onColorChange)
    val label = stringResource(R.string.color_palette)
    val hues = remember(color.brightness) { hueStops(color.brightness) }
    val gray = Color(red = color.brightness, green = color.brightness, blue = color.brightness)
    Canvas(
        modifier.widthIn(max = 444.dp).fillMaxWidth().aspectRatio(1.48f)
            .padding(horizontal = 10.dp, vertical = 10.dp).testTag("palette")
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                fun choose(position: Offset) {
                    onChange(currentColor.at(position.x / size.width, position.y / size.height))
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    choose(down.position)
                    drag(down.id) { change ->
                        change.consume()
                        choose(change.position)
                    }
                }
            },
    ) {
        val corner = CornerRadius(8.dp.toPx())
        drawRoundRect(Brush.horizontalGradient(hues), cornerRadius = corner)
        drawRoundRect(Brush.verticalGradient(listOf(gray, gray.copy(alpha = 0f))), cornerRadius = corner)
        val location = Offset(color.hue / 360f * size.width, color.saturation * size.height)
        val radius = 9.dp.toPx()
        drawCircle(color.asColor(), radius, location)
        drawCircle(Color.Black, radius, location, style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, radius, location, style = Stroke(1.25.dp.toPx()))
    }
}

@Preview(name = "Палитра", widthDp = 390, heightDp = 640)
@Composable
private fun ColorPickerPreview() = PlannerTheme {
    var color by remember { mutableStateOf(PickerColor(195f, .66f, .75f)) }
    ColorPicker(color, { color = it }, {}, {})
}

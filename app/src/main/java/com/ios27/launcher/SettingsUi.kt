package com.ios27.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun GlassSlider(value: Float, onChange: (Float) -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(30.dp)
            .pointerInput(Unit) {
                detectTapGestures { onChange((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onChange((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
            .drawBehind {
                val h = 6.dp.toPx()
                val cy = size.height / 2f
                val pad = 11.dp.toPx()
                val trackW = size.width - 2 * pad
                drawRoundRect(Color.White.copy(.25f), Offset(pad, cy - h / 2), Size(trackW, h), CornerRadius(h / 2))
                drawRoundRect(Color.White.copy(.9f), Offset(pad, cy - h / 2), Size(trackW * value, h), CornerRadius(h / 2))
                drawCircle(Color.White, 11.dp.toPx(), Offset(pad + trackW * value, cy))
            }
    )
}

@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass(24.dp, .12f).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
fun ToggleRow(label: String, pref: BoolPref) {
    val on = pref.value
    Row(
        Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures { pref.value = !pref.value } },
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 15.sp)
        Box(
            Modifier.size(width = 48.dp, height = 28.dp).clip(CircleShape)
                .background(if (on) Color(0xFF34C759) else Color.White.copy(.25f)).padding(3.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
fun SliderPrefRow(label: String, pref: FloatPref, min: Float = 0f, max: Float = 1f, speed: Boolean = false) {
    val norm = ((pref.value - min) / (max - min)).coerceIn(0f, 1f)
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White, fontSize = 15.sp)
            val shown = if (speed) "${(pref.value * 10).roundToInt() / 10f}x" else "${(norm * 100).roundToInt()}%"
            Text(shown, color = Color.White.copy(.7f), fontSize = 13.sp)
        }
        GlassSlider(norm) { n -> pref.value = min + (max - min) * n }
    }
}

@Composable
fun ChoiceRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Color.White, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, o ->
                val on = i == selected
                Text(
                    o, color = if (on) Color.Black else Color.White, fontSize = 13.sp,
                    fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(CircleShape)
                        .background(if (on) Color.White.copy(.92f) else Color.White.copy(.16f))
                        .pointerInput(i) { detectTapGestures { onSelect(i) } }
                        .padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
fun TextPrefRow(label: String, hint: String, pref: StrPref) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Color.White, fontSize = 15.sp)
        Box(Modifier.fillMaxWidth().glass(14.dp, .14f).padding(horizontal = 14.dp, vertical = 11.dp)) {
            if (pref.value.isEmpty()) Text(hint, color = Color.White.copy(.5f), fontSize = 15.sp)
            BasicTextField(
                value = pref.value, onValueChange = { pref.value = it.take(40) }, singleLine = true,
                cursorBrush = SolidColor(Color.White),
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ButtonRow(label: String, onClick: () -> Unit) {
    Text(
        label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().glass(16.dp, .16f)
            .pointerInput(Unit) { detectTapGestures { onClick() } }
            .padding(vertical = 12.dp)
    )
}

@Composable
fun SettingsScreen(
    st: Settings, onClose: () -> Unit, onPickWallpaper: () -> Unit,
    onResetWallpaper: () -> Unit, onResetLayout: () -> Unit,
    onSetDefault: () -> Unit,
    onAddWidget: () -> Unit, onResetWidgets: () -> Unit
) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        FrostedBackdrop(Modifier.fillMaxSize(), 0.55f)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Settings", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                GlassPill("Done") { onClose() }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SectionCard("LIQUID GLASS") {
                    ChoiceRow("Graphics level", listOf("Auto", "Low", "Medium", "High"), st.glassLevel.value) {
                        st.glassLevel.value = it
                    }
                    Text(
                        "Low = performance: frosted picture, no motion effects.\n" +
                            "Medium = balanced: liquid lens that flows while you swipe, depth and light.\n" +
                            "High = visuals: stronger edge refraction, colour-split rim and sheen (still no live GPU blur).",
                        color = Color.White.copy(.6f), fontSize = 12.sp
                    )
                    SliderPrefRow("Liquid lens (Medium / High)", st.lens)
                    SliderPrefRow("Transparency", st.transparency)
                    SliderPrefRow("Blur", st.blur)
                    SliderPrefRow("Depth", st.depth)
                    SliderPrefRow("Edge light", st.edgeLight)
                    ChoiceRow("Glass tint", listOf("Dark", "Light"), if (st.tintDark.value) 0 else 1) {
                        st.tintDark.value = it == 0
                    }
                    ToggleRow("Dock glass follows the swipe", st.dockFlow)
                    Text(
                        "Off (default): the dock and search pill stay calm while the pages move.",
                        color = Color.White.copy(.6f), fontSize = 12.sp
                    )
                }
                SectionCard("APP OPEN / CLOSE ANIMATION") {
                    ChoiceRow("Style", listOf("Zoom from icon", "Smooth fade-zoom"), st.openStyle.value) {
                        st.openStyle.value = it
                    }
                    SliderPrefRow("Open speed", st.openSpeed, 0.5f, 2f, speed = true)
                    SliderPrefRow("Close speed", st.closeSpeed, 0.5f, 2f, speed = true)
                    Text(
                        "Works with every graphics level. Smooth fade-zoom follows your speed exactly. Zoom from icon uses Android's own window animation, so its speed also follows Android's animation scale. Close speed sets how fast the home screen zooms back. Animations = Off (Performance) turns everything off.",
                        color = Color.White.copy(.6f), fontSize = 12.sp
                    )
                }
                SectionCard("HOME SCREEN") {
                    ChoiceRow("Icon style", listOf("Glass", "Original"), if (st.iconGlass.value) 0 else 1) {
                        st.iconGlass.value = it == 0
                    }
                    SliderPrefRow("Icon size", st.iconSize, 48f, 68f)
                    ToggleRow("Show app names", st.labels)
                    ToggleRow("Search pill", st.showSearch)
                    ToggleRow("Assistant button", st.showAi)
                }
                SectionCard("WIDGETS") {
                    ButtonRow("Add widget (Comet or from your apps)", onAddWidget)
                    ButtonRow("Reset widgets to default", onResetWidgets)
                    Text(
                        "Widgets can go anywhere: long-press an empty spot > Edit, then drag to move, corner to resize.",
                        color = Color.White.copy(.6f), fontSize = 12.sp
                    )
                    ChoiceRow("Temperature", listOf("\u00B0C", "\u00B0F"), if (st.tempF.value) 1 else 0) {
                        st.tempF.value = it == 1
                    }
                    TextPrefRow("Weather city", "Auto (from your connection)", st.weatherCity)
                }
                SectionCard("WALLPAPER") {
                    ButtonRow("Choose photo", onPickWallpaper)
                    ButtonRow("Reset to default", onResetWallpaper)
                    SliderPrefRow("Wallpaper blur", st.wallBlur)
                    SliderPrefRow("Dim", st.dim, 0f, 0.6f)
                    Text(
                        "The wallpaper also blurs by itself when you open the App Library or Search.",
                        color = Color.White.copy(.6f), fontSize = 12.sp
                    )
                }
                SectionCard("PERFORMANCE") {
                    ChoiceRow("Animations", listOf("Off", "Reduced", "Full"), st.animations.value) {
                        st.animations.value = it
                    }
                    Text(
                        "For slow phones: Low graphics + Reduced animations. Glass never uses live GPU blur.",
                        color = Color.White.copy(.6f), fontSize = 12.sp
                    )
                }
                SectionCard("LAYOUT") {
                    ButtonRow("Reset home layout", onResetLayout)
                }
                SectionCard("DEFAULT LAUNCHER") {
                    ButtonRow("Set Glass Launcher as default", onSetDefault)
                    Text(
                        "Use this button (not \"Just once\") so Android keeps Glass Launcher as your home app.",
                        color = Color.White.copy(.6f), fontSize = 12.sp
                    )
                }
            }
        }
    }
}

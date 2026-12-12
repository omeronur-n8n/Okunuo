package com.omer.okunuo.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF06070C)
val Ink = Color(0xFFF4F5FA)
val InkSoft = Color(0xFFA9ACBD)
val InkFaint = Color(0xFF6E7186)
val Danger = Color(0xFFFF7A8A)

/** Sürekli dönen renk tonu (0–360). Tema, logo ve vurgu renkleri bundan türer. */
val LocalHue = compositionLocalOf<State<Float>> { mutableStateOf(250f) }

fun hueColor(h: Float, s: Float = 0.62f, v: Float = 1f): Color = Color.hsv(((h % 360f) + 360f) % 360f, s, v)

@Composable
fun accent(offset: Float = 0f): Color = hueColor(LocalHue.current.value + offset)

@Composable
fun OkunuoTheme(content: @Composable () -> Unit) {
    val t = rememberInfiniteTransition(label = "hue")
    // 48 saniyede tam tur: göz yormadan, fark edilir biçimde değişir.
    val hue = t.animateFloat(0f, 360f, infiniteRepeatable(tween(48_000, easing = LinearEasing), RepeatMode.Restart), label = "h")
    val scheme = darkColorScheme(
        primary = Color(0xFF9D8CFF),
        background = Bg,
        surface = Color(0xFF12131C),
        onSurface = Ink,
        onBackground = Ink,
    )
    CompositionLocalProvider(LocalHue provides hue) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Renkleri yavaşça kayan, koyu, ışık lekeli arka plan. */
@Composable
fun GlassBackground(content: @Composable BoxScope.() -> Unit) {
    val hue = LocalHue.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .drawBehind {
                val h = hue.value
                val w = size.width
                val ht = size.height
                fun blob(c: Color, x: Float, y: Float, r: Float) = drawCircle(
                    Brush.radialGradient(listOf(c.copy(alpha = 0.34f), Color.Transparent), Offset(x, y), r),
                    r, Offset(x, y)
                )
                val a = Math.toRadians(h.toDouble())
                blob(hueColor(h, 0.7f, 0.9f), w * (0.2f + 0.12f * kotlin.math.cos(a).toFloat()), ht * 0.12f, w * 0.85f)
                blob(hueColor(h + 120f, 0.7f, 0.85f), w * (0.95f - 0.1f * kotlin.math.sin(a).toFloat()), ht * 0.48f, w * 0.75f)
                blob(hueColor(h + 220f, 0.6f, 0.8f), w * 0.3f, ht * (0.92f + 0.04f * kotlin.math.sin(a).toFloat()), w * 0.8f)
            },
        content = content
    )
}

/** Cam efekti: yarı saydam dolgu + ince ışıklı kenar. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(22.dp), strength: Float = 1f): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.10f * strength), Color.White.copy(alpha = 0.045f * strength))
        )
    )
    .border(
        1.dp,
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))),
        shape
    )

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var m = modifier.glass(RoundedCornerShape(corner))
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(16.dp), content = content)
}

/** Okunuo logosu: renkleri sürekli dönen gradyanlı "O". */
@Composable
fun OkunuoLogo(size: Dp) {
    val hue = LocalHue.current.value
    val colors = listOf(0f, 70f, 150f, 230f, 300f, 360f).map { hueColor(hue + it, 0.65f, 1f) }
    Canvas(Modifier.size(size).rotate(hue)) {
        val stroke = this.size.minDimension * 0.2f
        val w = this.size.width * 0.78f
        val h = this.size.height
        drawOval(
            brush = Brush.sweepGradient(colors, center),
            topLeft = Offset((this.size.width - w) / 2 + stroke / 2, stroke / 2),
            size = Size(w - stroke, h - stroke),
            style = Stroke(stroke)
        )
    }
}

/** Gradyan renkli başlık yazısı. */
@Composable
fun GradientTitle(text: String, fontSize: TextUnit = 26.sp) {
    val hue = LocalHue.current.value
    Text(
        text,
        style = TextStyle(
            brush = Brush.linearGradient(listOf(hueColor(hue, 0.45f), hueColor(hue + 80f, 0.45f), hueColor(hue + 160f, 0.45f))),
            fontSize = fontSize,
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.5).sp
        )
    )
}

/** Küçük cam hap (kategori çipi vb). */
@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val a = accent()
    Text(
        text,
        color = if (selected) Bg else Ink,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (selected) Modifier.background(Brush.linearGradient(listOf(a, hueColor(LocalHue.current.value + 60f))))
                else Modifier.glass(RoundedCornerShape(50))
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val h = LocalHue.current.value
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (enabled) Brush.linearGradient(listOf(hueColor(h), hueColor(h + 70f)))
                else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.1f), Color.White.copy(alpha = 0.1f)))
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Text(text, color = if (enabled) Bg else InkFaint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = InkFaint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, modifier = modifier)
}

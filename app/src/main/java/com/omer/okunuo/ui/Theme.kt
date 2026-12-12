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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.setValue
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

/**
 * Renk paleti: [hues] durakları arasında yavaşça gidip gelinir (tam tur yok, sarı/yeşil gibi
 * koyu camda bulanık duran tonlar paletlere hiç alınmadı).
 */
enum class Palette(
    val title: String,
    val hues: List<Float>,
    val accentSat: Float,
    val bgSat: Float,
    val animated: Boolean = true,
) {
    AURORA("Aurora", listOf(262f, 236f, 192f, 318f), 0.58f, 0.62f),
    SUNSET("Gün batımı", listOf(332f, 352f, 12f, 285f), 0.55f, 0.6f),
    OCEAN("Okyanus", listOf(222f, 200f, 178f, 208f), 0.5f, 0.6f),
    NIGHT("Gece", listOf(245f), 0.42f, 0.35f, animated = false);
}

/** Paletteki konum (0–1, döngüsel). Tema, logo ve vurgu renkleri bundan türer. */
val LocalPhase = compositionLocalOf<State<Float>> { mutableStateOf(0f) }
val LocalPalette = compositionLocalOf { Palette.AURORA }
val LocalSetPalette = compositionLocalOf<(Palette) -> Unit> { {} }

fun hueColor(h: Float, s: Float = 0.62f, v: Float = 1f): Color = Color.hsv(((h % 360f) + 360f) % 360f, s, v)

/** Paletin [phase] konumundaki tonu; duraklar arası en kısa yoldan, yumuşak geçişle. */
fun Palette.hueAt(phase: Float): Float {
    if (hues.size == 1) return hues[0]
    val p = ((phase % 1f) + 1f) % 1f * hues.size
    val i = p.toInt() % hues.size
    val a = hues[i]
    val b = hues[(i + 1) % hues.size]
    var d = b - a
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    val f = p - p.toInt()
    val smooth = f * f * (3 - 2 * f)
    return a + d * smooth
}

/** Paletten renk: [shift] paletteki ileri konum (0–1). */
@Composable
fun tone(shift: Float = 0f, s: Float? = null, v: Float = 1f): Color {
    val pal = LocalPalette.current
    return hueColor(pal.hueAt(LocalPhase.current.value + shift), s ?: pal.accentSat, v)
}

@Composable
fun accent(offset: Float = 0f): Color = tone(offset)

@Composable
fun OkunuoTheme(content: @Composable () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = androidx.compose.runtime.remember { ctx.getSharedPreferences("okunuo", android.content.Context.MODE_PRIVATE) }
    var palette by androidx.compose.runtime.remember {
        mutableStateOf(runCatching { Palette.valueOf(prefs.getString("palette", "AURORA")!!) }.getOrDefault(Palette.AURORA))
    }
    val t = rememberInfiniteTransition(label = "phase")
    // Paletin tamamı 2,5 dakikada bir dolaşılır: fark edilir ama dikkat dağıtmaz.
    val phase = t.animateFloat(0f, 1f, infiniteRepeatable(tween(150_000, easing = LinearEasing), RepeatMode.Restart), label = "p")
    val still = androidx.compose.runtime.remember { mutableStateOf(0f) }
    val scheme = darkColorScheme(
        primary = hueColor(palette.hues[0], palette.accentSat),
        background = Bg,
        surface = Color(0xFF12131C),
        onSurface = Ink,
        onBackground = Ink,
    )
    CompositionLocalProvider(
        LocalPhase provides (if (palette.animated) phase else still),
        LocalPalette provides palette,
        LocalSetPalette provides { p: Palette ->
            palette = p
            prefs.edit().putString("palette", p.name).apply()
        },
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/**
 * Renkleri yavaşça kayan, koyu, ışık lekeli arka plan. Lekeler birbirine yakın tonlardadır.
 * [calm]: okuma ekranı için lekeler çok daha sönük.
 */
@Composable
fun GlassBackground(calm: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val phase = LocalPhase.current
    val pal = LocalPalette.current
    val alpha = when {
        calm -> 0.12f
        pal == Palette.NIGHT -> 0.16f
        else -> 0.26f
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .drawBehind {
                val ph = phase.value
                val w = size.width
                val ht = size.height
                fun blob(h: Float, x: Float, y: Float, r: Float) = drawCircle(
                    Brush.radialGradient(
                        listOf(hueColor(h, pal.bgSat, 0.9f).copy(alpha = alpha), Color.Transparent), Offset(x, y), r
                    ),
                    r, Offset(x, y)
                )
                val h = pal.hueAt(ph)
                val a = ph * 2 * Math.PI
                // Yakın tonlar: ana ton ve ±35°
                blob(h, w * (0.22f + 0.1f * kotlin.math.cos(a).toFloat()), ht * 0.1f, w * 0.9f)
                blob(h + 35f, w * (0.95f - 0.08f * kotlin.math.sin(a).toFloat()), ht * 0.5f, w * 0.75f)
                blob(h - 35f, w * 0.28f, ht * (0.93f + 0.03f * kotlin.math.sin(a).toFloat()), w * 0.85f)
            },
        content = content
    )
}

/** Cam efekti: yarı saydam dolgu + ince ışıklı kenar. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(22.dp), strength: Float = 1f): Modifier = this
    .clip(shape)
    // Koyu taban: arkadaki renk ışığı yazının okunurluğunu düşürmesin
    .background(Color.Black.copy(alpha = 0.22f))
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
    val pal = LocalPalette.current
    val ph = LocalPhase.current.value
    // Halkanın çevresinde paletin tamamı; logo yavaşça döner.
    val colors = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { hueColor(pal.hueAt(ph + it), 0.68f, 1f) }
    Canvas(Modifier.size(size).rotate(ph * 720f)) {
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
    val c = listOf(tone(0f, 0.42f), tone(0.2f, 0.42f), tone(0.4f, 0.42f))
    Text(
        text,
        style = TextStyle(
            brush = Brush.linearGradient(c),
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
                if (selected) Modifier.background(Brush.linearGradient(listOf(a, tone(0.15f))))
                else Modifier.glass(RoundedCornerShape(50))
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val c1 = tone(0f)
    val c2 = tone(0.18f)
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (enabled) Brush.linearGradient(listOf(c1, c2))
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

/** Tema seçici: paletin küçük önizlemesiyle. */
@Composable
fun ThemePicker() {
    val current = LocalPalette.current
    val set = LocalSetPalette.current
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        Palette.entries.forEach { p ->
            val sel = p == current
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .then(
                        if (sel) Modifier.border(1.5.dp, hueColor(p.hues[0], p.accentSat), RoundedCornerShape(16.dp))
                        else Modifier
                    )
                    .glass(RoundedCornerShape(16.dp))
                    .clickable { set(p) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(
                            if (p.hues.size == 1) Brush.linearGradient(listOf(hueColor(p.hues[0], p.accentSat), hueColor(p.hues[0], p.accentSat, 0.55f)))
                            else Brush.sweepGradient(p.hues.map { hueColor(it, p.accentSat) } + hueColor(p.hues[0], p.accentSat))
                        )
                )
                Text(
                    p.title, color = if (sel) Ink else InkSoft, fontSize = 12.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 6.dp), maxLines = 1
                )
            }
        }
    }
}

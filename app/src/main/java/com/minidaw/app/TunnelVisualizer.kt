package com.minidaw.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

/**
 * TUNNEL («The Rabbit Hole TEST V 1.1»): эллиптический перспективный туннель на Compose Canvas, собственная реализация.
 * Питается спектром выбранного в TEL источника (MST / дорожка / Follow Sel): bass, mid, treb и их сглаженные значения (_att).
 * Шлейф: кольцевой буфер из LAYERS состояний кадра, каждое старое состояние рисуется с меньшей прозрачностью, сдвигом масштаба и угла.
 * Память: все массивы и Path создаются один раз, в onDraw нет выделений (Color - value class, Stroke берутся из кэша).
 */
class TunnelState {
    companion object { const val LAYERS = 14; const val RINGS = 14; const val SEG = 44; const val RAYS = 14 }
    // мгновенные и сглаженные энергии 0..1
    var bass = 0f; var mid = 0f; var treb = 0f; var bassAtt = 0f; var midAtt = 0f; var trebAtt = 0f
    private var t = 0f; private var rot = 0f; private var zoom = 1f; private var phase = 0f; private var prevBass = 0f; private var lastNs = 0L
    // кольцевой буфер состояний кадров
    val lRot = FloatArray(LAYERS); val lZoom = FloatArray(LAYERS); val lCx = FloatArray(LAYERS); val lCy = FloatArray(LAYERS)
    val lBass = FloatArray(LAYERS); val lTreb = FloatArray(LAYERS); val lPhase = FloatArray(LAYERS); val lT = FloatArray(LAYERS)
    var head = 0
    val path = Path()
    val strokes = Array(4) { Stroke(width = 1.2f + it * 1.3f) }
    val cosT = FloatArray(SEG + 1) { cos(2.0 * PI * it / SEG).toFloat() }; val sinT = FloatArray(SEG + 1) { sin(2.0 * PI * it / SEG).toFloat() }

    private fun band(spec: FloatArray, nb: Int, a: Int, b: Int): Float {   // средний уровень в дБ -> 0..1 (-70..-5 дБ)
        var s = 0f; val lo = a.coerceIn(0, nb - 1); val hi = b.coerceIn(lo + 1, nb); for (i in lo until hi) s += spec[i]
        return ((s / (hi - lo) + 70f) / 65f).coerceIn(0f, 1f)
    }
    /** Шаг анимации по свежему спектру (spec - первые NB значений в дБ, шкала 20 Гц..20 кГц логарифмическая). */
    fun step(spec: FloatArray, nb: Int, nowNs: Long) {
        val dt = if (lastNs == 0L) 0.033f else ((nowNs - lastNs) / 1e9f).coerceIn(0.005f, 0.1f); lastNs = nowNs
        fun idx(hz: Float) = (ln(hz / 20f) / ln(1000f) * nb).toInt()
        bass = band(spec, nb, idx(25f), idx(250f)); mid = band(spec, nb, idx(250f), idx(4000f)); treb = band(spec, nb, idx(4000f), idx(16000f))
        val k = 1f - exp(-dt * 6f)
        bassAtt += (bass - bassAtt) * k; midAtt += (mid - midAtt) * k; trebAtt += (treb - trebAtt) * k
        t += dt
        val hit = max(0f, bass - max(0.35f, prevBass * 0.9f + 0.1f)); prevBass = bass            // удар баса: резкий рост относительно недавнего уровня
        zoom += ((1f + 0.35f * bassAtt + hit * 1.4f) - zoom) * (1f - exp(-dt * 14f))              // пульсация масштаба от баса
        rot += dt * (0.25f + 0.9f * midAtt + 0.5f * hit) * (if (sin(t * 0.13f) > 0f) 1f else -1f)  // вращение; направление меняется медленно
        phase = (phase + dt * (0.18f + 0.9f * bassAtt + 0.4f * trebAtt)) % 1f                       // полёт вглубь
        head = (head + 1) % LAYERS
        lRot[head] = rot; lZoom[head] = zoom; lBass[head] = bassAtt; lTreb[head] = trebAtt; lPhase[head] = phase; lT[head] = t
        lCx[head] = sin(t * 0.7f) * (0.10f + 0.16f * midAtt) + sin(t * 1.9f + bass) * 0.04f           // Лиссажу-смещение центра
        lCy[head] = cos(t * 0.9f) * (0.07f + 0.12f * bassAtt) + sin(t * 2.3f) * 0.03f
    }
}

private fun mixC(a: Color, b: Color, f: Float, alpha: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, alpha)
private val NEON_P1 = Color(0xFFFF00FF); private val NEON_P2 = Color(0xFFD500F9); private val NEON_G1 = Color(0xFF00FF66); private val NEON_G2 = Color(0xFF39FF14)

private fun DrawScope.drawTunnel(s: TunnelState) {
    val w = size.width; val h = size.height; val L = TunnelState.LAYERS; val R = TunnelState.RINGS; val S = TunnelState.SEG
    drawRect(Color(0xFF020006))
    val base = min(w, h) * 0.5f; val ecc = 0.62f
    for (age in L - 1 downTo 0) {          // старые слои первыми, новые поверх
        val li = (s.head - age + L * 4) % L
        if (s.lT[li] == 0f) continue
        val fade = (1f - age.toFloat() / L).pow(1.7f)
        val warp = 1f + age * 0.012f * (0.4f + s.bassAtt)         // след уезжает от центра: сдвиг масштаба
        val angOff = age * 0.035f * (0.3f + s.midAtt)              // и поворачивается
        val ringsHere = if (age == 0) R else R / 2
        val step = if (age == 0) 1 else 2
        val cx0 = w * (0.5f + s.lCx[li]); val cy0 = h * (0.5f + s.lCy[li])
        var k = 0
        while (k < R) {
            val z = ((k + s.lPhase[li]) / R)                       // 0 = далеко, 1 = рядом
            val rad = (z * z * 1.6f + 0.012f) * base * s.lZoom[li] * warp
            if (rad < 2f) { k += step; continue }
            val depthShift = (1f - z)
            val cx = cx0 + s.lCx[li] * w * 0.55f * depthShift * 2f; val cy = cy0 + s.lCy[li] * h * 0.55f * depthShift * 2f
            val a = s.lRot[li] + angOff + depthShift * 1.4f * (s.lBass[li] - 0.2f)
            val ca = cos(a); val sa = sin(a)
            val mixF = (0.5f + 0.5f * sin(z * 6f + s.lT[li] * 0.6f + (s.lTreb[li] - s.lBass[li]) * 3f)).coerceIn(0f, 1f)
            val pur = if (k and 1 == 0) NEON_P1 else NEON_P2; val grn = if (k and 1 == 0) NEON_G1 else NEON_G2
            val alpha = (fade * (0.18f + 0.8f * z) * (0.55f + 0.5f * s.lBass[li])).coerceIn(0f, 1f)
            s.path.reset()
            for (i in 0..S) {
                val ex = s.cosT[i] * rad; val ey = s.sinT[i] * rad * ecc
                val px = cx + ex * ca - ey * sa; val py = cy + ex * sa + ey * ca
                if (i == 0) s.path.moveTo(px, py) else s.path.lineTo(px, py)
            }
            drawPath(s.path, mixC(pur, grn, mixF, alpha), style = s.strokes[if (age == 0) (1 + (z * 2.4f).toInt()).coerceAtMost(3) else 0])
            k += step
        }
        if (age == 0 || age % 4 == 0) {            // радиальные лучи: от дальнего кольца к ближнему
            val a0 = s.lRot[li] + angOff; val zf = s.lPhase[li] / R; val zn = (R - 1 + s.lPhase[li]) / R
            val rf = (zf * zf * 1.6f + 0.012f) * base * s.lZoom[li] * warp; val rn = (zn * zn * 1.6f + 0.012f) * base * s.lZoom[li] * warp
            for (j in 0 until TunnelState.RAYS) {
                val th = a0 + j * (2f * PI.toFloat() / TunnelState.RAYS)
                val c = cos(th); val sn = sin(th)
                val col = mixC(NEON_P2, NEON_G2, ((j and 1) * 0.5f + s.lTreb[li] * 0.5f).coerceIn(0f, 1f), (fade * (0.25f + 0.4f * s.lTreb[li])).coerceIn(0f, 1f))
                drawLine(col, Offset(cx0 + c * rf, cy0 + sn * rf * ecc), Offset(cx0 + c * rn, cy0 + sn * rn * ecc), 1.4f)
            }
        }
    }
    drawCircle(mixC(NEON_P1, NEON_G1, s.trebAtt, 0.12f + 0.4f * s.bassAtt), base * (0.03f + 0.07f * s.bassAtt), Offset(w * (0.5f + s.lCx[s.head]), h * (0.5f + s.lCy[s.head])))   // свет в конце туннеля
}

@Composable
fun TunnelView(ui: UiState, modifier: Modifier) {
    val h = ui.hud; val st = remember { TunnelState() }
    LaunchedEffect(Unit) { snapshotFlow { ui.tick }.collect { st.step(h.spec, h.NB, System.nanoTime()) } }   // шаг анимации без рекомпозиции на каждый тик
    Box(modifier.background(Color.Black)) {
        Canvas(Modifier.fillMaxSize()) { ui.tick; drawTunnel(st) }
        Text("TUNNEL · The Rabbit Hole TEST V 1.1", color = HPal.dim, fontSize = 9.sp, modifier = Modifier.align(Alignment.BottomStart).padding(start = 3.dp))
    }
}

/** Полный экран поверх интерфейса: двойной тап / двойной клик, ✕ и Esc закрывают. Без Dialog, поэтому одинаково работает на Android и Desktop. */
@Composable
fun HudFullscreenOverlay(ui: UiState) {
    val h = ui.hud; if (!h.full) return
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(fr).focusable()
        .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) { h.full = false; true } else false }
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { h.full = false }) }) {
        HudFullContent(ui, Modifier.fillMaxSize())
        Btn("✕", false, Modifier.align(Alignment.TopEnd).padding(8.dp).width(44.dp).height(36.dp), Pal.red) { h.full = false }
    }
}

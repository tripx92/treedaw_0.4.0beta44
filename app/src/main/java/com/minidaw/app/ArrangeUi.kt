package com.minidaw.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private val ROW = 46.dp
private val LANE_H = 54.dp
private val RULER = 22.dp
private val HEAD_W = 96.dp
private val laneNames = listOf("Volume", "Pan", "Send A", "Send B", "Cutoff", "Master Vol", "Tempo", "Delay", "Send A Pre", "Send B Pre")
private val toolNames = listOf("Pointer", "Time Sel", "Knife", "Pencil", "Eraser")
private val cuePresets = listOf("Intro", "Build", "Drop", "Break", "Outro", "Verse", "Chorus")

@Composable
fun ArrangeView(ui: UiState) {
    val a = ui.arr; val hs = rememberScrollState(); val dens = LocalDensity.current; val wheelScope = rememberCoroutineScope()
    val vis = ui.visible().filter { !it.isGroup }
    Column(Modifier.fillMaxSize().background(Pal.bg)) {
        // ---- панель инструментов
        Row(Modifier.fillMaxWidth().height(34.dp).background(Pal.panel).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Btn("● REC", a.recording, Modifier.width(56.dp).height(26.dp), Pal.red) { ui.arrSetRecord(!a.recording) }
            Btn("ARR ▶", a.on, Modifier.width(54.dp).height(26.dp), Pal.green) { ui.arrSetOn(!a.on) }
            Btn("|◀", false, Modifier.width(30.dp).height(26.dp)) { ui.arrSeek(0f) }
            Chooser(toolNames, a.tool, { a.tool = it }, Modifier.width(84.dp).height(26.dp))
            Btn("⟋⟍ Fade", a.autoFade, Modifier.width(56.dp).height(26.dp), Pal.green) { a.autoFade = !a.autoFade }
            Btn("[▶", false, Modifier.width(34.dp).height(26.dp), Pal.red) { a.punchIn = ui.snapBeat(); if (a.punchOut <= a.punchIn) a.punchOut = a.punchIn + 16f; ui.arrPunchPush() }
            Btn("◀]", false, Modifier.width(34.dp).height(26.dp), Pal.red) { a.punchOut = max(ui.snapBeat(), a.punchIn + 0.25f); ui.arrPunchPush() }
            Btn("Punch", a.punchOn, Modifier.width(46.dp).height(26.dp), Pal.red) { a.punchOn = !a.punchOn; ui.arrPunchPush() }
            Btn("◀| Arr", ui.arrTakenMask != 0L, Modifier.width(58.dp).height(26.dp), Pal.orange) { ui.arrBackToArrangement() }
            Btn("−", false, Modifier.width(26.dp).height(26.dp)) { a.zoom = (a.zoom / 1.3f).coerceAtLeast(4f) }
            Btn("+", false, Modifier.width(26.dp).height(26.dp)) { a.zoom = (a.zoom * 1.3f).coerceAtMost(120f) }
            Chooser(listOf("Snap off", "1/4", "1/2", "1 beat", "1 bar"), when (a.snap) { 0f -> 0; 0.25f -> 1; 0.5f -> 2; 1f -> 3; else -> 4 }, { a.snap = floatArrayOf(0f, 0.25f, 0.5f, 1f, 4f)[it] }, Modifier.width(74.dp))
            Chooser(laneNames, a.laneParam, { a.laneParam = it }, Modifier.width(74.dp))
            Btn("Insert clip", false, Modifier.width(66.dp).height(26.dp)) {
                val t = ui.selectedTrack; if (t != null && ui.selScene >= 0 && !t.clips[ui.selScene].empty) ui.arrAddClip(t, ui.selScene, ui.snapBeat()) else ui.message = "Select a clip in SESSION first"
            }
            Btn("Copy", false, Modifier.width(40.dp).height(26.dp)) { ui.arrCopySel() }
            Btn("Paste", ui.clipClipboard != null, Modifier.width(42.dp).height(26.dp), Pal.green) { ui.arrPaste() }
            Btn("×4", false, Modifier.width(30.dp).height(26.dp), Pal.orange) { ui.arrRepeatSel(4) }
            Btn("×16", false, Modifier.width(34.dp).height(26.dp), Pal.orange) { ui.arrRepeatSel(16) }
            Btn("◀ Snap", false, Modifier.width(56.dp).height(26.dp)) { ui.arrNudgeSel(-1) }
            Btn("Snap ▶", false, Modifier.width(56.dp).height(26.dp)) { ui.arrNudgeSel(1) }
            Btn("Export range", false, Modifier.width(80.dp).height(26.dp), Pal.orange) { ui.dialog = "exportArr" }
            Btn("Bounce→Ses", false, Modifier.width(72.dp).height(26.dp), Pal.orange) { ui.dialog = "arrBounce" }
            Btn("Stems", false, Modifier.width(48.dp).height(26.dp)) { ui.dialog = "stemsArr" }
            val selB = a.selEnd - a.selStart
            Text("range ${"%.1f".format(a.selStart)}–${"%.1f".format(a.selEnd)}" + (if (a.tool == 1 && selB > 0f) "  ·  ${"%.2f".format(selB / 4f)} bars · ${(selB * 60000f / ui.bpm).roundToInt()} ms · ${(selB * 60f / ui.bpm * 48000f).roundToInt()} smp" else ""), color = Pal.dim, fontSize = 10.sp)
        }
        // ---- beta43: Видео-дорожка Arrangement
        val vt = ui.videoTrack
        if (vt.clips.isNotEmpty() || vt.windowOpen) {
            Row(Modifier.fillMaxWidth().height(34.dp).background(Color(0xFF181C24)).border(1.dp, Pal.orange.copy(alpha = 0.45f)).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.width(HEAD_W - 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("🎬 VID", color = Pal.orange, fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    Btn("M", vt.muted, Modifier.width(20.dp).height(20.dp), Pal.red) { vt.muted = !vt.muted }
                    Btn("✂", false, Modifier.width(20.dp).height(20.dp), Pal.blue) { vt.splitAtBeat(ui.snap[0]) }
                    Btn("⛶", vt.windowOpen, Modifier.width(20.dp).height(20.dp), Pal.green) { vt.windowOpen = !vt.windowOpen }
                }
                Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hs).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (vc in vt.clips) {
                        Row(
                            Modifier.width((vc.lenBeats * a.zoom).coerceAtLeast(48f).dp).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                                .background(if (vt.selectedClipId == vc.id) Pal.orange.copy(alpha = 0.85f) else Color(0xFF2D3748))
                                .pointerInput(vc.id) { detectTapGestures(onTap = { vt.selectedClipId = vc.id; vt.windowOpen = true }, onDoubleTap = { vt.selectedClipId = vc.id; vt.fullscreen = true }) }
                                .pointerInput(vc.id, a.zoom) { detectDragGestures { ch, drag -> ch.consume(); val i = vt.clips.indexOfFirst { it.id == vc.id }; if (i >= 0) vt.clips[i] = vt.clips[i].copy(startBeat = (vt.clips[i].startBeat + drag.x / a.zoom).coerceAtLeast(0f)) } }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${vc.name} (${"%.1f".format(vc.startBeat)}b)", color = Color.White, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("✕", color = Color.White, fontSize = 9.sp, modifier = Modifier.clickable { vt.removeClip(vc.id) }.padding(start = 3.dp))
                        }
                    }
                }
            }
        }
        Row(Modifier.weight(1f)) {
            // ---- имена дорожек
            Column(Modifier.width(HEAD_W).fillMaxHeight()) {
                Spacer(Modifier.height(RULER))
                Column(Modifier.verticalScroll(ui.arrVs)) {
                    for (t in vis) {
                        Box(Modifier.fillMaxWidth().height(ROW).padding(bottom = 1.dp).background(t.colorC.copy(alpha = 0.85f)).clickable { ui.selTrack = t.id }.padding(3.dp)) {
                            Text(t.name, color = Color.Black, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (ui.selTrack == t.id) Box(Modifier.fillMaxWidth().height(LANE_H).background(Pal.panel2).padding(3.dp)) { Text("▸ ${laneNames[a.laneParam]}" + (if (a.laneParam in 5..6) " (global)" else ""), color = Pal.green, fontSize = 10.sp) }
                    }
                }
            }
            // ---- таймлайн
            Box(Modifier.weight(1f).fillMaxHeight().mouseButtons(onWheel = { dy, pos ->
                if (MouseMods.ctrl) {   // Ctrl + колесо: зум по горизонтали вокруг курсора
                    val old = a.zoom; val nz = (old * (if (dy < 0f) 1.15f else 1f / 1.15f)).coerceIn(4f, 120f)
                    if (nz != old) { val beat = (pos.x + hs.value) / dens.density / old; a.zoom = nz; val tgt = (beat * nz * dens.density - pos.x).roundToInt().coerceAtLeast(0); wheelScope.launch { withFrameNanos { }; hs.scrollTo(tgt) } }
                    true
                } else if (MouseMods.shift) { wheelScope.launch { hs.scrollTo((hs.value + dy * 60f * dens.density).roundToInt().coerceAtLeast(0)) }; true }   // Shift + колесо: горизонтальная прокрутка
                else false   // обычное колесо - вертикальная прокрутка дорожек (verticalScroll)
            }).horizontalScroll(hs)) {
                val totalW = (a.end() * a.zoom).dp
                Column(Modifier.width(totalW)) {
                    Ruler(ui, totalW)
                    Column(Modifier.verticalScroll(ui.arrVs)) {
                        for (t in vis) {
                            TrackRow(ui, t, dens)
                            if (ui.selTrack == t.id) LaneEditor(ui, t, dens)
                        }
                    }
                }
                // плейхед
                Canvas(Modifier.width(totalW).fillMaxHeight()) {
                    ui.tick; val x = ui.snap[0] * a.zoom * dens.density
                    drawLine(Pal.red, Offset(x, 0f), Offset(x, size.height), 2f)
                }
            }
        }
        ArrMiniMap(ui, vis, hs, dens)
    }
}

/** Миникарта: миниатюры блоков по дорожкам, флажки Cue, видимое окно. Тап - центрировать таймлайн в этой точке. */
@Composable
private fun ArrMiniMap(ui: UiState, vis: List<TrackUi>, hs: ScrollState, dens: androidx.compose.ui.unit.Density) {
    val a = ui.arr
    Canvas(Modifier.fillMaxWidth().height(30.dp).background(Pal.panel).pointerInput(a.zoom) {
        detectTapGestures { o ->
            val end = a.end(); val beat = o.x / size.width * end
            ui.scope.launch { hs.scrollTo(max(0f, beat * a.zoom * dens.density - size.width / 2f).roundToInt()) }
        }
    }) {
        val end = a.end(); val rows = max(1, vis.size); val rh = (size.height - 8f) / rows
        for (p in a.places) { val i = vis.indexOfFirst { it.id == p.track }; if (i < 0) continue
            val tc = vis[i].colorC; drawRect(tc.copy(alpha = 0.9f), Offset(p.start / end * size.width, 8f + i * rh), Size(max(1.5f, p.len / end * size.width), max(1.5f, rh - 1f))) }
        for (c in a.cues) { val x = c.beat / end * size.width; drawLine(Pal.yellow, Offset(x, 0f), Offset(x, size.height), 1.5f); drawCircle(Pal.yellow, 3f, Offset(x, 3f)) }
        if (a.punchOn) drawRect(Pal.red.copy(alpha = 0.2f), Offset(a.punchIn / end * size.width, 0f), Size((a.punchOut - a.punchIn) / end * size.width, size.height))
        val vx0 = hs.value / (a.zoom * dens.density) / end * size.width
        drawRect(Color.White.copy(alpha = 0.25f), Offset(vx0, 0f), Size(max(10f, (hs.viewportSize / (a.zoom * dens.density)) / end * size.width), size.height))
        val px = ui.snap[0] / end * size.width; drawLine(Pal.red, Offset(px, 0f), Offset(px, size.height), 1.5f)
    }
}

/** Copy выбранного блока Arrangement в общий буфер клипов (Paste работает и в Session). */
fun UiState.arrCopySel() {
    val p = arr.selPlace ?: run { message = L("Выберите блок на таймлайне", "Select a block on the timeline"); return }
    clipClipboard = p.track to p.scene; clipClipLen = p.len; message = L("Блок скопирован", "Block copied")
}

/** Paste в Arrangement: сразу после выбранного блока (на той же дорожке), иначе в позицию курсора выбора на выбранной дорожке. */
fun UiState.arrPaste() {
    val cb = clipClipboard ?: run { message = L("Буфер пуст: сначала Copy", "Clipboard is empty: Copy first"); return }
    val src = track(cb.first); if (src == null || src.clips[cb.second].empty) { message = L("Исходный клип удалён", "The source clip no longer exists"); return }
    val sp = arr.selPlace
    val len = if (clipClipLen > 0f) clipClipLen else src.clips[cb.second].lenBeats
    val at = if (sp != null) sp.start + sp.len else snapBeat()
    val np = Place(src.id, cb.second, at, len); arr.places.add(np); arr.selPlace = np; arrPush()
}

/** Repeat ×N: выбранный блок тиражируется N-1 раз подряд сразу после себя. */
fun UiState.arrRepeatSel(n: Int) {
    val p = arr.selPlace ?: run { message = L("Выберите блок на таймлайне", "Select a block on the timeline"); return }
    for (i in 1 until n) arr.places.add(Place(p.track, p.scene, p.start + p.len * i, p.len))
    arrPush(); message = L("Блок повторён ×$n", "Block repeated ×$n")
}

/** Сдвиг выбранного блока на ближайшую линию сетки влево или вправо (без сетки - на 1/4 доли). */
fun UiState.arrNudgeSel(dir: Int) {
    val p = arr.selPlace ?: run { message = L("Выберите блок на таймлайне", "Select a block on the timeline"); return }
    val g = if (arr.snap > 0f) arr.snap else 0.25f
    val k = p.start / g; val r = k.roundToInt()
    val target = if (dir > 0) (if (k < r - 1e-4f) r else r + 1) else (if (k > r + 1e-4f) r else r - 1)
    p.start = max(0f, target * g); arrPush()
}

/** Дорожка-цель для вертикального перетаскивания блока: смещение dy (px) считается от строки исходной дорожки, учитывая раскрытый редактор огибающей. Возвращает (дорожка, сцена) или null. */
private fun UiState.dropTarget(vis: List<TrackUi>, from: TrackUi, p: Place, dyPx: Float, dens: androidx.compose.ui.unit.Density): Pair<TrackUi, Int>? {
    var idx = vis.indexOfFirst { it.id == from.id }; if (idx < 0) return null
    var rest = dyPx; val rowPx = ROW.value * dens.density; val lanePx = LANE_H.value * dens.density
    while (rest > rowPx * 0.5f && idx < vis.size - 1) { rest -= rowPx + (if (selTrack == vis[idx].id) lanePx else 0f); idx++ }
    while (rest < -rowPx * 0.5f && idx > 0) { idx--; rest += rowPx + (if (selTrack == vis[idx].id) lanePx else 0f) }
    val t = vis[idx]; if (t.id == from.id) return null
    val type = from.clips.getOrNull(p.scene)?.type ?: return null
    fun ok(c: ClipUi) = !c.empty && c.type == type
    val sc = if (t.clips.getOrNull(p.scene)?.let { ok(it) } == true) p.scene else t.clips.indexOfFirst { ok(it) }
    return if (sc >= 0) t to sc else null
}

fun UiState.snapBeat(): Float = snap[0].let { b -> if (arr.snap > 0f) (b / arr.snap).roundToInt() * arr.snap else b }

@Composable
private fun Ruler(ui: UiState, totalW: androidx.compose.ui.unit.Dp) {
    val a = ui.arr; val dens = LocalDensity.current
    var cueMenu by remember { mutableStateOf<Cue?>(null) }
    fun hitCue(x: Float): Cue? = a.cues.firstOrNull { kotlin.math.abs(it.beat * a.zoom * dens.density - x) < 14f * dens.density }
    Canvas(Modifier.width(totalW).height(RULER).background(Pal.panel)
        .mouseButtons(onSecondary = { o -> cueMenu = hitCue(o.x) })
        .pointerInput(a.zoom) {
            detectTapGestures(onTap = { o -> val c = hitCue(o.x); if (c != null) ui.arrSeek(c.beat) else ui.arrSeek(o.x / dens.density / a.zoom) },
                onLongPress = { o -> cueMenu = hitCue(o.x) },
                onDoubleTap = { o -> val b = (o.x / dens.density / a.zoom).let { x -> if (a.snap > 0f) (x / a.snap).roundToInt() * a.snap else x }
                    if (hitCue(o.x) == null) { a.cues.add(Cue(max(0f, b), "Cue ${a.cues.size + 1}")) } })
        }
        .pointerInput(a.zoom) {
            detectDragGestures(onDragStart = { o -> val b = o.x / dens.density / a.zoom; a.selStart = b; a.selEnd = b }) { ch, _ ->
                ch.consume(); val b = ch.position.x / dens.density / a.zoom
                if (b >= a.selStart) a.selEnd = b else { a.selEnd = a.selStart; a.selStart = b }
            }
        }) {
        val ppb = a.zoom * dens.density; val beats = (size.width / ppb).toInt() + 1
        drawRect(Pal.orange.copy(alpha = 0.18f), Offset(a.selStart * ppb, 0f), Size((a.selEnd - a.selStart) * ppb, size.height))
        if (a.punchOn) { drawRect(Pal.red.copy(alpha = 0.22f), Offset(a.punchIn * ppb, 0f), Size((a.punchOut - a.punchIn) * ppb, size.height))
            drawLine(Pal.red, Offset(a.punchIn * ppb, 0f), Offset(a.punchIn * ppb, size.height), 3f); drawLine(Pal.red, Offset(a.punchOut * ppb, 0f), Offset(a.punchOut * ppb, size.height), 3f) }
        for (b in 0..beats) { val x = b * ppb; val bar = b % 4 == 0
            drawLine(if (bar) Pal.orange else Pal.line, Offset(x, if (bar) 4f else size.height * 0.6f), Offset(x, size.height), 1f) }
        for (c in a.cues) { val x = c.beat * ppb; val fl = Path(); fl.moveTo(x, 0f); fl.lineTo(x + 9f * dens.density, 4f * dens.density); fl.lineTo(x, 8f * dens.density); fl.close()
            drawLine(Pal.yellow, Offset(x, 0f), Offset(x, size.height), 2f); drawPath(fl, Pal.yellow) }
    }
    for (c in a.cues) Text(c.name, color = Pal.yellow, fontSize = 8.sp, maxLines = 1, modifier = Modifier.offset(x = (c.beat * a.zoom + 11).dp, y = (-RULER + 9.dp)))
    cueMenu?.let { c -> androidx.compose.material3.DropdownMenu(expanded = true, onDismissRequest = { cueMenu = null }, offset = androidx.compose.ui.unit.DpOffset((c.beat * a.zoom).dp, 0.dp)) {
        for (n in cuePresets) androidx.compose.material3.DropdownMenuItem(text = { Text(n, fontSize = 12.sp) }, onClick = { c.name = n; cueMenu = null })
        androidx.compose.material3.DropdownMenuItem(text = { Text("Delete", fontSize = 12.sp, color = Pal.red) }, onClick = { a.cues.remove(c); cueMenu = null })
    } }
    // номера тактов поверх линейки
    Box(Modifier.width(totalW).height(0.dp)) {
        val bars = (a.end() / 4).toInt() + 1
        for (i in 0 until bars) Text("${i + 1}", color = Pal.dim, fontSize = 9.sp, modifier = Modifier.offset(x = (i * 4 * a.zoom + 2).dp, y = (-RULER + 1.dp)))
    }
}

@Composable
private fun TrackRow(ui: UiState, t: TrackUi, dens: androidx.compose.ui.unit.Density) {
    val a = ui.arr
    Box(Modifier.fillMaxWidth().height(ROW).padding(bottom = 1.dp).background(if (a.dropTrack == t.id) Pal.green.copy(alpha = 0.28f) else Pal.panel)
        .pointerInput(t.id, a.zoom, a.tool) {   // двойной тап (или тап Карандашом) по пустому месту — вставить выбранный клип этой дорожки
            detectTapGestures(onTap = { o -> ui.selTrack = t.id
                if (a.tool == 3) { val sc = if (ui.selTrack == t.id && ui.selScene >= 0 && !t.clips[ui.selScene].empty) ui.selScene else t.clips.indexOfFirst { !it.empty }
                    if (sc >= 0) { var b = o.x / dens.density / a.zoom; if (a.snap > 0f) b = (b / a.snap).roundToInt() * a.snap; ui.arrAddClipAt(t, sc, b) } }
            }, onDoubleTap = { o ->
                val sc = if (ui.selTrack == t.id && ui.selScene >= 0 && !t.clips[ui.selScene].empty) ui.selScene else t.clips.indexOfFirst { !it.empty }
                if (sc >= 0) { var b = o.x / dens.density / a.zoom; if (a.snap > 0f) b = (b / a.snap).roundToInt() * a.snap; ui.arrAddClipAt(t, sc, b) }
            })
        }) {
        if (a.tool == 1) Box(Modifier.fillMaxSize().pointerInput(a.zoom) {   // Time Selection: протяжка диапазона по любой дорожке
            detectDragGestures(onDragStart = { o -> var b = o.x / dens.density / a.zoom; if (a.snap > 0f) b = (b / a.snap).roundToInt() * a.snap; a.selStart = b; a.selEnd = b }) { ch, _ ->
                ch.consume(); var b = ch.position.x / dens.density / a.zoom; if (a.snap > 0f) b = (b / a.snap).roundToInt() * a.snap
                if (b >= a.selStart) a.selEnd = b else { a.selEnd = a.selStart; a.selStart = b }
            }
        })
        Canvas(Modifier.fillMaxSize()) {   // сетка
            val ppb = a.zoom * dens.density; val beats = (size.width / ppb).toInt() + 1
            for (b in 0..beats step 4) drawLine(Pal.line.copy(alpha = 0.35f), Offset(b * ppb, 0f), Offset(b * ppb, size.height), 1f)
        }
        for (p in a.places.filter { it.track == t.id }) PlaceBlock(ui, t, p, dens)
    }
}

fun UiState.arrAddClipAt(t: TrackUi, scene: Int, at: Float) {
    val len = t.clips[scene].lenBeats; if (len <= 0f) return
    arr.places.add(Place(t.id, scene, max(0f, at), len)); arrPush()
}

@Composable
private fun PlaceBlock(ui: UiState, t: TrackUi, p: Place, dens: androidx.compose.ui.unit.Density) {
    val a = ui.arr; var menu by remember { mutableStateOf(false) }
    var dy by remember { mutableFloatStateOf(0f) }
    val clip = t.clips.getOrNull(p.scene); val selected = a.selPlace === p
    Box(Modifier.offset { IntOffset((p.start * a.zoom * dens.density).roundToInt(), 2 + dy.roundToInt()) }.width((p.len * a.zoom).dp).height(ROW - 5.dp)
        .clip(RoundedCornerShape(3.dp)).background(t.colorC.copy(alpha = if (dy != 0f) 0.55f else 0.8f)).border(if (selected) 2.dp else 1.dp, Color.White.copy(alpha = if (selected) 1f else 0.5f), RoundedCornerShape(3.dp))
        .pointerInput(p, a.zoom, a.tool) {
            if (a.tool == 0) detectDragGestures(onDragStart = { a.selPlace = p; ui.selTrack = t.id; ui.selScene = p.scene }, onDragEnd = {
                val tg = if (dy != 0f) ui.dropTarget(ui.visible().filter { !it.isGroup }, t, p, dy, dens) else null
                if (tg != null) { p.track = tg.first.id; p.scene = tg.second; ui.selTrack = tg.first.id; ui.selScene = tg.second }
                dy = 0f; a.dropTrack = -1; ui.arrPush()
            }, onDragCancel = { dy = 0f; a.dropTrack = -1 }) { ch, d ->
                ch.consume(); var s = p.start + d.x / dens.density / a.zoom; if (a.snap > 0f) s = (s / a.snap).roundToInt() * a.snap; p.start = max(0f, s)
                dy += d.y; val tg = ui.dropTarget(ui.visible().filter { !it.isGroup }, t, p, dy, dens); a.dropTrack = tg?.first?.id ?: -1
            }
        }
        .mouseButtons(onSecondary = { menu = true }, hover = { _, _ -> Cursors.hand })   // ПКМ по клипу: контекстное меню без долгого удержания
        .pointerInput(p, a.tool, a.zoom) { detectTapGestures(onLongPress = { menu = true }, onTap = { o ->
            when (a.tool) {
                2 -> { var at = p.start + o.x / dens.density / a.zoom; if (a.snap > 0f) at = (at / a.snap).roundToInt() * a.snap; ui.arrSplit(p, at) }
                4 -> { if (a.selPlace === p) a.selPlace = null; a.places.remove(p); ui.arrPush() }
                else -> { a.selPlace = p; ui.selTrack = t.id; ui.selScene = p.scene }
            } }) }) {
        val alias = a.places.any { it !== p && it.track == p.track && it.scene == p.scene }
        Text((if (alias) "∞ " else "") + (clip?.name?.ifEmpty { "Clip" } ?: "Clip") + (if (clip != null && clip.code.isNotEmpty()) " ⌁" else "") + (if (p.fade) " ⟋" else ""), color = Color.Black, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(3.dp))
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Copy", fontSize = 12.sp) }, onClick = { menu = false; a.selPlace = p; ui.arrCopySel() })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Paste (after)", fontSize = 12.sp) }, onClick = { menu = false; a.selPlace = p; ui.arrPaste() })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Repeat ×4", fontSize = 12.sp) }, onClick = { menu = false; a.selPlace = p; ui.arrRepeatSel(4) })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Repeat ×16", fontSize = 12.sp) }, onClick = { menu = false; a.selPlace = p; ui.arrRepeatSel(16) })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Duplicate (after)", fontSize = 12.sp) }, onClick = { menu = false; a.places.add(Place(p.track, p.scene, p.start + p.len, p.len)); ui.arrPush() })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Create Alias", fontSize = 12.sp) }, onClick = { menu = false; a.places.add(Place(p.track, p.scene, p.start + p.len, p.len).also { it.off = p.off; it.fade = p.fade }); ui.arrPush() })
            if (alias) androidx.compose.material3.DropdownMenuItem(text = { Text("Make Unique", fontSize = 12.sp) }, onClick = { menu = false; ui.arrMakeUnique(t, p) })
            if (clip != null && clip.code.isNotEmpty()) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("Edit Code ⌁", fontSize = 12.sp) }, onClick = { menu = false; ui.openStrudelCode(t, p.scene) })
                androidx.compose.material3.DropdownMenuItem(text = { Text("Make Unique / Bake MIDI", fontSize = 12.sp) }, onClick = { menu = false; ui.arrMakeUniqueBake(t, p) })
            }
            androidx.compose.material3.DropdownMenuItem(text = { Text("Split at playhead", fontSize = 12.sp) }, onClick = { menu = false; ui.arrSplit(p, ui.snapBeat()) })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Delete", fontSize = 12.sp) }, onClick = { menu = false; if (a.selPlace === p) a.selPlace = null; a.places.remove(p); ui.arrPush() })
        }
        // правый край: изменение длины
        Box(Modifier.align(Alignment.CenterEnd).width(10.dp).fillMaxHeight().background(Color.Black.copy(alpha = 0.25f)).pointerInput(p, a.zoom) {
            detectDragGestures(onDragEnd = { ui.arrPush() }) { ch, d -> ch.consume(); var l = p.len + d.x / dens.density / a.zoom; if (a.snap > 0f) l = (l / a.snap).roundToInt() * a.snap; p.len = max(a.snap.coerceAtLeast(0.25f), l) }
        })
    }
}

fun UiState.arrSplit(p: Place, at: Float) {
    if (at <= p.start + 0.1f || at >= p.start + p.len - 0.1f) { message = "Split inside the block"; return }
    val q = Place(p.track, p.scene, at, p.start + p.len - at); q.off = p.off + (at - p.start); q.fade = arr.autoFade
    p.len = at - p.start; arr.places.add(q); arr.selPlace = q; arrPush()
}

/** Make Unique: копия клипа уходит в свободную сцену этой дорожки, блок перенаправляется на копию. */
fun UiState.arrMakeUnique(t: TrackUi, p: Place) {
    val free = t.clips.indexOfFirst { it.empty }
    if (free < 0) { message = "No free scene on this track"; return }
    transferClip(t, p.scene, t, free, copy = true); p.scene = free; arrPush()
}

/** Развязка Alias с запеканием: копия клипа в свободную сцену, у копии Strudel-код очищен (ноты остаются обычным MIDI). */
fun UiState.arrMakeUniqueBake(t: TrackUi, p: Place) {
    arrMakeUnique(t, p); val c = t.clips.getOrNull(p.scene) ?: return
    scope.launch { delay(200); bakeStrudel(t, p.scene) }
}

/** Редактор огибающей: тап — добавить точку, перетаскивание — двигать, долгое нажатие — удалить. */
@Composable
private fun LaneEditor(ui: UiState, t: TrackUi, dens: androidx.compose.ui.unit.Density) {
    val a = ui.arr; val param = a.laneParam; val ln = a.lane(if (param in 5..6) -1 else t.id, param)
    val lo = if (param == 1) -1f else 0f
    fun toY(v: Float, h: Float) = h * (1f - (v - lo) / (1f - lo))
    fun magnet(v: Float): Float { for (m in floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f, -1f, -0.5f)) if (kotlin.math.abs(v - m) < 0.025f && m >= lo) return m; return v }
    var drag by remember { mutableIntStateOf(-1) }
    var last by remember { mutableFloatStateOf(-1f) }
    Row(Modifier.fillMaxWidth().height(16.dp).background(Color(0xFF0B2020)), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(if (param == 6) "tempo ${(60f + 140f * (ln.pts.lastOrNull()?.v ?: 0.5f)).roundToInt()} bpm" else "", color = Pal.dim, fontSize = 8.sp, modifier = Modifier.padding(start = 4.dp))
        Chooser(listOf("Edit", "Pencil", "Spray Can"), a.autoMode, { a.autoMode = it }, Modifier.width(78.dp).height(16.dp))
    }
    Canvas(Modifier.fillMaxWidth().height(LANE_H).background(Color(0xFF0B2020))
        .mouseButtons(onSecondary = { o -> val i = nearest(ln, o.x / dens.density / a.zoom); if (i >= 0) { ln.pts.removeAt(i); ui.arrPush() } })   // ПКМ: удалить ближайшую точку
        .pointerInput(t.id, param, a.zoom, a.autoMode) {
            detectTapGestures(onTap = { o ->
                if (a.autoMode != 0 || ln.pts.size >= 64) return@detectTapGestures
                val b = o.x / dens.density / a.zoom; val v = lo + (1f - o.y / size.height) * (1f - lo)
                ln.pts.add(AutoPt(b, magnet(v.coerceIn(lo, 1f)))); ui.arrPush()
            }, onDoubleTap = { o ->     // двойной тап по точке — Hold (ступенька)
                val i = nearest(ln, o.x / dens.density / a.zoom); if (i >= 0) { val q = ln.pts[i]; ln.pts[i] = AutoPt(q.beat, q.v, !q.hold); ui.arrPush() }
            }, onLongPress = { o ->
                val i = nearest(ln, o.x / dens.density / a.zoom); if (i >= 0) { ln.pts.removeAt(i); ui.arrPush() }
            })
        }
        .pointerInput(t.id, param, a.zoom, a.autoMode) {
            detectDragGestures(onDragStart = { o -> drag = if (a.autoMode == 0) nearest(ln, o.x / dens.density / a.zoom) else -1; last = -1f }, onDragEnd = { drag = -1; ui.arrPush() }) { ch, _ ->
                ch.consume()
                val b = max(0f, ch.position.x / dens.density / a.zoom); val v = magnet((lo + (1f - ch.position.y / size.height) * (1f - lo)).coerceIn(lo, 1f))
                if (a.autoMode == 0) { if (drag in ln.pts.indices) { val h = ln.pts[drag].hold; ln.pts[drag] = AutoPt(b, v, h) } }
                else {     // Pencil: точки на шаге сетки; Spray: ступенчатые Hold-точки
                    val st = if (a.snap > 0f) a.snap else 0.25f; val bq = (b / st).roundToInt() * st
                    if (bq != last && ln.pts.size < 64) { last = bq; val i = ln.pts.indexOfFirst { kotlin.math.abs(it.beat - bq) < 1e-3f }; val np = AutoPt(bq, v, a.autoMode == 2)
                        if (i >= 0) ln.pts[i] = np else ln.pts.add(np) }
                }
            }
        }) {
        val ppb = a.zoom * dens.density
        val pts = ln.pts.sortedBy { it.beat }
        if (pts.isNotEmpty()) {
            val path = Path(); path.moveTo(0f, toY(pts[0].v, size.height))
            for ((i, p) in pts.withIndex()) { val prev = pts.getOrNull(i - 1)
                if (prev != null && prev.hold) path.lineTo(p.beat * ppb, toY(prev.v, size.height))
                path.lineTo(p.beat * ppb, toY(p.v, size.height)) }
            path.lineTo(size.width, toY(pts.last().v, size.height))
            drawPath(path, Pal.green, style = Stroke(2f))
            for (p in pts) { val c = Offset(p.beat * ppb, toY(p.v, size.height)); if (p.hold) drawRect(Pal.orange, Offset(c.x - 4f, c.y - 4f), Size(8f, 8f)) else drawCircle(Pal.yellow, 5f, c) }
        }
    }
}
private fun nearest(ln: Lane, beat: Float): Int { var bi = -1; var bd = 1e9f; ln.pts.forEachIndexed { i, p -> val d = kotlin.math.abs(p.beat - beat); if (d < bd) { bd = d; bi = i } }; return if (bd < 1.5f) bi else -1 }

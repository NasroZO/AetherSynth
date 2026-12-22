package com.antigravity.aether.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.aether.audio.MusicalScale
import com.antigravity.aether.model.ScenePreset
import com.antigravity.aether.model.StudioMode
import com.antigravity.aether.physics.OrbitalEngine
import com.antigravity.aether.sensors.TiltSensorController
import com.antigravity.aether.ui.theme.AetherColors
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

@Composable
fun AetherScreen(
    viewModel: AetherViewModel,
    tiltFlow: kotlinx.coroutines.flow.StateFlow<TiltSensorController.TiltVector>
) {
    val uiState by viewModel.uiState.collectAsState()
    val tilt by tiltFlow.collectAsState()
    val view = LocalView.current

    // Monotonic frame tick driving 60-120Hz physics & Canvas redraws
    var frameTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(viewModel) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = nanos
                val hits = viewModel.stepFrame(dt, tilt.x, tilt.y)
                if (hits > 0) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                frameTick++
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AetherColors.ChassisBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Hardware OLED Telemetry Header
        OledTelemetryBar(
            uiState = uiState,
            tilt = tilt,
            scopeSamples = viewModel.scopeSnapshot,
            frameTick = frameTick,
            onToggleMute = viewModel::toggleMute
        )

        // 2. Main Interactive Multi-Touch Physics Studio Viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(AetherColors.InsetWell)
                .border(1.dp, AetherColors.Hairline, RoundedCornerShape(18.dp))
        ) {
            StudioViewportCanvas(
                viewModel = viewModel,
                uiState = uiState,
                tilt = tilt,
                frameTick = frameTick,
                onHaptic = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
            )

            // Subtle top-left studio telemetry overlay
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(AetherColors.SignalAmber)
                )
                Text(
                    text = when (uiState.mode) {
                        StudioMode.ORBIT -> "ORBITAL HARP · ${viewModel.orbitalEngine.satellites.size} NODES"
                        StudioMode.CYMATICS -> String.format(
                            Locale.US,
                            "CHLADNI PLATE · N=%.1f  M=%.1f",
                            uiState.chladniN,
                            uiState.chladniM
                        )
                        StudioMode.LOOM -> "WAVEGUIDE LOOM · 8 STRINGS (${uiState.scale.code})"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = AetherColors.MutedAluminum
                )
            }

            // Eigenmode quick-jump chips in Cymatics Studio
            if (uiState.mode == StudioMode.CYMATICS) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val modes = listOf(3f to 5f, 4f to 7f, 2f to 6f, 5f to 8f)
                    for ((n, m) in modes) {
                        val selected = kotlin.math.abs(uiState.chladniN - n) < 0.35f &&
                            kotlin.math.abs(uiState.chladniM - m) < 0.35f
                        HardwareChip(
                            label = "${n.toInt()}:${m.toInt()}",
                            active = selected,
                            accent = AetherColors.CryoCyan,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                viewModel.setCymaticModes(n, m, engageDrone = false)
                            }
                        )
                    }
                }
            }

            // Subtle bottom hint bar inside viewport
            Text(
                text = uiState.mode.hint,
                style = MaterialTheme.typography.labelSmall,
                color = AetherColors.DimSteel,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
            )
        }

        // 3. Tactile Instrument Deck
        InstrumentControlDeck(
            uiState = uiState,
            onSelectMode = {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                viewModel.selectMode(it)
            },
            onToggleOverdub = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                viewModel.toggleOrbitOverdub()
            },
            onSelectScale = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                viewModel.selectScale(it)
            },
            onFluxChange = viewModel::setFlux,
            onSpaceChange = viewModel::setSpace,
            onResonanceChange = viewModel::setResonance,
            onSelectPreset = {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                viewModel.applyPreset(it)
            },
            onActionReset = {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                viewModel.clearOrReseedCurrentStudio()
            }
        )
    }
}

@Composable
private fun OledTelemetryBar(
    uiState: AetherUiState,
    tilt: TiltSensorController.TiltVector,
    scopeSamples: FloatArray,
    frameTick: Int,
    onToggleMute: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AetherColors.PanelSurface)
            .border(1.dp, AetherColors.Hairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Brand & Live Pitch Readout
        Column(verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "AETHER",
                    style = MaterialTheme.typography.titleMedium,
                    color = AetherColors.BoneInk
                )
                Text(
                    text = "MK-I",
                    style = MaterialTheme.typography.labelSmall,
                    color = AetherColors.SignalAmber
                )
            }
            Text(
                text = "${uiState.lastNote} · ${uiState.lastHz} Hz · ${uiState.activeVoices}V",
                style = MaterialTheme.typography.labelSmall,
                color = AetherColors.CryoCyan
            )
        }

        // Live 60fps Stereo Oscilloscope OLED Display
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(AetherColors.InsetWell)
                .border(1.dp, AetherColors.Hairline, RoundedCornerShape(8.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Read frameTick so Compose invalidates oscilloscope smoothly every frame
                if (frameTick >= 0) {
                    val midY = size.height * 0.5f
                    drawLine(
                        color = AetherColors.Hairline,
                        start = Offset(0f, midY),
                        end = Offset(size.width, midY),
                        strokeWidth = 1f
                    )
                    val path = Path()
                    val count = scopeSamples.size
                    for (i in 0 until count) {
                        val x = (i.toFloat() / (count - 1).coerceAtLeast(1)) * size.width
                        val y = (midY - scopeSamples[i] * size.height * 0.44f).coerceIn(2f, size.height - 2f)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = if (uiState.muted) AetherColors.DimSteel else AetherColors.PhosphorMint,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        // Tilt Bubble Reticle + Audio Mute Switch
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 2D Accelerometer Gravity Bubble
            Canvas(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(AetherColors.InsetWell)
                    .border(1.dp, AetherColors.Hairline, CircleShape)
            ) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension * 0.34f
                drawLine(AetherColors.Hairline, Offset(c.x, 4f), Offset(c.x, size.height - 4f), 1f)
                drawLine(AetherColors.Hairline, Offset(4f, c.y), Offset(size.width - 4f, c.y), 1f)
                drawCircle(
                    color = AetherColors.SignalAmber,
                    radius = 3.5.dp.toPx(),
                    center = Offset(c.x + tilt.x * maxR, c.y + tilt.y * maxR)
                )
            }

            // Tactile Audio Switch
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (uiState.muted) AetherColors.ElevatedKey else AetherColors.SignalAmber)
                    .border(1.dp, AetherColors.Hairline, RoundedCornerShape(8.dp))
                    .clickable { onToggleMute() }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (uiState.muted) "MUTE" else "LIVE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (uiState.muted) AetherColors.MutedAluminum else AetherColors.InsetWell
                )
            }
        }
    }
}

@Composable
private fun StudioViewportCanvas(
    viewModel: AetherViewModel,
    uiState: AetherUiState,
    tilt: TiltSensorController.TiltVector,
    frameTick: Int,
    onHaptic: () -> Unit
) {
    var loomSwipeTrail by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(uiState.mode) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)

                    when (uiState.mode) {
                        StudioMode.ORBIT -> {
                            val cx = w * 0.5f
                            val cy = h * 0.5f
                            val radiusScale = min(w, h) * 0.46f
                            val nx = (down.position.x - cx) / radiusScale
                            val ny = (down.position.y - cy) / radiusScale
                            viewModel.onOrbitTap(nx, ny, tilt.x, tilt.y)
                            onHaptic()
                        }

                        StudioMode.CYMATICS -> {
                            viewModel.onCymaticTouch(down.position.x / w, down.position.y / h, true)
                            onHaptic()
                            var active = true
                            while (active) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    active = false
                                } else {
                                    viewModel.onCymaticTouch(
                                        change.position.x / w,
                                        change.position.y / h,
                                        true
                                    )
                                    change.consume()
                                }
                            }
                            viewModel.onCymaticTouch(0.5f, 0.5f, false)
                        }

                        StudioMode.LOOM -> {
                            var prevX = down.position.x / w
                            var prevY = down.position.y / h
                            if (viewModel.onLoomTap(prevX, prevY)) {
                                onHaptic()
                            }
                            var active = true
                            while (active) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    active = false
                                } else {
                                    val curX = change.position.x / w
                                    val curY = change.position.y / h
                                    loomSwipeTrail = Pair(
                                        Offset(prevX * w, prevY * h),
                                        Offset(curX * w, curY * h)
                                    )
                                    val crossed = viewModel.onLoomSwipe(prevX, prevY, curX, curY)
                                    if (crossed > 0) onHaptic()
                                    prevX = curX
                                    prevY = curY
                                    change.consume()
                                }
                            }
                            loomSwipeTrail = null
                        }
                    }
                }
            }
    ) {
        if (frameTick >= 0) {
            when (uiState.mode) {
                StudioMode.ORBIT -> drawOrbitalStudio(viewModel.orbitalEngine, tilt)
                StudioMode.CYMATICS -> drawCymaticStudio(viewModel)
                StudioMode.LOOM -> drawLoomStudio(viewModel, loomSwipeTrail)
            }
        }
    }
}

private fun DrawScope.drawOrbitalStudio(
    engine: OrbitalEngine,
    tilt: TiltSensorController.TiltVector
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val maxR = min(size.width, size.height) * 0.46f

    // Subtle crosshair axes
    drawLine(
        color = AetherColors.Hairline.copy(alpha = 0.55f),
        start = Offset(cx - maxR, cy),
        end = Offset(cx + maxR, cy),
        strokeWidth = 1f
    )
    drawLine(
        color = AetherColors.Hairline.copy(alpha = 0.55f),
        start = Offset(cx, cy + 16f),
        end = Offset(cx, cy + maxR),
        strokeWidth = 1f
    )

    // 12-o'clock Meridian Strike Beam
    drawLine(
        color = AetherColors.SignalAmber.copy(alpha = 0.78f),
        start = Offset(cx, cy - maxR * 0.96f),
        end = Offset(cx, cy - maxR * 0.14f),
        strokeWidth = 2.2.dp.toPx(),
        cap = StrokeCap.Round
    )

    // 6 Harmonic Rings
    for (ring in 0 until OrbitalEngine.RING_COUNT) {
        val r = engine.ringRadiusNorm(ring) * maxR
        val glow = engine.ringGlow[ring]
        val baseColor = AetherColors.RingPalette[ring % AetherColors.RingPalette.size]
        drawCircle(
            color = if (glow > 0.02f) baseColor.copy(alpha = 0.25f + glow * 0.65f) else AetherColors.Hairline,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = (1.1f + glow * 2.4f).dp.toPx())
        )
        // Meridian fret node on each ring
        drawCircle(
            color = baseColor.copy(alpha = 0.45f + glow * 0.55f),
            radius = (2.5f + glow * 2.5f).dp.toPx(),
            center = Offset(cx, cy - r)
        )
    }

    // Expanding Acoustic Shockwaves
    for (wave in engine.shockwaves) {
        val wx = cx + wave.normX * maxR
        val wy = cy + wave.normY * maxR
        val col = AetherColors.RingPalette[wave.ringIndex % AetherColors.RingPalette.size]
        drawCircle(
            color = col.copy(alpha = (1f - wave.progress) * 0.65f),
            radius = (6f + wave.progress * 38f).dp.toPx(),
            center = Offset(wx, wy),
            style = Stroke(width = 1.6.dp.toPx())
        )
    }

    // Central Gravity Core shifted by Accelerometer Tilt
    val coreCenter = Offset(
        cx + tilt.x * maxR * 0.10f,
        cy + tilt.y * maxR * 0.10f
    )
    drawCircle(
        color = AetherColors.SignalAmber.copy(alpha = 0.16f),
        radius = 22.dp.toPx(),
        center = coreCenter
    )
    drawCircle(
        color = AetherColors.SignalAmber,
        radius = 7.dp.toPx(),
        center = coreCenter
    )

    // Orbiting Satellites
    for (sat in engine.satellites) {
        val pos = engine.satellitePosition(sat, tilt.x, tilt.y)
        val sx = cx + pos.first * maxR
        val sy = cy + pos.second * maxR
        val col = AetherColors.RingPalette[sat.colorSlot % AetherColors.RingPalette.size]

        // Soft halo
        drawCircle(
            color = col.copy(alpha = 0.25f),
            radius = 11.dp.toPx(),
            center = Offset(sx, sy)
        )
        // Solid satellite body
        drawCircle(
            color = col,
            radius = 5.2.dp.toPx(),
            center = Offset(sx, sy)
        )
        drawCircle(
            color = AetherColors.BoneInk,
            radius = 2.dp.toPx(),
            center = Offset(sx, sy)
        )
    }
}

private fun DrawScope.drawCymaticStudio(viewModel: AetherViewModel) {
    val cym = viewModel.cymaticEngine
    val pad = 18.dp.toPx()
    val side = min(size.width - pad * 2f, size.height - pad * 2f).coerceAtLeast(64f)
    val left = (size.width - side) * 0.5f
    val top = (size.height - side) * 0.5f

    // Machined Chladni Resonant Plate Bezel
    drawRect(
        color = AetherColors.Hairline,
        topLeft = Offset(left, top),
        size = Size(side, side),
        style = Stroke(width = 1.2.dp.toPx())
    )

    val settledPoints = ArrayList<Offset>(cym.particleCount)
    val activePoints = ArrayList<Offset>(cym.particleCount / 3)

    for (i in 0 until cym.particleCount) {
        val px = left + cym.posX[i] * side
        val py = top + cym.posY[i] * side
        if (cym.energy[i] < 0.22f) {
            settledPoints.add(Offset(px, py))
        } else {
            activePoints.add(Offset(px, py))
        }
    }

    if (activePoints.isNotEmpty()) {
        drawPoints(
            points = activePoints,
            pointMode = PointMode.Points,
            color = AetherColors.SignalAmber.copy(alpha = 0.62f),
            strokeWidth = 2.1.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
    if (settledPoints.isNotEmpty()) {
        drawPoints(
            points = settledPoints,
            pointMode = PointMode.Points,
            color = AetherColors.BoneInk.copy(alpha = 0.90f),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawLoomStudio(
    viewModel: AetherViewModel,
    swipeTrail: Pair<Offset, Offset>?
) {
    val loom = viewModel.loomEngine
    val leftBridge = 28.dp.toPx()
    val rightBridge = size.width - 28.dp.toPx()
    val span = (rightBridge - leftBridge).coerceAtLeast(40f)

    // Left & right machined bridge rails
    drawLine(
        color = AetherColors.Hairline,
        start = Offset(leftBridge, size.height * 0.08f),
        end = Offset(leftBridge, size.height * 0.92f),
        strokeWidth = 2.dp.toPx()
    )
    drawLine(
        color = AetherColors.Hairline,
        start = Offset(rightBridge, size.height * 0.08f),
        end = Offset(rightBridge, size.height * 0.92f),
        strokeWidth = 2.dp.toPx()
    )

    val segments = 28
    for (s in loom.strings) {
        val baseY = s.normY * size.height
        val col = AetherColors.RingPalette[s.index % AetherColors.RingPalette.size]

        if (s.energy < 0.008f) {
            drawLine(
                color = AetherColors.MutedAluminum.copy(alpha = 0.42f),
                start = Offset(leftBridge, baseY),
                end = Offset(rightBridge, baseY),
                strokeWidth = 1.5.dp.toPx()
            )
        } else {
            val path = Path()
            for (k in 0..segments) {
                val u = k.toFloat() / segments.toFloat()
                val x = leftBridge + u * span
                val dy = loom.displacementAt(s.index, u) * size.height
                if (k == 0) path.moveTo(x, baseY + dy) else path.lineTo(x, baseY + dy)
            }
            // Luminous kinetic halo
            drawPath(
                path = path,
                color = col.copy(alpha = (0.22f + s.energy * 0.45f).coerceAtMost(0.8f)),
                style = Stroke(width = (5f + s.energy * 6f).dp.toPx(), cap = StrokeCap.Round)
            )
            // Crisp vibrating core string
            drawPath(
                path = path,
                color = AetherColors.BoneInk,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Bridge anchor pins
        val pinColor = if (s.energy > 0.05f) col else AetherColors.DimSteel
        drawCircle(pinColor, 3.5.dp.toPx(), Offset(leftBridge, baseY))
        drawCircle(pinColor, 3.5.dp.toPx(), Offset(rightBridge, baseY))
    }

    swipeTrail?.let { (a, b) ->
        drawLine(
            color = AetherColors.CryoCyan.copy(alpha = 0.65f),
            start = a,
            end = b,
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun InstrumentControlDeck(
    uiState: AetherUiState,
    onSelectMode: (StudioMode) -> Unit,
    onToggleOverdub: () -> Unit,
    onSelectScale: (MusicalScale) -> Unit,
    onFluxChange: (Float) -> Unit,
    onSpaceChange: (Float) -> Unit,
    onResonanceChange: (Float) -> Unit,
    onSelectPreset: (ScenePreset) -> Unit,
    onActionReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AetherColors.PanelSurface)
            .border(1.dp, AetherColors.Hairline, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: Studio Mode Keys + BG Orbit Overdub + Action Key
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (mode in StudioMode.entries) {
                val active = uiState.mode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) AetherColors.BoneInk else AetherColors.ElevatedKey)
                        .border(1.dp, AetherColors.Hairline, RoundedCornerShape(9.dp))
                        .clickable { onSelectMode(mode) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${mode.tag} ${mode.label}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (active) AetherColors.InsetWell else AetherColors.BoneInk
                    )
                }
            }

            HardwareChip(
                label = if (uiState.orbitOverdub) "ARP ON" else "ARP OFF",
                active = uiState.orbitOverdub,
                accent = AetherColors.PhosphorMint,
                onClick = onToggleOverdub
            )

            HardwareChip(
                label = when (uiState.mode) {
                    StudioMode.ORBIT -> "CLEAR"
                    StudioMode.CYMATICS -> "SCATTER"
                    StudioMode.LOOM -> "STRUM"
                },
                active = false,
                accent = AetherColors.SignalAmber,
                onClick = onActionReset
            )
        }

        // Row 2: Musical Scale Selector Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SCALE",
                style = MaterialTheme.typography.labelSmall,
                color = AetherColors.DimSteel
            )
            Spacer(modifier = Modifier.width(2.dp))
            for (scale in MusicalScale.entries) {
                HardwareChip(
                    label = scale.displayName.uppercase(Locale.US),
                    active = uiState.scale == scale,
                    accent = AetherColors.CryoCyan,
                    onClick = { onSelectScale(scale) }
                )
            }
        }

        // Row 3: 3 Precision Macro Faders (FLUX / SPACE / RESONANCE)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MacroFader(
                label = "FLUX",
                value = uiState.flux,
                accent = AetherColors.SignalAmber,
                onValueChange = onFluxChange,
                modifier = Modifier.weight(1f)
            )
            MacroFader(
                label = "SPACE",
                value = uiState.space / 0.85f,
                accent = AetherColors.CryoCyan,
                onValueChange = { onSpaceChange(it * 0.85f) },
                modifier = Modifier.weight(1f)
            )
            MacroFader(
                label = "RESO",
                value = uiState.resonance,
                accent = AetherColors.PhosphorMint,
                onValueChange = onResonanceChange,
                modifier = Modifier.weight(1f)
            )
        }

        // Row 4: Factory Scene Bank
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SCENE",
                style = MaterialTheme.typography.labelSmall,
                color = AetherColors.DimSteel
            )
            Spacer(modifier = Modifier.width(2.dp))
            for (preset in ScenePreset.FACTORY_PRESETS) {
                HardwareChip(
                    label = preset.name,
                    active = uiState.activePresetId == preset.id,
                    accent = AetherColors.SignalAmber,
                    onClick = { onSelectPreset(preset) }
                )
            }
        }
    }
}

@Composable
private fun MacroFader(
    label: String,
    value: Float,
    accent: Color,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = AetherColors.MutedAluminum
            )
            Text(
                text = "${(value.coerceIn(0f, 1f) * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = AetherColors.BoneInk
            )
        }
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            modifier = Modifier.height(26.dp),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = AetherColors.InsetWell
            )
        )
    }
}

@Composable
private fun HardwareChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) accent.copy(alpha = 0.20f) else AetherColors.ElevatedKey)
            .border(
                width = 1.dp,
                color = if (active) accent else AetherColors.Hairline,
                shape = RoundedCornerShape(7.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) accent else AetherColors.MutedAluminum
        )
    }
}

package com.example.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.game.input.QuestInputTracker
import com.example.game.model.ComfortSettings
import com.example.game.model.GestureAction
import com.example.game.model.MotionTelemetry
import com.example.game.physics.RenderSnapshot
import com.example.game.render.SonicGlRenderer
import com.example.game.render.SonicGlSurfaceView
import com.example.ui.theme.AmberSpin
import com.example.ui.theme.CrimsonHazard
import com.example.ui.theme.CyanBoost
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.ElevatedCardNavy
import com.example.ui.theme.EmeraldHill
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MidnightCobalt
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.RingGold
import com.example.ui.theme.SonicBlue
import kotlin.math.roundToInt

@Composable
fun GamePlayScreen(
    telemetry: MotionTelemetry,
    comfortSettings: ComfortSettings,
    isPaused: Boolean,
    showComfortDrawer: Boolean,
    inputTracker: QuestInputTracker,
    snapshotProvider: () -> RenderSnapshot,
    stereoProvider: () -> Boolean,
    customGlbProvider: () -> Pair<Int, ByteArray?> = { 0 to null },
    onRailCollisionMeasured: (Float, Float) -> Unit = { _, _ -> },
    onFrameTick: (Float) -> Unit,
    onTogglePause: () -> Unit,
    onToggleComfortDrawer: () -> Unit,
    onRecenterHead: () -> Unit,
    onUpdateSettings: ((ComfortSettings) -> ComfortSettings) -> Unit,
    onRestartZone: () -> Unit,
    onNextZone: () -> Unit,
    onExitToHub: () -> Unit
) {
    BackHandler {
        if (telemetry.runCompleted) {
            onExitToHub()
        } else {
            onTogglePause()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()
        val isCompactWidth = maxWidth < 600.dp

        // 1. Fullscreen OpenGL 3D VR Viewport
        AndroidView(
            factory = { ctx ->
                val renderer = SonicGlRenderer(
                    context = ctx,
                    snapshotProvider = snapshotProvider,
                    stereoEnabledProvider = stereoProvider,
                    customGlbProvider = customGlbProvider,
                    onFrameTick = onFrameTick,
                    onRailCollisionMeasured = onRailCollisionMeasured
                )
                SonicGlSurfaceView(ctx, renderer)
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        inputTracker.addViewportLookDelta(
                            dxDeg = dragAmount.x * 0.14f,
                            dyDeg = -dragAmount.y * 0.10f
                        )
                    }
                }
        )

        // 2. Stereo VR Center Divider when Quest 3S SBS is enabled
        if (comfortSettings.stereoVrMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(2.dp)
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.75f))
            )
        }

        // 3. Lock-On Diamond Reticle in 3D projection space
        if (telemetry.hasLockTarget && !comfortSettings.stereoVrMode && !telemetry.runCompleted) {
            val px = (telemetry.lockScreenX * screenW).roundToInt()
            val py = (telemetry.lockScreenY * screenH).roundToInt()
            val density = LocalDensity.current
            val halfBoxPx = with(density) { 28.dp.roundToPx() }
            Column(
                modifier = Modifier.offset { IntOffset(px - halfBoxPx, py - halfBoxPx) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(EmeraldHill.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.TrackChanges,
                        contentDescription = "Homing Attack Lock-On",
                        tint = EmeraldHill,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "${telemetry.lockTargetDistanceM.roundToInt()}m LOCK",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldHill
                )
            }
        }

        // 4. Safe-Area Top Telemetry HUD
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TopTelemetryHud(
                telemetry = telemetry,
                stereoMode = comfortSettings.stereoVrMode,
                thirdPersonGlb = comfortSettings.thirdPersonGlb,
                isCompact = isCompactWidth,
                onToggleStereo = { onUpdateSettings { it.copy(stereoVrMode = !it.stereoVrMode) } },
                onToggleThirdPerson = { onUpdateSettings { it.copy(thirdPersonGlb = !it.thirdPersonGlb) } },
                onToggleComfort = onToggleComfortDrawer,
                onRecenter = onRecenterHead,
                onPause = onTogglePause
            )

            // Expandable Comfort Lab Telemetry Drawer
            AnimatedVisibility(
                visible = showComfortDrawer && !isPaused && !telemetry.runCompleted,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LiveComfortBlueprintOverlay(
                    telemetry = telemetry,
                    settings = comfortSettings,
                    onUpdateSettings = onUpdateSettings
                )
            }

            // Bottom Dual-Hand VR Gesture Pads + Quick Gesture Strip
            if (!isPaused && !telemetry.runCompleted) {
                BottomGestureControls(
                    telemetry = telemetry,
                    inputTracker = inputTracker,
                    isCompact = isCompactWidth
                )
            }
        }

        // 5. Pause Dialog Overlay
        if (isPaused && !telemetry.runCompleted) {
            PauseOverlay(
                zoneName = telemetry.zoneName,
                onResume = onTogglePause,
                onRestart = onRestartZone,
                onExit = onExitToHub
            )
        }

        // 6. Zone Clear Results Overlay
        if (telemetry.runCompleted) {
            ZoneClearOverlay(
                telemetry = telemetry,
                onRunAgain = onRestartZone,
                onNextZone = onNextZone,
                onExit = onExitToHub
            )
        }
    }
}

@Composable
private fun TopTelemetryHud(
    telemetry: MotionTelemetry,
    stereoMode: Boolean,
    thirdPersonGlb: Boolean,
    isCompact: Boolean,
    onToggleStereo: () -> Unit,
    onToggleThirdPerson: () -> Unit,
    onToggleComfort: () -> Unit,
    onRecenter: () -> Unit,
    onPause: () -> Unit
) {
    val speedKmh = (telemetry.speedMps * 3.6f).roundToInt()
    val gestureColor = when (telemetry.activeGesture) {
        GestureAction.AERO_BOOST, GestureAction.AIR_DASH, GestureAction.GRIND_RAIL -> CyanBoost
        GestureAction.LIGHT_DASH -> RingGold
        GestureAction.HOMING_ATTACK -> EmeraldHill
        GestureAction.OVERHEAD_STOMP, GestureAction.BRAKE -> CrimsonHazard
        GestureAction.SPIN_DASH_CHARGE, GestureAction.SPIN_ROLL, GestureAction.SPIN_DASH_LAUNCH -> AmberSpin
        GestureAction.JUMP_SWING -> SonicBlue
        GestureAction.ARM_PUMP -> EmeraldHill
        GestureAction.IDLE -> MutedSteel
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Stats Pill: Rings + Speed + Time
            Surface(
                color = MidnightCobalt.copy(alpha = 0.78f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, GlassBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("RINGS", style = MaterialTheme.typography.labelSmall, color = RingGold)
                        Text("${telemetry.rings}", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                    }
                    Column {
                        Text("SPEED", style = MaterialTheme.typography.labelSmall, color = CyanBoost)
                        Text("$speedKmh km/h", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                    }
                    if (!isCompact) {
                        Column {
                            Text("COMBO", style = MaterialTheme.typography.labelSmall, color = EmeraldHill)
                            Text("x${telemetry.combo.coerceAtLeast(1)}", style = MaterialTheme.typography.titleMedium, color = IceWhite)
                        }
                    }
                    Column {
                        Text("TIME", style = MaterialTheme.typography.labelSmall, color = MutedSteel)
                        Text(
                            String.format("%.1fs", telemetry.elapsedSec),
                            style = MaterialTheme.typography.titleMedium,
                            color = IceWhite
                        )
                    }
                }
            }

            // Right Action Buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onToggleThirdPerson,
                    modifier = Modifier.testTag("hud_glb_view_toggle"),
                    color = if (thirdPersonGlb) RingGold.copy(alpha = 0.24f) else MidnightCobalt.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (thirdPersonGlb) RingGold else GlassBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.ViewInAr,
                            contentDescription = "Toggle 3rd-Person GLB Model View",
                            tint = if (thirdPersonGlb) RingGold else IceWhite,
                            modifier = Modifier.size(18.dp)
                        )
                        if (!isCompact) {
                            Text(
                                text = if (thirdPersonGlb) "3RD .GLB" else "1ST VR",
                                style = MaterialTheme.typography.labelSmall,
                                color = IceWhite
                            )
                        }
                    }
                }

                Surface(
                    onClick = onToggleStereo,
                    modifier = Modifier.testTag("hud_stereo_toggle"),
                    color = if (stereoMode) CyanBoost.copy(alpha = 0.25f) else MidnightCobalt.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (stereoMode) CyanBoost else GlassBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.RemoveRedEye,
                            contentDescription = "Toggle Quest 3S Stereo VR",
                            tint = if (stereoMode) CyanBoost else IceWhite,
                            modifier = Modifier.size(18.dp)
                        )
                        if (!isCompact) {
                            Text(
                                text = if (stereoMode) "SBS VR" else "MONO",
                                style = MaterialTheme.typography.labelSmall,
                                color = IceWhite
                            )
                        }
                    }
                }

                Surface(
                    onClick = onToggleComfort,
                    modifier = Modifier.testTag("hud_comfort_lab_button"),
                    color = MidnightCobalt.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    IconButton(onClick = onToggleComfort, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Filled.Analytics, contentDescription = "Comfort Lab Telemetry", tint = CyanBoost)
                    }
                }

                Surface(
                    color = MidnightCobalt.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    IconButton(
                        onClick = onRecenter,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("recenter_head_button")
                    ) {
                        Icon(Icons.Filled.CenterFocusStrong, contentDescription = stringResource(R.string.recenter_head), tint = IceWhite)
                    }
                }

                Surface(
                    color = MidnightCobalt.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    IconButton(
                        onClick = onPause,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("pause_button")
                    ) {
                        Icon(Icons.Filled.Pause, contentDescription = stringResource(R.string.pause_game), tint = IceWhite)
                    }
                }
            }
        }

        // Zone Progress + Active Gesture Badge + Boost Meter
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MidnightCobalt.copy(alpha = 0.78f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, gestureColor.copy(alpha = 0.7f))
            ) {
                Text(
                    text = "${telemetry.activeGesture.label}${if (telemetry.inLoop) " • 360° LOOP" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = gestureColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("BOOST", style = MaterialTheme.typography.labelSmall, color = CyanBoost)
                LinearProgressIndicator(
                    progress = { telemetry.boostEnergy },
                    modifier = Modifier
                        .width(72.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = CyanBoost,
                    trackColor = DeepSpaceSurface
                )
                Text(
                    text = "${(telemetry.progressFraction * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = RingGold
                )
            }
        }
    }
}

@Composable
private fun BottomGestureControls(
    telemetry: MotionTelemetry,
    inputTracker: QuestInputTracker,
    isCompact: Boolean
) {
    val pumpInteraction = remember { MutableInteractionSource() }
    val pumpPressed by pumpInteraction.collectIsPressedAsState()
    LaunchedEffect(pumpPressed) { inputTracker.setAutoPumpHeld(pumpPressed) }

    val boostInteraction = remember { MutableInteractionSource() }
    val boostPressed by boostInteraction.collectIsPressedAsState()
    LaunchedEffect(boostPressed) { inputTracker.setQuickBoostHeld(boostPressed) }

    val spinInteraction = remember { MutableInteractionSource() }
    val spinPressed by spinInteraction.collectIsPressedAsState()
    LaunchedEffect(spinPressed) { inputTracker.setQuickSpinHeld(spinPressed) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick action row (works seamlessly alongside physical arm gestures!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MidnightCobalt.copy(alpha = 0.78f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, GlassBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HoldActionButton(
                        label = "PUMP",
                        icon = Icons.AutoMirrored.Filled.DirectionsRun,
                        tint = EmeraldHill,
                        interactionSource = pumpInteraction,
                        testTag = "quick_pump_btn"
                    )
                    HoldActionButton(
                        label = "BOOST",
                        icon = Icons.Filled.Bolt,
                        tint = CyanBoost,
                        interactionSource = boostInteraction,
                        testTag = "quick_boost_btn"
                    )
                    TapActionButton(
                        label = "JUMP",
                        icon = Icons.Filled.ArrowUpward,
                        tint = SonicBlue,
                        testTag = "quick_jump_btn",
                        onClick = { inputTracker.triggerQuickJump() }
                    )
                    HoldActionButton(
                        label = "SPIN",
                        icon = Icons.Filled.Refresh,
                        tint = AmberSpin,
                        interactionSource = spinInteraction,
                        testTag = "quick_spin_btn"
                    )
                    if (!telemetry.isGrounded) {
                        TapActionButton(
                            label = if (telemetry.hasLockTarget) "HOMING" else "STOMP",
                            icon = if (telemetry.hasLockTarget) Icons.Filled.TrackChanges else Icons.Filled.ArrowDownward,
                            tint = if (telemetry.hasLockTarget) EmeraldHill else CrimsonHazard,
                            testTag = "quick_air_btn",
                            onClick = {
                                if (telemetry.hasLockTarget) inputTracker.triggerQuickHoming()
                                else inputTracker.triggerQuickStomp()
                            }
                        )
                    }
                }
            }
        }

        // Physical Left & Right VR Hand Gesture Pads
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            HandGesturePad(
                label = stringResource(R.string.left_hand_pad),
                handX = telemetry.leftHand.x + 0.45f,
                handY = telemetry.leftHand.y,
                accent = CyanBoost,
                compact = isCompact,
                onUpdate = { nx, ny, down -> inputTracker.updateLeftHandFromPad(nx, ny, down) }
            )

            Surface(
                color = MidnightCobalt.copy(alpha = 0.68f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Text(
                    text = "DRAG SKY TO LOOK-STEER\nPUMP PADS • PULL DOWN = BOOST",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedSteel,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            HandGesturePad(
                label = stringResource(R.string.right_hand_pad),
                handX = telemetry.rightHand.x - 0.45f,
                handY = telemetry.rightHand.y,
                accent = RingGold,
                compact = isCompact,
                onUpdate = { nx, ny, down -> inputTracker.updateRightHandFromPad(nx, ny, down) }
            )
        }
    }
}

@Composable
private fun HoldActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    interactionSource: MutableInteractionSource,
    testTag: String
) {
    val pressed by interactionSource.collectIsPressedAsState()
    Button(
        onClick = {},
        interactionSource = interactionSource,
        modifier = Modifier
            .height(44.dp)
            .testTag(testTag),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (pressed) tint else tint.copy(alpha = 0.18f),
            contentColor = if (pressed) MidnightCobalt else tint
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TapActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .height(44.dp)
            .testTag(testTag),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = tint.copy(alpha = 0.22f),
            contentColor = tint
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun HandGesturePad(
    label: String,
    handX: Float,
    handY: Float,
    accent: Color,
    compact: Boolean,
    onUpdate: (Float, Float, Boolean) -> Unit
) {
    val padSize = if (compact) 114.dp else 138.dp
    var padSizePx by remember { mutableStateOf(300f) }

    Surface(
        color = MidnightCobalt.copy(alpha = 0.72f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.55f)),
        modifier = Modifier.size(padSize)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    padSizePx = size.width.toFloat().coerceAtLeast(1f)
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val down = event.changes.any { it.pressed }
                            val pos = event.changes.firstOrNull()?.position
                            if (down && pos != null) {
                                val nx = ((pos.x / padSizePx) * 2f - 1f).coerceIn(-1f, 1f)
                                val ny = (1f - (pos.y / padSizePx) * 2f).coerceIn(-1f, 1f)
                                onUpdate(nx, ny, true)
                            } else {
                                onUpdate(0f, 0f, false)
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                drawLine(accent.copy(alpha = 0.22f), Offset(cx, 12f), Offset(cx, size.height - 12f), 2f)
                drawLine(accent.copy(alpha = 0.22f), Offset(12f, cy), Offset(size.width - 12f, cy), 2f)

                val dotX = (cx + handX.coerceIn(-0.9f, 0.9f) * (size.width * 0.42f))
                val dotY = (cy - handY.coerceIn(-0.9f, 0.9f) * (size.height * 0.42f))
                drawCircle(accent.copy(alpha = 0.28f), radius = 26f, center = Offset(dotX, dotY))
                drawCircle(accent, radius = 12f, center = Offset(dotX, dotY))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
            )
            Text(
                text = "JUMP ↑  BOOST ↓",
                style = MaterialTheme.typography.labelSmall,
                color = MutedSteel.copy(alpha = 0.8f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
            )
        }
    }
}

@Composable
private fun LiveComfortBlueprintOverlay(
    telemetry: MotionTelemetry,
    settings: ComfortSettings,
    onUpdateSettings: ((ComfortSettings) -> ComfortSettings) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, CyanBoost.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(containerColor = MidnightCobalt.copy(alpha = 0.9f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("VR COMFORT TELEMETRY", style = MaterialTheme.typography.titleMedium, color = CyanBoost)
                Text(
                    text = "COMFORT ${telemetry.comfortScorePct}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldHill
                )
            }

            // Live Arm Velocity vs Speed Waveform
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DeepSpaceSurface)
            ) {
                val speedPts = telemetry.speedHistory
                val armPts = telemetry.armVelocityHistory
                if (speedPts.size > 1) {
                    val path = Path()
                    speedPts.forEachIndexed { idx, v ->
                        val x = (idx.toFloat() / (speedPts.size - 1)) * size.width
                        val y = size.height - v.coerceIn(0f, 1f) * (size.height - 8f) - 4f
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = CyanBoost, style = Stroke(width = 4f, cap = StrokeCap.Round))
                }
                if (armPts.size > 1) {
                    val path = Path()
                    armPts.forEachIndexed { idx, v ->
                        val x = (idx.toFloat() / (armPts.size - 1)) * size.width
                        val y = size.height - v.coerceIn(0f, 1f) * (size.height - 8f) - 4f
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = RingGold, style = Stroke(width = 3f, cap = StrokeCap.Round))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "YAW STEER: ${telemetry.headYawDeg.roundToInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    color = IceWhite
                )
                Text(
                    text = "VIGNETTE: ${(telemetry.comfortVignetteAlpha * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanBoost
                )
                Text(
                    text = "PUMP: ${String.format("%.1f Hz", telemetry.pumpCadenceHz)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = RingGold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Horizon-Lock Loop Stabilization", style = MaterialTheme.typography.bodyMedium, color = IceWhite)
                Switch(
                    checked = settings.horizonLockEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(horizonLockEnabled = v) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = MidnightCobalt, checkedTrackColor = CyanBoost)
                )
            }
        }
    }
}

@Composable
private fun PauseOverlay(
    zoneName: String,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xBB040B1A)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(20.dp),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, CyanBoost.copy(alpha = 0.6f)),
            colors = CardDefaults.cardColors(containerColor = ElevatedCardNavy)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("PAUSED", style = MaterialTheme.typography.headlineMedium, color = IceWhite)
                Text(zoneName, style = MaterialTheme.typography.labelMedium, color = CyanBoost)
                Button(
                    onClick = onResume,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = RingGold, contentColor = MidnightCobalt)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.resume_game), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onRestart, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.restart_zone), color = IceWhite)
                }
                OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.exit_to_hub), color = MutedSteel)
                }
            }
        }
    }
}

@Composable
private fun ZoneClearOverlay(
    telemetry: MotionTelemetry,
    onRunAgain: () -> Unit,
    onNextZone: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val stageClearBmp = remember {
        runCatching {
            context.assets.open("textures/StageClear_228.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC4040B1A)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .padding(20.dp),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(2.dp, RingGold),
            colors = CardDefaults.cardColors(containerColor = ElevatedCardNavy)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (stageClearBmp != null) {
                    Image(
                        bitmap = stageClearBmp,
                        contentDescription = "Stage Clear",
                        modifier = Modifier.fillMaxWidth().height(88.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Text(stringResource(R.string.zone_clear_title), style = MaterialTheme.typography.headlineMedium, color = RingGold)
                }
                Text(telemetry.zoneName, style = MaterialTheme.typography.labelMedium, color = CyanBoost)

                Surface(
                    color = RingGold.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(2.dp, RingGold),
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(telemetry.rank, style = MaterialTheme.typography.displayLarge, color = RingGold)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    StatCol("TIME", String.format("%.1fs", telemetry.elapsedSec))
                    StatCol("RINGS", "${telemetry.rings}")
                    StatCol("TOP KM/H", "${(telemetry.topSpeedMps * 3.6f).roundToInt()}")
                    StatCol("BOTS", "${telemetry.targetsCleared}")
                }

                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onNextZone,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanBoost, contentColor = MidnightCobalt)
                ) {
                    Text(stringResource(R.string.next_zone), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onRunAgain, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.play_again), color = IceWhite)
                }
                OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.exit_to_hub), color = MutedSteel)
                }
            }
        }
    }
}

@Composable
private fun StatCol(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MutedSteel)
        Text(value, style = MaterialTheme.typography.titleMedium, color = IceWhite)
    }
}

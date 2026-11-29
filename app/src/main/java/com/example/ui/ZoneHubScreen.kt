package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CompassCalibration
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.model.ComfortSettings
import com.example.game.model.ZoneCatalog
import com.example.game.model.ZoneInfo
import com.example.ui.theme.AmberSpin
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

@Composable
fun ZoneHubScreen(
    comfortSettings: ComfortSettings,
    glbModelLabel: String = "Bundled: sonic_character.glb",
    onImportGlb: (Uri) -> Unit = {},
    onResetGlb: () -> Unit = {},
    onLaunchZone: (String) -> Unit,
    onUpdateSettings: ((ComfortSettings) -> ComfortSettings) -> Unit
) {
    val glbPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportGlb(uri)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(MidnightCobalt, DeepSpaceSurface, Color(0xFF040B1A))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Banner
            item {
                HeroBannerCard(
                    onQuickPlay = { onLaunchZone(ZoneCatalog.zones.first().id) }
                )
            }

            // Select VR Zone
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.select_zone_header),
                        style = MaterialTheme.typography.titleMedium,
                        color = CyanBoost
                    )
                    Surface(
                        color = ElevatedCardNavy,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, GlassBorder)
                    ) {
                        Text(
                            text = "QUEST 3S READY",
                            style = MaterialTheme.typography.labelSmall,
                            color = RingGold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            items(ZoneCatalog.zones, key = { it.id }) { zone ->
                ZoneCard(zone = zone, onLaunch = { onLaunchZone(zone.id) })
            }

            // 3D .GLB Model Loader Card
            item {
                GlbModelCard(
                    glbModelLabel = glbModelLabel,
                    thirdPersonGlb = comfortSettings.thirdPersonGlb,
                    onPickGlb = { glbPickerLauncher.launch(arrayOf("*/*")) },
                    onResetGlb = onResetGlb,
                    onToggleThirdPerson = { v -> onUpdateSettings { it.copy(thirdPersonGlb = v) } }
                )
            }

            // Gesture Mechanics Blueprint
            item {
                GestureBlueprintCard()
            }

            // Anti-Sickness Comfort Optics Lab
            item {
                ComfortLabCard(
                    settings = comfortSettings,
                    onUpdateSettings = onUpdateSettings
                )
            }
        }
    }
}

@Composable
private fun GlbModelCard(
    glbModelLabel: String,
    thirdPersonGlb: Boolean,
    onPickGlb: () -> Unit,
    onResetGlb: () -> Unit,
    onToggleThirdPerson: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, RingGold.copy(alpha = 0.45f)),
        colors = CardDefaults.cardColors(containerColor = ElevatedCardNavy)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.ViewInAr, contentDescription = null, tint = RingGold)
                Text(
                    text = "3D .GLB CHARACTER & ENEMY MODELS",
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite
                )
            }
            Text(
                text = "Includes bundled Sonic & Moto-Bot glTF 2.0 (.glb) meshes, or import your own .glb model from Quest / device storage.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedSteel
            )
            Surface(
                color = DeepSpaceSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = glbModelLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanBoost,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onPickGlb,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_glb_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanBoost,
                        contentColor = MidnightCobalt
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("IMPORT .GLB", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onResetGlb,
                    modifier = Modifier.testTag("reset_glb_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reset to bundled Sonic GLB", tint = IceWhite, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("SONIC", color = IceWhite)
                }
            }
            ToggleRow(
                icon = Icons.Filled.ViewInAr,
                title = "3rd-Person .GLB Avatar View",
                subtitle = "Chase your .glb character along the track (turn off for 1st-person VR)",
                checked = thirdPersonGlb,
                testTag = "third_person_glb_switch",
                onCheckedChange = onToggleThirdPerson
            )
        }
    }
}

@Composable
private fun HeroBannerCard(onQuickPlay: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.5.dp, CyanBoost.copy(alpha = 0.45f)),
        colors = CardDefaults.cardColors(containerColor = ElevatedCardNavy)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_zone_banner_1795980769033),
                contentDescription = "Sonic VR Sky Loop Zone Banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(225.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(225.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x2206132B),
                                Color(0xAA06132B),
                                Color(0xF006132B)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = SonicBlue.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = stringResource(R.string.hub_hero_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = IceWhite,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.hub_hero_title),
                    style = MaterialTheme.typography.displayLarge,
                    color = IceWhite
                )
                Text(
                    text = stringResource(R.string.hub_hero_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSteel
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onQuickPlay,
                    modifier = Modifier.testTag("quick_launch_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RingGold,
                        contentColor = MidnightCobalt
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "LAUNCH EMERALD LOOPWAY",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoneCard(
    zone: ZoneInfo,
    onLaunch: () -> Unit
) {
    val accent = Color(zone.accentHex)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("zone_card_${zone.id}")
            .clickable(onClick = onLaunch),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        colors = CardDefaults.cardColors(containerColor = ElevatedCardNavy)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Speed,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = zone.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = IceWhite
                    )
                    Surface(
                        color = accent.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = zone.difficulty,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = zone.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSteel
                )
                Text(
                    text = "${zone.lengthMeters}m • ${zone.highlightMechanics}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanBoost.copy(alpha = 0.85f)
                )
            }
            Surface(
                color = accent,
                shape = CircleShape,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Launch ${zone.title}",
                        tint = MidnightCobalt
                    )
                }
            }
        }
    }
}

@Composable
private fun GestureBlueprintCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, GlassBorder),
        colors = CardDefaults.cardColors(containerColor = DeepSpaceSurface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.SportsEsports, contentDescription = null, tint = RingGold)
                Text(
                    text = stringResource(R.string.gesture_guide_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite
                )
            }
            GestureRow(Icons.AutoMirrored.Filled.DirectionsRun, EmeraldHill, "Pump Arms", "Alternate L/R hands to accelerate")
            GestureRow(Icons.Filled.Visibility, CyanBoost, "Head Orientation", "Look left or right to carve & steer")
            GestureRow(Icons.Filled.Bolt, RingGold, "Stretch Arms Back", "Pull both hands behind hips for Aero-Boost")
            GestureRow(Icons.Filled.Speed, SonicBlue, "Swing Arm Up", "Upward swing velocity launches a VR Jump")
            GestureRow(Icons.Filled.TrackChanges, AmberSpin, "Cross Arms / Air Thrust", "Cross wrists to Spin Dash • Thrust back mid-air for Homing Attack")
            GestureRow(Icons.Filled.Shield, Color(0xFFFF4D6D), "Hands Overhead", "Raise both hands overhead mid-air to Meteor Stomp")
        }
    }
}

@Composable
private fun GestureRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    desc: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = IceWhite, fontWeight = FontWeight.Bold)
            Text(text = desc, style = MaterialTheme.typography.bodyMedium, color = MutedSteel)
        }
    }
}

@Composable
private fun ComfortLabCard(
    settings: ComfortSettings,
    onUpdateSettings: ((ComfortSettings) -> ComfortSettings) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, CyanBoost.copy(alpha = 0.35f)),
        colors = CardDefaults.cardColors(containerColor = ElevatedCardNavy)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = CyanBoost)
                Text(
                    text = stringResource(R.string.comfort_lab_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = IceWhite
                )
            }

            ToggleRow(
                icon = Icons.Filled.RemoveRedEye,
                title = stringResource(R.string.stereo_vr_label),
                subtitle = stringResource(R.string.stereo_vr_desc),
                checked = settings.stereoVrMode,
                testTag = "stereo_vr_switch",
                onCheckedChange = { v -> onUpdateSettings { it.copy(stereoVrMode = v) } }
            )

            ToggleRow(
                icon = Icons.Filled.CompassCalibration,
                title = stringResource(R.string.horizon_lock_label),
                subtitle = stringResource(R.string.horizon_lock_desc),
                checked = settings.horizonLockEnabled,
                testTag = "horizon_lock_switch",
                onCheckedChange = { v -> onUpdateSettings { it.copy(horizonLockEnabled = v) } }
            )

            ToggleRow(
                icon = Icons.Filled.Visibility,
                title = stringResource(R.string.gyro_steering_label),
                subtitle = stringResource(R.string.gyro_steering_desc),
                checked = settings.gyroTrackingEnabled,
                testTag = "gyro_steering_switch",
                onCheckedChange = { v -> onUpdateSettings { it.copy(gyroTrackingEnabled = v) } }
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.vignette_label),
                        style = MaterialTheme.typography.bodyLarge,
                        color = IceWhite
                    )
                    Text(
                        text = "${(settings.vignetteStrength * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanBoost
                    )
                }
                Text(
                    text = stringResource(R.string.vignette_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSteel
                )
                Slider(
                    value = settings.vignetteStrength,
                    onValueChange = { v -> onUpdateSettings { it.copy(vignetteStrength = v) } },
                    colors = SliderDefaults.colors(
                        thumbColor = CyanBoost,
                        activeTrackColor = SonicBlue
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SmallToggleChip(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.GraphicEq,
                    label = stringResource(R.string.audio_label),
                    checked = settings.soundEnabled,
                    onClick = { onUpdateSettings { it.copy(soundEnabled = !it.soundEnabled) } }
                )
                SmallToggleChip(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.Vibration,
                    label = stringResource(R.string.haptics_label),
                    checked = settings.hapticsEnabled,
                    onClick = { onUpdateSettings { it.copy(hapticsEnabled = !it.hapticsEnabled) } }
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = CyanBoost, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = IceWhite)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = MutedSteel)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MidnightCobalt,
                checkedTrackColor = CyanBoost
            )
        )
    }
}

@Composable
private fun SmallToggleChip(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (checked) SonicBlue.copy(alpha = 0.25f) else DeepSpaceSurface,
        border = BorderStroke(1.dp, if (checked) CyanBoost else GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = if (checked) CyanBoost else MutedSteel, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (checked) IceWhite else MutedSteel
            )
        }
    }
}

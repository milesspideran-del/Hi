package com.example.game.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class EntityType {
    RING,
    MOTO_BOT,
    EGGPAWN,
    BEETON,
    SPINNER,
    SPRING,
    SPIKE_GATE,
    STOMP_PAD,
    CREAM_NPC,
    CHEESE_RESCUE
}

data class WorldEntity(
    val id: Int,
    val type: EntityType,
    val trackS: Float,
    val lateralOffset: Float,
    val heightOffset: Float,
    val pos: Vec3,
    var collectedOrDestroyed: Boolean = false,
    var bobPhase: Float = 0f
)

data class TrackSample(
    val s: Float,
    val pos: Vec3,
    val forward: Vec3,
    val up: Vec3,
    val right: Vec3,
    val halfWidth: Float,
    val isGap: Boolean = false,
    val isLoop: Boolean = false,
    val isBoostPad: Boolean = false,
    val bankDeg: Float = 0f
)

data class ZoneInfo(
    val id: String,
    val title: String,
    val subtitle: String,
    val difficulty: String,
    val lengthMeters: Int,
    val accentHex: Long,
    val highlightMechanics: String
)

object ZoneCatalog {
    val zones = listOf(
        ZoneInfo(
            id = "sakura_forest",
            title = "CHERRY BLOSSOM VALLEY",
            subtitle = "1550m • Rolling Meadow, Canyon Cliffs, Sakura Pines & Loop",
            difficulty = "VALLEY",
            lengthMeters = 1550,
            accentHex = 0xFFFF7EC9,
            highlightMechanics = "Rolling Meadow • Canyon Cliffs • 360° Loop"
        ),
        ZoneInfo(
            id = "emerald_loopway",
            title = "EMERALD LOOPWAY",
            subtitle = "1450m • Expansive Coastal Valleys & 360° Corkscrew Loop",
            difficulty = "COMFORT",
            lengthMeters = 1450,
            accentHex = 0xFF14D873,
            highlightMechanics = "Arm Pump • Look Steer • 360° Horizon-Locked Loop"
        ),
        ZoneInfo(
            id = "sky_citadel",
            title = "SKY CITADEL GRIND",
            subtitle = "1500m • Floating Aerial Islands & High-Altitude Chasms",
            difficulty = "AGILE",
            lengthMeters = 1500,
            accentHex = 0xFF00E5FF,
            highlightMechanics = "Swing Jump • Air Homing Attack • Overhead Stomp"
        ),
        ZoneInfo(
            id = "mach_hypertunnel",
            title = "MACH HYPER-TUNNEL",
            subtitle = "1700m • Supersonic High-Banked Slaloms & Turbo Tubes",
            difficulty = "MACH",
            lengthMeters = 1700,
            accentHex = 0xFFFFD600,
            highlightMechanics = "Arms-Back Aero-Boost • Cross-Arm Spin Dash"
        ),
        ZoneInfo(
            id = "green_hill_freeroam",
            title = "FREEROAM GREEN HILL",
            subtitle = "3000m • Massive Open World, 360° Steering, Giant Loops & Sky Rails",
            difficulty = "OPEN WORLD",
            lengthMeters = 3000,
            accentHex = 0xFF14E066,
            highlightMechanics = "360° Freeroam • Centrifugal Loops • Sky Rails • Multiple Spawn Landmarks"
        )
    )
}

data class RailSegment(
    val sStart: Float,
    val sEnd: Float,
    val lateralOffset: Float,
    val lift: Float
)

data class RampSegment(
    val sStart: Float,
    val sEnd: Float,
    val lateralOffset: Float,
    val halfWidth: Float,
    val height: Float,
    val launchVy: Float
)

data class LoopRange(
    val sStart: Float,
    val sEnd: Float,
    val radius: Float,
    val corkscrew: Float
)

data class BuiltZone(
    val info: ZoneInfo,
    val samples: List<TrackSample>,
    val stepMeters: Float,
    val totalLength: Float,
    val entities: List<WorldEntity>,
    val rails: List<RailSegment> = emptyList(),
    val ramps: List<RampSegment> = emptyList(),
    val loopRange: LoopRange? = null
)

object ZoneBuilder {

    fun buildZone(zoneId: String): BuiltZone {
        val info = ZoneCatalog.zones.firstOrNull { it.id == zoneId } ?: ZoneCatalog.zones.first()
        val step = 2.0f
        val totalLength = info.lengthMeters.toFloat()
        val count = (totalLength / step).toInt() + 1

        val rawPositions = ArrayList<Vec3>(count)
        val rawUps = ArrayList<Vec3>(count)
        val rawBanks = ArrayList<Float>(count)
        val rawGaps = ArrayList<Boolean>(count)
        val rawLoops = ArrayList<Boolean>(count)
        val rawBoosts = ArrayList<Boolean>(count)
        val rawWidths = ArrayList<Float>(count)

        var x = 0f
        var y = 0f
        var z = 0f
        var heading = 0f // 0 = -Z forward

        for (i in 0 until count) {
            val s = i * step
            val t = s / totalLength

            var up = Vec3(0f, 1f, 0f)
            var bankDeg = 0f
            var isGap = false
            var isLoop = false
            var isBoostPad = false
            var width = 7.2f

            when (info.id) {
                "emerald_loopway" -> {
                    // Sweeping coastal curves, boost apron, signature 360 loop at s in [280..405]
                    if (s in 280f..405f) {
                        isLoop = true
                        val loopFrac = (s - 280f) / (405f - 280f)
                        val theta = loopFrac * (2f * PI.toFloat())
                        val radius = 21.0f
                        val loopCenterY = 21.0f
                        val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                        val rightDir = Vec3(cos(heading), 0f, sin(heading))
                        val entryX = x
                        val entryZ = z
                        val arcAdvance = radius * sin(theta)
                        val loopY = loopCenterY - radius * cos(theta)
                        val corkscrew = loopFrac * 11.0f
                        val p = Vec3(
                            entryX + forwardDir.x * arcAdvance + rightDir.x * corkscrew,
                            y + loopY,
                            entryZ + forwardDir.z * arcAdvance + rightDir.z * corkscrew
                        )
                        up = Vec3(
                            -forwardDir.x * sin(theta),
                            cos(theta),
                            -forwardDir.z * sin(theta)
                        ).normalized()
                        rawPositions.add(p)
                        rawUps.add(up)
                        rawBanks.add(0f)
                        rawGaps.add(false)
                        rawLoops.add(true)
                        rawBoosts.add(s in 268f..284f)
                        rawWidths.add(11.5f)
                        continue
                    }

                    if (s > 405f && s < 405f + step * 1.1f) {
                        val prev = rawPositions.last()
                        x = prev.x
                        y = prev.y
                        z = prev.z
                    }

                    val turnRate = when {
                        s < 90f -> 0.002f
                        s < 210f -> 0.012f * sin((s - 90f) * 0.022f)
                        s < 250f -> 0f
                        s < 530f -> -0.015f * sin((s - 380f) * 0.02f)
                        else -> 0.01f * cos(s * 0.018f)
                    }
                    heading += turnRate
                    bankDeg = (turnRate * 2600f).coerceIn(-24f, 24f)
                    val slopeY = when {
                        s in 70f..170f -> 0.15f * sin((s - 70f) / 100f * PI.toFloat())
                        s in 420f..530f -> -0.18f * sin((s - 420f) / 110f * PI.toFloat())
                        s in 570f..670f -> 0.16f * sin((s - 570f) / 100f * PI.toFloat())
                        else -> 0f
                    }
                    x += sin(heading) * step
                    z -= cos(heading) * step
                    y += slopeY * step
                    isGap = (s in 490f..510f) || (s in 645f..664f)
                    isBoostPad = (s in 44f..58f) || (s in 228f..244f) || (s in 560f..575f)
                    width = 12.5f
                }

                "sakura_forest" -> {
                    if (s in 460f..590f) {
                        isLoop = true
                        val loopFrac = (s - 460f) / 130f
                        val theta = loopFrac * (2f * PI.toFloat())
                        val radius = 22.0f
                        val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                        val rightDir = Vec3(cos(heading), 0f, sin(heading))
                        val p = Vec3(
                            x + forwardDir.x * (radius * sin(theta)) + rightDir.x * (loopFrac * 12.0f),
                            y + (radius - radius * cos(theta)),
                            z + forwardDir.z * (radius * sin(theta)) + rightDir.z * (loopFrac * 12.0f)
                        )
                        up = Vec3(
                            -forwardDir.x * sin(theta),
                            cos(theta),
                            -forwardDir.z * sin(theta)
                        ).normalized()
                        rawPositions.add(p)
                        rawUps.add(up)
                        rawBanks.add(0f)
                        rawGaps.add(false)
                        rawLoops.add(true)
                        rawBoosts.add(s in 446f..470f)
                        rawWidths.add(13.5f)
                        continue
                    }
                    if (s > 590f && s < 590f + step * 1.1f) {
                        val prev = rawPositions.last()
                        x = prev.x
                        y = prev.y
                        z = prev.z
                    }
                    val turnRate = when {
                        s < 70f -> 0.003f
                        s < 420f -> 0.014f * sin((s - 70f) * 0.017f)
                        s < 460f -> 0f
                        else -> 0.016f * cos((s - 590f) * 0.018f)
                    }
                    heading += turnRate
                    bankDeg = (turnRate * 2800f).coerceIn(-26f, 26f)
                    val slopeY = when {
                        s in 80f..210f -> 0.18f * sin((s - 80f) / 130f * PI.toFloat())
                        s in 250f..370f -> -0.16f * sin((s - 250f) / 120f * PI.toFloat())
                        s in 640f..810f -> 0.15f * sin((s - 640f) / 170f * PI.toFloat())
                        else -> 0f
                    }
                    x += sin(heading) * step
                    z -= cos(heading) * step
                    y += slopeY * step
                    isGap = (s in 325f..348f) || (s in 735f..760f)
                    isBoostPad = (s in 42f..58f) || (s in 432f..450f) || (s in 705f..720f)
                    width = 16.5f
                }

                "sky_citadel" -> {
                    if (s in 620f..740f) {
                        isLoop = true
                        val loopFrac = (s - 620f) / 120f
                        val theta = loopFrac * (2f * PI.toFloat())
                        val radius = 19.5f
                        val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                        val rightDir = Vec3(cos(heading), 0f, sin(heading))
                        val p = Vec3(
                            x + forwardDir.x * (radius * sin(theta)) + rightDir.x * (loopFrac * 10.0f),
                            y + (radius - radius * cos(theta)),
                            z + forwardDir.z * (radius * sin(theta)) + rightDir.z * (loopFrac * 10.0f)
                        )
                        up = Vec3(
                            -forwardDir.x * sin(theta),
                            cos(theta),
                            -forwardDir.z * sin(theta)
                        ).normalized()
                        rawPositions.add(p)
                        rawUps.add(up)
                        rawBanks.add(0f)
                        rawGaps.add(false)
                        rawLoops.add(true)
                        rawBoosts.add(false)
                        rawWidths.add(11.0f)
                        continue
                    }
                    if (s > 740f && s < 740f + step * 1.1f) {
                        val prev = rawPositions.last()
                        x = prev.x
                        y = prev.y
                        z = prev.z
                    }
                    val turnRate = 0.016f * sin(s * 0.014f)
                    heading += turnRate
                    bankDeg = (turnRate * 3000f).coerceIn(-30f, 30f)
                    val slopeY = when {
                        s in 90f..220f -> 0.24f
                        s in 260f..360f -> -0.18f
                        s in 440f..560f -> 0.20f * cos((s - 440f) * 0.022f)
                        else -> 0.025f * sin(s * 0.045f)
                    }
                    x += sin(heading) * step
                    z -= cos(heading) * step
                    y += slopeY * step
                    isGap = (s in 165f..188f) || (s in 310f..336f) || (s in 510f..536f)
                    isBoostPad = (s in 44f..56f) || (s in 390f..405f) || (s in 600f..616f)
                    width = 12.0f
                }

                else -> { // mach_hypertunnel or green_hill_freeroam
                    if (info.id == "green_hill_freeroam") {
                        if ((s in 350f..475f) || (s in 1200f..1325f) || (s in 2100f..2225f)) {
                            isLoop = true
                            val loopStart = if (s < 900f) 350f else if (s < 1800f) 1200f else 2100f
                            val loopFrac = (s - loopStart) / 125f
                            val theta = loopFrac * (2f * PI.toFloat())
                            val radius = 23.0f
                            val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                            val rightDir = Vec3(cos(heading), 0f, sin(heading))
                            val p = Vec3(
                                x + forwardDir.x * (radius * sin(theta)) + rightDir.x * (loopFrac * 12.0f),
                                y + (radius - radius * cos(theta.toDouble())).toFloat(),
                                z + forwardDir.z * (radius * sin(theta)) + rightDir.z * (loopFrac * 12.0f)
                            )
                            up = Vec3(
                                -forwardDir.x * sin(theta),
                                cos(theta),
                                -forwardDir.z * sin(theta)
                            ).normalized()
                            rawPositions.add(p)
                            rawUps.add(up)
                            rawBanks.add(0f)
                            rawGaps.add(false)
                            rawLoops.add(true)
                            rawBoosts.add(s <= loopStart + 12f)
                            rawWidths.add(16.0f)
                            continue
                        }
                        if ((s > 475f && s < 480f) || (s > 1325f && s < 1330f) || (s > 2225f && s < 2230f)) {
                            val prev = rawPositions.last()
                            x = prev.x
                            y = prev.y
                            z = prev.z
                        }
                        val turnRate = 0.015f * sin(s * 0.012f) + 0.008f * cos(s * 0.006f)
                        heading += turnRate
                        bankDeg = (turnRate * 2800f).coerceIn(-28f, 28f)
                        val slopeY = 0.22f * sin(s * 0.014f) * cos(s * 0.009f)
                        x += sin(heading) * step
                        z -= cos(heading) * step
                        y += slopeY * step
                        isGap = (s in 600f..630f) || (s in 1600f..1635f) || (s in 2500f..2535f)
                        isBoostPad = (s in 40f..60f) || (s in 500f..520f) || (s in 1400f..1420f) || (s in 2300f..2320f)
                        width = 16.0f
                    } else {
                        if (s in 420f..555f) {
                            isLoop = true
                            val loopFrac = (s - 420f) / 135f
                            val theta = loopFrac * (2f * PI.toFloat())
                            val radius = 23.0f
                            val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                            val rightDir = Vec3(cos(heading), 0f, sin(heading))
                            val p = Vec3(
                                x + forwardDir.x * (radius * sin(theta)) + rightDir.x * (loopFrac * 12.0f),
                                y + (radius - radius * cos(theta)),
                                z + forwardDir.z * (radius * sin(theta)) + rightDir.z * (loopFrac * 12.0f)
                            )
                            up = Vec3(
                                -forwardDir.x * sin(theta),
                                cos(theta),
                                -forwardDir.z * sin(theta)
                            ).normalized()
                            rawPositions.add(p)
                            rawUps.add(up)
                            rawBanks.add(0f)
                            rawGaps.add(false)
                            rawLoops.add(true)
                            rawBoosts.add(false)
                            rawWidths.add(12.0f)
                            continue
                        }
                        if (s > 555f && s < 555f + step * 1.1f) {
                            val prev = rawPositions.last()
                            x = prev.x
                            y = prev.y
                            z = prev.z
                        }
                        val turnRate = 0.02f * sin(s * 0.019f)
                        heading += turnRate
                        bankDeg = (turnRate * 3200f).coerceIn(-32f, 32f)
                        val slopeY = -0.05f + 0.20f * sin(s * 0.016f)
                        x += sin(heading) * step
                        z -= cos(heading) * step
                        y += slopeY * step
                        isGap = (s in 230f..255f) || (s in 710f..738f) || (s in 900f..926f)
                        isBoostPad = (s in 36f..50f) || (s in 180f..196f) || (s in 398f..416f) || (s in 670f..686f) || (s in 840f..858f)
                        width = 13.0f
                    }
                }
            }

            rawPositions.add(Vec3(x, y, z))
            rawUps.add(up)
            rawBanks.add(bankDeg)
            rawGaps.add(isGap)
            rawLoops.add(isLoop)
            rawBoosts.add(isBoostPad)
            rawWidths.add(width)
        }

        // Compute clean Frenet frames from positions
        val samples = ArrayList<TrackSample>(rawPositions.size)
        for (i in rawPositions.indices) {
            val prev = rawPositions[(i - 1).coerceAtLeast(0)]
            val next = rawPositions[(i + 1).coerceAtMost(rawPositions.lastIndex)]
            val forward = (next - prev).normalized()
            val baseUp = rawUps[i]
            val rightNoBank = forward.cross(baseUp).normalized()
            val bankRad = rawBanks[i] * (PI.toFloat() / 180f)
            val bankedUp = (baseUp * cos(bankRad) + rightNoBank * sin(bankRad)).normalized()
            val right = forward.cross(bankedUp).normalized()

            samples.add(
                TrackSample(
                    s = i * step,
                    pos = rawPositions[i],
                    forward = forward,
                    up = bankedUp,
                    right = right,
                    halfWidth = rawWidths[i] * 0.5f,
                    isGap = rawGaps[i],
                    isLoop = rawLoops[i],
                    isBoostPad = rawBoosts[i],
                    bankDeg = rawBanks[i]
                )
            )
        }

        // Populate rings, Moto-Bots, Springs, Stomp Pads, and Spike Gates
        val entities = ArrayList<WorldEntity>()
        var nextId = 1

        fun sampleAt(sVal: Float): TrackSample {
            val idx = ((sVal / step).toInt()).coerceIn(0, samples.lastIndex)
            return samples[idx]
        }

        // Ring arcs along the whole zone
        var rs = 24f
        while (rs < totalLength - 35f) {
            val smp = sampleAt(rs)
            val laneSin = sin(rs * 0.03f) * (smp.halfWidth * 0.55f)
            val arcLift = if (smp.isGap) 3.4f else 1.25f
            for (k in 0 until 4) {
                val sRing = (rs + k * 4.5f).coerceAtMost(totalLength - 20f)
                val sm = sampleAt(sRing)
                val pos = sm.pos + sm.right * laneSin + sm.up * arcLift
                entities.add(
                    WorldEntity(
                        id = nextId++,
                        type = EntityType.RING,
                        trackS = sRing,
                        lateralOffset = laneSin,
                        heightOffset = arcLift,
                        pos = pos,
                        bobPhase = sRing * 0.1f
                    )
                )
            }
            rs += 42f
        }

        // Eggpawns (ground) & Beetons (aerial) - Homing Attack chain targets!
        val botPositions = when (info.id) {
            "emerald_loopway" -> listOf(128f, 140f, 215f, 445f, 522f, 530f, 672f, 725f, 840f, 990f, 1140f)
            "sakura_forest" -> listOf(105f, 190f, 332f, 340f, 410f, 650f, 742f, 750f, 885f, 1040f, 1190f)
            "sky_citadel" -> listOf(115f, 174f, 182f, 248f, 318f, 326f, 428f, 518f, 528f, 825f, 1010f, 1180f)
            else -> listOf(110f, 122f, 238f, 248f, 340f, 610f, 718f, 728f, 908f, 918f, 995f, 1160f)
        }
        botPositions.forEachIndexed { idx, bs ->
            val sm = sampleAt(bs)
            val isFlyer = sm.isGap || (idx % 3 == 1)
            val lat = if (isFlyer) (if (idx % 2 == 0) -0.6f else 0.6f) else (if (idx % 2 == 0) -1.1f else 1.1f)
            val h = if (sm.isGap) 3.4f else if (isFlyer) 2.5f else 0.9f
            entities.add(
                WorldEntity(
                    id = nextId++,
                    type = if (isFlyer) EntityType.BEETON else EntityType.EGGPAWN,
                    trackS = bs,
                    lateralOffset = lat,
                    heightOffset = h,
                    pos = sm.pos + sm.right * lat + sm.up * h,
                    bobPhase = idx * 0.9f
                )
            )
        }

        // Spinners (aerial/ground bouncing bumpers + Homing Attack targetable)
        val spinnerPositions = when (info.id) {
            "emerald_loopway" -> listOf(92f, 224f, 462f, 682f, 910f)
            "sakura_forest" -> listOf(98f, 285f, 622f, 792f, 1010f)
            "sky_citadel" -> listOf(95f, 290f, 488f, 765f, 980f)
            else -> listOf(96f, 212f, 592f, 760f, 1080f)
        }
        spinnerPositions.forEachIndexed { idx, ss ->
            val sm = sampleAt(ss)
            val lat = if (idx % 2 == 0) -1.4f else 1.4f
            val lift = 1.15f
            entities.add(
                WorldEntity(
                    id = nextId++,
                    type = EntityType.SPINNER,
                    trackS = ss,
                    lateralOffset = lat,
                    heightOffset = lift,
                    pos = sm.pos + sm.right * lat + sm.up * lift,
                    bobPhase = idx * 1.1f
                )
            )
        }

        // Springs before big jumps or elevated segments
        val springPositions = when (info.id) {
            "emerald_loopway" -> listOf(508f, 658f)
            "sakura_forest" -> listOf(318f, 728f)
            "sky_citadel" -> listOf(158f, 304f, 504f)
            else -> listOf(224f, 704f, 894f)
        }
        springPositions.forEach { ss ->
            val sm = sampleAt(ss)
            entities.add(
                WorldEntity(
                    id = nextId++,
                    type = EntityType.SPRING,
                    trackS = ss,
                    lateralOffset = 0f,
                    heightOffset = 0.45f,
                    pos = sm.pos + sm.up * 0.45f
                )
            )
        }

        // Stomp Pads (reward Overhead Stomp with ring burst + speed boost!)
        val stompPositions = listOf(totalLength * 0.31f, totalLength * 0.78f)
        stompPositions.forEach { sp ->
            val sm = sampleAt(sp)
            if (!sm.isGap && !sm.isLoop) {
                entities.add(
                    WorldEntity(
                        id = nextId++,
                        type = EntityType.STOMP_PAD,
                        trackS = sp,
                        lateralOffset = 0f,
                        heightOffset = 0.25f,
                        pos = sm.pos + sm.up * 0.25f
                    )
                )
            }
        }

        // Spike Gates (dodgable by Head-Look Steering or jumping over!)
        val spikePositions = when (info.id) {
            "emerald_loopway" -> listOf(185f, 480f)
            "sakura_forest" -> listOf(205f, 615f, 795f)
            "sky_citadel" -> listOf(280f, 470f, 800f)
            else -> listOf(155f, 370f, 645f, 870f)
        }
        spikePositions.forEachIndexed { idx, ks ->
            val sm = sampleAt(ks)
            val lat = if (idx % 2 == 0) 1.3f else -1.3f
            entities.add(
                WorldEntity(
                    id = nextId++,
                    type = EntityType.SPIKE_GATE,
                    trackS = ks,
                    lateralOffset = lat,
                    heightOffset = 0.8f,
                    pos = sm.pos + sm.right * lat + sm.up * 0.8f
                )
            )
        }

        // Grind Rails (Rail_Path_Visual_643.glb + Rail_Path_Col_622.glb)
        val rails = when (info.id) {
            "green_hill_freeroam" -> listOf(
                RailSegment(180f, 320f, -3.2f, 2.5f),
                RailSegment(550f, 720f, 3.0f, 3.0f),
                RailSegment(980f, 1150f, -2.5f, 2.8f),
                RailSegment(1450f, 1680f, 0.0f, 3.5f),
                RailSegment(1900f, 2080f, 2.8f, 2.6f),
                RailSegment(2400f, 2650f, -3.0f, 3.2f)
            )
            "emerald_loopway" -> listOf(
                RailSegment(145f, 205f, -2.2f, 1.5f),
                RailSegment(525f, 590f, 2.0f, 1.7f),
                RailSegment(780f, 880f, 0.0f, 1.8f)
            )
            "sakura_forest" -> listOf(
                RailSegment(170f, 235f, 2.2f, 1.6f),
                RailSegment(360f, 430f, -2.0f, 1.6f),
                RailSegment(870f, 960f, 0.0f, 1.8f)
            )
            "sky_citadel" -> listOf(
                RailSegment(120f, 200f, 0.0f, 2.0f),
                RailSegment(270f, 350f, -2.2f, 2.1f),
                RailSegment(460f, 555f, 2.0f, 2.2f),
                RailSegment(840f, 940f, 0.0f, 2.0f)
            )
            else -> listOf(
                RailSegment(150f, 225f, -2.1f, 1.8f),
                RailSegment(620f, 705f, 2.1f, 1.9f),
                RailSegment(840f, 945f, 0.0f, 2.0f)
            )
        }

        // Extra Rings perched above Grind Rails
        for (rail in rails) {
            var s = rail.sStart + 6f
            while (s < rail.sEnd - 4f) {
                val sm = sampleAt(s)
                val pos = sm.pos + sm.right * rail.lateralOffset + sm.up * (rail.lift + 1.0f)
                entities.add(
                    WorldEntity(
                        id = nextId++,
                        type = EntityType.RING,
                        trackS = s,
                        lateralOffset = rail.lateralOffset,
                        heightOffset = rail.lift + 1.0f,
                        pos = pos,
                        bobPhase = s * 0.1f
                    )
                )
                s += 8f
            }
        }

        // Curved Launch Ramps (_degree_ramp_pCylinder1_634.glb)
        val ramps = when (info.id) {
            "green_hill_freeroam" -> listOf(
                RampSegment(325f, 345f, 0.0f, 4.2f, 3.5f, 18.0f),
                RampSegment(745f, 765f, 0.0f, 4.2f, 3.5f, 18.0f),
                RampSegment(1350f, 1370f, 0.0f, 4.5f, 4.0f, 20.0f),
                RampSegment(2250f, 2270f, 0.0f, 4.2f, 3.5f, 18.0f)
            )
            "emerald_loopway" -> listOf(
                RampSegment(474f, 488f, 0.0f, 3.4f, 3.0f, 15.5f),
                RampSegment(629f, 643f, 0.0f, 3.4f, 3.0f, 15.5f)
            )
            "sakura_forest" -> listOf(
                RampSegment(306f, 320f, 0.0f, 3.8f, 3.2f, 15.5f),
                RampSegment(716f, 730f, 0.0f, 3.8f, 3.2f, 15.5f),
                RampSegment(1080f, 1094f, -2.2f, 3.6f, 3.0f, 14.5f)
            )
            "sky_citadel" -> listOf(
                RampSegment(149f, 163f, 0.0f, 3.4f, 3.2f, 16.5f),
                RampSegment(494f, 508f, 0.0f, 3.4f, 3.2f, 16.5f)
            )
            else -> listOf(
                RampSegment(214f, 228f, 0.0f, 3.4f, 3.2f, 16.5f),
                RampSegment(884f, 898f, 0.0f, 3.4f, 3.2f, 16.5f)
            )
        }

        val loopRange = when (info.id) {
            "green_hill_freeroam" -> LoopRange(350f, 475f, 23.0f, 12.0f)
            "emerald_loopway" -> LoopRange(280f, 405f, 21.0f, 11.0f)
            "sakura_forest" -> LoopRange(460f, 590f, 22.0f, 12.0f)
            "sky_citadel" -> LoopRange(620f, 740f, 19.5f, 10.0f)
            else -> LoopRange(420f, 555f, 23.0f, 12.0f)
        }

        if (info.id == "sakura_forest") {
            val creamStart = sampleAt(26f)
            entities.add(
                WorldEntity(
                    id = nextId++,
                    type = EntityType.CREAM_NPC,
                    trackS = 26f,
                    lateralOffset = 3.2f,
                    heightOffset = 0f,
                    pos = creamStart.pos + creamStart.right * 3.2f
                )
            )
            val cheeseSpot = sampleAt(totalLength - 26f)
            entities.add(
                WorldEntity(
                    id = nextId++,
                    type = EntityType.CHEESE_RESCUE,
                    trackS = totalLength - 26f,
                    lateralOffset = 0f,
                    heightOffset = 1.5f,
                    pos = cheeseSpot.pos + cheeseSpot.up * 1.5f
                )
            )
            val creamEnd = sampleAt(totalLength - 26f)
            entities.add(
                WorldEntity(
                    id = nextId++,
                    type = EntityType.CREAM_NPC,
                    trackS = totalLength - 26f,
                    lateralOffset = -2.8f,
                    heightOffset = 0f,
                    pos = creamEnd.pos - creamEnd.right * 2.8f
                )
            )
        }

        return BuiltZone(
            info = info,
            samples = samples,
            stepMeters = step,
            totalLength = totalLength,
            entities = entities,
            rails = rails,
            ramps = ramps,
            loopRange = loopRange
        )
    }
}

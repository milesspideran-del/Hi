package com.example.game.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class EntityType {
    RING,
    MOTO_BOT,
    SPRING,
    SPIKE_GATE,
    STOMP_PAD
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
            id = "emerald_loopway",
            title = "EMERALD LOOPWAY",
            subtitle = "360° Sky Loop • Arm-Pump Sprint • Comfort Showcase",
            difficulty = "COMFORT",
            lengthMeters = 780,
            accentHex = 0xFF14D873,
            highlightMechanics = "Arm Pump • Look Steer • 360° Horizon-Locked Loop"
        ),
        ZoneInfo(
            id = "sakura_forest",
            title = "SAKURA FOREST SANCTUARY",
            subtitle = "Lush Canopy Trees • Blossoms • Wooden Bridges & Loop",
            difficulty = "FOREST",
            lengthMeters = 960,
            accentHex = 0xFFFF7EC9,
            highlightMechanics = "Woodland Curves • Canopy Bridges • 360° Forest Loop"
        ),
        ZoneInfo(
            id = "sky_citadel",
            title = "SKY CITADEL GRIND",
            subtitle = "Aerial Chasms • Homing Chains • Meteor Stomp Pads",
            difficulty = "AGILE",
            lengthMeters = 920,
            accentHex = 0xFF00E5FF,
            highlightMechanics = "Swing Jump • Air Homing Attack • Overhead Stomp"
        ),
        ZoneInfo(
            id = "mach_hypertunnel",
            title = "MACH HYPER-TUNNEL",
            subtitle = "Supersonic Aero-Boost • Spin Dash Slalom • Speed Rings",
            difficulty = "MACH",
            lengthMeters = 1080,
            accentHex = 0xFFFFD600,
            highlightMechanics = "Arms-Back Aero-Boost • Cross-Arm Spin Dash"
        )
    )
}

data class BuiltZone(
    val info: ZoneInfo,
    val samples: List<TrackSample>,
    val stepMeters: Float,
    val totalLength: Float,
    val entities: List<WorldEntity>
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
                        val radius = 19.5f
                        val loopCenterY = 19.5f
                        val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                        val rightDir = Vec3(cos(heading), 0f, sin(heading))
                        // Spiral corkscrew slightly to the right so track clears itself cleanly
                        val entryX = x
                        val entryZ = z
                        val arcAdvance = radius * sin(theta)
                        val loopY = loopCenterY - radius * cos(theta)
                        val corkscrew = loopFrac * 9.0f
                        val p = Vec3(
                            entryX + forwardDir.x * arcAdvance + rightDir.x * corkscrew,
                            y + loopY,
                            entryZ + forwardDir.z * arcAdvance + rightDir.z * corkscrew
                        )
                        // Recompute tangent-compatible up vector pointing inward toward loop center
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
                        rawWidths.add(6.6f)
                        continue
                    }

                    // Keep track continuous after loop exit
                    if (s > 405f && s < 405f + step * 1.1f) {
                        val prev = rawPositions.last()
                        x = prev.x
                        y = prev.y
                        z = prev.z
                    }

                    val turnRate = when {
                        s < 110f -> 0.002f
                        s < 240f -> 0.011f * sin((s - 110f) * 0.025f)
                        s < 280f -> 0f
                        s < 560f -> -0.014f * sin((s - 410f) * 0.022f)
                        else -> 0.009f * cos(s * 0.02f)
                    }
                    heading += turnRate
                    bankDeg = (turnRate * 1400f).coerceIn(-22f, 22f)
                    val slopeY = when {
                        s in 80f..180f -> 0.14f * sin((s - 80f) / 100f * PI.toFloat())
                        s in 450f..560f -> -0.18f * sin((s - 450f) / 110f * PI.toFloat())
                        s in 600f..700f -> 0.16f * sin((s - 600f) / 100f * PI.toFloat())
                        else -> 0f
                    }
                    x += sin(heading) * step
                    z -= cos(heading) * step
                    y += slopeY * step
                    isGap = (s in 515f..533f) || (s in 665f..681f)
                    isBoostPad = (s in 56f..66f) || (s in 258f..272f) || (s in 580f..592f)
                    width = if (s in 420f..510f) 6.5f else 7.6f
                }

                "sakura_forest" -> {
                    if (s in 460f..590f) {
                        isLoop = true
                        val loopFrac = (s - 460f) / 130f
                        val theta = loopFrac * (2f * PI.toFloat())
                        val radius = 20.0f
                        val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                        val rightDir = Vec3(cos(heading), 0f, sin(heading))
                        val p = Vec3(
                            x + forwardDir.x * (radius * sin(theta)) + rightDir.x * (loopFrac * 9.5f),
                            y + (radius - radius * cos(theta)),
                            z + forwardDir.z * (radius * sin(theta)) + rightDir.z * (loopFrac * 9.5f)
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
                        rawBoosts.add(s in 446f..468f)
                        rawWidths.add(7.2f)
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
                        s < 420f -> 0.013f * sin((s - 70f) * 0.019f)
                        s < 460f -> 0f
                        else -> 0.015f * cos((s - 590f) * 0.02f)
                    }
                    heading += turnRate
                    bankDeg = (turnRate * 1500f).coerceIn(-24f, 24f)
                    val slopeY = when {
                        s in 80f..210f -> 0.16f * sin((s - 80f) / 130f * PI.toFloat())
                        s in 250f..370f -> -0.15f * sin((s - 250f) / 120f * PI.toFloat())
                        s in 640f..810f -> 0.14f * sin((s - 640f) / 170f * PI.toFloat())
                        else -> 0f
                    }
                    x += sin(heading) * step
                    z -= cos(heading) * step
                    y += slopeY * step
                    isGap = (s in 325f..345f) || (s in 735f..757f)
                    isBoostPad = (s in 42f..56f) || (s in 432f..448f) || (s in 705f..718f)
                    width = 8.4f
                }

                "sky_citadel" -> {
                    // Elevated floating citadel with dramatic jumps, banked turns, and loop finale
                    if (s in 640f..760f) {
                        isLoop = true
                        val loopFrac = (s - 640f) / 120f
                        val theta = loopFrac * (2f * PI.toFloat())
                        val radius = 18.5f
                        val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                        val rightDir = Vec3(cos(heading), 0f, sin(heading))
                        val p = Vec3(
                            x + forwardDir.x * (radius * sin(theta)) + rightDir.x * (loopFrac * 8.5f),
                            y + (radius - radius * cos(theta)),
                            z + forwardDir.z * (radius * sin(theta)) + rightDir.z * (loopFrac * 8.5f)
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
                        rawWidths.add(6.2f)
                        continue
                    }
                    if (s > 760f && s < 760f + step * 1.1f) {
                        val prev = rawPositions.last()
                        x = prev.x
                        y = prev.y
                        z = prev.z
                    }
                    val turnRate = 0.015f * sin(s * 0.016f)
                    heading += turnRate
                    bankDeg = (turnRate * 1600f).coerceIn(-28f, 28f)
                    val slopeY = when {
                        s in 90f..220f -> 0.22f
                        s in 260f..360f -> -0.15f
                        s in 440f..560f -> 0.18f * cos((s - 440f) * 0.025f)
                        else -> 0.02f * sin(s * 0.05f)
                    }
                    x += sin(heading) * step
                    z -= cos(heading) * step
                    y += slopeY * step
                    isGap = (s in 165f..185f) || (s in 310f..334f) || (s in 510f..534f)
                    isBoostPad = (s in 44f..54f) || (s in 390f..402f) || (s in 620f..634f)
                    width = 6.2f
                }

                else -> { // mach_hypertunnel
                    if (s in 420f..555f) {
                        isLoop = true
                        val loopFrac = (s - 420f) / 135f
                        val theta = loopFrac * (2f * PI.toFloat())
                        val radius = 21.0f
                        val forwardDir = Vec3(sin(heading), 0f, -cos(heading))
                        val rightDir = Vec3(cos(heading), 0f, sin(heading))
                        val p = Vec3(
                            x + forwardDir.x * (radius * sin(theta)) + rightDir.x * (loopFrac * 10f),
                            y + (radius - radius * cos(theta)),
                            z + forwardDir.z * (radius * sin(theta)) + rightDir.z * (loopFrac * 10f)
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
                        rawWidths.add(6.8f)
                        continue
                    }
                    if (s > 555f && s < 555f + step * 1.1f) {
                        val prev = rawPositions.last()
                        x = prev.x
                        y = prev.y
                        z = prev.z
                    }
                    val turnRate = 0.018f * sin(s * 0.021f)
                    heading += turnRate
                    bankDeg = (turnRate * 1700f).coerceIn(-30f, 30f)
                    val slopeY = -0.06f + 0.19f * sin(s * 0.018f)
                    x += sin(heading) * step
                    z -= cos(heading) * step
                    y += slopeY * step
                    isGap = (s in 230f..252f) || (s in 710f..736f) || (s in 900f..924f)
                    isBoostPad = (s in 36f..48f) || (s in 180f..194f) || (s in 398f..414f) || (s in 670f..684f) || (s in 840f..856f)
                    width = 6.8f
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

        // Moto-Bots (Homing Attack chain targets!)
        val botPositions = when (info.id) {
            "emerald_loopway" -> listOf(128f, 140f, 215f, 445f, 522f, 530f, 672f, 725f)
            "sakura_forest" -> listOf(105f, 190f, 332f, 340f, 410f, 650f, 742f, 750f, 885f)
            "sky_citadel" -> listOf(115f, 174f, 182f, 248f, 318f, 326f, 428f, 518f, 528f, 825f)
            else -> listOf(110f, 122f, 238f, 248f, 340f, 610f, 718f, 728f, 908f, 918f, 995f)
        }
        botPositions.forEachIndexed { idx, bs ->
            val sm = sampleAt(bs)
            val lat = if (idx % 2 == 0) -0.8f else 0.8f
            val h = if (sm.isGap) 3.6f else 1.7f
            entities.add(
                WorldEntity(
                    id = nextId++,
                    type = EntityType.MOTO_BOT,
                    trackS = bs,
                    lateralOffset = lat,
                    heightOffset = h,
                    pos = sm.pos + sm.right * lat + sm.up * h,
                    bobPhase = idx * 0.9f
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

        return BuiltZone(
            info = info,
            samples = samples,
            stepMeters = step,
            totalLength = totalLength,
            entities = entities
        )
    }
}

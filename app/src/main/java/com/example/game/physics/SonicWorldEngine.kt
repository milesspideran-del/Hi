package com.example.game.physics

import com.example.game.model.BuiltZone
import com.example.game.model.ComfortSettings
import com.example.game.model.EntityType
import com.example.game.model.GestureAction
import com.example.game.model.GestureEvents
import com.example.game.model.HandSample
import com.example.game.model.MotionTelemetry
import com.example.game.model.RailSegment
import com.example.game.model.TrackSample
import com.example.game.model.Vec3
import com.example.game.model.WorldEntity
import com.example.game.model.ZoneBuilder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class RenderSnapshot(
    val zone: BuiltZone,
    val cameraPos: Vec3,
    val cameraForward: Vec3,
    val cameraUp: Vec3,
    val cameraRight: Vec3,
    val playerTrackS: Float,
    val playerPos: Vec3,
    val playerGroundPos: Vec3,
    val playerForward: Vec3,
    val playerUp: Vec3,
    val thirdPersonGlb: Boolean,
    val speedMps: Float,
    val fovDeg: Float,
    val vignetteAlpha: Float,
    val isBoosting: Boolean,
    val isRolling: Boolean,
    val isStomping: Boolean,
    val isHoming: Boolean,
    val isGrinding: Boolean = false,
    val leftHand: HandSample,
    val rightHand: HandSample,
    val lockedTarget: WorldEntity?,
    val timeSec: Float,
    val headPitchDeg: Float = 0f,
    val stridePhase: Float = 0f
)

class SonicWorldEngine(initialZoneId: String = "sakura_forest") {

    private val recognizer = GestureRecognizer()
    private var zone: BuiltZone = ZoneBuilder.buildZone(initialZoneId)

    // Player track-space + 3D physics state
    private var trackS = 4f
    private var lateralOffset = 0f
    private var heightAboveTrack = 0f
    private var forwardSpeed = 0f
    private var verticalVel = 0f
    private var isGrounded = true
    private var coyoteTime = 0f

    private var boostEnergy = 0.75f
    private var isBoosting = false
    private var isRolling = false
    private var isStomping = false
    private var isHoming = false
    private var homingTarget: WorldEntity? = null
    private var homingPos = Vec3()
    private var forceRollTimer = 0f
    private var airDashUsed = false
    private var isLightDashing = false
    private var lightDashTarget: WorldEntity? = null
    private var lightDashPos = Vec3()
    private var stridePhase = 0f
    private var lastStepHalf = 0
    private var invulnTimer = 0f
    private var boostPadTimer = 0f
    private var isGrinding = false
    private var activeRail: RailSegment? = null
    private var grindTickTimer = 0f

    @Volatile
    private var railColHalfWidth = 0.72f
    @Volatile
    private var railColHeight = 0.55f

    fun setRailCollisionBounds(halfWidth: Float, height: Float) {
        railColHalfWidth = halfWidth.coerceAtLeast(0.55f)
        railColHeight = height.coerceAtLeast(0.45f)
    }

    // Scoring & session metrics
    private var rings = 0
    private var score = 0
    private var combo = 0
    private var comboTimer = 0f
    private var targetsCleared = 0
    private var topSpeedMps = 0f
    private var elapsedSec = 0f
    private var runCompleted = false

    // Comfort & Camera state
    private var prevSpeedForJerk = 0f
    private var smoothedVignette = 0f
    private var smoothedCameraPos = Vec3()
    private var smoothedCameraFwd = Vec3(0f, 0f, -1f)
    private var smoothedCameraUp = Vec3(0f, 1f, 0f)
    private var smoothedHorizonRollDeg = 0f
    private var lastHeadPitchDeg = 0f
    private var lastCheckpointS = 4f

    // Telemetry history rings
    private val speedHistory = ArrayDeque<Float>(40)
    private val armVelHistory = ArrayDeque<Float>(40)
    private var historyAccum = 0f

    var telemetry: MotionTelemetry = MotionTelemetry()
        private set

    var renderSnapshot: RenderSnapshot = buildRenderSnapshot(
        ComfortSettings(),
        HandSample(-0.45f, -0.1f, 0.1f),
        HandSample(0.45f, -0.1f, 0.1f),
        null
    )
        private set

    init {
        loadZone(initialZoneId)
    }

    fun loadZone(zoneId: String) {
        zone = ZoneBuilder.buildZone(zoneId)
        resetRun()
    }

    fun resetRun() {
        recognizer.reset()
        zone = ZoneBuilder.buildZone(zone.info.id)
        trackS = 4f
        lateralOffset = 0f
        heightAboveTrack = 0f
        forwardSpeed = 0f
        verticalVel = 0f
        isGrounded = true
        coyoteTime = 0f
        boostEnergy = 0.75f
        isBoosting = false
        isRolling = false
        isStomping = false
        isHoming = false
        homingTarget = null
        forceRollTimer = 0f
        airDashUsed = false
        isLightDashing = false
        lightDashTarget = null
        stridePhase = 0f
        lastStepHalf = 0
        invulnTimer = 0f
        boostPadTimer = 0f
        isGrinding = false
        activeRail = null
        grindTickTimer = 0f
        rings = 0
        score = 0
        combo = 0
        comboTimer = 0f
        targetsCleared = 0
        topSpeedMps = 0f
        elapsedSec = 0f
        runCompleted = false
        prevSpeedForJerk = 0f
        smoothedVignette = 0f
        lastCheckpointS = 4f
        speedHistory.clear()
        armVelHistory.clear()

        val startSample = sampleTrack(trackS)
        smoothedCameraPos = startSample.pos + startSample.up * 1.65f
        smoothedCameraFwd = startSample.forward
        smoothedCameraUp = startSample.up
    }

    fun step(
        leftHand: HandSample,
        rightHand: HandSample,
        headYawDeg: Float,
        headPitchDeg: Float,
        comfort: ComfortSettings,
        quickJumpPulse: Boolean,
        quickBoostHold: Boolean,
        quickSpinHold: Boolean,
        quickHomingPulse: Boolean,
        quickStompPulse: Boolean,
        dt: Float,
        quickGripHold: Boolean = false,
        quickBrakeHold: Boolean = false,
        triggersHeld: Boolean = false
    ): GestureEvents {
        val safeDt = dt.coerceIn(0.001f, 0.04f)
        if (runCompleted) {
            return GestureEvents()
        }

        elapsedSec += safeDt
        invulnTimer = (invulnTimer - safeDt).coerceAtLeast(0f)
        boostPadTimer = (boostPadTimer - safeDt).coerceAtLeast(0f)
        forceRollTimer = (forceRollTimer - safeDt).coerceAtLeast(0f)
        if (comboTimer > 0f) {
            comboTimer -= safeDt
            if (comboTimer <= 0f) combo = 0
        }

        val currentSample = sampleTrack(trackS)
        val playerWorldPos = currentSample.pos +
            currentSample.right * lateralOffset +
            currentSample.up * (heightAboveTrack + 0.9f)

        val lockTarget = findLockOnTarget(playerWorldPos, currentSample)
        val nearestRing = findNearestRing(playerWorldPos)

        val gesture = recognizer.evaluate(
            left = leftHand,
            right = rightHand,
            isGrounded = isGrounded || coyoteTime > 0f,
            currentSpeedMps = forwardSpeed,
            hasLockTarget = lockTarget != null,
            dt = safeDt,
            spinTriggerHeld = triggersHeld || quickSpinHold,
            jumpTriggerHeld = triggersHeld
        )

        var jumped = false
        var boostActivated = false
        var spinDashLaunched = false
        var homingTriggered = false
        var stompTriggered = false
        var ringCollected = false
        var targetSmashed = false
        var springBounced = false
        var hazardHit = false
        var goalReached = false
        var footstepSurface: String? = null
        var lightDashActivated = false
        var railGrindTick = false

        // --- 1. SPIN ROLL / SPIN DASH ---
        val spinActive = gesture.isCrossedArms || quickSpinHold
        if ((spinActive && isGrounded && forwardSpeed > 12f) || (forceRollTimer > 0f && isGrounded)) {
            isRolling = true
        } else {
            isRolling = false
        }

        if (gesture.spinDashReleaseStrength > 0.1f && isGrounded) {
            forwardSpeed = max(forwardSpeed, 28f + gesture.spinDashReleaseStrength * 22f)
            forceRollTimer = 0.85f
            isRolling = true
            spinDashLaunched = true
        }

        // --- 2. LIGHT DASH & VR TRACK BRAKE ---
        val wantLightDash = quickGripHold && nearestRing != null && !gesture.isCrossedArms
        if (wantLightDash && !isLightDashing) {
            isLightDashing = true
            lightDashTarget = nearestRing
            lightDashPos = playerWorldPos
            lightDashActivated = true
        } else if (isLightDashing && !wantLightDash && nearestRing == null) {
            isLightDashing = false
            lightDashTarget = null
        }
        val brakingNow = !isLightDashing && isGrounded && !gesture.isCrossedArms &&
            (quickBrakeHold || (quickGripHold && nearestRing == null))

        // --- 3. ARM-PUMP LOCOMOTION + AERO BOOST ---
        val wantBoost = !brakingNow && (gesture.isAeroBoostPose || quickBoostHold) && boostEnergy > 0.04f
        if (wantBoost && !isBoosting) {
            boostActivated = true
        }
        isBoosting = wantBoost

        val baseMaxRunSpeed = 42f
        val boostMaxSpeed = 64f
        val targetMax = if (isBoosting || boostPadTimer > 0f || isLightDashing) boostMaxSpeed else baseMaxRunSpeed

        if (brakingNow) {
            forwardSpeed = (forwardSpeed - 48f * safeDt).coerceAtLeast(0f)
        } else if (isBoosting) {
            forwardSpeed += 46f * safeDt
            boostEnergy = (boostEnergy - 0.22f * safeDt).coerceAtLeast(0f)
        } else {
            val pumpAccel = gesture.pumpDrive * 45f
            forwardSpeed += pumpAccel * safeDt
            val slopeDot = currentSample.forward.y
            val slopeFactor = if (isRolling) -slopeDot * 26f else -slopeDot * 12f
            forwardSpeed += slopeFactor * safeDt

            val dragRate = when {
                isRolling -> 0.12f
                gesture.pumpDrive > 0.18f -> 0.22f
                else -> 0.85f
            }
            forwardSpeed -= forwardSpeed * dragRate * safeDt
            boostEnergy = (boostEnergy + 0.08f * safeDt).coerceAtMost(1f)
        }

        if (boostPadTimer > 0f) {
            forwardSpeed = max(forwardSpeed, 44f)
        }
        if (currentSample.isLoop && forwardSpeed > 18f) {
            forwardSpeed = max(forwardSpeed, 28f)
        }
        if (isGrinding && forwardSpeed > 4f) {
            forwardSpeed = max(forwardSpeed, 26f)
        }

        forwardSpeed = forwardSpeed.coerceIn(0f, targetMax)

        // --- 4. JUMP SWING / PUSH-OFF ---
        val triggerJump = (gesture.jumpImpulseStrength > 0f || quickJumpPulse) && (isGrounded || coyoteTime > 0f)
        if (triggerJump) {
            val strength = if (gesture.jumpImpulseStrength > 0f) gesture.jumpImpulseStrength else 1.0f
            verticalVel = 12.8f * strength
            isGrounded = false
            isGrinding = false
            activeRail = null
            coyoteTime = 0f
            heightAboveTrack = max(heightAboveTrack, 0.15f)
            isStomping = false
            jumped = true
        }

        // --- 5. MID-AIR HOMING ATTACK / AIR DASH ---
        val triggerHoming = (gesture.homingThrustTriggered || quickHomingPulse) &&
            !isGrounded && lockTarget != null && !isHoming
        if (triggerHoming) {
            isHoming = true
            isStomping = false
            homingTarget = lockTarget
            homingPos = playerWorldPos
            homingTriggered = true
        } else if (gesture.airDashTriggered && !isGrounded && lockTarget == null && !isHoming && !airDashUsed) {
            airDashUsed = true
            forwardSpeed = max(forwardSpeed, 38f)
            verticalVel = max(verticalVel, 3.8f)
            homingTriggered = true
        }

        // --- 6. OVERHEAD METEOR STOMP ---
        val triggerStomp = (gesture.overheadStompTriggered || quickStompPulse) && !isGrounded && !isStomping
        if (triggerStomp) {
            isStomping = true
            isHoming = false
            homingTarget = null
            verticalVel = -34f
            stompTriggered = true
        }

        // --- 7. MOVE ALONG TRACK / LIGHT DASH / HOMING TRAJECTORY ---
        if (isLightDashing && lightDashTarget != null) {
            val tgt = lightDashTarget!!
            val delta = tgt.pos - lightDashPos
            val dist = delta.length()
            val dashStep = 56f * safeDt
            if (dist <= dashStep + 1.5f) {
                tgt.collectedOrDestroyed = true
                trackS = tgt.trackS
                lateralOffset = tgt.lateralOffset
                heightAboveTrack = (tgt.heightOffset - 0.8f).coerceAtLeast(0f)
                forwardSpeed = max(forwardSpeed, 38f)
                rings++
                score += 50
                boostEnergy = (boostEnergy + 0.045f).coerceAtMost(1f)
                ringCollected = true
                val nextRing = findNearestRing(tgt.pos)
                if (nextRing != null && wantLightDash) {
                    lightDashTarget = nextRing
                    lightDashPos = tgt.pos
                } else {
                    isLightDashing = false
                    lightDashTarget = null
                }
            } else {
                lightDashPos = lightDashPos + delta.normalized() * dashStep
                trackS = (trackS + 42f * safeDt).coerceAtMost(tgt.trackS)
            }
        } else if (isHoming && homingTarget != null) {
            val target = homingTarget!!
            val delta = target.pos - homingPos
            val dist = delta.length()
            val dashStep = 56f * safeDt
            if (dist <= dashStep + 1.4f) {
                homingPos = target.pos
                trackS = target.trackS
                lateralOffset = target.lateralOffset
                heightAboveTrack = target.heightOffset + 0.6f
                verticalVel = 11.5f
                forwardSpeed = max(forwardSpeed, 28f)
                isHoming = false
                homingTarget = null
                if (target.type == EntityType.SPRING) {
                    verticalVel = 19.5f
                    airDashUsed = false
                    springBounced = true
                } else if (target.type == EntityType.SPINNER) {
                    verticalVel = 16.5f
                    forwardSpeed = max(forwardSpeed, 32f)
                    score += 150
                    boostEnergy = (boostEnergy + 0.14f).coerceAtMost(1f)
                    airDashUsed = false
                    springBounced = true
                } else {
                    target.collectedOrDestroyed = true
                    targetsCleared++
                    combo++
                    comboTimer = 4.0f
                    score += 250 * combo
                    boostEnergy = (boostEnergy + 0.22f).coerceAtMost(1f)
                    targetSmashed = true
                }
            } else {
                homingPos = homingPos + delta.normalized() * dashStep
                trackS = (trackS + forwardSpeed * 0.65f * safeDt).coerceAtMost(target.trackS)
            }
        } else {
            val yawNorm = (headYawDeg / 35f).coerceIn(-1f, 1f)
            val steerRate = yawNorm * comfort.headSteeringSensitivity * (7.5f + forwardSpeed * 0.24f)
            lateralOffset += steerRate * safeDt

            val prevS = trackS
            trackS += forwardSpeed * safeDt

            val newSample = sampleTrack(trackS)
            if (newSample.isBoostPad) {
                boostPadTimer = 0.7f
                boostEnergy = (boostEnergy + 0.12f).coerceAtMost(1f)
            }

            // Check Rail_Path_Col_622.glb grind rail attachment
            var matchedRail: RailSegment? = null
            if (!triggerJump) {
                for (r in zone.rails) {
                    if (trackS in r.sStart..r.sEnd) {
                        val snapLatTol = if (isGrinding && activeRail == r) 2.5f else (railColHalfWidth + 1.25f)
                        val hDiff = heightAboveTrack - r.lift
                        if (abs(lateralOffset - r.lateralOffset) <= snapLatTol &&
                            hDiff >= -1.1f &&
                            hDiff <= railColHeight + 1.45f &&
                            verticalVel <= 4.5f
                        ) {
                            matchedRail = r
                            break
                        }
                    }
                }
            }

            if (matchedRail != null) {
                isGrinding = true
                activeRail = matchedRail
                isGrounded = true
                airDashUsed = false
                isStomping = false
                verticalVel = 0f
                val snapLerp = (safeDt * 16f).coerceIn(0f, 1f)
                lateralOffset = lateralOffset * (1f - snapLerp) + matchedRail.lateralOffset * snapLerp
                heightAboveTrack = matchedRail.lift
                score += (safeDt * 45f).toInt().coerceAtLeast(1)
                grindTickTimer -= safeDt
                if (grindTickTimer <= 0f) {
                    grindTickTimer = 0.095f
                    railGrindTick = true
                }
            } else {
                if (isGrinding) {
                    isGrinding = false
                    activeRail = null
                    isGrounded = false
                    verticalVel = 5.5f
                }

                // Check curved Launch Ramps (_degree_ramp_pCylinder1_634.glb)
                var onRamp = false
                for (ramp in zone.ramps) {
                    if (prevS <= ramp.sEnd && trackS >= ramp.sEnd &&
                        abs(lateralOffset - ramp.lateralOffset) <= ramp.halfWidth + 0.8f &&
                        heightAboveTrack <= ramp.height + 1.2f
                    ) {
                        isGrounded = false
                        heightAboveTrack = max(heightAboveTrack, ramp.height)
                        verticalVel = max(verticalVel, ramp.launchVy)
                        forwardSpeed = max(forwardSpeed, 32f)
                        springBounced = true
                        onRamp = true
                        break
                    }
                    if (trackS in ramp.sStart..ramp.sEnd &&
                        abs(lateralOffset - ramp.lateralOffset) <= ramp.halfWidth &&
                        (isGrounded || heightAboveTrack <= ramp.height + 0.8f)
                    ) {
                        val frac = ((trackS - ramp.sStart) / max(1f, ramp.sEnd - ramp.sStart)).coerceIn(0f, 1f)
                        heightAboveTrack = frac.pow(1.35f) * ramp.height
                        isGrounded = true
                        onRamp = true
                        break
                    }
                }

                if (!onRamp) {
                    if (!isGrounded) {
                        verticalVel -= 27f * safeDt
                        heightAboveTrack += verticalVel * safeDt
                        if (heightAboveTrack <= 0f && !newSample.isGap && abs(lateralOffset) <= newSample.halfWidth + 0.55f) {
                            heightAboveTrack = 0f
                            airDashUsed = false
                            if (isStomping) {
                                isStomping = false
                                val smashCount = smashNearbyEntities(newSample.pos + newSample.right * lateralOffset, 6.5f)
                                if (smashCount > 0) {
                                    targetsCleared += smashCount
                                    combo += smashCount
                                    comboTimer = 4.0f
                                    score += smashCount * 300
                                    targetSmashed = true
                                }
                            }
                            verticalVel = 0f
                            isGrounded = true
                        } else if (heightAboveTrack < -18f) {
                            trackS = lastCheckpointS
                            lateralOffset = 0f
                            heightAboveTrack = 1.2f
                            verticalVel = 0f
                            forwardSpeed = 14f
                            isGrounded = false
                            isStomping = false
                            airDashUsed = false
                            hazardHit = true
                        }
                    } else {
                        airDashUsed = false
                        if (newSample.isGap || abs(lateralOffset) > newSample.halfWidth + 0.5f) {
                            isGrounded = false
                            coyoteTime = 0.18f
                        } else {
                            lastCheckpointS = (trackS - 12f).coerceAtLeast(4f)
                            lateralOffset = lateralOffset.coerceIn(-newSample.halfWidth, newSample.halfWidth)
                        }
                    }
                }
            }

            if (coyoteTime > 0f) {
                coyoteTime -= safeDt
            }
        }

        // --- 8. ENTITY COLLISIONS (RINGS, BOTS, SPRINGS, STOMP PADS, SPIKES) ---
        val updatedSample = sampleTrack(trackS)
        val updatedPos = updatedSample.pos +
            updatedSample.right * lateralOffset +
            updatedSample.up * (heightAboveTrack + 0.9f)

        val magnetRange = if (isBoosting || isRolling || isLightDashing) 3.4f else 2.2f
        for (entity in zone.entities) {
            if (entity.collectedOrDestroyed) continue
            val d = (entity.pos - updatedPos).length()
            when (entity.type) {
                EntityType.RING -> {
                    if (d < magnetRange) {
                        entity.collectedOrDestroyed = true
                        rings++
                        score += 50
                        boostEnergy = (boostEnergy + 0.045f).coerceAtMost(1f)
                        ringCollected = true
                    }
                }
                EntityType.SPRING -> {
                    if (d < 2.3f) {
                        isGrounded = false
                        heightAboveTrack = max(heightAboveTrack, 0.5f)
                        verticalVel = 19.5f
                        forwardSpeed = max(forwardSpeed, 28f)
                        airDashUsed = false
                        springBounced = true
                    }
                }
                EntityType.STOMP_PAD -> {
                    if (d < 3.0f && isStomping) {
                        entity.collectedOrDestroyed = true
                        rings += 10
                        score += 500
                        boostEnergy = 1f
                        forwardSpeed = max(forwardSpeed, 42f)
                        targetSmashed = true
                    }
                }
                EntityType.SPINNER -> {
                    if (d < 2.25f && verticalVel <= 8f) {
                        isGrounded = false
                        isGrinding = false
                        activeRail = null
                        heightAboveTrack = max(heightAboveTrack, entity.heightOffset + 0.35f)
                        verticalVel = 16.5f
                        forwardSpeed = max(forwardSpeed, 32f)
                        airDashUsed = false
                        score += 150
                        boostEnergy = (boostEnergy + 0.14f).coerceAtMost(1f)
                        springBounced = true
                    }
                }
                EntityType.MOTO_BOT, EntityType.EGGPAWN, EntityType.BEETON -> {
                    if (d < 2.2f) {
                        if (isRolling || isBoosting || !isGrounded || isStomping) {
                            entity.collectedOrDestroyed = true
                            targetsCleared++
                            combo++
                            comboTimer = 4.0f
                            score += 250 * combo
                            boostEnergy = (boostEnergy + 0.2f).coerceAtMost(1f)
                            if (!isGrounded && !isStomping) verticalVel = 10f
                            targetSmashed = true
                        } else if (invulnTimer <= 0f) {
                            invulnTimer = 1.6f
                            rings = (rings / 2)
                            forwardSpeed *= 0.45f
                            combo = 0
                            hazardHit = true
                        }
                    }
                }
                EntityType.SPIKE_GATE -> {
                    if (d < 1.85f && invulnTimer <= 0f && !isBoosting) {
                        invulnTimer = 1.5f
                        rings = (rings / 2)
                        forwardSpeed *= 0.4f
                        combo = 0
                        hazardHit = true
                    }
                }
                EntityType.CREAM_NPC -> Unit
                EntityType.CHEESE_RESCUE -> {
                    if (d < 4.5f && !runCompleted) {
                        entity.collectedOrDestroyed = true
                        rings += 25
                        score += 2000
                        runCompleted = true
                        goalReached = true
                    }
                }
            }
        }

        // Running stride footsteps
        if (forwardSpeed > 1.5f && isGrounded && !isRolling && !isLightDashing && !isGrinding) {
            stridePhase += safeDt * (4.5f + forwardSpeed * 0.65f)
            val half = (stridePhase / PI.toFloat()).toInt()
            if (half != lastStepHalf) {
                lastStepHalf = half
                footstepSurface = if (zone.info.id == "sky_citadel") "marble" else "grass"
            }
        }

        // --- 9. GOAL CHECK ---
        if (trackS >= zone.totalLength - 8f) {
            runCompleted = true
            goalReached = true
            score += rings * 100
        }

        // --- 10. COMFORT OPTICS & CAMERA SMOOTHING ---
        topSpeedMps = max(topSpeedMps, forwardSpeed)
        val accelJerk = abs(forwardSpeed - prevSpeedForJerk) / safeDt
        prevSpeedForJerk = forwardSpeed

        val targetVignette = if (comfort.vignetteStrength > 0.01f) {
            val jerkFactor = (accelJerk / 26f).coerceIn(0f, 0.85f)
            val speedFactor = ((forwardSpeed - 22f) / 36f).coerceIn(0f, 0.7f)
            val airFactor = if (!isGrounded) 0.25f else 0f
            ((jerkFactor * 0.55f + speedFactor * 0.45f + airFactor) * comfort.vignetteStrength).coerceIn(0f, 0.82f)
        } else {
            0f
        }
        smoothedVignette = smoothedVignette * (1f - safeDt * 7f) + targetVignette * (safeDt * 7f)

        val rawPlayerGround = if (isLightDashing) {
            lightDashPos - updatedSample.up * 0.6f
        } else if (isHoming) {
            homingPos - updatedSample.up * 0.6f
        } else {
            updatedSample.pos + updatedSample.right * lateralOffset + updatedSample.up * heightAboveTrack
        }
        val trackUp = if (comfort.horizonLockEnabled && !updatedSample.isLoop) {
            Vec3(0f, 1f, 0f)
        } else if (comfort.horizonLockEnabled && updatedSample.isLoop) {
            (Vec3(0f, 1f, 0f) * 0.65f + updatedSample.up * 0.35f).normalized()
        } else {
            updatedSample.up
        }
        val camTargetPos = if (comfort.thirdPersonGlb) {
            rawPlayerGround - updatedSample.forward * 3.1f + trackUp * 2.05f
        } else if (isHoming || isLightDashing) {
            (if (isLightDashing) lightDashPos else homingPos) + trackUp * 1.15f
        } else {
            rawPlayerGround + trackUp * 1.44f + updatedSample.forward * 0.08f
        }
        val camLerp = (safeDt * 18f).coerceIn(0f, 1f)
        smoothedCameraPos = smoothedCameraPos * (1f - camLerp) + camTargetPos * camLerp

        lastHeadPitchDeg = headPitchDeg.coerceIn(-45f, 35f)
        val yawRad = headYawDeg * (PI.toFloat() / 180f)
        val pitchRad = (headPitchDeg.coerceIn(-35f, 35f) + (if (comfort.thirdPersonGlb) -7f else -4f)) * (PI.toFloat() / 180f)
        val baseRight = updatedSample.forward.cross(trackUp).normalized()
        val lookYawFwd = (updatedSample.forward * cos(yawRad) + baseRight * sin(yawRad)).normalized()
        val lookFwd = (lookYawFwd * cos(pitchRad) + trackUp * sin(pitchRad)).normalized()

        smoothedCameraFwd = (smoothedCameraFwd * (1f - camLerp) + lookFwd * camLerp).normalized()
        smoothedCameraUp = (smoothedCameraUp * (1f - camLerp) + trackUp * camLerp).normalized()

        val rawBank = if (comfort.horizonLockEnabled) updatedSample.bankDeg * 0.2f else updatedSample.bankDeg
        smoothedHorizonRollDeg = smoothedHorizonRollDeg * (1f - safeDt * 8f) + rawBank * (1f - 0.1f) * (safeDt * 8f)

        historyAccum += safeDt
        if (historyAccum >= 0.08f) {
            historyAccum = 0f
            if (speedHistory.size >= 36) speedHistory.removeFirst()
            speedHistory.addLast((forwardSpeed / boostMaxSpeed).coerceIn(0f, 1f))
            if (armVelHistory.size >= 36) armVelHistory.removeFirst()
            armVelHistory.addLast((gesture.combinedArmVelocity / 3.5f).coerceIn(0f, 1f))
        }

        val speedNorm = (forwardSpeed / boostMaxSpeed).coerceIn(0f, 1.25f)
        val boostFovBonus = if (isBoosting || boostPadTimer > 0f) 5.5f else 0f
        val dynamicFov = (74f + speedNorm * 23f + boostFovBonus).coerceIn(74f, 105f)
        val comfortPct = (100 - (if (!comfort.horizonLockEnabled) 14 else 0) -
            ((1f - comfort.vignetteStrength) * 12).toInt()).coerceIn(68, 99)

        val nextAction = when {
            isLightDashing -> GestureAction.LIGHT_DASH
            isHoming -> GestureAction.HOMING_ATTACK
            isStomping -> GestureAction.OVERHEAD_STOMP
            isGrinding -> GestureAction.GRIND_RAIL
            brakingNow -> GestureAction.BRAKE
            isBoosting -> GestureAction.AERO_BOOST
            isRolling && gesture.spinDashCharge > 0.05f -> GestureAction.SPIN_DASH_CHARGE
            isRolling -> GestureAction.SPIN_ROLL
            else -> gesture.activeAction
        }

        val lockProjection = lockTarget?.let { projectTargetHint(it.pos, smoothedCameraPos, smoothedCameraFwd, smoothedCameraUp) }

        val rankStr = when {
            elapsedSec < zone.info.lengthMeters / 30f && rings >= 25 -> "S"
            elapsedSec < zone.info.lengthMeters / 22f && rings >= 15 -> "A"
            rings >= 8 -> "B"
            else -> "C"
        }

        telemetry = MotionTelemetry(
            zoneId = zone.info.id,
            zoneName = zone.info.title,
            progressFraction = (trackS / zone.totalLength).coerceIn(0f, 1f),
            speedMps = forwardSpeed,
            topSpeedMps = topSpeedMps,
            boostEnergy = boostEnergy,
            spinDashCharge = gesture.spinDashCharge,
            isGrounded = isGrounded,
            isRolling = isRolling,
            isBoosting = isBoosting,
            isStomping = isStomping,
            isHoming = isHoming,
            isGrinding = isGrinding,
            inLoop = updatedSample.isLoop,
            rings = rings,
            score = score,
            combo = combo,
            targetsCleared = targetsCleared,
            elapsedSec = elapsedSec,
            headYawDeg = headYawDeg,
            headPitchDeg = headPitchDeg,
            horizonRollDeg = smoothedHorizonRollDeg,
            comfortVignetteAlpha = smoothedVignette,
            comfortScorePct = comfortPct,
            activeGesture = nextAction,
            leftHand = leftHand,
            rightHand = rightHand,
            pumpCadenceHz = gesture.pumpCadenceHz,
            hasLockTarget = lockTarget != null,
            lockTargetDistanceM = lockTarget?.let { (it.pos - playerWorldPos).length() } ?: 0f,
            lockScreenX = lockProjection?.first ?: 0.5f,
            lockScreenY = lockProjection?.second ?: 0.45f,
            runCompleted = runCompleted,
            rank = rankStr,
            speedHistory = speedHistory.toList(),
            armVelocityHistory = armVelHistory.toList()
        )

        renderSnapshot = buildRenderSnapshot(comfort, leftHand, rightHand, lockTarget, dynamicFov)

        return GestureEvents(
            jumped = jumped,
            boostActivated = boostActivated,
            spinDashLaunched = spinDashLaunched,
            homingTriggered = homingTriggered,
            stompTriggered = stompTriggered,
            ringCollected = ringCollected,
            targetSmashed = targetSmashed,
            springBounced = springBounced,
            hazardHit = hazardHit,
            goalReached = goalReached,
            footstepSurface = footstepSurface,
            lightDashActivated = lightDashActivated,
            railGrindTick = railGrindTick
        )
    }

    private fun buildRenderSnapshot(
        comfort: ComfortSettings,
        leftHand: HandSample,
        rightHand: HandSample,
        lockTarget: WorldEntity?,
        fovDeg: Float = 78f
    ): RenderSnapshot {
        val right = smoothedCameraFwd.cross(smoothedCameraUp).normalized()
        val up = right.cross(smoothedCameraFwd).normalized()
        val sample = sampleTrack(trackS)
        val groundPos = if (isHoming) {
            homingPos - sample.up * 0.6f
        } else {
            sample.pos + sample.right * lateralOffset + sample.up * heightAboveTrack
        }
        val playerPos = groundPos + sample.up * 0.9f
        return RenderSnapshot(
            zone = zone,
            cameraPos = smoothedCameraPos,
            cameraForward = smoothedCameraFwd,
            cameraUp = up,
            cameraRight = right,
            playerTrackS = trackS,
            playerPos = playerPos,
            playerGroundPos = groundPos,
            playerForward = sample.forward,
            playerUp = sample.up,
            thirdPersonGlb = comfort.thirdPersonGlb,
            speedMps = forwardSpeed,
            fovDeg = fovDeg,
            vignetteAlpha = if (comfort.vignetteStrength > 0f) smoothedVignette else 0f,
            isBoosting = isBoosting,
            isRolling = isRolling,
            isStomping = isStomping,
            isHoming = isHoming,
            isGrinding = isGrinding,
            leftHand = leftHand,
            rightHand = rightHand,
            lockedTarget = lockTarget,
            timeSec = elapsedSec,
            headPitchDeg = lastHeadPitchDeg,
            stridePhase = stridePhase
        )
    }

    private fun sampleTrack(sVal: Float): TrackSample {
        val clamped = sVal.coerceIn(0f, zone.totalLength)
        val fIdx = clamped / zone.stepMeters
        val i0 = fIdx.toInt().coerceIn(0, zone.samples.lastIndex)
        val i1 = (i0 + 1).coerceAtMost(zone.samples.lastIndex)
        val frac = (fIdx - i0).coerceIn(0f, 1f)
        val a = zone.samples[i0]
        val b = zone.samples[i1]
        return TrackSample(
            s = clamped,
            pos = a.pos * (1f - frac) + b.pos * frac,
            forward = (a.forward * (1f - frac) + b.forward * frac).normalized(),
            up = (a.up * (1f - frac) + b.up * frac).normalized(),
            right = (a.right * (1f - frac) + b.right * frac).normalized(),
            halfWidth = a.halfWidth * (1f - frac) + b.halfWidth * frac,
            isGap = a.isGap,
            isLoop = a.isLoop || b.isLoop,
            isBoostPad = a.isBoostPad || b.isBoostPad,
            bankDeg = a.bankDeg * (1f - frac) + b.bankDeg * frac
        )
    }

    private fun findLockOnTarget(playerPos: Vec3, sample: TrackSample): WorldEntity? {
        var best: WorldEntity? = null
        var bestDist = 34f
        for (e in zone.entities) {
            if (e.collectedOrDestroyed) continue
            if (e.type != EntityType.MOTO_BOT &&
                e.type != EntityType.EGGPAWN &&
                e.type != EntityType.BEETON &&
                e.type != EntityType.SPINNER &&
                e.type != EntityType.SPRING
            ) continue
            if (e.trackS < trackS - 1f || e.trackS > trackS + 34f) continue
            val delta = e.pos - playerPos
            val dist = delta.length()
            if (dist < bestDist && delta.normalized().dot(sample.forward) > 0.35f) {
                bestDist = dist
                best = e
            }
        }
        return best
    }

    private fun findNearestRing(playerPos: Vec3): WorldEntity? {
        var best: WorldEntity? = null
        var bestDist = 14f
        for (e in zone.entities) {
            if (e.collectedOrDestroyed || e.type != EntityType.RING) continue
            if (e.trackS < trackS - 0.5f || e.trackS > trackS + 15f) continue
            val dist = (e.pos - playerPos).length()
            if (dist < bestDist) {
                bestDist = dist
                best = e
            }
        }
        return best
    }

    private fun smashNearbyEntities(center: Vec3, radius: Float): Int {
        var hits = 0
        for (e in zone.entities) {
            if (e.collectedOrDestroyed) continue
            val isEnemy = e.type == EntityType.MOTO_BOT || e.type == EntityType.EGGPAWN || e.type == EntityType.BEETON
            if (isEnemy && (e.pos - center).length() <= radius) {
                e.collectedOrDestroyed = true
                hits++
            }
        }
        return hits
    }

    private fun projectTargetHint(
        targetPos: Vec3,
        camPos: Vec3,
        camFwd: Vec3,
        camUp: Vec3
    ): Pair<Float, Float> {
        val camRight = camFwd.cross(camUp).normalized()
        val rel = targetPos - camPos
        val z = rel.dot(camFwd).coerceAtLeast(0.5f)
        val x = rel.dot(camRight)
        val y = rel.dot(camUp)
        val sx = (0.5f + (x / z) * 0.6f).coerceIn(0.15f, 0.85f)
        val sy = (0.5f - (y / z) * 0.6f).coerceIn(0.15f, 0.85f)
        return sx to sy
    }
}

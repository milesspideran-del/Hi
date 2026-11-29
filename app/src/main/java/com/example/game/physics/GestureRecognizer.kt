package com.example.game.physics

import com.example.game.model.GestureAction
import com.example.game.model.HandSample
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class RecognizedGestureFrame(
    val pumpDrive: Float,
    val pumpCadenceHz: Float,
    val isAeroBoostPose: Boolean,
    val jumpImpulseStrength: Float,
    val isCrossedArms: Boolean,
    val spinDashCharge: Float,
    val spinDashReleaseStrength: Float,
    val homingThrustTriggered: Boolean,
    val overheadStompTriggered: Boolean,
    val activeAction: GestureAction,
    val combinedArmVelocity: Float
)

class GestureRecognizer {

    private var wasCrossed = false
    private var spinCharge = 0f
    private var lastPumpSign = 0
    private var timeSinceLastSwap = 0.5f
    private var smoothedPumpDrive = 0f
    private var smoothedCadenceHz = 0f
    private var jumpCooldown = 0f
    private var homingCooldown = 0f
    private var stompCooldown = 0f

    fun reset() {
        wasCrossed = false
        spinCharge = 0f
        lastPumpSign = 0
        timeSinceLastSwap = 0.5f
        smoothedPumpDrive = 0f
        smoothedCadenceHz = 0f
        jumpCooldown = 0f
        homingCooldown = 0f
        stompCooldown = 0f
    }

    fun evaluate(
        left: HandSample,
        right: HandSample,
        isGrounded: Boolean,
        currentSpeedMps: Float,
        hasLockTarget: Boolean,
        dt: Float
    ): RecognizedGestureFrame {
        val safeDt = dt.coerceIn(0.001f, 0.05f)
        jumpCooldown = (jumpCooldown - safeDt).coerceAtLeast(0f)
        homingCooldown = (homingCooldown - safeDt).coerceAtLeast(0f)
        stompCooldown = (stompCooldown - safeDt).coerceAtLeast(0f)
        timeSinceLastSwap += safeDt

        val leftSpeed = sqrt(left.vx * left.vx + left.vy * left.vy + left.vz * left.vz)
        val rightSpeed = sqrt(right.vx * right.vx + right.vy * right.vy + right.vz * right.vz)
        val combinedArmVel = (leftSpeed + rightSpeed) * 0.5f

        // 1. Cross-arms pose: wrists brought across midline in front of chest
        val wristDist = sqrt(
            (left.x - right.x) * (left.x - right.x) +
                (left.y - right.y) * (left.y - right.y)
        )
        val armsCrossed = (left.x > 0.02f && right.x < -0.02f) ||
            (wristDist < 0.34f && left.z > -0.15f && right.z > -0.15f && left.y < 0.45f && right.y < 0.45f)

        var spinRelease = 0f
        if (armsCrossed) {
            if (isGrounded && currentSpeedMps < 14f) {
                // Stationary or slow -> Charge Spin Dash!
                spinCharge = (spinCharge + safeDt * 0.85f).coerceIn(0f, 1f)
            }
            wasCrossed = true
        } else {
            if (wasCrossed && spinCharge > 0.18f) {
                spinRelease = spinCharge
            }
            spinCharge = 0f
            wasCrossed = false
        }

        // 2. Arms stretched back ("Naruto / Sonic Sprint Pose") -> High-Gear Aero-Boost
        val aeroBoostPose = !armsCrossed &&
            left.z < -0.42f && right.z < -0.42f &&
            left.y < 0.45f && right.y < 0.45f

        // 3. Arm Pump Detection (alternating vertical + sagittal anti-phase swings)
        val phaseDiff = (left.vy - right.vy) + (left.vz - right.vz) * 0.7f
        val pumpSign = when {
            phaseDiff > 0.55f -> 1
            phaseDiff < -0.55f -> -1
            else -> 0
        }
        if (pumpSign != 0 && pumpSign != lastPumpSign) {
            val instantHz = (0.5f / timeSinceLastSwap.coerceIn(0.12f, 1.2f)).coerceIn(0.6f, 4.5f)
            smoothedCadenceHz = smoothedCadenceHz * 0.55f + instantHz * 0.45f
            timeSinceLastSwap = 0f
            lastPumpSign = pumpSign
        } else if (timeSinceLastSwap > 0.45f) {
            smoothedCadenceHz *= (1f - safeDt * 2.5f).coerceAtLeast(0f)
        }

        val antiPhaseMag = abs(left.vy - right.vy) * 0.65f + abs(left.vz - right.vz) * 0.45f
        val targetPump = if (!armsCrossed && !aeroBoostPose) {
            ((antiPhaseMag - 0.35f) * 0.55f + smoothedCadenceHz * 0.25f).coerceIn(0f, 1.35f)
        } else {
            0f
        }
        smoothedPumpDrive = smoothedPumpDrive * (1f - safeDt * 6f) + targetPump * (safeDt * 6f)

        // 4. Arm Swing Up -> Jump (either arm swung sharply upward while grounded)
        var jumpStrength = 0f
        if (isGrounded && jumpCooldown <= 0f && !armsCrossed) {
            val maxUpVy = max(left.vy, right.vy)
            if (maxUpVy > 1.75f || (left.y > 0.55f && left.vy > 1.25f) || (right.y > 0.55f && right.vy > 1.25f)) {
                jumpStrength = ((maxUpVy - 1.1f) / 2.2f).coerceIn(0.65f, 1.15f)
                jumpCooldown = 0.28f
            }
        }

        // 5. Mid-Air Backward Thrust -> Homing Attack (when lock-on target available)
        var homingTriggered = false
        if (!isGrounded && hasLockTarget && homingCooldown <= 0f && !armsCrossed) {
            val backThrust = (left.vz < -1.45f && left.z < -0.2f) ||
                (right.vz < -1.45f && right.z < -0.2f)
            if (backThrust) {
                homingTriggered = true
                homingCooldown = 0.35f
            }
        }

        // 6. Both Hands Raised Overhead -> Meteor Stomp
        var stompTriggered = false
        if (!isGrounded && stompCooldown <= 0f && !armsCrossed) {
            if (left.y > 0.62f && right.y > 0.62f) {
                stompTriggered = true
                stompCooldown = 0.45f
            }
        }

        val action = when {
            homingTriggered -> GestureAction.HOMING_ATTACK
            stompTriggered -> GestureAction.OVERHEAD_STOMP
            jumpStrength > 0f -> GestureAction.JUMP_SWING
            spinRelease > 0f -> GestureAction.SPIN_DASH_LAUNCH
            armsCrossed && spinCharge > 0.05f -> GestureAction.SPIN_DASH_CHARGE
            armsCrossed -> GestureAction.SPIN_ROLL
            aeroBoostPose -> GestureAction.AERO_BOOST
            smoothedPumpDrive > 0.16f -> GestureAction.ARM_PUMP
            else -> GestureAction.IDLE
        }

        return RecognizedGestureFrame(
            pumpDrive = smoothedPumpDrive,
            pumpCadenceHz = smoothedCadenceHz,
            isAeroBoostPose = aeroBoostPose,
            jumpImpulseStrength = jumpStrength,
            isCrossedArms = armsCrossed,
            spinDashCharge = spinCharge,
            spinDashReleaseStrength = spinRelease,
            homingThrustTriggered = homingTriggered,
            overheadStompTriggered = stompTriggered,
            activeAction = action,
            combinedArmVelocity = combinedArmVel
        )
    }
}

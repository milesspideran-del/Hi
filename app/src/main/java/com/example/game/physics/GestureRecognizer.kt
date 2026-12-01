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
    val airDashTriggered: Boolean,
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
        dt: Float,
        spinTriggerHeld: Boolean = false,
        jumpTriggerHeld: Boolean = false
    ): RecognizedGestureFrame {
        val safeDt = dt.coerceIn(0.001f, 0.05f)
        jumpCooldown = (jumpCooldown - safeDt).coerceAtLeast(0f)
        homingCooldown = (homingCooldown - safeDt).coerceAtLeast(0f)
        stompCooldown = (stompCooldown - safeDt).coerceAtLeast(0f)
        timeSinceLastSwap += safeDt

        val leftSpeed = sqrt(left.vx * left.vx + left.vy * left.vy + left.vz * left.vz)
        val rightSpeed = sqrt(right.vx * right.vx + right.vy * right.vy + right.vz * right.vz)
        val combinedArmVel = (leftSpeed + rightSpeed) * 0.5f

        // 1. Cross-arms pose: require genuine X-crossed wrists across midline in front of chest
        // (eliminates accidental Spin Dash / Roll auto-triggering when hands rest nearby)
        val armsCrossed = (left.x > 0.09f && right.x < -0.09f &&
            abs(left.y - right.y) < 0.24f && left.z > 0.05f && right.z > 0.05f) ||
            (spinTriggerHeld && left.x > 0.02f && right.x < -0.02f)

        var spinRelease = 0f
        if (armsCrossed) {
            if (isGrounded && currentSpeedMps < 14f) {
                spinCharge = (spinCharge + safeDt * 0.9f).coerceIn(0f, 1f)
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

        // 4. Arm Swing Up OR Downward Push-Off w/ Trigger -> Jump
        var jumpStrength = 0f
        if (isGrounded && jumpCooldown <= 0f && !armsCrossed) {
            val maxUpVy = max(left.vy, right.vy)
            val maxDownPush = if (jumpTriggerHeld) max(-left.vy, -right.vy) else 0f
            val bestVel = max(maxUpVy, maxDownPush)
            if (bestVel > 1.75f || (left.y > 0.55f && left.vy > 1.25f) || (right.y > 0.55f && right.vy > 1.25f)) {
                jumpStrength = ((bestVel - 1.1f) / 2.2f).coerceIn(0.65f, 1.15f)
                jumpCooldown = 0.28f
            }
        }

        // 5. Mid-Air Backward Thrust -> Homing Attack (w/ target) OR Air Dash (no target)
        var homingTriggered = false
        var airDashTriggered = false
        if (!isGrounded && homingCooldown <= 0f && !armsCrossed) {
            val backThrust = (left.vz < -1.45f && left.z < -0.2f) ||
                (right.vz < -1.45f && right.z < -0.2f)
            if (backThrust) {
                if (hasLockTarget) homingTriggered = true else airDashTriggered = true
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
            airDashTriggered -> GestureAction.AIR_DASH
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
            airDashTriggered = airDashTriggered,
            overheadStompTriggered = stompTriggered,
            activeAction = action,
            combinedArmVelocity = combinedArmVel
        )
    }
}

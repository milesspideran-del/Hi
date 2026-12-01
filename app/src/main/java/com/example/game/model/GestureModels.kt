package com.example.game.model

import kotlin.math.sqrt

data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)

    fun length(): Float = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-5f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z

    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
}

/**
 * Normalized torso-relative hand/controller sample.
 * x: lateral (-1 = far left, +1 = far right; left rest ~ -0.45, right rest ~ +0.45)
 * y: vertical (-1 = waist low, 0 = chest, +1 = high overhead)
 * z: sagittal depth (-1 = stretched behind torso, 0 = neutral side, +1 = extended forward)
 */
data class HandSample(
    val x: Float,
    val y: Float,
    val z: Float,
    val vx: Float = 0f,
    val vy: Float = 0f,
    val vz: Float = 0f
)

enum class GestureAction(val label: String, val badgeCode: String) {
    IDLE("READY // PUMP ARMS", "IDLE"),
    ARM_PUMP("ARM PUMP SPRINT", "PUMP"),
    AERO_BOOST("ARMS-BACK AERO BOOST", "BOOST"),
    JUMP_SWING("ARM SWING JUMP", "JUMP"),
    SPIN_ROLL("CROSS-ARM SPIN ROLL", "ROLL"),
    SPIN_DASH_CHARGE("CHARGING SPIN DASH", "CHARGE"),
    SPIN_DASH_LAUNCH("SPIN DASH RELEASE!", "DASH"),
    HOMING_ATTACK("MID-AIR HOMING ATTACK", "HOMING"),
    AIR_DASH("MID-AIR SONIC DASH", "AIRDASH"),
    LIGHT_DASH("LIGHT SPEED DASH", "LIGHT"),
    BRAKE("VR TRACK BRAKE", "BRAKE"),
    OVERHEAD_STOMP("OVERHEAD METEOR STOMP", "STOMP"),
    GRIND_RAIL("RAIL GRINDING!", "GRIND")
}

data class ComfortSettings(
    val stereoVrMode: Boolean = false,
    val vignetteStrength: Float = 0.72f,
    val horizonLockEnabled: Boolean = true,
    val headSteeringSensitivity: Float = 1.15f,
    val gyroTrackingEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val thirdPersonGlb: Boolean = true
)

data class GestureEvents(
    val jumped: Boolean = false,
    val boostActivated: Boolean = false,
    val spinDashLaunched: Boolean = false,
    val homingTriggered: Boolean = false,
    val stompTriggered: Boolean = false,
    val ringCollected: Boolean = false,
    val targetSmashed: Boolean = false,
    val springBounced: Boolean = false,
    val hazardHit: Boolean = false,
    val goalReached: Boolean = false,
    val footstepSurface: String? = null,
    val lightDashActivated: Boolean = false,
    val railGrindTick: Boolean = false
)

data class MotionTelemetry(
    val zoneId: String = "emerald_loopway",
    val zoneName: String = "EMERALD LOOPWAY",
    val progressFraction: Float = 0f,
    val speedMps: Float = 0f,
    val topSpeedMps: Float = 0f,
    val boostEnergy: Float = 0.65f,
    val spinDashCharge: Float = 0f,
    val isGrounded: Boolean = true,
    val isRolling: Boolean = false,
    val isBoosting: Boolean = false,
    val isStomping: Boolean = false,
    val isHoming: Boolean = false,
    val isGrinding: Boolean = false,
    val inLoop: Boolean = false,
    val rings: Int = 0,
    val score: Int = 0,
    val combo: Int = 0,
    val targetsCleared: Int = 0,
    val elapsedSec: Float = 0f,
    val headYawDeg: Float = 0f,
    val headPitchDeg: Float = 0f,
    val horizonRollDeg: Float = 0f,
    val comfortVignetteAlpha: Float = 0f,
    val comfortScorePct: Int = 98,
    val activeGesture: GestureAction = GestureAction.IDLE,
    val leftHand: HandSample = HandSample(-0.45f, -0.1f, 0.1f),
    val rightHand: HandSample = HandSample(0.45f, -0.1f, 0.1f),
    val pumpCadenceHz: Float = 0f,
    val hasLockTarget: Boolean = false,
    val lockTargetDistanceM: Float = 0f,
    val lockScreenX: Float = 0.5f,
    val lockScreenY: Float = 0.45f,
    val runCompleted: Boolean = false,
    val rank: String = "A",
    val speedHistory: List<Float> = emptyList(),
    val armVelocityHistory: List<Float> = emptyList()
)

package com.example.game.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.KeyEvent
import android.view.MotionEvent
import com.example.game.model.HandSample
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class QuestInputTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)

    private val rotMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    private var hasSensorYaw = false
    private var baseYawRad = 0f
    private var basePitchRad = 0f
    private var sensorYawDeg = 0f
    private var sensorPitchDeg = 0f
    private var sensorPumpEnergy = 0f

    // Manual touch-look offset (for phone / emulator testing)
    private var manualYawDeg = 0f
    private var manualPitchDeg = 0f

    // Dual-hand normalized positions from touch pads or controllers
    private var leftTargetX = -0.45f
    private var leftTargetY = -0.1f
    private var leftTargetZ = 0.1f
    private var rightTargetX = 0.45f
    private var rightTargetY = -0.1f
    private var rightTargetZ = 0.1f

    private var leftX = -0.45f
    private var leftY = -0.1f
    private var leftZ = 0.1f
    private var rightX = 0.45f
    private var rightY = -0.1f
    private var rightZ = 0.1f

    // Hardware Quest / Gamepad states (no thumbstick locomotion!)
    private var controllerBoostHeld = false
    private var controllerSpinHeld = false
    private var controllerGripHeld = false
    private var controllerBrakeHeld = false
    private var controllerTriggersHeld = false
    private var pendingJumpPulse = false
    private var pendingHomingPulse = false
    private var pendingStompPulse = false

    // Auto-pump cadence simulation if user holds Pump button or shakes device
    private var autoPumpHeld = false
    private var autoPumpPhase = 0f

    fun start() {
        rotationSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        accelSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    fun recenterHead() {
        baseYawRad += (sensorYawDeg * PI.toFloat() / 180f)
        basePitchRad += (sensorPitchDeg * PI.toFloat() / 180f)
        manualYawDeg = 0f
        manualPitchDeg = 0f
    }

    fun addViewportLookDelta(dxDeg: Float, dyDeg: Float) {
        manualYawDeg = (manualYawDeg + dxDeg).coerceIn(-48f, 48f)
        manualPitchDeg = (manualPitchDeg + dyDeg).coerceIn(-25f, 25f)
    }

    fun updateLeftHandFromPad(normX: Float, normY: Float, isPressed: Boolean) {
        if (!isPressed) {
            leftTargetX = -0.45f
            leftTargetY = -0.1f
            leftTargetZ = 0.1f
        } else {
            leftTargetX = (-0.45f + normX * 0.72f).coerceIn(-0.9f, 0.45f)
            leftTargetY = normY.coerceIn(-0.85f, 0.95f)
            leftTargetZ = when {
                normY < -0.35f -> -0.78f
                normY > 0.35f -> 0.55f
                else -> 0.15f
            }
        }
    }

    fun updateRightHandFromPad(normX: Float, normY: Float, isPressed: Boolean) {
        if (!isPressed) {
            rightTargetX = 0.45f
            rightTargetY = -0.1f
            rightTargetZ = 0.1f
        } else {
            rightTargetX = (0.45f + normX * 0.72f).coerceIn(-0.45f, 0.9f)
            rightTargetY = normY.coerceIn(-0.85f, 0.95f)
            rightTargetZ = when {
                normY < -0.35f -> -0.78f
                normY > 0.35f -> 0.55f
                else -> 0.15f
            }
        }
    }

    fun setAutoPumpHeld(held: Boolean) {
        autoPumpHeld = held
    }

    fun triggerQuickJump() {
        pendingJumpPulse = true
        leftTargetY = 0.85f
        rightTargetY = 0.2f
    }

    fun setQuickBoostHeld(held: Boolean) {
        controllerBoostHeld = held
    }

    fun setQuickSpinHeld(held: Boolean) {
        controllerSpinHeld = held
    }

    fun triggerQuickHoming() {
        pendingHomingPulse = true
        leftTargetZ = -0.85f
        rightTargetZ = -0.85f
    }

    fun triggerQuickStomp() {
        pendingStompPulse = true
        leftTargetY = 0.9f
        rightTargetY = 0.9f
    }

    fun onKeyEvent(event: KeyEvent): Boolean {
        val isDown = event.action == KeyEvent.ACTION_DOWN
        return when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_SPACE -> {
                if (isDown && event.repeatCount == 0) pendingJumpPulse = true
                true
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_Y -> {
                if (isDown && event.repeatCount == 0) {
                    pendingHomingPulse = true
                    pendingStompPulse = true
                }
                true
            }
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> {
                controllerGripHeld = isDown
                true
            }
            KeyEvent.KEYCODE_C -> {
                controllerSpinHeld = isDown
                true
            }
            KeyEvent.KEYCODE_F -> {
                controllerGripHeld = isDown
                true
            }
            KeyEvent.KEYCODE_B -> {
                controllerBrakeHeld = isDown
                true
            }
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2 -> {
                controllerBoostHeld = isDown
                controllerTriggersHeld = isDown
                true
            }
            else -> false
        }
    }

    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val lTrig = event.getAxisValue(MotionEvent.AXIS_LTRIGGER)
        val rTrig = event.getAxisValue(MotionEvent.AXIS_RTRIGGER)
        val lGrip = event.getAxisValue(MotionEvent.AXIS_BRAKE)
        val rGrip = event.getAxisValue(MotionEvent.AXIS_GAS)
        controllerGripHeld = lGrip > 0.55f && rGrip > 0.55f
        controllerTriggersHeld = lTrig > 0.45f || rTrig > 0.45f
        if (lTrig > 0.45f && rTrig > 0.45f) {
            controllerBoostHeld = true
            return true
        } else if (lTrig < 0.2f && rTrig < 0.2f && (lTrig > 0f || rTrig > 0f)) {
            controllerBoostHeld = false
        }
        return false
    }

    data class SampledInputs(
        val leftHand: HandSample,
        val rightHand: HandSample,
        val headYawDeg: Float,
        val headPitchDeg: Float,
        val jumpPulse: Boolean,
        val boostHeld: Boolean,
        val spinHeld: Boolean,
        val homingPulse: Boolean,
        val stompPulse: Boolean,
        val gripHeld: Boolean = false,
        val brakeHeld: Boolean = false,
        val triggersHeld: Boolean = false
    )

    fun sample(dt: Float, useGyro: Boolean): SampledInputs {
        val safeDt = dt.coerceIn(0.001f, 0.05f)

        var targetLX = leftTargetX
        var targetLY = leftTargetY
        var targetLZ = leftTargetZ
        var targetRX = rightTargetX
        var targetRY = rightTargetY
        var targetRZ = rightTargetZ

        if (autoPumpHeld || sensorPumpEnergy > 0.35f) {
            autoPumpPhase += safeDt * 14f
            val wave = sin(autoPumpPhase)
            targetLY = wave * 0.65f
            targetLZ = wave * 0.45f
            targetRY = -wave * 0.65f
            targetRZ = -wave * 0.45f
        } else if (controllerBoostHeld) {
            targetLZ = -0.82f
            targetRZ = -0.82f
            targetLY = -0.25f
            targetRY = -0.25f
        } else if (controllerSpinHeld) {
            targetLX = 0.14f
            targetRX = -0.14f
            targetLY = 0.05f
            targetRY = 0.05f
            targetLZ = 0.25f
            targetRZ = 0.25f
        }

        val followRate = (safeDt * 24f).coerceIn(0f, 1f)
        val nextLX = leftX + (targetLX - leftX) * followRate
        val nextLY = leftY + (targetLY - leftY) * followRate
        val nextLZ = leftZ + (targetLZ - leftZ) * followRate

        val nextRX = rightX + (targetRX - rightX) * followRate
        val nextRY = rightY + (targetRY - rightY) * followRate
        val nextRZ = rightZ + (targetRZ - rightZ) * followRate

        val lvx = (nextLX - leftX) / safeDt
        val lvy = (nextLY - leftY) / safeDt
        val lvz = (nextLZ - leftZ) / safeDt

        val rvx = (nextRX - rightX) / safeDt
        val rvy = (nextRY - rightY) / safeDt
        val rvz = (nextRZ - rightZ) / safeDt

        leftX = nextLX; leftY = nextLY; leftZ = nextLZ
        rightX = nextRX; rightY = nextRY; rightZ = nextRZ

        sensorPumpEnergy = (sensorPumpEnergy - safeDt * 2.2f).coerceAtLeast(0f)

        val yaw = (if (useGyro && hasSensorYaw) sensorYawDeg else 0f) + manualYawDeg
        val pitch = (if (useGyro && hasSensorYaw) sensorPitchDeg else 0f) + manualPitchDeg

        val jp = pendingJumpPulse
        val hp = pendingHomingPulse
        val sp = pendingStompPulse
        pendingJumpPulse = false
        pendingHomingPulse = false
        pendingStompPulse = false

        return SampledInputs(
            leftHand = HandSample(leftX, leftY, leftZ, lvx, lvy, lvz),
            rightHand = HandSample(rightX, rightY, rightZ, rvx, rvy, rvz),
            headYawDeg = yaw.coerceIn(-48f, 48f),
            headPitchDeg = pitch.coerceIn(-30f, 30f),
            jumpPulse = jp,
            boostHeld = controllerBoostHeld,
            spinHeld = controllerSpinHeld,
            homingPulse = hp,
            stompPulse = sp,
            gripHeld = controllerGripHeld,
            brakeHeld = controllerBrakeHeld,
            triggersHeld = controllerTriggersHeld
        )
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                SensorManager.getOrientation(rotMatrix, orientation)
                val rawYaw = orientation[0]
                val rawPitch = orientation[1]
                if (!hasSensorYaw) {
                    baseYawRad = rawYaw
                    basePitchRad = rawPitch
                    hasSensorYaw = true
                }
                var dy = rawYaw - baseYawRad
                while (dy > PI) dy -= (2.0 * PI).toFloat()
                while (dy < -PI) dy += (2.0 * PI).toFloat()
                sensorYawDeg = (dy * 180f / PI.toFloat()).coerceIn(-45f, 45f)
                sensorPitchDeg = ((rawPitch - basePitchRad) * 180f / PI.toFloat()).coerceIn(-25f, 25f)
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val ay = event.values[1]
                val az = event.values[2]
                val mag = kotlin.math.sqrt(ay * ay + az * az)
                if (mag > 4.2f) {
                    sensorPumpEnergy = ((mag - 3.5f) / 6f).coerceIn(0f, 1.2f)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

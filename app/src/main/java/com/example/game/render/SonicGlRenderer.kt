package com.example.game.render

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.game.model.BuiltZone
import com.example.game.model.EntityType
import com.example.game.model.Vec3
import com.example.game.physics.RenderSnapshot
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SonicGlSurfaceView(
    context: Context,
    val renderer: SonicGlRenderer
) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }
}

class SonicGlRenderer(
    private val snapshotProvider: () -> RenderSnapshot,
    private val stereoEnabledProvider: () -> Boolean,
    private val onFrameTick: (Float) -> Unit
) : GLSurfaceView.Renderer {

    private var program3D = 0
    private var uMvpLoc = 0
    private var uColorLoc = 0
    private var uLightDirLoc = 0
    private var uUseLightingLoc = 0
    private var uFogColorLoc = 0
    private var uFogRangeLoc = 0
    private var aPosLoc = 0
    private var aNormLoc = 0
    private var aColorLoc = 0

    private var vignetteProgram = 0
    private var vPosLoc = 0
    private var vAlphaLoc = 0
    private var vBoostLoc = 0

    private var width = 1280
    private var height = 720
    private var lastNano = System.nanoTime()

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)

    private var ringBuffer: FloatBuffer? = null
    private var ringVertexCount = 0

    private var sphereBuffer: FloatBuffer? = null
    private var sphereVertexCount = 0

    private var boxBuffer: FloatBuffer? = null
    private var boxVertexCount = 0

    private var coneBuffer: FloatBuffer? = null
    private var coneVertexCount = 0

    private var skyQuadBuffer: FloatBuffer? = null
    private var gridBuffer: FloatBuffer? = null
    private var gridVertexCount = 0
    private var oceanBuffer: FloatBuffer? = null

    private var cachedZoneId: String = ""
    private var trackBuffer: FloatBuffer? = null
    private var trackVertexCount = 0
    private var railBuffer: FloatBuffer? = null
    private var railVertexCount = 0
    private var pillarBuffer: FloatBuffer? = null
    private var pillarVertexCount = 0

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.24f, 0.72f, 1.0f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        program3D = buildProgram(VERTEX_SHADER_3D, FRAGMENT_SHADER_3D)
        uMvpLoc = GLES20.glGetUniformLocation(program3D, "uMvp")
        uColorLoc = GLES20.glGetUniformLocation(program3D, "uTintColor")
        uLightDirLoc = GLES20.glGetUniformLocation(program3D, "uLightDir")
        uUseLightingLoc = GLES20.glGetUniformLocation(program3D, "uUseLighting")
        uFogColorLoc = GLES20.glGetUniformLocation(program3D, "uFogColor")
        uFogRangeLoc = GLES20.glGetUniformLocation(program3D, "uFogRange")
        aPosLoc = GLES20.glGetAttribLocation(program3D, "aPos")
        aNormLoc = GLES20.glGetAttribLocation(program3D, "aNormal")
        aColorLoc = GLES20.glGetAttribLocation(program3D, "aColor")

        vignetteProgram = buildProgram(VERTEX_SHADER_VIGNETTE, FRAGMENT_SHADER_VIGNETTE)
        vPosLoc = GLES20.glGetAttribLocation(vignetteProgram, "aPos")
        vAlphaLoc = GLES20.glGetUniformLocation(vignetteProgram, "uVignetteAlpha")
        vBoostLoc = GLES20.glGetUniformLocation(vignetteProgram, "uBoostPulse")

        buildStaticMeshes()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastNano) / 1_000_000_000.0f).coerceIn(0.001f, 0.04f)
        lastNano = now
        onFrameTick(dt)

        val snap = snapshotProvider()
        if (snap.zone.info.id != cachedZoneId) {
            rebuildZoneTrackMeshes(snap.zone)
            cachedZoneId = snap.zone.info.id
        }

        val stereo = stereoEnabledProvider()
        if (stereo) {
            val halfW = (width / 2).coerceAtLeast(1)
            val ipdHalf = 0.033f
            renderEye(snap, 0, 0, halfW, height, -ipdHalf)
            renderEye(snap, halfW, 0, width - halfW, height, ipdHalf)
        } else {
            renderEye(snap, 0, 0, width, height, 0f)
        }
    }

    private fun renderEye(
        snap: RenderSnapshot,
        vx: Int,
        vy: Int,
        vw: Int,
        vh: Int,
        eyeOffsetMeters: Float
    ) {
        GLES20.glViewport(vx, vy, vw, vh)
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        GLES20.glScissor(vx, vy, vw, vh)

        // Smooth zone-matched sky & distance fog color
        val (skyR, skyG, skyB) = when (snap.zone.info.id) {
            "mach_hypertunnel" -> Triple(0.95f, 0.48f, 0.25f)
            "sakura_forest" -> Triple(0.42f, 0.80f, 0.72f)
            "sky_citadel" -> Triple(0.15f, 0.56f, 0.98f)
            else -> Triple(0.24f, 0.72f, 1.0f)
        }
        GLES20.glClearColor(skyR, skyG, skyB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val aspect = vw.toFloat() / vh.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, snap.fovDeg, aspect, 0.15f, 450f)

        val eyePos = snap.cameraPos + snap.cameraRight * eyeOffsetMeters
        val lookAt = eyePos + snap.cameraForward * 10f
        Matrix.setLookAtM(
            viewMatrix, 0,
            eyePos.x, eyePos.y, eyePos.z,
            lookAt.x, lookAt.y, lookAt.z,
            snap.cameraUp.x, snap.cameraUp.y, snap.cameraUp.z
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glUseProgram(program3D)
        GLES20.glUniform3f(uLightDirLoc, 0.45f, 0.88f, 0.32f)
        GLES20.glUniform3f(uFogColorLoc, skyR, skyG, skyB)
        GLES20.glUniform2f(uFogRangeLoc, 130f, 390f)

        // Tropical ocean water plane + comfort grid
        val gx = ((snap.playerPos.x / 12f).toInt()) * 12f
        val gz = ((snap.playerPos.z / 12f).toInt()) * 12f
        oceanBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gx, -15.2f, gz)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 0.06f, 0.52f, 0.92f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 0f)
            drawTrianglesBuffer(buf, 6)
        }

        gridBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gx, -15.0f, gz)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 0.52f, 0.92f, 1.0f, 0.32f)
            GLES20.glUniform1f(uUseLightingLoc, 0f)
            drawLinesBuffer(buf, gridVertexCount)
        }

        // Palm trees, waterfalls, checkerboard cliffs & sky clouds
        pillarBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawTrianglesBuffer(buf, pillarVertexCount)
        }

        // Emerald grass track + checkerboard brown cliff walls
        trackBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawTrianglesBuffer(buf, trackVertexCount)
        }
        railBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawTrianglesBuffer(buf, railVertexCount)
        }

        val endSample = snap.zone.samples.last()
        drawGoalGate(endSample.pos, snap.timeSec)

        val sMin = snap.playerTrackS - 14f
        val sMax = snap.playerTrackS + 190f
        for (entity in snap.zone.entities) {
            if (entity.collectedOrDestroyed) continue
            if (entity.trackS < sMin || entity.trackS > sMax) continue

            when (entity.type) {
                EntityType.RING -> {
                    ringBuffer?.let { buf ->
                        val bob = sin(snap.timeSec * 4.2f + entity.bobPhase) * 0.16f
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + bob, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, snap.timeSec * 150f + entity.id * 22f, 0f, 1f, 0f)
                        Matrix.scaleM(modelMatrix, 0, 0.74f, 0.74f, 0.74f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.86f, 0.08f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, ringVertexCount)
                    }
                }
                EntityType.MOTO_BOT -> {
                    sphereBuffer?.let { buf ->
                        val hover = sin(snap.timeSec * 5f + entity.bobPhase) * 0.2f
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + hover, entity.pos.z)
                        Matrix.scaleM(modelMatrix, 0, 0.95f, 0.85f, 1.05f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.16f, 0.24f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, sphereVertexCount)
                    }
                    if (snap.lockedTarget?.id == entity.id) {
                        ringBuffer?.let { buf ->
                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                            Matrix.rotateM(modelMatrix, 0, snap.timeSec * 260f, 0f, 0f, 1f)
                            Matrix.scaleM(modelMatrix, 0, 1.55f, 1.55f, 1.55f)
                            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                            GLES20.glUniform4f(uColorLoc, 0.1f, 1.0f, 0.45f, 0.95f)
                            GLES20.glUniform1f(uUseLightingLoc, 0f)
                            drawTrianglesBuffer(buf, ringVertexCount)
                        }
                    }
                }
                EntityType.SPRING -> {
                    boxBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.scaleM(modelMatrix, 0, 1.05f, 0.45f, 1.05f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.2f, 0.18f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, boxVertexCount)
                    }
                }
                EntityType.STOMP_PAD -> {
                    boxBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, snap.timeSec * 90f, 0f, 1f, 0f)
                        Matrix.scaleM(modelMatrix, 0, 1.25f, 0.28f, 1.25f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.86f, 0.1f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, boxVertexCount)
                    }
                }
                EntityType.SPIKE_GATE -> {
                    coneBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.scaleM(modelMatrix, 0, 0.9f, 1.45f, 0.9f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 0.88f, 0.90f, 0.95f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, coneVertexCount)
                    }
                }
            }
        }

        // First-Person Articulated Sonic Gloves, Spin Ball Glow & Red Sneakers
        drawVrGlovedHandsAndShoes(snap)

        // Dynamic Comfort Vignette + Boost Pulse
        val spinOrBoost = if (snap.isBoosting || snap.isRolling || snap.isHoming) 1f else 0f
        drawComfortVignettePass(snap.vignetteAlpha, spinOrBoost)

        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
    }

    private fun drawGoalGate(pos: Vec3, timeSec: Float) {
        ringBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, pos.x, pos.y + 3.4f, pos.z)
            Matrix.rotateM(modelMatrix, 0, timeSec * 70f, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 3.3f, 3.3f, 3.3f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 1.0f, 0.88f, 0.12f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawTrianglesBuffer(buf, ringVertexCount)
        }
    }

    private fun drawVrGlovedHandsAndShoes(snap: RenderSnapshot) {
        Matrix.setIdentityM(viewMatrix, 0)
        val vpCam = FloatArray(16)
        Matrix.multiplyMM(vpCam, 0, projMatrix, 0, viewMatrix, 0)

        fun renderHand(xNorm: Float, yNorm: Float, zNorm: Float) {
            val worldX = xNorm * 0.28f
            val worldY = -0.25f + yNorm * 0.30f
            val worldZ = -0.58f - zNorm * 0.22f

            // White Sonic Glove Palm
            sphereBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, worldX, worldY, worldZ)
                Matrix.scaleM(modelMatrix, 0, 0.082f, 0.068f, 0.105f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                if (snap.isBoosting) {
                    GLES20.glUniform4f(uColorLoc, 0.55f, 0.96f, 1.0f, 0.98f)
                } else {
                    GLES20.glUniform4f(uColorLoc, 0.98f, 0.99f, 1.0f, 0.98f)
                }
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, sphereVertexCount)
            }

            // Iconic Folded White Wrist Cuff
            ringBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, worldX, worldY - 0.01f, worldZ + 0.07f)
                Matrix.scaleM(modelMatrix, 0, 0.072f, 0.072f, 0.12f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 0.88f, 0.93f, 0.99f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, ringVertexCount)
            }
        }

        renderHand(snap.leftHand.x, snap.leftHand.y, snap.leftHand.z)
        renderHand(snap.rightHand.x, snap.rightHand.y, snap.rightHand.z)

        // Smooth Rounded Red-and-White Sneakers visible when looking down!
        val stride = sin(snap.timeSec * (4f + snap.speedMps * 0.5f)) * (if (snap.speedMps > 2f) 0.14f else 0f)
        fun renderShoe(xPos: Float, zStep: Float) {
            sphereBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, xPos, -1.25f, -0.35f + zStep)
                Matrix.scaleM(modelMatrix, 0, 0.085f, 0.058f, 0.165f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 0.92f, 0.12f, 0.16f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, sphereVertexCount)
            }
            ringBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, xPos, -1.24f, -0.35f + zStep)
                Matrix.rotateM(modelMatrix, 0, 90f, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, 0.082f, 0.068f, 0.095f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, ringVertexCount)
            }
        }
        renderShoe(-0.14f, stride)
        renderShoe(0.14f, -stride)
    }

    private fun drawComfortVignettePass(alpha: Float, boostPulse: Float) {
        if (alpha <= 0.01f && boostPulse <= 0.01f) return
        val quad = skyQuadBuffer ?: return
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(vignetteProgram)
        GLES20.glUniform1f(vAlphaLoc, alpha)
        GLES20.glUniform1f(vBoostLoc, boostPulse)

        quad.position(0)
        GLES20.glEnableVertexAttribArray(vPosLoc)
        GLES20.glVertexAttribPointer(vPosLoc, 2, GLES20.GL_FLOAT, false, 8, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(vPosLoc)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawTrianglesBuffer(buf: FloatBuffer, count: Int) {
        val stride = 9 * 4
        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormLoc)
        GLES20.glVertexAttribPointer(aNormLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(6)
        GLES20.glEnableVertexAttribArray(aColorLoc)
        GLES20.glVertexAttribPointer(aColorLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aNormLoc)
        GLES20.glDisableVertexAttribArray(aColorLoc)
    }

    private fun drawLinesBuffer(buf: FloatBuffer, count: Int) {
        val stride = 9 * 4
        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormLoc)
        GLES20.glVertexAttribPointer(aNormLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(6)
        GLES20.glEnableVertexAttribArray(aColorLoc)
        GLES20.glVertexAttribPointer(aColorLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        GLES20.glLineWidth(2f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, count)

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aNormLoc)
        GLES20.glDisableVertexAttribArray(aColorLoc)
    }

    private fun rebuildZoneTrackMeshes(zone: BuiltZone) {
        val trackFloats = ArrayList<Float>()
        val wallFloats = ArrayList<Float>()
        val sceneryFloats = ArrayList<Float>()

        val isForest = zone.info.id == "sakura_forest"
        val samples = zone.samples

        for (i in 0 until samples.lastIndex) {
            val a = samples[i]
            val b = samples[i + 1]
            if (a.isGap && b.isGap) continue

            val la = a.pos - a.right * a.halfWidth
            val ra = a.pos + a.right * a.halfWidth
            val lb = b.pos - b.right * b.halfWidth
            val rb = b.pos + b.right * b.halfWidth

            val ma = (la + ra) * 0.5f
            val mb = (lb + rb) * 0.5f

            val s = a.s
            val isBridge = !a.isLoop && (
                (isForest && ((s in 120f..164f) || (s in 630f..676f))) ||
                (!isForest && ((s in 100f..136f) || (s in 596f..628f)))
            )
            val isTunnel = !a.isLoop && (
                (isForest && ((s in 224f..262f) || (s in 818f..854f))) ||
                (!isForest && ((s in 186f..220f) || (s in 410f..442f)))
            )

            // Smooth curved cross-section grass / wood track with beveled rounded edges
            val wave = sin(i * 0.35f) * 0.035f
            val (c1r, c1g, c1b) = when {
                a.isBoostPad -> Triple(1.0f, 0.86f, 0.08f)
                isBridge -> Triple(0.58f + wave, 0.34f, 0.13f)
                isForest -> Triple(0.14f, 0.74f + wave, 0.32f)
                else -> Triple(0.14f, 0.84f + wave, 0.36f)
            }
            val (c2r, c2g, c2b) = when {
                a.isBoostPad -> Triple(0.0f, 0.92f, 1.0f)
                isBridge -> Triple(0.54f - wave, 0.31f, 0.11f)
                isForest -> Triple(0.12f, 0.70f - wave, 0.29f)
                else -> Triple(0.12f, 0.80f - wave, 0.34f)
            }
            val edgeR = if (isBridge) 0.44f else if (isForest) 0.16f else 0.16f
            val edgeG = if (isBridge) 0.25f else if (isForest) 0.62f else 0.72f
            val edgeB = if (isBridge) 0.09f else if (isForest) 0.24f else 0.28f

            val laOuter = a.pos - a.right * (a.halfWidth * 1.08f) - a.up * 0.24f
            val lbOuter = b.pos - b.right * (b.halfWidth * 1.08f) - b.up * 0.24f
            val raOuter = a.pos + a.right * (a.halfWidth * 1.08f) - a.up * 0.24f
            val rbOuter = b.pos + b.right * (b.halfWidth * 1.08f) - b.up * 0.24f

            val nLaOuter = (a.up * 0.65f - a.right * 0.76f).normalized()
            val nLbOuter = (b.up * 0.65f - b.right * 0.76f).normalized()
            val nRaOuter = (a.up * 0.65f + a.right * 0.76f).normalized()
            val nRbOuter = (b.up * 0.65f + b.right * 0.76f).normalized()
            val nLa = (a.up * 0.96f - a.right * 0.22f).normalized()
            val nLb = (b.up * 0.96f - b.right * 0.22f).normalized()
            val nRa = (a.up * 0.96f + a.right * 0.22f).normalized()
            val nRb = (b.up * 0.96f + b.right * 0.22f).normalized()

            // Outer left rounded lip
            pushTriColorSmooth(trackFloats, laOuter, nLaOuter, edgeR, edgeG, edgeB, lb, nLb, c1r, c1g, c1b, la, nLa, c1r, c1g, c1b)
            pushTriColorSmooth(trackFloats, laOuter, nLaOuter, edgeR, edgeG, edgeB, lbOuter, nLbOuter, edgeR, edgeG, edgeB, lb, nLb, c1r, c1g, c1b)
            // Center-left smooth surface
            pushTriColorSmooth(trackFloats, la, nLa, c1r, c1g, c1b, mb, b.up, c1r, c1g, c1b, ma, a.up, c1r, c1g, c1b)
            pushTriColorSmooth(trackFloats, la, nLa, c1r, c1g, c1b, lb, nLb, c1r, c1g, c1b, mb, b.up, c1r, c1g, c1b)
            // Center-right smooth surface
            pushTriColorSmooth(trackFloats, ma, a.up, c2r, c2g, c2b, rb, nRb, c2r, c2g, c2b, ra, nRa, c2r, c2g, c2b)
            pushTriColorSmooth(trackFloats, ma, a.up, c2r, c2g, c2b, mb, b.up, c2r, c2g, c2b, rb, nRb, c2r, c2g, c2b)
            // Outer right rounded lip
            pushTriColorSmooth(trackFloats, ra, nRa, c2r, c2g, c2b, rbOuter, nRbOuter, edgeR, edgeG, edgeB, raOuter, nRaOuter, edgeR, edgeG, edgeB)
            pushTriColorSmooth(trackFloats, ra, nRa, c2r, c2g, c2b, rb, nRb, c2r, c2g, c2b, rbOuter, nRbOuter, edgeR, edgeG, edgeB)

            if (isBridge && i % 3 == 0) {
                addCylinder(sceneryFloats, la + a.up * 0.65f, 0.16f, 0.18f, 1.3f, 12, 0.48f, 0.27f, 0.10f)
                addCylinder(sceneryFloats, ra + a.up * 0.65f, 0.16f, 0.18f, 1.3f, 12, 0.48f, 0.27f, 0.10f)
            }

            if (isTunnel && i % 2 == 0) {
                val archH = 4.6f
                val rStone = if (isForest) 0.40f else 0.72f
                val gStone = if (isForest) 0.46f else 0.44f
                val bStone = if (isForest) 0.38f else 0.20f
                addCylinder(sceneryFloats, la + a.up * (archH * 0.5f), 0.55f, 0.65f, archH, 14, rStone, gStone, bStone)
                addCylinder(sceneryFloats, ra + a.up * (archH * 0.5f), 0.55f, 0.65f, archH, 14, rStone, gStone, bStone)
                addSmoothSphere(sceneryFloats, a.pos + a.up * archH, a.halfWidth + 0.6f, 1.0f, 1.2f, 0.16f, 0.76f, 0.34f)
            }

            // Smooth Curved S-Profile Hillside Slopes beneath solid track (no sheer seams!)
            if (!a.isLoop && !b.isLoop && !isBridge) {
                val dropMid = 4.2f
                val flareMid = 2.6f
                val dropBot = 11.5f
                val flareBot = 6.2f

                val laM = laOuter - Vec3(0f, dropMid, 0f) - a.right * flareMid
                val lbM = lbOuter - Vec3(0f, dropMid, 0f) - b.right * flareMid
                val raM = raOuter - Vec3(0f, dropMid, 0f) + a.right * flareMid
                val rbM = rbOuter - Vec3(0f, dropMid, 0f) + b.right * flareMid

                val laB = laOuter - Vec3(0f, dropBot, 0f) - a.right * flareBot
                val lbB = lbOuter - Vec3(0f, dropBot, 0f) - b.right * flareBot
                val raB = raOuter - Vec3(0f, dropBot, 0f) + a.right * flareBot
                val rbB = rbOuter - Vec3(0f, dropBot, 0f) + b.right * flareBot

                val midR = if (isForest) 0.20f else 0.58f
                val midG = if (isForest) 0.56f else 0.38f
                val midB = if (isForest) 0.26f else 0.17f
                val botR = if (isForest) 0.24f else 0.48f
                val botG = if (isForest) 0.36f else 0.28f
                val botB = if (isForest) 0.20f else 0.12f

                val leftMidN = (a.right * -0.78f + Vec3(0f, 0.62f, 0f)).normalized()
                val leftMidNB = (b.right * -0.78f + Vec3(0f, 0.62f, 0f)).normalized()
                val leftBotN = (a.right * -0.88f + Vec3(0f, 0.47f, 0f)).normalized()
                val leftBotNB = (b.right * -0.88f + Vec3(0f, 0.47f, 0f)).normalized()

                val rightMidN = (a.right * 0.78f + Vec3(0f, 0.62f, 0f)).normalized()
                val rightMidNB = (b.right * 0.78f + Vec3(0f, 0.62f, 0f)).normalized()
                val rightBotN = (a.right * 0.88f + Vec3(0f, 0.47f, 0f)).normalized()
                val rightBotNB = (b.right * 0.88f + Vec3(0f, 0.47f, 0f)).normalized()

                // Upper left slope
                pushTriColorSmooth(wallFloats, laOuter, nLaOuter, edgeR, edgeG, edgeB, lbM, leftMidNB, midR, midG, midB, laM, leftMidN, midR, midG, midB)
                pushTriColorSmooth(wallFloats, laOuter, nLaOuter, edgeR, edgeG, edgeB, lbOuter, nLbOuter, edgeR, edgeG, edgeB, lbM, leftMidNB, midR, midG, midB)
                // Lower left slope
                pushTriColorSmooth(wallFloats, laM, leftMidN, midR, midG, midB, lbB, leftBotNB, botR, botG, botB, laB, leftBotN, botR, botG, botB)
                pushTriColorSmooth(wallFloats, laM, leftMidN, midR, midG, midB, lbM, leftMidNB, midR, midG, midB, lbB, leftBotNB, botR, botG, botB)

                // Upper right slope
                pushTriColorSmooth(wallFloats, raOuter, nRaOuter, edgeR, edgeG, edgeB, raM, rightMidN, midR, midG, midB, rbM, rightMidNB, midR, midG, midB)
                pushTriColorSmooth(wallFloats, raOuter, nRaOuter, edgeR, edgeG, edgeB, rbM, rightMidNB, midR, midG, midB, rbOuter, nRbOuter, edgeR, edgeG, edgeB)
                // Lower right slope
                pushTriColorSmooth(wallFloats, raM, rightMidN, midR, midG, midB, raB, rightBotN, botR, botG, botB, rbB, rightBotNB, botR, botG, botB)
                pushTriColorSmooth(wallFloats, raM, rightMidN, midR, midG, midB, rbB, rightBotNB, botR, botG, botB, rbM, rightMidNB, midR, midG, midB)
            }

            // Smooth Trees & Foliage
            if (!a.isLoop && !isBridge && !isTunnel) {
                if (isForest && i % 7 == 1) {
                    val sideSign = if ((i / 7) % 2 == 0) 1f else -1f
                    val base = a.pos + a.right * (sideSign * (a.halfWidth + 2.4f))
                    val sakura = (i % 14 == 1)
                    addCylinder(sceneryFloats, base + Vec3(0f, 3.6f, 0f), 0.45f, 0.85f, 7.2f, 14, 0.38f, 0.22f, 0.11f)
                    val cr = if (sakura) 1.0f else 0.13f
                    val cg = if (sakura) 0.58f else 0.68f
                    val cb = if (sakura) 0.84f else 0.28f
                    addSmoothSphere(sceneryFloats, base + Vec3(0f, 8.2f, 0f), 3.4f, 2.5f, 3.4f, cr, cg, cb)
                    addSmoothSphere(sceneryFloats, base + Vec3(-1.8f, 7.1f, 1.2f), 2.4f, 1.8f, 2.4f, cr * 0.92f, cg * 0.92f, cb * 0.92f)
                    addSmoothSphere(sceneryFloats, base + Vec3(1.8f, 7.2f, -1.0f), 2.5f, 1.9f, 2.5f, cr, cg, cb)
                } else if (!isForest && i % 14 == 5) {
                    val sideSign = if ((i / 14) % 2 == 0) 1f else -1f
                    val base = a.pos + a.right * (sideSign * (a.halfWidth + 1.6f))
                    addCylinder(sceneryFloats, base + Vec3(0f, 3.3f, 0f), 0.32f, 0.44f, 6.6f, 14, 0.60f, 0.34f, 0.13f)
                    addSmoothSphere(sceneryFloats, base + Vec3(0f, 6.8f, 0f), 3.0f, 0.95f, 3.0f, 0.12f, 0.84f, 0.32f)
                }
                if (i % 11 == 2) {
                    val sideSign = if ((i / 11) % 2 == 0) -1f else 1f
                    val fBase = a.pos + a.right * (sideSign * (a.halfWidth + 0.9f))
                    addCylinder(sceneryFloats, fBase + Vec3(0f, 1.6f, 0f), 0.12f, 0.16f, 3.2f, 10, 0.08f, 0.72f, 0.25f)
                    addSmoothSphere(sceneryFloats, fBase + Vec3(0f, 3.35f, 0f), 0.75f, 0.75f, 0.35f, 1.0f, 0.86f, 0.06f)
                    addSmoothSphere(sceneryFloats, fBase + Vec3(0f, 3.35f, 0f), 0.34f, 0.34f, 0.42f, 0.48f, 0.20f, 0.05f)
                }
            }

            // Smooth Sculpted Cosine Rock Hills + Waterfalls
            if (i % 24 == 8) {
                val sideSign = if ((i / 24) % 2 == 0) -1f else 1f
                val center = a.pos + a.right * (sideSign * (a.halfWidth + 17f)) + Vec3(0f, -15f, 0f)
                addSculptedHill(
                    sceneryFloats, center, 10.5f, 26f,
                    0.56f, 0.36f, 0.18f,
                    if (isForest) 0.14f else 0.14f, if (isForest) 0.74f else 0.84f, if (isForest) 0.32f else 0.35f
                )
                val wfCenter = center + Vec3(0f, 12f, 0f) - a.right * (sideSign * 5.2f)
                addCylinder(sceneryFloats, wfCenter, 1.3f, 1.9f, 22f, 12, 0.35f, 0.86f, 1.0f)
                addSmoothSphere(sceneryFloats, wfCenter - Vec3(0f, 10.5f, 0f), 2.5f, 0.9f, 2.5f, 0.85f, 0.97f, 1.0f)
            }

            // Fluffy Rounded Clouds
            if (i % 26 == 3) {
                val sideSign = if (i % 2 == 0) 1f else -1f
                val cPos = a.pos + a.right * (sideSign * 28f) + Vec3(0f, 24f, 0f)
                addSmoothSphere(sceneryFloats, cPos, 6.2f, 2.6f, 4.4f, 1f, 1f, 1f)
                addSmoothSphere(sceneryFloats, cPos + Vec3(4.2f, -0.4f, 0.5f), 4.2f, 2.1f, 3.6f, 0.95f, 0.98f, 1f)
            }
        }

        // Smooth Rolling Sculpted Horizon Hills (zero sharp cylinders!)
        val endPos = samples.last().pos
        val midPos = samples[samples.size / 2].pos
        val horizonOffsets = listOf(
            Vec3(-165f, -20f, -185f), Vec3(175f, -16f, -155f),
            Vec3(-195f, -22f, 65f), Vec3(190f, -14f, 95f)
        )
        for (hOff in horizonOffsets) {
            addSculptedHill(
                sceneryFloats, midPos + hOff, 54f, 68f,
                0.56f, 0.36f, 0.18f,
                if (isForest) 0.14f else 0.16f, if (isForest) 0.76f else 0.85f, if (isForest) 0.32f else 0.36f
            )
            addSculptedHill(
                sceneryFloats, endPos + hOff, 46f, 58f,
                0.52f, 0.33f, 0.16f,
                if (isForest) 0.14f else 0.16f, if (isForest) 0.76f else 0.85f, if (isForest) 0.32f else 0.36f
            )
        }

        trackBuffer = toFloatBuffer(trackFloats)
        trackVertexCount = trackFloats.size / 9
        railBuffer = toFloatBuffer(wallFloats)
        railVertexCount = wallFloats.size / 9
        pillarBuffer = toFloatBuffer(sceneryFloats)
        pillarVertexCount = sceneryFloats.size / 9
    }

    private fun addSculptedHill(
        out: MutableList<Float>,
        baseCenter: Vec3,
        radius: Float,
        height: Float,
        baseR: Float,
        baseG: Float,
        baseB: Float,
        topR: Float,
        topG: Float,
        topB: Float
    ) {
        val rings = 8
        val slices = 22
        fun hillProfile(t: Float): Pair<Float, Float> {
            // t=0 at top, t=1 at skirt base
            val r = radius * sin(t * (PI.toFloat() * 0.5f))
            val y = height * 0.5f * (1f + cos(t * PI.toFloat()))
            return Pair(r, y)
        }
        fun hillNormal(t: Float, theta: Float): Vec3 {
            val dr = radius * (PI.toFloat() * 0.5f) * cos(t * (PI.toFloat() * 0.5f))
            val dy = -height * 0.5f * PI.toFloat() * sin(t * PI.toFloat())
            val slopeUp = dr.coerceAtLeast(0.001f)
            val slopeOut = (-dy).coerceAtLeast(0.0f)
            return Vec3(slopeOut * cos(theta), slopeUp, slopeOut * sin(theta)).normalized()
        }

        for (i in 0 until rings) {
            val t0 = i.toFloat() / rings
            val t1 = (i + 1).toFloat() / rings
            val (r0, y0) = hillProfile(t0)
            val (r1, y1) = hillProfile(t1)
            val mix0 = (1f - t0).coerceIn(0f, 1f)
            val mix1 = (1f - t1).coerceIn(0f, 1f)
            val c0r = baseR + (topR - baseR) * mix0
            val c0g = baseG + (topG - baseG) * mix0
            val c0b = baseB + (topB - baseB) * mix0
            val c1r = baseR + (topR - baseR) * mix1
            val c1g = baseG + (topG - baseG) * mix1
            val c1b = baseB + (topB - baseB) * mix1

            for (j in 0 until slices) {
                val th0 = (j.toFloat() / slices) * 2f * PI.toFloat()
                val th1 = ((j + 1).toFloat() / slices) * 2f * PI.toFloat()
                val p00 = Vec3(baseCenter.x + r0 * cos(th0), baseCenter.y + y0, baseCenter.z + r0 * sin(th0))
                val p01 = Vec3(baseCenter.x + r0 * cos(th1), baseCenter.y + y0, baseCenter.z + r0 * sin(th1))
                val p10 = Vec3(baseCenter.x + r1 * cos(th0), baseCenter.y + y1, baseCenter.z + r1 * sin(th0))
                val p11 = Vec3(baseCenter.x + r1 * cos(th1), baseCenter.y + y1, baseCenter.z + r1 * sin(th1))
                val n00 = hillNormal(t0, th0)
                val n01 = hillNormal(t0, th1)
                val n10 = hillNormal(t1, th0)
                val n11 = hillNormal(t1, th1)

                pushTriColorSmooth(out, p00, n00, c0r, c0g, c0b, p10, n10, c1r, c1g, c1b, p11, n11, c1r, c1g, c1b)
                pushTriColorSmooth(out, p00, n00, c0r, c0g, c0b, p11, n11, c1r, c1g, c1b, p01, n01, c0r, c0g, c0b)
            }
        }
    }

    private fun addCylinder(
        out: MutableList<Float>,
        c: Vec3,
        topR: Float,
        botR: Float,
        height: Float,
        segs: Int,
        r: Float,
        g: Float,
        b: Float
    ) {
        val hy = height * 0.5f
        val slopeY = ((botR - topR) / height.coerceAtLeast(0.1f)).coerceIn(-0.6f, 0.6f)
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
            val b0 = Vec3(c.x + botR * cos(a0), c.y - hy, c.z + botR * sin(a0))
            val b1 = Vec3(c.x + botR * cos(a1), c.y - hy, c.z + botR * sin(a1))
            val t0 = Vec3(c.x + topR * cos(a0), c.y + hy, c.z + topR * sin(a0))
            val t1 = Vec3(c.x + topR * cos(a1), c.y + hy, c.z + topR * sin(a1))
            val n0 = Vec3(cos(a0), slopeY, sin(a0)).normalized()
            val n1 = Vec3(cos(a1), slopeY, sin(a1)).normalized()
            pushTriSmooth(out, b0, n0, b1, n1, t1, n1, r, g, b)
            pushTriSmooth(out, b0, n0, t1, n1, t0, n0, r, g, b)
        }
    }

    private fun addSmoothSphere(
        out: MutableList<Float>,
        c: Vec3,
        sx: Float,
        sy: Float,
        sz: Float,
        r: Float,
        g: Float,
        b: Float
    ) {
        val stacks = 9
        val slices = 16
        for (i in 0 until stacks) {
            val phi0 = (i.toFloat() / stacks - 0.5f) * PI.toFloat()
            val phi1 = ((i + 1).toFloat() / stacks - 0.5f) * PI.toFloat()
            for (j in 0 until slices) {
                val th0 = (j.toFloat() / slices) * 2f * PI.toFloat()
                val th1 = ((j + 1).toFloat() / slices) * 2f * PI.toFloat()
                val n00 = spherePoint(phi0, th0)
                val n10 = spherePoint(phi1, th0)
                val n11 = spherePoint(phi1, th1)
                val n01 = spherePoint(phi0, th1)
                val p00 = Vec3(c.x + n00.x * sx, c.y + n00.y * sy, c.z + n00.z * sz)
                val p10 = Vec3(c.x + n10.x * sx, c.y + n10.y * sy, c.z + n10.z * sz)
                val p11 = Vec3(c.x + n11.x * sx, c.y + n11.y * sy, c.z + n11.z * sz)
                val p01 = Vec3(c.x + n01.x * sx, c.y + n01.y * sy, c.z + n01.z * sz)
                pushTriSmooth(out, p00, n00, p10, n10, p11, n11, r, g, b)
                pushTriSmooth(out, p00, n00, p11, n11, p01, n01, r, g, b)
            }
        }
    }

    private fun buildStaticMeshes() {
        val ringF = ArrayList<Float>()
        val majorSegs = 28
        val minorSegs = 14
        val R = 0.85f
        val r = 0.18f
        for (i in 0 until majorSegs) {
            val th0 = (i.toFloat() / majorSegs) * 2f * PI.toFloat()
            val th1 = ((i + 1).toFloat() / majorSegs) * 2f * PI.toFloat()
            for (j in 0 until minorSegs) {
                val ph0 = (j.toFloat() / minorSegs) * 2f * PI.toFloat()
                val ph1 = ((j + 1).toFloat() / minorSegs) * 2f * PI.toFloat()
                val p00 = torusPoint(R, r, th0, ph0)
                val p10 = torusPoint(R, r, th1, ph0)
                val p11 = torusPoint(R, r, th1, ph1)
                val p01 = torusPoint(R, r, th0, ph1)
                val n00 = (p00 - Vec3(R * cos(th0), R * sin(th0), 0f)).normalized()
                val n10 = (p10 - Vec3(R * cos(th1), R * sin(th1), 0f)).normalized()
                val n11 = (p11 - Vec3(R * cos(th1), R * sin(th1), 0f)).normalized()
                val n01 = (p01 - Vec3(R * cos(th0), R * sin(th0), 0f)).normalized()
                pushTriSmooth(ringF, p00, n00, p10, n10, p11, n11, 1f, 1f, 1f)
                pushTriSmooth(ringF, p00, n00, p11, n11, p01, n01, 1f, 1f, 1f)
            }
        }
        ringBuffer = toFloatBuffer(ringF)
        ringVertexCount = ringF.size / 9

        val sphF = ArrayList<Float>()
        val stacks = 16
        val slices = 28
        for (i in 0 until stacks) {
            val phi0 = (i.toFloat() / stacks - 0.5f) * PI.toFloat()
            val phi1 = ((i + 1).toFloat() / stacks - 0.5f) * PI.toFloat()
            for (j in 0 until slices) {
                val th0 = (j.toFloat() / slices) * 2f * PI.toFloat()
                val th1 = ((j + 1).toFloat() / slices) * 2f * PI.toFloat()
                val p00 = spherePoint(phi0, th0)
                val p10 = spherePoint(phi1, th0)
                val p11 = spherePoint(phi1, th1)
                val p01 = spherePoint(phi0, th1)
                pushTriSmooth(sphF, p00, p00, p10, p10, p11, p11, 1f, 1f, 1f)
                pushTriSmooth(sphF, p00, p00, p11, p11, p01, p01, 1f, 1f, 1f)
            }
        }
        sphereBuffer = toFloatBuffer(sphF)
        sphereVertexCount = sphF.size / 9

        // Smooth beveled round bumper/spring pad mesh (replaces sharp box!)
        val discF = ArrayList<Float>()
        val discSegs = 24
        val topC = Vec3(0f, 0.52f, 0f)
        val topN = Vec3(0f, 1f, 0f)
        for (i in 0 until discSegs) {
            val a0 = (i.toFloat() / discSegs) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / discSegs) * 2f * PI.toFloat()
            val t0 = Vec3(0.88f * cos(a0), 0.45f, 0.88f * sin(a0))
            val t1 = Vec3(0.88f * cos(a1), 0.45f, 0.88f * sin(a1))
            val b0 = Vec3(1.0f * cos(a0), -0.45f, 1.0f * sin(a0))
            val b1 = Vec3(1.0f * cos(a1), -0.45f, 1.0f * sin(a1))
            val nt0 = Vec3(cos(a0) * 0.4f, 0.9f, sin(a0) * 0.4f).normalized()
            val nt1 = Vec3(cos(a1) * 0.4f, 0.9f, sin(a1) * 0.4f).normalized()
            val nb0 = Vec3(cos(a0), 0.15f, sin(a0)).normalized()
            val nb1 = Vec3(cos(a1), 0.15f, sin(a1)).normalized()
            pushTriSmooth(discF, topC, topN, t1, nt1, t0, nt0, 1f, 1f, 1f)
            pushTriSmooth(discF, b0, nb0, b1, nb1, t1, nt1, 0.9f, 0.9f, 0.9f)
            pushTriSmooth(discF, b0, nb0, t1, nt1, t0, nt0, 0.9f, 0.9f, 0.9f)
        }
        boxBuffer = toFloatBuffer(discF)
        boxVertexCount = discF.size / 9

        val coneF = ArrayList<Float>()
        val segs = 20
        val apex = Vec3(0f, 1f, 0f)
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
            val b0 = Vec3(cos(a0), -0.5f, sin(a0))
            val b1 = Vec3(cos(a1), -0.5f, sin(a1))
            val n0 = Vec3(cos(a0), 0.42f, sin(a0)).normalized()
            val n1 = Vec3(cos(a1), 0.42f, sin(a1)).normalized()
            val na = Vec3(cos((a0 + a1) * 0.5f), 0.65f, sin((a0 + a1) * 0.5f)).normalized()
            pushTriSmooth(coneF, b0, n0, b1, n1, apex, na, 1f, 1f, 1f)
        }
        coneBuffer = toFloatBuffer(coneF)
        coneVertexCount = coneF.size / 9

        val quadData = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        skyQuadBuffer = ByteBuffer.allocateDirect(quadData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(quadData); position(0) }

        val oceanF = ArrayList<Float>()
        val oExt = 420f
        pushTri(oceanF, Vec3(-oExt, 0f, -oExt), Vec3(oExt, 0f, -oExt), Vec3(oExt, 0f, oExt), Vec3(0f, 1f, 0f), 1f, 1f, 1f)
        pushTri(oceanF, Vec3(-oExt, 0f, -oExt), Vec3(oExt, 0f, oExt), Vec3(-oExt, 0f, oExt), Vec3(0f, 1f, 0f), 1f, 1f, 1f)
        oceanBuffer = toFloatBuffer(oceanF)

        val gridF = ArrayList<Float>()
        val extent = 120f
        val step = 12f
        var p = -extent
        while (p <= extent) {
            pushLine(gridF, Vec3(p, 0f, -extent), Vec3(p, 0f, extent))
            pushLine(gridF, Vec3(-extent, 0f, p), Vec3(extent, 0f, p))
            p += step
        }
        gridBuffer = toFloatBuffer(gridF)
        gridVertexCount = gridF.size / 9
    }

    private fun torusPoint(R: Float, r: Float, theta: Float, phi: Float): Vec3 {
        val c = R + r * cos(phi)
        return Vec3(c * cos(theta), c * sin(theta), r * sin(phi))
    }

    private fun spherePoint(phi: Float, theta: Float): Vec3 {
        return Vec3(cos(phi) * cos(theta), sin(phi), cos(phi) * sin(theta))
    }


    private fun pushTri(
        out: MutableList<Float>,
        a: Vec3,
        b: Vec3,
        c: Vec3,
        n: Vec3,
        r: Float,
        g: Float,
        bl: Float
    ) {
        out.add(a.x); out.add(a.y); out.add(a.z); out.add(n.x); out.add(n.y); out.add(n.z); out.add(r); out.add(g); out.add(bl)
        out.add(b.x); out.add(b.y); out.add(b.z); out.add(n.x); out.add(n.y); out.add(n.z); out.add(r); out.add(g); out.add(bl)
        out.add(c.x); out.add(c.y); out.add(c.z); out.add(n.x); out.add(n.y); out.add(n.z); out.add(r); out.add(g); out.add(bl)
    }

    private fun pushTriSmooth(
        out: MutableList<Float>,
        a: Vec3,
        na: Vec3,
        b: Vec3,
        nb: Vec3,
        c: Vec3,
        nc: Vec3,
        r: Float,
        g: Float,
        bl: Float
    ) {
        out.add(a.x); out.add(a.y); out.add(a.z); out.add(na.x); out.add(na.y); out.add(na.z); out.add(r); out.add(g); out.add(bl)
        out.add(b.x); out.add(b.y); out.add(b.z); out.add(nb.x); out.add(nb.y); out.add(nb.z); out.add(r); out.add(g); out.add(bl)
        out.add(c.x); out.add(c.y); out.add(c.z); out.add(nc.x); out.add(nc.y); out.add(nc.z); out.add(r); out.add(g); out.add(bl)
    }

    private fun pushTriColorSmooth(
        out: MutableList<Float>,
        a: Vec3,
        na: Vec3,
        ra: Float,
        ga: Float,
        ba: Float,
        b: Vec3,
        nb: Vec3,
        rb: Float,
        gb: Float,
        bb: Float,
        c: Vec3,
        nc: Vec3,
        rc: Float,
        gc: Float,
        bc: Float
    ) {
        out.add(a.x); out.add(a.y); out.add(a.z); out.add(na.x); out.add(na.y); out.add(na.z); out.add(ra); out.add(ga); out.add(ba)
        out.add(b.x); out.add(b.y); out.add(b.z); out.add(nb.x); out.add(nb.y); out.add(nb.z); out.add(rb); out.add(gb); out.add(bb)
        out.add(c.x); out.add(c.y); out.add(c.z); out.add(nc.x); out.add(nc.y); out.add(nc.z); out.add(rc); out.add(gc); out.add(bc)
    }

    private fun pushLine(out: MutableList<Float>, a: Vec3, b: Vec3) {
        out.add(a.x); out.add(a.y); out.add(a.z); out.add(0f); out.add(1f); out.add(0f); out.add(1f); out.add(1f); out.add(1f)
        out.add(b.x); out.add(b.y); out.add(b.z); out.add(0f); out.add(1f); out.add(0f); out.add(1f); out.add(1f); out.add(1f)
    }

    private fun toFloatBuffer(list: List<Float>): FloatBuffer {
        val arr = list.toFloatArray()
        return ByteBuffer.allocateDirect(arr.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(arr); position(0) }
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vs)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vShader)
            GLES20.glAttachShader(prog, fShader)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
        }
    }

    companion object {
        private const val VERTEX_SHADER_3D = """
            uniform mat4 uMvp;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            varying vec3 vNormal;
            varying vec3 vColor;
            varying float vDepth;
            void main() {
                vNormal = aNormal;
                vColor = aColor;
                vec4 clip = uMvp * vec4(aPos, 1.0);
                vDepth = clip.w;
                gl_Position = clip;
            }
        """

        private const val FRAGMENT_SHADER_3D = """
            precision mediump float;
            uniform vec4 uTintColor;
            uniform vec3 uLightDir;
            uniform float uUseLighting;
            uniform vec3 uFogColor;
            uniform vec2 uFogRange;
            varying vec3 vNormal;
            varying vec3 vColor;
            varying float vDepth;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 l = normalize(uLightDir);
                float diff = max(dot(n, l), 0.0);
                float hemi = 0.5 + 0.5 * n.y;
                vec3 h = normalize(l + vec3(0.0, 0.35, 0.94));
                float spec = pow(max(dot(n, h), 0.0), 22.0) * 0.22;
                float light = mix(1.0, 0.42 + 0.26 * hemi + 0.42 * diff, uUseLighting);
                vec3 lit = vColor * uTintColor.rgb * light + vec3(spec * uUseLighting);
                float fog = clamp((vDepth - uFogRange.x) / (uFogRange.y - uFogRange.x), 0.0, 1.0);
                vec3 col = mix(lit, uFogColor, fog * 0.88);
                gl_FragColor = vec4(col, uTintColor.a);
            }
        """

        private const val VERTEX_SHADER_VIGNETTE = """
            attribute vec2 aPos;
            varying vec2 vUv;
            void main() {
                vUv = aPos;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        private const val FRAGMENT_SHADER_VIGNETTE = """
            precision mediump float;
            varying vec2 vUv;
            uniform float uVignetteAlpha;
            uniform float uBoostPulse;
            void main() {
                float r = length(vUv);
                float vig = smoothstep(0.58, 1.28, r) * uVignetteAlpha;
                float boostRing = smoothstep(0.75, 1.25, r) * uBoostPulse * 0.28;
                vec3 col = mix(vec3(0.02, 0.06, 0.14), vec3(0.0, 0.90, 1.0), boostRing * 2.0);
                gl_FragColor = vec4(col, clamp(vig + boostRing, 0.0, 0.85));
            }
        """
    }
}

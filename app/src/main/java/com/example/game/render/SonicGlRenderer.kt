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

    // Reusable matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)

    // Pre-built static meshes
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

    // Cached track mesh per zone
    private var cachedZoneId: String = ""
    private var trackBuffer: FloatBuffer? = null
    private var trackVertexCount = 0
    private var railBuffer: FloatBuffer? = null
    private var railVertexCount = 0
    private var pillarBuffer: FloatBuffer? = null
    private var pillarVertexCount = 0

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.03f, 0.14f, 0.36f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        program3D = buildProgram(VERTEX_SHADER_3D, FRAGMENT_SHADER_3D)
        uMvpLoc = GLES20.glGetUniformLocation(program3D, "uMvp")
        uColorLoc = GLES20.glGetUniformLocation(program3D, "uTintColor")
        uLightDirLoc = GLES20.glGetUniformLocation(program3D, "uLightDir")
        uUseLightingLoc = GLES20.glGetUniformLocation(program3D, "uUseLighting")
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

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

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

        // 1. Clear eye viewport with rich sky gradient feel
        GLES20.glClearColor(0.05f, 0.25f, 0.58f, 1f)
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
        GLES20.glUniform3f(uLightDirLoc, 0.45f, 0.82f, 0.35f)

        // 2. Horizon-reference anti-sickness grid beneath track
        gridBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            // Anchor grid smoothly to player X/Z quantized by 12m so it stays infinite & grounded
            val gx = ((snap.playerPos.x / 12f).toInt()) * 12f
            val gz = ((snap.playerPos.z / 12f).toInt()) * 12f
            Matrix.translateM(modelMatrix, 0, gx, -12f, gz)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 0.0f, 0.85f, 1.0f, 0.28f)
            GLES20.glUniform1f(uUseLightingLoc, 0f)
            drawLinesBuffer(buf, gridVertexCount)
        }

        // 3. Draw scenic floating sky pillars
        pillarBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawTrianglesBuffer(buf, pillarVertexCount)
        }

        // 4. Draw Track Deck & Side Rails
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
            GLES20.glUniform1f(uUseLightingLoc, 0f)
            drawTrianglesBuffer(buf, railVertexCount)
        }

        // 5. Draw Goal Ring at end of zone
        val endSample = snap.zone.samples.last()
        drawGoalGate(endSample.pos, snap.timeSec)

        // 6. Draw World Entities within visible range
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
                        Matrix.rotateM(modelMatrix, 0, snap.timeSec * 140f + entity.id * 22f, 0f, 1f, 0f)
                        Matrix.scaleM(modelMatrix, 0, 0.72f, 0.72f, 0.72f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.85f, 0.08f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, ringVertexCount)
                    }
                }
                EntityType.MOTO_BOT -> {
                    sphereBuffer?.let { buf ->
                        val hover = sin(snap.timeSec * 5f + entity.bobPhase) * 0.22f
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + hover, entity.pos.z)
                        Matrix.scaleM(modelMatrix, 0, 0.95f, 0.82f, 1.05f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.22f, 0.34f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, sphereVertexCount)
                    }
                    // Lock-on 3D rotating reticle around locked target!
                    if (snap.lockedTarget?.id == entity.id) {
                        ringBuffer?.let { buf ->
                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                            Matrix.rotateM(modelMatrix, 0, snap.timeSec * 260f, 0f, 0f, 1f)
                            Matrix.scaleM(modelMatrix, 0, 1.55f, 1.55f, 1.55f)
                            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                            GLES20.glUniform4f(uColorLoc, 0.0f, 1.0f, 0.55f, 0.95f)
                            GLES20.glUniform1f(uUseLightingLoc, 0f)
                            drawTrianglesBuffer(buf, ringVertexCount)
                        }
                    }
                }
                EntityType.SPRING -> {
                    boxBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.scaleM(modelMatrix, 0, 1.45f, 0.45f, 1.45f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.25f, 0.2f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, boxVertexCount)
                    }
                }
                EntityType.STOMP_PAD -> {
                    boxBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, snap.timeSec * 90f, 0f, 1f, 0f)
                        Matrix.scaleM(modelMatrix, 0, 1.8f, 0.25f, 1.8f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 0.0f, 0.92f, 1.0f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 0f)
                        drawTrianglesBuffer(buf, boxVertexCount)
                    }
                }
                EntityType.SPIKE_GATE -> {
                    coneBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.scaleM(modelMatrix, 0, 0.95f, 1.45f, 0.95f)
                        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                        GLES20.glUniform4f(uColorLoc, 0.95f, 0.16f, 0.35f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, coneVertexCount)
                    }
                }
            }
        }

        // 7. Draw First-Person VR Gloved Hands in Camera Space!
        drawVrGlovedHands(snap)

        // 8. Draw Peripheral Anti-Sickness Comfort Vignette + Boost Speed Halo
        drawComfortVignettePass(snap.vignetteAlpha, if (snap.isBoosting) 1f else 0f)

        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
    }

    private fun drawGoalGate(pos: Vec3, timeSec: Float) {
        ringBuffer?.let { buf ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, pos.x, pos.y + 3.2f, pos.z)
            Matrix.rotateM(modelMatrix, 0, timeSec * 70f, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 3.2f, 3.2f, 3.2f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(uColorLoc, 1.0f, 0.88f, 0.12f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawTrianglesBuffer(buf, ringVertexCount)
        }
    }

    private fun drawVrGlovedHands(snap: RenderSnapshot) {
        // Render hands directly in view space for crisp 60fps VR presence
        Matrix.setIdentityM(viewMatrix, 0)
        val vpCam = FloatArray(16)
        Matrix.multiplyMM(vpCam, 0, projMatrix, 0, viewMatrix, 0)

        fun renderHand(xNorm: Float, yNorm: Float, zNorm: Float, isRight: Boolean) {
            val worldX = (if (isRight) 0.24f else -0.24f) + xNorm * 0.28f
            val worldY = -0.26f + yNorm * 0.32f
            val worldZ = -0.58f - zNorm * 0.22f

            // White VR Glove
            sphereBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, worldX, worldY, worldZ)
                Matrix.scaleM(modelMatrix, 0, 0.085f, 0.075f, 0.11f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                if (snap.isBoosting) {
                    GLES20.glUniform4f(uColorLoc, 0.3f, 0.95f, 1.0f, 0.95f)
                } else if (snap.isRolling) {
                    GLES20.glUniform4f(uColorLoc, 1.0f, 0.72f, 0.15f, 0.95f)
                } else {
                    GLES20.glUniform4f(uColorLoc, 0.95f, 0.97f, 1.0f, 0.95f)
                }
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, sphereVertexCount)
            }

            // Blue wrist cuff ring
            ringBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, worldX, worldY - 0.02f, worldZ + 0.07f)
                Matrix.scaleM(modelMatrix, 0, 0.075f, 0.075f, 0.075f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 0.12f, 0.52f, 1.0f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 0f)
                drawTrianglesBuffer(buf, ringVertexCount)
            }
        }

        renderHand(snap.leftHand.x + 0.45f, snap.leftHand.y, snap.leftHand.z, false)
        renderHand(snap.rightHand.x - 0.45f, snap.rightHand.y, snap.rightHand.z, true)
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
        // Stride = 9 floats: x,y,z, nx,ny,nz, r,g,b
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
        val railFloats = ArrayList<Float>()
        val pillarFloats = ArrayList<Float>()

        val samples = zone.samples
        val isCitadel = zone.info.id == "sky_citadel"
        val isHyper = zone.info.id == "mach_hypertunnel"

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

            val checker = (i / 2) % 2 == 0
            val (c1r, c1g, c1b) = when {
                a.isBoostPad -> Triple(0.0f, 0.92f, 1.0f)
                isCitadel -> if (checker) Triple(0.14f, 0.45f, 0.95f) else Triple(0.09f, 0.28f, 0.72f)
                isHyper -> if (checker) Triple(0.16f, 0.18f, 0.42f) else Triple(0.95f, 0.76f, 0.12f)
                else -> if (checker) Triple(0.10f, 0.84f, 0.42f) else Triple(0.05f, 0.54f, 0.27f)
            }
            val (c2r, c2g, c2b) = when {
                a.isBoostPad -> Triple(1.0f, 0.75f, 0.1f)
                isCitadel -> if (!checker) Triple(0.14f, 0.45f, 0.95f) else Triple(0.09f, 0.28f, 0.72f)
                isHyper -> if (!checker) Triple(0.16f, 0.18f, 0.42f) else Triple(0.95f, 0.76f, 0.12f)
                else -> if (!checker) Triple(0.10f, 0.84f, 0.42f) else Triple(0.05f, 0.54f, 0.27f)
            }

            // Left half quad
            pushTri(trackFloats, la, mb, ma, a.up, c1r, c1g, c1b)
            pushTri(trackFloats, la, lb, mb, a.up, c1r, c1g, c1b)
            // Right half quad
            pushTri(trackFloats, ma, rb, ra, a.up, c2r, c2g, c2b)
            pushTri(trackFloats, ma, mb, rb, a.up, c2r, c2g, c2b)

            // Side curb rails
            val railH = 0.42f
            val railR = if (a.isLoop) 1.0f else 0.0f
            val railG = if (a.isLoop) 0.85f else 0.92f
            val railB = if (a.isLoop) 0.15f else 1.0f
            pushTri(railFloats, la, lb, lb + b.up * railH, a.right, railR, railG, railB)
            pushTri(railFloats, la, lb + b.up * railH, la + a.up * railH, a.right, railR, railG, railB)
            pushTri(railFloats, ra, rb + b.up * railH, rb, a.right * -1f, railR, railG, railB)
            pushTri(railFloats, ra, ra + a.up * railH, rb + b.up * railH, a.right * -1f, railR, railG, railB)

            // Occasional dramatic floating sky islands beside track for speed optical flow!
            if (i % 16 == 4) {
                val sideSign = if ((i / 16) % 2 == 0) 1f else -1f
                val center = a.pos + a.right * (sideSign * (a.halfWidth + 13f)) + Vec3(0f, -4f, 0f)
                addPillarBox(pillarFloats, center, 3.8f, 14f, 3.8f)
            }
        }

        trackBuffer = toFloatBuffer(trackFloats)
        trackVertexCount = trackFloats.size / 9
        railBuffer = toFloatBuffer(railFloats)
        railVertexCount = railFloats.size / 9
        pillarBuffer = toFloatBuffer(pillarFloats)
        pillarVertexCount = pillarFloats.size / 9
    }

    private fun buildStaticMeshes() {
        // 1. Torus Ring mesh
        val ringF = ArrayList<Float>()
        val majorSegs = 18
        val minorSegs = 8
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
                val n = (p00 - Vec3(R * cos(th0), R * sin(th0), 0f)).normalized()
                pushTri(ringF, p00, p10, p11, n, 1f, 1f, 1f)
                pushTri(ringF, p00, p11, p01, n, 1f, 1f, 1f)
            }
        }
        ringBuffer = toFloatBuffer(ringF)
        ringVertexCount = ringF.size / 9

        // 2. Sphere mesh (Badniks & Gloves)
        val sphF = ArrayList<Float>()
        val stacks = 8
        val slices = 12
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
                pushTri(sphF, p00, p10, p11, p00, 1f, 1f, 1f)
                pushTri(sphF, p00, p11, p01, p00, 1f, 1f, 1f)
            }
        }
        sphereBuffer = toFloatBuffer(sphF)
        sphereVertexCount = sphF.size / 9

        // 3. Unit Box
        val boxF = ArrayList<Float>()
        addPillarBox(boxF, Vec3(0f, 0f, 0f), 1f, 1f, 1f, whiteTint = true)
        boxBuffer = toFloatBuffer(boxF)
        boxVertexCount = boxF.size / 9

        // 4. Cone (Spike Gate)
        val coneF = ArrayList<Float>()
        val segs = 10
        val apex = Vec3(0f, 1f, 0f)
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
            val b0 = Vec3(cos(a0), -0.5f, sin(a0))
            val b1 = Vec3(cos(a1), -0.5f, sin(a1))
            val n = Vec3(cos((a0 + a1) * 0.5f), 0.4f, sin((a0 + a1) * 0.5f)).normalized()
            pushTri(coneF, b0, b1, apex, n, 1f, 1f, 1f)
        }
        coneBuffer = toFloatBuffer(coneF)
        coneVertexCount = coneF.size / 9

        // 5. Fullscreen quad for dynamic comfort vignette
        val quadData = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        skyQuadBuffer = ByteBuffer.allocateDirect(quadData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(quadData); position(0) }

        // 6. Horizon Reference Grid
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

    private fun addPillarBox(
        out: MutableList<Float>,
        c: Vec3,
        sx: Float,
        sy: Float,
        sz: Float,
        whiteTint: Boolean = false
    ) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val topR = if (whiteTint) 1f else 0.10f
        val topG = if (whiteTint) 1f else 0.78f
        val topB = if (whiteTint) 1f else 0.42f
        val sideR = if (whiteTint) 0.9f else 0.28f
        val sideG = if (whiteTint) 0.9f else 0.22f
        val sideB = if (whiteTint) 0.9f else 0.16f

        val p000 = Vec3(c.x - hx, c.y - hy, c.z - hz)
        val p100 = Vec3(c.x + hx, c.y - hy, c.z - hz)
        val p110 = Vec3(c.x + hx, c.y + hy, c.z - hz)
        val p010 = Vec3(c.x - hx, c.y + hy, c.z - hz)
        val p001 = Vec3(c.x - hx, c.y - hy, c.z + hz)
        val p101 = Vec3(c.x + hx, c.y - hy, c.z + hz)
        val p111 = Vec3(c.x + hx, c.y + hy, c.z + hz)
        val p011 = Vec3(c.x - hx, c.y + hy, c.z + hz)

        // Top
        pushTri(out, p010, p110, p111, Vec3(0f, 1f, 0f), topR, topG, topB)
        pushTri(out, p010, p111, p011, Vec3(0f, 1f, 0f), topR, topG, topB)
        // Front (+Z)
        pushTri(out, p001, p101, p111, Vec3(0f, 0f, 1f), sideR, sideG, sideB)
        pushTri(out, p001, p111, p011, Vec3(0f, 0f, 1f), sideR, sideG, sideB)
        // Back (-Z)
        pushTri(out, p100, p000, p010, Vec3(0f, 0f, -1f), sideR, sideG, sideB)
        pushTri(out, p100, p010, p110, Vec3(0f, 0f, -1f), sideR, sideG, sideB)
        // Left (-X)
        pushTri(out, p000, p001, p011, Vec3(-1f, 0f, 0f), sideR, sideG, sideB)
        pushTri(out, p000, p011, p010, Vec3(-1f, 0f, 0f), sideR, sideG, sideB)
        // Right (+X)
        pushTri(out, p101, p100, p110, Vec3(1f, 0f, 0f), sideR, sideG, sideB)
        pushTri(out, p101, p110, p111, Vec3(1f, 0f, 0f), sideR, sideG, sideB)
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
            void main() {
                vNormal = aNormal;
                vColor = aColor;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val FRAGMENT_SHADER_3D = """
            precision mediump float;
            uniform vec4 uTintColor;
            uniform vec3 uLightDir;
            uniform float uUseLighting;
            varying vec3 vNormal;
            varying vec3 vColor;
            void main() {
                float diff = max(dot(normalize(vNormal), normalize(uLightDir)), 0.0);
                float light = mix(1.0, 0.48 + 0.52 * diff, uUseLighting);
                vec3 col = vColor * uTintColor.rgb * light;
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

package com.example.game.render

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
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
import kotlin.random.Random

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
    private val context: Context,
    private val snapshotProvider: () -> RenderSnapshot,
    private val stereoEnabledProvider: () -> Boolean,
    private val customGlbProvider: () -> Pair<Int, ByteArray?>,
    private val onFrameTick: (Float) -> Unit,
    private val onRailCollisionMeasured: (Float, Float) -> Unit = { _, _ -> }
) : GLSurfaceView.Renderer {

    private var program3D = 0
    private var uMvpLoc = 0
    private var uModelLoc = 0
    private var uLightVpLoc = 0
    private var uColorLoc = 0
    private var uLightDirLoc = 0
    private var uCameraPosLoc = 0
    private var uUseLightingLoc = 0
    private var uFogColorLoc = 0
    private var uFogRangeLoc = 0
    private var uTexLoc = 0
    private var uShadowTexLoc = 0
    private var uEnvTexLoc = 0
    private var uUvOffsetLoc = 0
    private var uMatSpecRimLoc = 0
    private var uRimColorLoc = 0
    private var uEmissiveLoc = 0
    private var uAmbientSkyLoc = 0
    private var uAmbientGroundLoc = 0
    private var uShadowEnabledLoc = 0
    private var aPosLoc = 0
    private var aNormLoc = 0
    private var aColorLoc = 0
    private var aUvLoc = 0

    private var shadowProgram = 0
    private var sMvpLoc = 0
    private var sTexLoc = 0
    private var sPosLoc = 0
    private var sUvLoc = 0
    private var shadowFbo = 0
    private var shadowColorTex = 0
    private var shadowDepthRb = 0
    private val shadowMapSize = 1024
    private var shadowReady = false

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
    private val lightViewMatrix = FloatArray(16)
    private val lightProjMatrix = FloatArray(16)
    private val lightVpMatrix = FloatArray(16)
    private val shadowMvpMatrix = FloatArray(16)
    private val sunLightDir = Vec3(0.45f, 0.85f, 0.32f).normalized()

    // Procedural & Asset OpenGL textures
    private var texWhite = 0
    private var texGrass = 0
    private var texForestGrass = 0
    private var texCliff = 0
    private var texWood = 0
    private var texBark = 0
    private var texWater = 0
    private var texLeafGreen = 0
    private var texLeafSakura = 0
    private var texMarble = 0
    private var texHyperTrack = 0
    private var texMesaCliff = 0
    private var texSkyViolet = 0
    private var texSkyForest = 0
    private var texSkyHyper = 0
    private var texSkyCitadel = 0
    private var texGhGr = 0
    private var texRampWood = 0
    private var texToonBark = 0
    private var texTreeCutout = 0
    private var texFenceLod = 0
    private var texPillarStone = 0
    private var texSonicShoes = 0
    private var texCheese = 0
    private var texDashPanel = 0
    private var texDashRing = 0
    private var texDashBelt = 0
    private var texGoalBanner = 0
    private var texSparkle = 0
    private var texSun = 0
    private var texGloriousPinkSky = 0
    private var texGrassTuft = 0
    private var texLantern = 0

    private fun loadAssetBitmap(name: String): Bitmap? {
        return try {
            context.assets.open("textures/$name").use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (e: Exception) {
            null
        }
    }

    // Static reusable meshes (11 floats per vertex: x,y,z, nx,ny,nz, r,g,b, u,v)
    private var ringBuffer: FloatBuffer? = null
    private var ringVertexCount = 0

    private var sphereBuffer: FloatBuffer? = null
    private var sphereVertexCount = 0

    private var discBuffer: FloatBuffer? = null
    private var discVertexCount = 0

    private var coneBuffer: FloatBuffer? = null
    private var coneVertexCount = 0

    private var cylinderBuffer: FloatBuffer? = null
    private var cylinderVertexCount = 0

    private var skyQuadBuffer: FloatBuffer? = null
    private var billboardQuadBuffer: FloatBuffer? = null
    private var skyDomeBuffer: FloatBuffer? = null
    private var skyDomeVertexCount = 0
    private var oceanBuffer: FloatBuffer? = null
    private var valleyFloorBuffer: FloatBuffer? = null
    private var valleyFloorVertexCount = 0

    // Loaded binary glTF 2.0 (.glb) models
    private var defaultSonicGlb: GlbModel? = null
    private var customSonicGlb: GlbModel? = null
    private var motobotGlb: GlbModel? = null
    private var palmTreeGlb: GlbModel? = null
    private var sonicHandRightGlb: GlbModel? = null
    private var sonicHandLeftGlb: GlbModel? = null
    private var cheeseGlb: GlbModel? = null
    private var ringGlb: GlbModel? = null
    private var spinnerGlb: GlbModel? = null
    private var eggpawnGlb: GlbModel? = null
    private var beetonGlb: GlbModel? = null
    private var loopHelixGlb: GlbModel? = null
    private var pillarGlb: GlbModel? = null
    private var archMossGlb: GlbModel? = null
    private var pillarBrokenGlb: GlbModel? = null
    private var fenceGlb: GlbModel? = null
    private var rockGlb: GlbModel? = null
    private var sakuraPineGlb: GlbModel? = null
    private var loadedCustomGlbVersion: Int = -1

    private data class PalmInstance(val trackS: Float, val matrix: FloatArray)
    private data class GlbInstance(
        val trackS: Float,
        val model: GlbModel,
        val matrix: FloatArray,
        val r: Float = 1f,
        val g: Float = 1f,
        val b: Float = 1f,
        val cullHalfSpan: Float = 0f,
        val specPow: Float = 26f,
        val specStr: Float = 0.24f,
        val rimStr: Float = 0.22f,
        val envStr: Float = 0.14f
    )
    private data class LanternGlowPos(val trackS: Float, val pos: Vec3)
    private val palmTreeInstances = ArrayList<PalmInstance>()
    private val zoneGlbInstances = ArrayList<GlbInstance>()
    private val lanternGlowPositions = ArrayList<LanternGlowPos>()
    private val visibleRingMatrices = ArrayList<FloatArray>(160)
    private val speedSparkleSeeds = FloatArray(56 * 3) { i ->
        val r = Random(9187 + i * 31)
        r.nextFloat()
    }

    // Pre-built per-zone geometry batches
    private var cachedZoneId: String = ""
    private var trackBuffer: FloatBuffer? = null
    private var trackVertexCount = 0
    private var bridgeBuffer: FloatBuffer? = null
    private var bridgeVertexCount = 0
    private var rampBuffer: FloatBuffer? = null
    private var rampVertexCount = 0
    private var railBuffer: FloatBuffer? = null
    private var railVertexCount = 0
    private var grindRailBuffer: FloatBuffer? = null
    private var grindRailVertexCount = 0
    private var dashPadBuffer: FloatBuffer? = null
    private var dashPadVertexCount = 0
    private var dashBeltBuffer: FloatBuffer? = null
    private var dashBeltVertexCount = 0
    private var dashRingBuffer: FloatBuffer? = null
    private var dashRingVertexCount = 0
    private var barkBuffer: FloatBuffer? = null
    private var barkVertexCount = 0
    private var canopyBuffer: FloatBuffer? = null
    private var canopyVertexCount = 0
    private var waterfallBuffer: FloatBuffer? = null
    private var waterfallVertexCount = 0
    private var hillBuffer: FloatBuffer? = null
    private var hillVertexCount = 0
    private var propBuffer: FloatBuffer? = null
    private var propVertexCount = 0
    private var grassTuftBuffer: FloatBuffer? = null
    private var grassTuftVertexCount = 0
    private var valleyTreeBuffer: FloatBuffer? = null
    private var valleyTreeVertexCount = 0
    private var canyonCliffBuffer: FloatBuffer? = null
    private var canyonCliffVertexCount = 0
    private var lanternBuffer: FloatBuffer? = null
    private var lanternVertexCount = 0

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.24f, 0.72f, 1.0f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        program3D = buildProgram(VERTEX_SHADER_3D, FRAGMENT_SHADER_3D)
        uMvpLoc = GLES20.glGetUniformLocation(program3D, "uMvp")
        uModelLoc = GLES20.glGetUniformLocation(program3D, "uModel")
        uLightVpLoc = GLES20.glGetUniformLocation(program3D, "uLightVp")
        uColorLoc = GLES20.glGetUniformLocation(program3D, "uTintColor")
        uLightDirLoc = GLES20.glGetUniformLocation(program3D, "uLightDir")
        uCameraPosLoc = GLES20.glGetUniformLocation(program3D, "uCameraPos")
        uUseLightingLoc = GLES20.glGetUniformLocation(program3D, "uUseLighting")
        uFogColorLoc = GLES20.glGetUniformLocation(program3D, "uFogColor")
        uFogRangeLoc = GLES20.glGetUniformLocation(program3D, "uFogRange")
        uTexLoc = GLES20.glGetUniformLocation(program3D, "uTex")
        uShadowTexLoc = GLES20.glGetUniformLocation(program3D, "uShadowTex")
        uEnvTexLoc = GLES20.glGetUniformLocation(program3D, "uEnvTex")
        uUvOffsetLoc = GLES20.glGetUniformLocation(program3D, "uUvOffset")
        uMatSpecRimLoc = GLES20.glGetUniformLocation(program3D, "uMatSpecRim")
        uRimColorLoc = GLES20.glGetUniformLocation(program3D, "uRimColor")
        uEmissiveLoc = GLES20.glGetUniformLocation(program3D, "uEmissive")
        uAmbientSkyLoc = GLES20.glGetUniformLocation(program3D, "uAmbientSky")
        uAmbientGroundLoc = GLES20.glGetUniformLocation(program3D, "uAmbientGround")
        uShadowEnabledLoc = GLES20.glGetUniformLocation(program3D, "uShadowEnabled")
        aPosLoc = GLES20.glGetAttribLocation(program3D, "aPos")
        aNormLoc = GLES20.glGetAttribLocation(program3D, "aNormal")
        aColorLoc = GLES20.glGetAttribLocation(program3D, "aColor")
        aUvLoc = GLES20.glGetAttribLocation(program3D, "aUv")

        shadowProgram = buildProgram(VERTEX_SHADER_SHADOW, FRAGMENT_SHADER_SHADOW)
        sMvpLoc = GLES20.glGetUniformLocation(shadowProgram, "uShadowMvp")
        sTexLoc = GLES20.glGetUniformLocation(shadowProgram, "uShadowDiffuseTex")
        sPosLoc = GLES20.glGetAttribLocation(shadowProgram, "aPos")
        sUvLoc = GLES20.glGetAttribLocation(shadowProgram, "aUv")

        vignetteProgram = buildProgram(VERTEX_SHADER_VIGNETTE, FRAGMENT_SHADER_VIGNETTE)
        vPosLoc = GLES20.glGetAttribLocation(vignetteProgram, "aPos")
        vAlphaLoc = GLES20.glGetUniformLocation(vignetteProgram, "uVignetteAlpha")
        vBoostLoc = GLES20.glGetUniformLocation(vignetteProgram, "uBoostPulse")

        buildTextures()
        buildStaticMeshes()
        initShadowFbo()
        defaultSonicGlb = (GlbModelLoader.loadFromAsset(context, "models/sonic_character.glb", 1.48f, "sonic_character.glb")
            ?: GlbModelLoader.loadFromAsset(context, "models/chr_Sonic_HD.001_640.glb", 1.48f, "chr_Sonic_HD.001_640.glb"))?.also {
            it.uploadTextures(texWhite)
        }
        motobotGlb = GlbModelLoader.loadFromAsset(context, "models/motobot.glb", 1.25f, "motobot.glb", extractFirstPersonParts = false)?.also {
            it.uploadTextures(texWhite)
        }
        palmTreeGlb = GlbModelLoader.loadFromAsset(context, "models/palm_tree.glb", 8.6f, "palm_tree.glb", extractFirstPersonParts = false)?.also {
            it.uploadTextures(texWhite)
        }
        sonicHandRightGlb = GlbModelLoader.loadFromAsset(
            context, "models/Sonic_Hand_760.glb", 0.23f, "Sonic_Hand_760_R",
            preRotateYDeg = 180f, centerY = true, normalizeByMaxDim = true,
            defaultTintRgb = Triple(0.98f, 0.99f, 1.0f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texWhite) }
        sonicHandLeftGlb = GlbModelLoader.loadFromAsset(
            context, "models/Sonic_Hand_760.glb", 0.23f, "Sonic_Hand_760_L",
            preRotateYDeg = 180f, centerY = true, normalizeByMaxDim = true, mirrorX = true,
            defaultTintRgb = Triple(0.98f, 0.99f, 1.0f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texWhite) }
        cheeseGlb = GlbModelLoader.loadFromAsset(
            context, "models/Cheese_563.glb", 0.38f, "Cheese_563",
            preRotateXDeg = -90f, normalizeByHeightOnly = true,
            defaultTintRgb = Triple(0.54f, 0.89f, 1.0f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texCheese) }
        ringGlb = GlbModelLoader.loadFromAsset(
            context, "models/Ring_608.glb", 1.18f, "Ring_608",
            centerY = true, normalizeByHeightOnly = true,
            defaultTintRgb = Triple(1.0f, 0.84f, 0.08f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texWhite) }
        spinnerGlb = GlbModelLoader.loadFromAsset(
            context, "models/Spinner_618.glb", 1.65f, "Spinner_618",
            centerY = true, normalizeByMaxDim = true,
            defaultTintRgb = Triple(1.0f, 0.20f, 0.34f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texWhite) }
        eggpawnGlb = GlbModelLoader.loadFromAsset(
            context, "models/enm_eggpawn_HD_638.glb", 1.80f, "enm_eggpawn_HD_638",
            normalizeByHeightOnly = true,
            defaultTintRgb = Triple(1.0f, 0.28f, 0.14f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texWhite) }
        beetonGlb = GlbModelLoader.loadFromAsset(
            context, "models/enm_beeton_HD.001_624.glb", 1.38f, "enm_beeton_HD.001_624",
            centerY = true, normalizeByHeightOnly = true,
            defaultTintRgb = Triple(0.14f, 0.56f, 1.0f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texWhite) }
        loopHelixGlb = GlbModelLoader.loadFromAsset(
            context, "models/loop_pHelix1_639.glb", 1.0f, "loop_pHelix1_639",
            preRotateYDeg = 180f, normalizeByHeightOnly = true,
            defaultTintRgb = Triple(0.74f, 0.92f, 0.72f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texGrass) }
        GlbModelLoader.loadFromAsset(
            context, "models/Rail_Path_Col_622.glb", 0.32f, "Rail_Path_Col_622",
            preRotateXDeg = -90f, centerY = true, normalizeByHeightOnly = true,
            extractFirstPersonParts = false
        )?.let { railCol ->
            val halfW = (railCol.boundsSize.x * 0.95f).coerceAtLeast(0.55f)
            val colH = (railCol.boundsSize.y * 1.4f).coerceAtLeast(0.45f)
            onRailCollisionMeasured(halfW, colH)
        }
        pillarGlb = GlbModelLoader.loadFromAsset(
            context, "models/SM_Prop_Pillar_01_635.glb", 5.8f, "SM_Prop_Pillar_01_635",
            normalizeByHeightOnly = true,
            defaultTintRgb = Triple(0.86f, 0.88f, 0.84f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texCliff) }
        archMossGlb = GlbModelLoader.loadFromAsset(
            context, "models/SM_Prop_Pillar_Arch_Moss_01_620.glb", 2.8f, "SM_Prop_Pillar_Arch_Moss_01_620",
            normalizeByHeightOnly = true,
            defaultTintRgb = Triple(0.80f, 0.88f, 0.76f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texCliff) }
        pillarBrokenGlb = GlbModelLoader.loadFromAsset(
            context, "models/SM_Prop_Pillar_Broken_02_609.glb", 3.6f, "SM_Prop_Pillar_Broken_02_609",
            normalizeByHeightOnly = true,
            defaultTintRgb = Triple(0.82f, 0.84f, 0.80f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texCliff) }
        fenceGlb = GlbModelLoader.loadFromAsset(
            context, "models/SM_Prop_Fence_02_615.glb", 1.55f, "SM_Prop_Fence_02_615",
            preRotateYDeg = 90f, normalizeByHeightOnly = true,
            defaultTintRgb = Triple(0.86f, 0.74f, 0.62f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texFenceLod) }
        rockGlb = GlbModelLoader.loadFromAsset(
            context, "models/Rock3_653.glb", 5.2f, "Rock3_653",
            normalizeByHeightOnly = true,
            defaultTintRgb = Triple(0.76f, 0.86f, 0.72f), extractFirstPersonParts = false
        )?.also { it.uploadTextures(texCliff) }
        sakuraPineGlb = GlbModelLoader.loadCombinedTreeFromAssets(
            context = context,
            trunkAssetPath = "models/SM_Tree_Pine_02_605.glb",
            leavesAssetPath = "models/SM_Tree_Pine_02_Leaves_649.glb",
            targetHeightMeters = 12.5f,
            displayName = "SM_Tree_Pine_02_Composite",
            trunkTintRgb = Triple(0.56f, 0.38f, 0.25f),
            leavesTintRgb = Triple(1.0f, 0.76f, 0.89f)
        )?.also { it.uploadTreeTextures(texToonBark, texLeafSakura) }
        loadedCustomGlbVersion = -1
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

        val (glbVer, glbBytes) = customGlbProvider()
        if (glbVer != loadedCustomGlbVersion) {
            loadedCustomGlbVersion = glbVer
            customSonicGlb = if (glbBytes != null) {
                GlbModelLoader.loadFromBytes(glbBytes, 1.48f, "custom.glb")?.also {
                    it.uploadTextures(texWhite)
                }
            } else {
                null
            }
        }

        val snap = snapshotProvider()
        if (snap.zone.info.id != cachedZoneId) {
            rebuildZoneTrackMeshes(snap.zone)
            cachedZoneId = snap.zone.info.id
        }

        renderShadowPass(snap)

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

    private fun bindTex(texId: Int, uvOffX: Float = 0f, uvOffY: Float = 0f) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glUniform1i(uTexLoc, 0)
        GLES20.glUniform2f(uUvOffsetLoc, uvOffX, uvOffY)
    }

    private fun setMaterial(
        specPow: Float = 26f,
        specStr: Float = 0.24f,
        rimStr: Float = 0.22f,
        envStr: Float = 0.12f,
        rimR: Float = 0.62f,
        rimG: Float = 0.90f,
        rimB: Float = 1.0f,
        emR: Float = 0f,
        emG: Float = 0f,
        emB: Float = 0f
    ) {
        GLES20.glUniform4f(uMatSpecRimLoc, specPow, specStr, rimStr, envStr)
        GLES20.glUniform3f(uRimColorLoc, rimR, rimG, rimB)
        GLES20.glUniform3f(uEmissiveLoc, emR, emG, emB)
    }

    private fun uploadModelAndMvp(modelMat: FloatArray) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMat, 0)
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMat, 0)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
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

        val zoneId = snap.zone.info.id
        val isForest = zoneId == "sakura_forest"
        val isCitadel = zoneId == "sky_citadel"
        val isHyper = zoneId == "mach_hypertunnel"
        val (skyTex, fogCol) = when (zoneId) {
            "mach_hypertunnel" -> texSkyHyper to Vec3(0.96f, 0.62f, 0.38f)
            "sakura_forest" -> texSkyForest to Vec3(0.96f, 0.84f, 0.91f)
            "sky_citadel" -> texSkyCitadel to Vec3(0.55f, 0.82f, 0.98f)
            else -> texSkyViolet to Vec3(0.68f, 0.84f, 0.98f)
        }
        val fogNear = if (isForest) 115f else 145f
        val fogFar = if (isForest) 390f else 430f
        GLES20.glClearColor(fogCol.x, fogCol.y, fogCol.z, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val aspect = vw.toFloat() / vh.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, snap.fovDeg, aspect, 0.04f, 490f)

        val boostShakeScale = if (snap.isBoosting) 1.0f else ((snap.speedMps - 32f) / 22f).coerceIn(0f, 0.65f)
        val shakeAmp = boostShakeScale * 0.020f
        val shakeX = sin(snap.timeSec * 56f) * shakeAmp
        val shakeY = cos(snap.timeSec * 68f) * shakeAmp * 0.75f
        val eyePos = snap.cameraPos + snap.cameraRight * (eyeOffsetMeters + shakeX) + snap.cameraUp * shakeY
        val lookAt = eyePos + snap.cameraForward * 10f
        Matrix.setLookAtM(
            viewMatrix, 0,
            eyePos.x, eyePos.y, eyePos.z,
            lookAt.x, lookAt.y, lookAt.z,
            snap.cameraUp.x, snap.cameraUp.y, snap.cameraUp.z
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glUseProgram(program3D)
        GLES20.glUniform3f(uLightDirLoc, sunLightDir.x, sunLightDir.y, sunLightDir.z)
        GLES20.glUniform3f(uCameraPosLoc, eyePos.x, eyePos.y, eyePos.z)
        GLES20.glUniformMatrix4fv(uLightVpLoc, 1, false, lightVpMatrix, 0)
        GLES20.glUniform3f(uFogColorLoc, fogCol.x, fogCol.y, fogCol.z)
        GLES20.glUniform2f(uFogRangeLoc, fogNear, fogFar)
        GLES20.glUniform1f(uShadowEnabledLoc, if (shadowReady) 1f else 0f)

        when {
            isForest -> {
                GLES20.glUniform3f(uAmbientSkyLoc, 0.96f, 0.84f, 0.94f)
                GLES20.glUniform3f(uAmbientGroundLoc, 0.34f, 0.38f, 0.28f)
            }
            isCitadel -> {
                GLES20.glUniform3f(uAmbientSkyLoc, 0.76f, 0.94f, 1.0f)
                GLES20.glUniform3f(uAmbientGroundLoc, 0.48f, 0.54f, 0.62f)
            }
            isHyper -> {
                GLES20.glUniform3f(uAmbientSkyLoc, 1.0f, 0.72f, 0.56f)
                GLES20.glUniform3f(uAmbientGroundLoc, 0.32f, 0.24f, 0.34f)
            }
            else -> {
                GLES20.glUniform3f(uAmbientSkyLoc, 0.74f, 0.92f, 1.0f)
                GLES20.glUniform3f(uAmbientGroundLoc, 0.26f, 0.44f, 0.24f)
            }
        }

        // Bind directional shadow map on unit 1 and GloriousPink sky env map on unit 2
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (shadowReady) shadowColorTex else texWhite)
        GLES20.glUniform1i(uShadowTexLoc, 1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texGloriousPinkSky)
        GLES20.glUniform1i(uEnvTexLoc, 2)

        // 1. Vibrant Sky Dome + GloriousPink Atmospheric Layer + Additive Sun Flare
        skyDomeBuffer?.let { buf ->
            GLES20.glDepthMask(false)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, snap.playerPos.x, snap.playerPos.y, snap.playerPos.z)
            uploadModelAndMvp(modelMatrix)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 0f)
            GLES20.glUniform1f(uShadowEnabledLoc, 0f)
            setMaterial(specPow = 8f, specStr = 0f, rimStr = 0f, envStr = 0f)
            GLES20.glUniform2f(uFogRangeLoc, 9999f, 10000f)
            bindTex(skyTex)
            drawTrianglesBuffer(buf, skyDomeVertexCount)

            val pinkSkyAlpha = when {
                isForest -> 0.48f
                isHyper -> 0.36f
                isCitadel -> 0.28f
                else -> 0.32f
            }
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, pinkSkyAlpha)
            bindTex(texGloriousPinkSky, snap.timeSec * 0.004f, 0f)
            drawTrianglesBuffer(buf, skyDomeVertexCount)

            // Solar sprite aligned with directional sunlight
            billboardQuadBuffer?.let { qBuf ->
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
                val sunWorldPos = eyePos + sunLightDir * 310f
                val sunMat = buildBillboardMatrix(sunWorldPos, eyePos, 88f, 88f)
                uploadModelAndMvp(sunMat)
                GLES20.glUniform4f(uColorLoc, 1.0f, 0.94f, 0.80f, 0.95f)
                setMaterial(specPow = 8f, specStr = 0f, rimStr = 0f, envStr = 0f, emR = 0.6f, emG = 0.48f, emB = 0.28f)
                bindTex(texSun)
                drawTrianglesBuffer(qBuf, 6)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            }

            GLES20.glDepthMask(true)
            GLES20.glUniform2f(uFogRangeLoc, fogNear, fogFar)
            GLES20.glUniform1f(uShadowEnabledLoc, if (shadowReady) 1f else 0f)
        }

        // 2. Grounded Biome Valley + Reflective Ocean / Cloud Sea
        val gx = ((snap.playerPos.x / 24f).toInt()) * 24f
        val gz = ((snap.playerPos.z / 24f).toInt()) * 24f
        if (!isHyper) {
            oceanBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, gx, if (isCitadel) -28f else -11.5f, gz)
                uploadModelAndMvp(modelMatrix)
                if (isCitadel) {
                    GLES20.glUniform4f(uColorLoc, 0.88f, 0.96f, 1.0f, 0.92f)
                } else if (isForest) {
                    GLES20.glUniform4f(uColorLoc, 0.30f, 0.66f, 0.92f, 1f)
                } else {
                    GLES20.glUniform4f(uColorLoc, 0.95f, 0.98f, 1.0f, 1f)
                }
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                setMaterial(specPow = 64f, specStr = 0.82f, rimStr = 0.18f, envStr = 0.85f)
                bindTex(texWater, snap.timeSec * 0.08f, snap.timeSec * 0.05f)
                drawTrianglesBuffer(buf, 6)
            }
        }
        if (!isCitadel) {
            valleyFloorBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                if (!isForest) {
                    Matrix.translateM(modelMatrix, 0, gx, -12.6f, gz)
                }
                uploadModelAndMvp(modelMatrix)
                GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                setMaterial(specPow = 18f, specStr = 0.10f, rimStr = 0.12f, envStr = 0.05f)
                bindTex(
                    when {
                        isHyper -> texMesaCliff
                        isForest -> texForestGrass
                        else -> texGrass
                    }
                )
                drawTrianglesBuffer(buf, valleyFloorVertexCount)
            }
        }

        // 3. Textured Sculpted Hills, Cliffs, Track, Bridges, Ramps, Dash Pads, Rails, Trees, Gates, Waterfalls
        Matrix.setIdentityM(modelMatrix, 0)
        uploadModelAndMvp(modelMatrix)
        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(uUseLightingLoc, 1f)
        setMaterial(specPow = 20f, specStr = 0.14f, rimStr = 0.14f, envStr = 0.06f)

        hillBuffer?.let { buf ->
            bindTex(
                when {
                    isHyper -> texMesaCliff
                    isCitadel -> texMarble
                    isForest -> texForestGrass
                    else -> texGrass
                }
            )
            drawTrianglesBuffer(buf, hillVertexCount)
        }
        railBuffer?.let { buf ->
            bindTex(
                when {
                    isHyper -> texMesaCliff
                    isCitadel -> texMarble
                    else -> texCliff
                }
            )
            drawTrianglesBuffer(buf, railVertexCount)
        }
        canyonCliffBuffer?.let { buf ->
            bindTex(texCliff)
            drawTrianglesBuffer(buf, canyonCliffVertexCount)
        }
        trackBuffer?.let { buf ->
            setMaterial(
                specPow = if (isHyper || isCitadel) 48f else 22f,
                specStr = if (isHyper || isCitadel) 0.55f else 0.16f,
                rimStr = 0.16f,
                envStr = if (isHyper) 0.35f else if (isCitadel) 0.28f else 0.07f
            )
            bindTex(
                when {
                    isHyper -> texHyperTrack
                    isCitadel -> texMarble
                    isForest -> texForestGrass
                    else -> texGrass
                }
            )
            drawTrianglesBuffer(buf, trackVertexCount)
        }
        // Emissive Animated UV-Scrolling Dash Pads & Dash Belts
        val dashPulse = 0.65f + 0.35f * sin(snap.timeSec * 8.5f)
        dashPadBuffer?.let { buf ->
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            setMaterial(
                specPow = 56f, specStr = 0.72f, rimStr = 0.40f, envStr = 0.35f,
                rimR = 0.2f, rimG = 0.95f, rimB = 1.0f,
                emR = 0.12f * dashPulse, emG = 0.65f * dashPulse, emB = 0.95f * dashPulse
            )
            bindTex(texDashPanel, 0f, -snap.timeSec * 2.4f)
            drawTrianglesBuffer(buf, dashPadVertexCount)
        }
        dashBeltBuffer?.let { buf ->
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            setMaterial(
                specPow = 64f, specStr = 0.85f, rimStr = 0.50f, envStr = 0.45f,
                rimR = 0.3f, rimG = 1.0f, rimB = 1.0f,
                emR = 0.28f * dashPulse, emG = 0.92f * dashPulse, emB = 1.0f * dashPulse
            )
            bindTex(texDashBelt, 0f, -snap.timeSec * 3.8f)
            drawTrianglesBuffer(buf, dashBeltVertexCount)
        }
        dashRingBuffer?.let { buf ->
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            GLES20.glDepthMask(false)
            GLES20.glUniform4f(uColorLoc, 0.95f, 0.98f, 1.0f, 0.92f)
            GLES20.glUniform1f(uUseLightingLoc, 0f)
            setMaterial(
                specPow = 32f, specStr = 0.4f, rimStr = 0.6f, envStr = 0.2f,
                emR = 0.45f * dashPulse, emG = 0.95f * dashPulse, emB = 1.0f * dashPulse
            )
            bindTex(texDashRing, snap.timeSec * 0.6f, 0f)
            drawTrianglesBuffer(buf, dashRingVertexCount)
            GLES20.glDepthMask(true)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
        }

        bridgeBuffer?.let { buf ->
            setMaterial(specPow = 28f, specStr = 0.24f, rimStr = 0.16f, envStr = if (isCitadel || isHyper) 0.38f else 0.08f)
            if (isCitadel) {
                GLES20.glUniform4f(uColorLoc, 0.65f, 0.94f, 1.0f, 0.86f)
                bindTex(texMarble)
            } else if (isHyper) {
                GLES20.glUniform4f(uColorLoc, 0.92f, 0.98f, 1.0f, 1f)
                bindTex(texHyperTrack)
            } else if (isForest) {
                GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                bindTex(texRampWood)
            } else {
                GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                bindTex(texWood)
            }
            drawTrianglesBuffer(buf, bridgeVertexCount)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        }
        rampBuffer?.let { buf ->
            setMaterial(specPow = 24f, specStr = 0.22f, rimStr = 0.20f, envStr = 0.08f)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            bindTex(texRampWood)
            drawTrianglesBuffer(buf, rampVertexCount)
        }
        grindRailBuffer?.let { buf ->
            GLES20.glUniform4f(uColorLoc, 0.85f, 0.98f, 1.0f, 1f)
            setMaterial(
                specPow = 76f, specStr = 0.98f, rimStr = 0.56f, envStr = 1.25f,
                rimR = 0.25f, rimG = 0.95f, rimB = 1.0f,
                emR = 0.04f, emG = 0.18f, emB = 0.24f
            )
            bindTex(texWhite)
            drawTrianglesBuffer(buf, grindRailVertexCount)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        }
        setMaterial(specPow = 18f, specStr = 0.14f, rimStr = 0.18f, envStr = 0.06f)
        barkBuffer?.let { buf ->
            bindTex(if (isCitadel) texMarble else if (isForest) texToonBark else texBark)
            drawTrianglesBuffer(buf, barkVertexCount)
        }
        canopyBuffer?.let { buf ->
            setMaterial(
                specPow = 16f, specStr = 0.12f, rimStr = 0.26f, envStr = 0.06f,
                rimR = if (isForest) 1.0f else 0.75f,
                rimG = if (isForest) 0.82f else 1.0f,
                rimB = if (isForest) 0.92f else 0.72f
            )
            bindTex(if (isForest) texLeafSakura else texLeafGreen)
            drawTrianglesBuffer(buf, canopyVertexCount)
        }
        valleyTreeBuffer?.let { buf ->
            GLES20.glUniform4f(uColorLoc, 1.0f, 0.72f, 0.88f, 1f)
            setMaterial(specPow = 12f, specStr = 0.06f, rimStr = 0.20f, envStr = 0.04f, rimR = 1.0f, rimG = 0.82f, rimB = 0.92f)
            bindTex(texTreeCutout)
            drawTrianglesBuffer(buf, valleyTreeVertexCount)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        }
        grassTuftBuffer?.let { buf ->
            GLES20.glUniform4f(uColorLoc, 0.44f, 0.86f, 0.46f, 1f)
            setMaterial(specPow = 14f, specStr = 0.08f, rimStr = 0.18f, envStr = 0.04f)
            bindTex(texGrassTuft)
            drawTrianglesBuffer(buf, grassTuftVertexCount)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        }
        lanternBuffer?.let { buf ->
            GLES20.glUniform1f(uUseLightingLoc, 0f)
            GLES20.glUniform4f(uColorLoc, 1.0f, 0.94f, 0.74f, 1f)
            setMaterial(
                specPow = 24f, specStr = 0.2f, rimStr = 0.35f, envStr = 0.1f,
                emR = 0.92f, emG = 0.68f, emB = 0.26f
            )
            bindTex(texLantern)
            drawTrianglesBuffer(buf, lanternVertexCount)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        }
        propBuffer?.let { buf ->
            setMaterial(specPow = 32f, specStr = 0.34f, rimStr = 0.24f, envStr = 0.20f)
            bindTex(texWhite)
            drawTrianglesBuffer(buf, propVertexCount)
        }

        // Batched GLB Environment Props (sorted by model to minimize GL state/texture switches)
        val sMin = snap.playerTrackS - 25f
        val sMax = snap.playerTrackS + 190f
        if (zoneId == "emerald_loopway") {
            palmTreeGlb?.let { treeGlb ->
                drawPalmBatch(treeGlb, sMin, sMax)
            }
        }
        drawSortedZoneGlbBatches(sMin, sMax)

        // Reset modelMatrix before waterfall & goal gate
        Matrix.setIdentityM(modelMatrix, 0)
        uploadModelAndMvp(modelMatrix)
        waterfallBuffer?.let { buf ->
            setMaterial(specPow = 54f, specStr = 0.72f, rimStr = 0.26f, envStr = 0.68f)
            bindTex(texWater, 0f, -snap.timeSec * 0.9f)
            drawTrianglesBuffer(buf, waterfallVertexCount)
        }

        val endSample = snap.zone.samples.last()
        drawGoalGate(endSample.pos, snap.timeSec)

        // 4. Dynamic World Entities (with batched Ring GLB rendering!)
        bindTex(texWhite)
        val eMin = snap.playerTrackS - 14f
        val eMax = snap.playerTrackS + 190f
        visibleRingMatrices.clear()

        fun drawLockReticle(pos: Vec3) {
            ringBuffer?.let { buf ->
                bindTex(texWhite)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, pos.x, pos.y, pos.z)
                Matrix.rotateM(modelMatrix, 0, snap.timeSec * 260f, 0f, 0f, 1f)
                Matrix.scaleM(modelMatrix, 0, 1.55f, 1.55f, 1.55f)
                uploadModelAndMvp(modelMatrix)
                GLES20.glUniform4f(uColorLoc, 0.1f, 1.0f, 0.45f, 0.95f)
                GLES20.glUniform1f(uUseLightingLoc, 0f)
                setMaterial(specPow = 16f, specStr = 0f, rimStr = 0f, envStr = 0f, emR = 0.1f, emG = 0.95f, emB = 0.45f)
                drawTrianglesBuffer(buf, ringVertexCount)
            }
        }

        for (entity in snap.zone.entities) {
            if (entity.collectedOrDestroyed) continue
            if (entity.trackS < eMin || entity.trackS > eMax) continue

            when (entity.type) {
                EntityType.RING -> {
                    val bob = sin(snap.timeSec * 4.2f + entity.bobPhase) * 0.16f
                    val m = FloatArray(16)
                    Matrix.setIdentityM(m, 0)
                    Matrix.translateM(m, 0, entity.pos.x, entity.pos.y + bob, entity.pos.z)
                    Matrix.rotateM(m, 0, snap.timeSec * 150f + entity.id * 22f, 0f, 1f, 0f)
                    if (ringGlb == null) {
                        Matrix.scaleM(m, 0, 0.74f, 0.74f, 0.74f)
                    }
                    visibleRingMatrices.add(m)
                }
                EntityType.SPINNER -> {
                    val hover = sin(snap.timeSec * 4.8f + entity.bobPhase) * 0.16f
                    val sGlb = spinnerGlb
                    setMaterial(
                        specPow = 54f, specStr = 0.78f, rimStr = 0.68f, envStr = 0.52f,
                        rimR = 0.35f, rimG = 0.92f, rimB = 1.0f
                    )
                    if (sGlb != null) {
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + hover, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, snap.timeSec * 240f + entity.id * 35f, 0f, 1f, 0f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawGlbModel(sGlb)
                        bindTex(texWhite)
                    } else {
                        sphereBuffer?.let { buf ->
                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + hover, entity.pos.z)
                            Matrix.scaleM(modelMatrix, 0, 0.9f, 0.7f, 0.9f)
                            uploadModelAndMvp(modelMatrix)
                            GLES20.glUniform4f(uColorLoc, 1.0f, 0.18f, 0.34f, 1f)
                            GLES20.glUniform1f(uUseLightingLoc, 1f)
                            drawTrianglesBuffer(buf, sphereVertexCount)
                        }
                    }
                    if (snap.lockedTarget?.id == entity.id) drawLockReticle(entity.pos)
                }
                EntityType.EGGPAWN -> {
                    val hover = sin(snap.timeSec * 4.0f + entity.bobPhase) * 0.08f
                    val eGlb = eggpawnGlb ?: motobotGlb
                    setMaterial(
                        specPow = 56f, specStr = 0.80f, rimStr = 0.72f, envStr = 0.58f,
                        rimR = 1.0f, rimG = 0.52f, rimB = 0.24f
                    )
                    if (eGlb != null) {
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y - 0.85f + hover, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, sin(snap.timeSec * 2.2f + entity.bobPhase) * 18f, 0f, 1f, 0f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawGlbModel(eGlb)
                        bindTex(texWhite)
                    } else {
                        sphereBuffer?.let { buf ->
                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + hover, entity.pos.z)
                            Matrix.scaleM(modelMatrix, 0, 0.92f, 1.05f, 0.92f)
                            uploadModelAndMvp(modelMatrix)
                            GLES20.glUniform4f(uColorLoc, 1.0f, 0.28f, 0.14f, 1f)
                            GLES20.glUniform1f(uUseLightingLoc, 1f)
                            drawTrianglesBuffer(buf, sphereVertexCount)
                        }
                    }
                    if (snap.lockedTarget?.id == entity.id) drawLockReticle(entity.pos)
                }
                EntityType.BEETON -> {
                    val hover = sin(snap.timeSec * 6.0f + entity.bobPhase) * 0.34f
                    val bGlb = beetonGlb ?: motobotGlb
                    setMaterial(
                        specPow = 56f, specStr = 0.82f, rimStr = 0.70f, envStr = 0.55f,
                        rimR = 0.38f, rimG = 0.88f, rimB = 1.0f
                    )
                    if (bGlb != null) {
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + hover, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, sin(snap.timeSec * 3.0f + entity.bobPhase) * 16f, 0f, 1f, 0f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawGlbModel(bGlb)
                        bindTex(texWhite)
                    } else {
                        sphereBuffer?.let { buf ->
                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + hover, entity.pos.z)
                            Matrix.scaleM(modelMatrix, 0, 0.85f, 0.72f, 0.95f)
                            uploadModelAndMvp(modelMatrix)
                            GLES20.glUniform4f(uColorLoc, 0.14f, 0.56f, 1.0f, 1f)
                            GLES20.glUniform1f(uUseLightingLoc, 1f)
                            drawTrianglesBuffer(buf, sphereVertexCount)
                        }
                    }
                    if (snap.lockedTarget?.id == entity.id) drawLockReticle(entity.pos)
                }
                EntityType.MOTO_BOT -> {
                    val hover = sin(snap.timeSec * 5f + entity.bobPhase) * 0.2f
                    val mbGlb = motobotGlb
                    setMaterial(
                        specPow = 58f, specStr = 0.82f, rimStr = 0.70f, envStr = 0.55f,
                        rimR = 1.0f, rimG = 0.42f, rimB = 0.25f
                    )
                    if (mbGlb != null) {
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y - 0.55f + hover, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, sin(snap.timeSec * 2f + entity.bobPhase) * 12f, 0f, 1f, 0f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawGlbModel(mbGlb)
                        bindTex(texWhite)
                    } else {
                        sphereBuffer?.let { buf ->
                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + hover, entity.pos.z)
                            Matrix.scaleM(modelMatrix, 0, 0.95f, 0.85f, 1.05f)
                            uploadModelAndMvp(modelMatrix)
                            GLES20.glUniform4f(uColorLoc, 0.96f, 0.14f, 0.20f, 1f)
                            GLES20.glUniform1f(uUseLightingLoc, 1f)
                            drawTrianglesBuffer(buf, sphereVertexCount)
                        }
                    }
                    if (snap.lockedTarget?.id == entity.id) drawLockReticle(entity.pos)
                }
                EntityType.SPRING -> {
                    setMaterial(specPow = 44f, specStr = 0.65f, rimStr = 0.42f, envStr = 0.35f, rimR = 1f, rimG = 0.6f, rimB = 0.3f)
                    discBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.scaleM(modelMatrix, 0, 1.05f, 0.45f, 1.05f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.2f, 0.18f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, discVertexCount)
                    }
                    if (snap.lockedTarget?.id == entity.id) drawLockReticle(entity.pos)
                }
                EntityType.STOMP_PAD -> {
                    setMaterial(specPow = 54f, specStr = 0.72f, rimStr = 0.45f, envStr = 0.48f, emR = 0.24f, emG = 0.18f, emB = 0.02f)
                    discBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, snap.timeSec * 90f, 0f, 1f, 0f)
                        Matrix.scaleM(modelMatrix, 0, 1.25f, 0.28f, 1.25f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.86f, 0.1f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, discVertexCount)
                    }
                }
                EntityType.SPIKE_GATE -> {
                    setMaterial(specPow = 68f, specStr = 0.88f, rimStr = 0.42f, envStr = 0.75f)
                    coneBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y, entity.pos.z)
                        Matrix.scaleM(modelMatrix, 0, 0.9f, 1.45f, 0.9f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 0.88f, 0.90f, 0.95f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, coneVertexCount)
                    }
                }
                EntityType.CREAM_NPC -> {
                    val cPos = entity.pos
                    setMaterial(specPow = 32f, specStr = 0.36f, rimStr = 0.56f, envStr = 0.20f, rimR = 1.0f, rimG = 0.86f, rimB = 0.72f)
                    coneBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, cPos.x, cPos.y + 0.48f, cPos.z)
                        Matrix.scaleM(modelMatrix, 0, 0.34f, 0.58f, 0.34f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.48f, 0.20f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawTrianglesBuffer(buf, coneVertexCount)
                    }
                    ringBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, cPos.x, cPos.y + 0.78f, cPos.z)
                        Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
                        Matrix.scaleM(modelMatrix, 0, 0.22f, 0.22f, 0.22f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 1.0f, 1.0f, 1f)
                        drawTrianglesBuffer(buf, ringVertexCount)
                    }
                    sphereBuffer?.let { buf ->
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, cPos.x, cPos.y + 1.05f, cPos.z)
                        Matrix.scaleM(modelMatrix, 0, 0.28f, 0.28f, 0.28f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1.0f, 0.95f, 0.86f, 1f)
                        drawTrianglesBuffer(buf, sphereVertexCount)
                        for (sx in listOf(-0.18f, 0.18f)) {
                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, cPos.x + sx, cPos.y + 1.32f, cPos.z)
                            Matrix.rotateM(modelMatrix, 0, if (sx < 0) 20f else -20f, 0f, 0f, 1f)
                            Matrix.scaleM(modelMatrix, 0, 0.08f, 0.24f, 0.08f)
                            uploadModelAndMvp(modelMatrix)
                            GLES20.glUniform4f(uColorLoc, 1.0f, 0.95f, 0.86f, 1f)
                            drawTrianglesBuffer(buf, sphereVertexCount)

                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, cPos.x + sx * 0.6f, cPos.y + 0.08f, cPos.z)
                            Matrix.scaleM(modelMatrix, 0, 0.08f, 0.06f, 0.14f)
                            uploadModelAndMvp(modelMatrix)
                            GLES20.glUniform4f(uColorLoc, 1.0f, 0.48f, 0.20f, 1f)
                            drawTrianglesBuffer(buf, sphereVertexCount)
                        }
                    }
                }
                EntityType.CHEESE_RESCUE -> {
                    val bob = sin(snap.timeSec * 4.0f) * 0.25f
                    val ch = cheeseGlb
                    setMaterial(specPow = 38f, specStr = 0.48f, rimStr = 0.62f, envStr = 0.30f, rimR = 0.58f, rimG = 0.94f, rimB = 1.0f)
                    if (ch != null) {
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + bob, entity.pos.z)
                        Matrix.rotateM(modelMatrix, 0, snap.timeSec * 120f, 0f, 1f, 0f)
                        Matrix.scaleM(modelMatrix, 0, 1.6f, 1.6f, 1.6f)
                        uploadModelAndMvp(modelMatrix)
                        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                        GLES20.glUniform1f(uUseLightingLoc, 1f)
                        drawGlbModel(ch)
                        bindTex(texWhite)
                    } else {
                        sphereBuffer?.let { buf ->
                            Matrix.setIdentityM(modelMatrix, 0)
                            Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + bob, entity.pos.z)
                            Matrix.scaleM(modelMatrix, 0, 0.5f, 0.5f, 0.5f)
                            uploadModelAndMvp(modelMatrix)
                            GLES20.glUniform4f(uColorLoc, 0.42f, 0.85f, 1.0f, 1f)
                            GLES20.glUniform1f(uUseLightingLoc, 1f)
                            drawTrianglesBuffer(buf, sphereVertexCount)
                        }
                    }
                }
            }
        }

        // Batched Gold Rings with Bright Env Reflections & Rim Specular
        if (visibleRingMatrices.isNotEmpty()) {
            setMaterial(
                specPow = 74f, specStr = 1.08f, rimStr = 0.66f, envStr = 1.40f,
                rimR = 1.0f, rimG = 0.92f, rimB = 0.42f,
                emR = 0.18f, emG = 0.13f, emB = 0.02f
            )
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            val rGlb = ringGlb
            if (rGlb != null) {
                GLES20.glUniform4f(uColorLoc, 1.0f, 0.96f, 0.55f, 1f)
                drawGlbMatricesBatch(rGlb, visibleRingMatrices)
            } else {
                ringBuffer?.let { buf ->
                    bindTex(texWhite)
                    GLES20.glUniform4f(uColorLoc, 1.0f, 0.84f, 0.08f, 1f)
                    bindBufferAttribs(buf)
                    for (m in visibleRingMatrices) {
                        uploadModelAndMvp(m)
                        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, ringVertexCount)
                    }
                    unbindBufferAttribs()
                }
            }
        }

        // Additive Lantern Glow Halos + Speed-Tied 3D Speed-Lines & Sparkle Streaks
        drawLanternGlowHalosAndSpeedFx(snap, eyePos, sMin, sMax)

        // 5. Render .GLB Sonic Avatar + Cheese Chao Companion (with crisp PBR + Rim Lighting)
        val activeGlb = customSonicGlb ?: defaultSonicGlb
        if (activeGlb != null) {
            drawSonicGlbAvatar(snap, activeGlb, eyePos)

            val goalPos = endSample.pos + endSample.right * 3.2f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, goalPos.x, goalPos.y, goalPos.z)
            Matrix.rotateM(modelMatrix, 0, snap.timeSec * 55f, 0f, 1f, 0f)
            uploadModelAndMvp(modelMatrix)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            setMaterial(specPow = 48f, specStr = 0.65f, rimStr = 0.72f, envStr = 0.45f, rimR = 0.30f, rimG = 0.88f, rimB = 1.0f)
            drawGlbModel(activeGlb)
        } else {
            drawVrGlovedHandsAndShoes(snap, eyePos)
        }
        drawCheeseCompanion(snap, eyePos)

        val spinOrBoost = if (snap.isBoosting || snap.isRolling || snap.isHoming) 1f else 0f
        drawComfortVignettePass(snap.vignetteAlpha, spinOrBoost)

        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
    }

    private fun drawGlbModel(model: GlbModel) {
        for (prim in model.primitives) {
            bindTex(if (prim.textureId != 0) prim.textureId else texWhite)
            drawTrianglesBuffer(prim.buffer, prim.vertexCount)
        }
    }

    private fun drawGlbMatricesBatch(model: GlbModel, matrices: List<FloatArray>) {
        if (matrices.isEmpty()) return
        for (prim in model.primitives) {
            if (prim.vertexCount <= 0) continue
            bindTex(if (prim.textureId != 0) prim.textureId else texWhite)
            bindBufferAttribs(prim.buffer)
            for (i in matrices.indices) {
                uploadModelAndMvp(matrices[i])
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, prim.vertexCount)
            }
            unbindBufferAttribs()
        }
    }

    private fun drawPalmBatch(treeGlb: GlbModel, sMin: Float, sMax: Float) {
        if (palmTreeInstances.isEmpty()) return
        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(uUseLightingLoc, 1f)
        setMaterial(specPow = 18f, specStr = 0.14f, rimStr = 0.24f, envStr = 0.06f, rimR = 0.72f, rimG = 0.96f, rimB = 0.66f)
        for (prim in treeGlb.primitives) {
            if (prim.vertexCount <= 0) continue
            bindTex(if (prim.textureId != 0) prim.textureId else texWhite)
            bindBufferAttribs(prim.buffer)
            for (inst in palmTreeInstances) {
                if (inst.trackS < sMin || inst.trackS > sMax) continue
                uploadModelAndMvp(inst.matrix)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, prim.vertexCount)
            }
            unbindBufferAttribs()
        }
    }

    private fun drawSortedZoneGlbBatches(sMin: Float, sMax: Float) {
        if (zoneGlbInstances.isEmpty()) return
        GLES20.glUniform1f(uUseLightingLoc, 1f)
        var idx = 0
        val n = zoneGlbInstances.size
        while (idx < n) {
            val model = zoneGlbInstances[idx].model
            var groupEnd = idx + 1
            while (groupEnd < n && zoneGlbInstances[groupEnd].model === model) {
                groupEnd++
            }
            val rep = zoneGlbInstances[idx]
            setMaterial(
                specPow = rep.specPow,
                specStr = rep.specStr,
                rimStr = rep.rimStr,
                envStr = rep.envStr
            )
            for (prim in model.primitives) {
                if (prim.vertexCount <= 0) continue
                bindTex(if (prim.textureId != 0) prim.textureId else texWhite)
                bindBufferAttribs(prim.buffer)
                for (k in idx until groupEnd) {
                    val inst = zoneGlbInstances[k]
                    if (inst.trackS + inst.cullHalfSpan < sMin || inst.trackS - inst.cullHalfSpan > sMax) continue
                    uploadModelAndMvp(inst.matrix)
                    GLES20.glUniform4f(uColorLoc, inst.r, inst.g, inst.b, 1f)
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, prim.vertexCount)
                }
                unbindBufferAttribs()
            }
            idx = groupEnd
        }
    }

    private fun buildBillboardMatrix(pos: Vec3, eyePos: Vec3, widthM: Float, heightM: Float): FloatArray {
        val toCam = (eyePos - pos).normalized()
        var right = Vec3(0f, 1f, 0f).cross(toCam)
        if (right.length() < 0.001f) right = Vec3(1f, 0f, 0f) else right = right.normalized()
        val up = toCam.cross(right).normalized()
        val m = FloatArray(16)
        m[0] = right.x * widthM; m[1] = right.y * widthM; m[2] = right.z * widthM; m[3] = 0f
        m[4] = up.x * heightM;   m[5] = up.y * heightM;   m[6] = up.z * heightM;   m[7] = 0f
        m[8] = toCam.x;          m[9] = toCam.y;          m[10] = toCam.z;         m[11] = 0f
        m[12] = pos.x;           m[13] = pos.y;           m[14] = pos.z;           m[15] = 1f
        return m
    }

    private fun drawLanternGlowHalosAndSpeedFx(
        snap: RenderSnapshot,
        eyePos: Vec3,
        sMin: Float,
        sMax: Float
    ) {
        val qBuf = billboardQuadBuffer ?: return
        val hasLanterns = lanternGlowPositions.isNotEmpty()
        val speedNorm = ((snap.speedMps - 14f) / 36f).coerceIn(0f, 1.35f)
        val fxIntensity = if (snap.isBoosting) (speedNorm + 0.45f).coerceIn(0.45f, 1.45f) else speedNorm
        if (!hasLanterns && fxIntensity <= 0.04f) return

        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glDepthMask(false)
        GLES20.glUniform1f(uUseLightingLoc, 0f)
        GLES20.glUniform1f(uShadowEnabledLoc, 0f)

        if (hasLanterns) {
            val pulse = 0.88f + 0.12f * sin(snap.timeSec * 5.2f)
            setMaterial(specPow = 8f, specStr = 0f, rimStr = 0f, envStr = 0f, emR = 0.9f, emG = 0.6f, emB = 0.15f)
            GLES20.glUniform4f(uColorLoc, 1.0f, 0.82f, 0.42f, 0.58f * pulse)
            bindTex(texSparkle)
            bindBufferAttribs(qBuf)
            for (lg in lanternGlowPositions) {
                if (lg.trackS < sMin || lg.trackS > sMax) continue
                val m = buildBillboardMatrix(lg.pos, eyePos, 2.3f * pulse, 2.3f * pulse)
                uploadModelAndMvp(m)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
            }
            unbindBufferAttribs()
        }

        if (fxIntensity > 0.05f) {
            val fwd = snap.cameraForward.normalized()
            val right = snap.cameraRight.normalized()
            val up = snap.cameraUp.normalized()
            val streamSpeed = 16f + snap.speedMps * 1.4f
            val activeParticles = ((14 + (fxIntensity * 30f).toInt())).coerceAtMost(56)

            // Speed-tied 3D sparkle streaks (Sparkle_283.png)
            bindTex(texSparkle)
            setMaterial(specPow = 8f, specStr = 0f, rimStr = 0f, envStr = 0f, emR = 0.25f, emG = 0.85f, emB = 1.0f)
            bindBufferAttribs(qBuf)
            for (i in 0 until activeParticles) {
                val s0 = speedSparkleSeeds[i * 3]
                val s1 = speedSparkleSeeds[i * 3 + 1]
                val s2 = speedSparkleSeeds[i * 3 + 2]
                val theta = s0 * 2f * PI.toFloat()
                val radius = if (snap.isBoosting) 1.35f + s1 * 2.5f else 1.75f + s1 * 2.6f
                val depthZ = 1.8f + ((1f - ((s2 + snap.timeSec * (streamSpeed / 22f)) % 1f)) * 20f)
                val radial = right * cos(theta) + up * sin(theta)
                val pPos = eyePos + fwd * depthZ + radial * radius
                val sparkScale = (0.14f + s1 * 0.16f) * fxIntensity.coerceAtLeast(0.45f)
                val alpha = (0.28f + 0.45f * fxIntensity.coerceIn(0f, 1f)) * (1f - (depthZ - 1.8f) / 20f)
                if (snap.isBoosting) {
                    GLES20.glUniform4f(uColorLoc, 0.36f, 0.96f, 1.0f, alpha.coerceIn(0f, 0.9f))
                } else {
                    GLES20.glUniform4f(uColorLoc, 0.88f, 0.96f, 1.0f, alpha.coerceIn(0f, 0.8f))
                }
                val m = buildBillboardMatrix(pPos, eyePos, sparkScale, sparkScale)
                uploadModelAndMvp(m)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
            }
            unbindBufferAttribs()

            // Crisp stretched anime speed-lines around peripheral field
            if (fxIntensity > 0.28f) {
                val lineCount = ((fxIntensity * 24f).toInt()).coerceIn(6, 28)
                bindTex(texWhite)
                bindBufferAttribs(qBuf)
                val streakLen = 1.6f + fxIntensity * 2.6f
                for (i in 0 until lineCount) {
                    val s0 = speedSparkleSeeds[(i + 20) % 56 * 3]
                    val s1 = speedSparkleSeeds[(i + 20) % 56 * 3 + 1]
                    val s2 = speedSparkleSeeds[(i + 20) % 56 * 3 + 2]
                    val theta = s0 * 2f * PI.toFloat()
                    val radius = 1.55f + s1 * 1.45f
                    val depthZ = 2.0f + ((1f - ((s2 + snap.timeSec * (streamSpeed / 16f)) % 1f)) * 16f)
                    val radial = (right * cos(theta) + up * sin(theta)).normalized()
                    val tangent = fwd.cross(radial).normalized()
                    val pPos = eyePos + fwd * depthZ + radial * radius
                    val alpha = (0.16f + 0.36f * fxIntensity.coerceIn(0f, 1f)) * (1f - (depthZ - 2.0f) / 16f)
                    if (snap.isBoosting) {
                        GLES20.glUniform4f(uColorLoc, 0.22f, 0.94f, 1.0f, alpha.coerceIn(0f, 0.72f))
                    } else {
                        GLES20.glUniform4f(uColorLoc, 0.92f, 0.97f, 1.0f, alpha.coerceIn(0f, 0.55f))
                    }
                    val lm = FloatArray(16)
                    val thick = 0.020f
                    lm[0] = tangent.x * thick; lm[1] = tangent.y * thick; lm[2] = tangent.z * thick; lm[3] = 0f
                    lm[4] = fwd.x * streakLen; lm[5] = fwd.y * streakLen; lm[6] = fwd.z * streakLen; lm[7] = 0f
                    lm[8] = -radial.x;         lm[9] = -radial.y;         lm[10] = -radial.z;        lm[11] = 0f
                    lm[12] = pPos.x;           lm[13] = pPos.y;           lm[14] = pPos.z;           lm[15] = 1f
                    uploadModelAndMvp(lm)
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
                }
                unbindBufferAttribs()
            }
        }

        GLES20.glDepthMask(true)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUniform1f(uUseLightingLoc, 1f)
        GLES20.glUniform1f(uShadowEnabledLoc, if (shadowReady) 1f else 0f)
    }

    private fun drawSonicGlbAvatar(snap: RenderSnapshot, model: GlbModel, eyePos: Vec3) {
        val fwd = snap.playerForward.normalized()
        val up = snap.playerUp.normalized()
        val left = up.cross(fwd).normalized()
        val orthoUp = fwd.cross(left).normalized()

        val boostGlow = if (snap.isBoosting) 1f else 0f
        setMaterial(
            specPow = 52f,
            specStr = 0.72f + boostGlow * 0.22f,
            rimStr = 0.76f + boostGlow * 0.34f,
            envStr = 0.46f,
            rimR = 0.28f,
            rimG = 0.90f,
            rimB = 1.0f,
            emR = boostGlow * 0.06f,
            emG = boostGlow * 0.22f,
            emB = boostGlow * 0.34f
        )

        if (snap.thirdPersonGlb || !model.hasSplitFirstPersonLegs) {
            val basis = FloatArray(16)
            basis[0] = left.x;    basis[1] = left.y;    basis[2] = left.z;    basis[3] = 0f
            basis[4] = orthoUp.x; basis[5] = orthoUp.y; basis[6] = orthoUp.z; basis[7] = 0f
            basis[8] = fwd.x;     basis[9] = fwd.y;     basis[10] = fwd.z;    basis[11] = 0f
            basis[12] = snap.playerGroundPos.x
            basis[13] = snap.playerGroundPos.y + (if (snap.speedMps > 2f) kotlin.math.abs(sin(snap.timeSec * 14f)) * 0.08f else 0f)
            basis[14] = snap.playerGroundPos.z
            basis[15] = 1f

            val animMat = FloatArray(16)
            Matrix.setIdentityM(animMat, 0)
            if (snap.isRolling || snap.isHoming) {
                Matrix.translateM(animMat, 0, 0f, 0.7f, 0f)
                Matrix.rotateM(animMat, 0, snap.timeSec * 920f, 1f, 0f, 0f)
                Matrix.translateM(animMat, 0, 0f, -0.7f, 0f)
            } else {
                val leanDeg = (snap.speedMps / 46f).coerceIn(0f, 1f) * 26f
                Matrix.rotateM(animMat, 0, leanDeg, 1f, 0f, 0f)
            }

            Matrix.multiplyMM(modelMatrix, 0, basis, 0, animMat, 0)
            uploadModelAndMvp(modelMatrix)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawGlbModel(model)
            return
        }

        // 1st-person view: ONLY animated running legs & sneakers (NO chest, arms, or head/nose!)
        val legOrigin = snap.playerGroundPos - fwd * 0.08f
        val basis = FloatArray(16)
        basis[0] = left.x;    basis[1] = left.y;    basis[2] = left.z;    basis[3] = 0f
        basis[4] = orthoUp.x; basis[5] = orthoUp.y; basis[6] = orthoUp.z; basis[7] = 0f
        basis[8] = fwd.x;     basis[9] = fwd.y;     basis[10] = fwd.z;    basis[11] = 0f
        basis[12] = legOrigin.x
        basis[13] = legOrigin.y
        basis[14] = legOrigin.z
        basis[15] = 1f

        val (leftLegDeg, rightLegDeg) = when {
            snap.isRolling || snap.isHoming -> -48f to -48f
            snap.speedMps > 1.2f -> {
                val swingAmp = ((snap.speedMps / 24f).coerceIn(0.28f, 1f)) * 44f
                val s = sin(snap.stridePhase) * swingAmp
                s to -s
            }
            else -> 0f to 0f
        }

        val legMat = FloatArray(16)
        fun drawFpLeg(buf: FloatBuffer?, count: Int, pivotX: Float, rotDeg: Float) {
            if (buf == null || count <= 0) return
            Matrix.setIdentityM(legMat, 0)
            Matrix.translateM(legMat, 0, pivotX, 0.58f, 0f)
            Matrix.rotateM(legMat, 0, rotDeg, 1f, 0f, 0f)
            Matrix.multiplyMM(modelMatrix, 0, basis, 0, legMat, 0)
            uploadModelAndMvp(modelMatrix)
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawTrianglesBuffer(buf, count)
        }

        for (prim in model.primitives) {
            bindTex(if (prim.textureId != 0) prim.textureId else texWhite)
            drawFpLeg(prim.fpLeftLegBuffer, prim.fpLeftLegVertexCount, 0.105f, leftLegDeg)
            drawFpLeg(prim.fpRightLegBuffer, prim.fpRightLegVertexCount, -0.105f, rightLegDeg)
        }

        // Controller-tracked Sonic_Hand_760.glb (or extracted/fallback Gloves ONLY — no arms, no nose)
        val handLGlb = sonicHandLeftGlb
        val handRGlb = sonicHandRightGlb
        if (handLGlb != null && handRGlb != null) {
            drawDedicatedVrGlove(snap, handLGlb, snap.leftHand, -1f, eyePos)
            drawDedicatedVrGlove(snap, handRGlb, snap.rightHand, 1f, eyePos)
        } else if (model.hasSplitFirstPersonGloves) {
            Matrix.setIdentityM(viewMatrix, 0)
            val vpCam = FloatArray(16)
            Matrix.multiplyMM(vpCam, 0, projMatrix, 0, viewMatrix, 0)
            GLES20.glUniform3f(uCameraPosLoc, 0f, 0f, 0f)
            GLES20.glUniform1f(uShadowEnabledLoc, 0f)
            fun drawFpGlove(
                buf: FloatBuffer?,
                count: Int,
                hand: com.example.game.model.HandSample,
                sideSign: Float
            ) {
                if (buf == null || count <= 0) return
                val worldX = hand.x * 0.34f
                val worldY = -0.22f + hand.y * 0.32f
                val worldZ = -0.50f - hand.z * 0.24f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, worldX, worldY, worldZ)
                Matrix.rotateM(modelMatrix, 0, sideSign * -10f + hand.vy * 4f, 0f, 0f, 1f)
                Matrix.rotateM(modelMatrix, 0, -hand.vz * 5f, 1f, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, 1.05f, 1.05f, 1.05f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                if (snap.isBoosting) {
                    GLES20.glUniform4f(uColorLoc, 0.72f, 0.96f, 1.0f, 1f)
                } else {
                    GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                }
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, count)
            }
            for (prim in model.primitives) {
                bindTex(if (prim.textureId != 0) prim.textureId else texWhite)
                drawFpGlove(prim.fpLeftGloveBuffer, prim.fpLeftGloveVertexCount, snap.leftHand, -1f)
                drawFpGlove(prim.fpRightGloveBuffer, prim.fpRightGloveVertexCount, snap.rightHand, 1f)
            }
            GLES20.glUniform3f(uCameraPosLoc, eyePos.x, eyePos.y, eyePos.z)
            GLES20.glUniform1f(uShadowEnabledLoc, if (shadowReady) 1f else 0f)
        } else {
            drawVrGlovedHandsAndShoes(snap, eyePos, includeShoes = false)
        }
    }

    private fun drawDedicatedVrGlove(
        snap: RenderSnapshot,
        handModel: GlbModel,
        hand: com.example.game.model.HandSample,
        sideSign: Float,
        eyePos: Vec3
    ) {
        val boostGlow = if (snap.isBoosting) 1f else 0f
        setMaterial(
            specPow = 54f, specStr = 0.70f, rimStr = 0.78f + boostGlow * 0.30f, envStr = 0.44f,
            rimR = 0.30f, rimG = 0.92f, rimB = 1.0f,
            emR = boostGlow * 0.08f, emG = boostGlow * 0.25f, emB = boostGlow * 0.38f
        )
        Matrix.setIdentityM(viewMatrix, 0)
        val vpCam = FloatArray(16)
        Matrix.multiplyMM(vpCam, 0, projMatrix, 0, viewMatrix, 0)
        GLES20.glUniform3f(uCameraPosLoc, 0f, 0f, 0f)
        GLES20.glUniform1f(uShadowEnabledLoc, 0f)

        val worldX = hand.x * 0.34f
        val worldY = -0.22f + hand.y * 0.32f
        val worldZ = -0.50f - hand.z * 0.24f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, worldX, worldY, worldZ)
        Matrix.rotateM(modelMatrix, 0, sideSign * -10f + hand.vy * 4f, 0f, 0f, 1f)
        Matrix.rotateM(modelMatrix, 0, -hand.vz * 5f, 1f, 0f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        if (snap.isBoosting) {
            GLES20.glUniform4f(uColorLoc, 0.72f, 0.96f, 1.0f, 1f)
        } else {
            GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        }
        GLES20.glUniform1f(uUseLightingLoc, 1f)
        drawGlbModel(handModel)

        GLES20.glUniform3f(uCameraPosLoc, eyePos.x, eyePos.y, eyePos.z)
        GLES20.glUniform1f(uShadowEnabledLoc, if (shadowReady) 1f else 0f)
    }

    private fun drawCheeseCompanion(snap: RenderSnapshot, eyePos: Vec3) {
        val cheese = cheeseGlb ?: return
        val bob = sin(snap.timeSec * 3.8f) * 0.10f
        val cPos: Vec3
        val cFwd: Vec3
        val cUp: Vec3
        if (snap.thirdPersonGlb) {
            val pFwd = snap.playerForward.normalized()
            val pUp = snap.playerUp.normalized()
            val pRight = pFwd.cross(pUp).normalized()
            cPos = snap.playerGroundPos + pRight * 1.02f + pUp * (1.36f + bob) - pFwd * 0.36f
            cFwd = pFwd
            cUp = pUp
        } else {
            cPos = eyePos + snap.cameraRight * 0.95f + snap.cameraForward * 1.48f + snap.cameraUp * (-0.08f + bob * 0.5f)
            cFwd = snap.cameraForward
            cUp = snap.cameraUp
        }
        val basis = buildBasisMatrix(cPos, cFwd, cUp)
        val rot = FloatArray(16)
        Matrix.setIdentityM(rot, 0)
        Matrix.rotateM(rot, 0, sin(snap.timeSec * 4.5f) * 8f, 0f, 0f, 1f)
        Matrix.multiplyMM(modelMatrix, 0, basis, 0, rot, 0)
        uploadModelAndMvp(modelMatrix)
        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
        GLES20.glUniform1f(uUseLightingLoc, 1f)
        setMaterial(specPow = 38f, specStr = 0.46f, rimStr = 0.62f, envStr = 0.32f, rimR = 0.56f, rimG = 0.94f, rimB = 1.0f)
        drawGlbModel(cheese)
    }

    private fun drawGoalGate(pos: Vec3, timeSec: Float) {
        setMaterial(
            specPow = 74f, specStr = 1.08f, rimStr = 0.68f, envStr = 1.40f,
            rimR = 1.0f, rimG = 0.92f, rimB = 0.42f,
            emR = 0.22f, emG = 0.16f, emB = 0.02f
        )
        val rGlb = ringGlb
        if (rGlb != null) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, pos.x, pos.y + 3.4f, pos.z)
            Matrix.rotateM(modelMatrix, 0, timeSec * 70f, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 5.6f, 5.6f, 5.6f)
            uploadModelAndMvp(modelMatrix)
            GLES20.glUniform4f(uColorLoc, 1.0f, 0.96f, 0.55f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawGlbModel(rGlb)
            return
        }
        ringBuffer?.let { buf ->
            bindTex(texWhite)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, pos.x, pos.y + 3.4f, pos.z)
            Matrix.rotateM(modelMatrix, 0, timeSec * 70f, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 3.3f, 3.3f, 3.3f)
            uploadModelAndMvp(modelMatrix)
            GLES20.glUniform4f(uColorLoc, 1.0f, 0.88f, 0.12f, 1f)
            GLES20.glUniform1f(uUseLightingLoc, 1f)
            drawTrianglesBuffer(buf, ringVertexCount)
        }
    }

    private fun drawVrGlovedHandsAndShoes(snap: RenderSnapshot, eyePos: Vec3, includeShoes: Boolean = true) {
        val handLGlb = sonicHandLeftGlb
        val handRGlb = sonicHandRightGlb
        if (handLGlb != null && handRGlb != null) {
            drawDedicatedVrGlove(snap, handLGlb, snap.leftHand, -1f, eyePos)
            drawDedicatedVrGlove(snap, handRGlb, snap.rightHand, 1f, eyePos)
            if (!includeShoes) return
        }

        Matrix.setIdentityM(viewMatrix, 0)
        val vpCam = FloatArray(16)
        Matrix.multiplyMM(vpCam, 0, projMatrix, 0, viewMatrix, 0)
        GLES20.glUniform3f(uCameraPosLoc, 0f, 0f, 0f)
        GLES20.glUniform1f(uShadowEnabledLoc, 0f)
        setMaterial(specPow = 52f, specStr = 0.68f, rimStr = 0.72f, envStr = 0.42f, rimR = 0.30f, rimG = 0.92f, rimB = 1.0f)
        bindTex(texWhite)

        fun renderHand(xNorm: Float, yNorm: Float, zNorm: Float) {
            val worldX = xNorm * 0.34f
            val worldY = -0.22f + yNorm * 0.32f
            val worldZ = -0.50f - zNorm * 0.24f

            sphereBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, worldX, worldY, worldZ)
                Matrix.scaleM(modelMatrix, 0, 0.068f, 0.056f, 0.090f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                if (snap.isBoosting) {
                    GLES20.glUniform4f(uColorLoc, 0.55f, 0.96f, 1.0f, 0.98f)
                } else {
                    GLES20.glUniform4f(uColorLoc, 0.98f, 0.99f, 1.0f, 0.98f)
                }
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, sphereVertexCount)
            }

            ringBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, worldX, worldY - 0.008f, worldZ + 0.065f)
                Matrix.scaleM(modelMatrix, 0, 0.060f, 0.060f, 0.095f)
                Matrix.multiplyMM(mvpMatrix, 0, vpCam, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 0.88f, 0.93f, 0.99f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, ringVertexCount)
            }
        }

        if (handLGlb == null || handRGlb == null) {
            renderHand(snap.leftHand.x, snap.leftHand.y, snap.leftHand.z)
            renderHand(snap.rightHand.x, snap.rightHand.y, snap.rightHand.z)
        }

        if (!includeShoes) {
            GLES20.glUniform3f(uCameraPosLoc, eyePos.x, eyePos.y, eyePos.z)
            GLES20.glUniform1f(uShadowEnabledLoc, if (shadowReady) 1f else 0f)
            return
        }

        val shoeView = FloatArray(16)
        Matrix.setRotateM(shoeView, 0, -snap.headPitchDeg, 1f, 0f, 0f)
        val vpShoes = FloatArray(16)
        Matrix.multiplyMM(vpShoes, 0, projMatrix, 0, shoeView, 0)

        val stride = sin(snap.stridePhase) * (if (snap.speedMps > 1.2f) 0.18f else 0f)
        fun renderShoe(xPos: Float, zStep: Float) {
            cylinderBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, xPos, -1.04f, -0.30f + zStep * 0.5f)
                Matrix.scaleM(modelMatrix, 0, 0.035f, 0.42f, 0.035f)
                Matrix.multiplyMM(mvpMatrix, 0, vpShoes, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 0.08f, 0.42f, 0.94f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, cylinderVertexCount)
            }
            sphereBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, xPos, -1.25f, -0.36f + zStep)
                Matrix.scaleM(modelMatrix, 0, 0.085f, 0.058f, 0.165f)
                Matrix.multiplyMM(mvpMatrix, 0, vpShoes, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 0.92f, 0.12f, 0.16f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, sphereVertexCount)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, xPos, -1.29f, -0.36f + zStep)
                Matrix.scaleM(modelMatrix, 0, 0.09f, 0.025f, 0.172f)
                Matrix.multiplyMM(mvpMatrix, 0, vpShoes, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 0.97f, 0.98f, 1f, 1f)
                drawTrianglesBuffer(buf, sphereVertexCount)
            }
            ringBuffer?.let { buf ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, xPos, -1.24f, -0.36f + zStep)
                Matrix.rotateM(modelMatrix, 0, 90f, 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, 0.082f, 0.068f, 0.095f)
                Matrix.multiplyMM(mvpMatrix, 0, vpShoes, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)
                GLES20.glUniform1f(uUseLightingLoc, 1f)
                drawTrianglesBuffer(buf, ringVertexCount)
            }
        }
        renderShoe(-0.14f, stride)
        renderShoe(0.14f, -stride)
        GLES20.glUniform3f(uCameraPosLoc, eyePos.x, eyePos.y, eyePos.z)
        GLES20.glUniform1f(uShadowEnabledLoc, if (shadowReady) 1f else 0f)
    }

    private fun initShadowFbo() {
        shadowReady = false
        val fbos = IntArray(1)
        val texs = IntArray(1)
        val rbs = IntArray(1)
        GLES20.glGenFramebuffers(1, fbos, 0)
        GLES20.glGenTextures(1, texs, 0)
        GLES20.glGenRenderbuffers(1, rbs, 0)
        shadowFbo = fbos[0]
        shadowColorTex = texs[0]
        shadowDepthRb = rbs[0]

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowColorTex)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
            shadowMapSize, shadowMapSize, 0,
            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, shadowDepthRb)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, shadowMapSize, shadowMapSize)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, shadowFbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, shadowColorTex, 0)
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, shadowDepthRb)

        val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        shadowReady = (status == GLES20.GL_FRAMEBUFFER_COMPLETE)
    }

    private fun renderShadowPass(snap: RenderSnapshot) {
        if (!shadowReady || shadowProgram == 0) return
        val rawTarget = snap.playerPos + snap.cameraForward * 14f
        val snapStep = 0.5f
        val cx = kotlin.math.floor(rawTarget.x / snapStep) * snapStep
        val cy = rawTarget.y
        val cz = kotlin.math.floor(rawTarget.z / snapStep) * snapStep
        val lPosX = cx + sunLightDir.x * 68f
        val lPosY = cy + sunLightDir.y * 68f
        val lPosZ = cz + sunLightDir.z * 68f

        Matrix.setLookAtM(lightViewMatrix, 0, lPosX, lPosY, lPosZ, cx, cy, cz, 0f, 1f, 0f)
        Matrix.orthoM(lightProjMatrix, 0, -44f, 44f, -44f, 44f, 2f, 145f)
        Matrix.multiplyMM(lightVpMatrix, 0, lightProjMatrix, 0, lightViewMatrix, 0)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, shadowFbo)
        GLES20.glViewport(0, 0, shadowMapSize, shadowMapSize)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(1f, 1f, 1f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        GLES20.glUseProgram(shadowProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texWhite)
        GLES20.glUniform1i(sTexLoc, 0)
        GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, lightVpMatrix, 0)

        fun drawShadowBuffer(buf: FloatBuffer?, count: Int) {
            if (buf == null || count <= 0) return
            val stride = 11 * 4
            buf.position(0)
            GLES20.glEnableVertexAttribArray(sPosLoc)
            GLES20.glVertexAttribPointer(sPosLoc, 3, GLES20.GL_FLOAT, false, stride, buf)
            buf.position(9)
            GLES20.glEnableVertexAttribArray(sUvLoc)
            GLES20.glVertexAttribPointer(sUvLoc, 2, GLES20.GL_FLOAT, false, stride, buf)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)
            GLES20.glDisableVertexAttribArray(sPosLoc)
            GLES20.glDisableVertexAttribArray(sUvLoc)
        }

        drawShadowBuffer(trackBuffer, trackVertexCount)
        drawShadowBuffer(bridgeBuffer, bridgeVertexCount)
        drawShadowBuffer(rampBuffer, rampVertexCount)
        drawShadowBuffer(hillBuffer, hillVertexCount)
        drawShadowBuffer(railBuffer, railVertexCount)
        drawShadowBuffer(grindRailBuffer, grindRailVertexCount)
        drawShadowBuffer(propBuffer, propVertexCount)

        val shMin = snap.playerTrackS - 32f
        val shMax = snap.playerTrackS + 72f

        palmTreeGlb?.let { tree ->
            if (snap.zone.info.id == "emerald_loopway") {
                for (prim in tree.primitives) {
                    if (prim.vertexCount <= 0) continue
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (prim.textureId != 0) prim.textureId else texWhite)
                    val stride = 11 * 4
                    prim.buffer.position(0)
                    GLES20.glEnableVertexAttribArray(sPosLoc)
                    GLES20.glVertexAttribPointer(sPosLoc, 3, GLES20.GL_FLOAT, false, stride, prim.buffer)
                    prim.buffer.position(9)
                    GLES20.glEnableVertexAttribArray(sUvLoc)
                    GLES20.glVertexAttribPointer(sUvLoc, 2, GLES20.GL_FLOAT, false, stride, prim.buffer)
                    for (inst in palmTreeInstances) {
                        if (inst.trackS < shMin || inst.trackS > shMax) continue
                        Matrix.multiplyMM(shadowMvpMatrix, 0, lightVpMatrix, 0, inst.matrix, 0)
                        GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, shadowMvpMatrix, 0)
                        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, prim.vertexCount)
                    }
                    GLES20.glDisableVertexAttribArray(sPosLoc)
                    GLES20.glDisableVertexAttribArray(sUvLoc)
                }
            }
        }

        var idx = 0
        val n = zoneGlbInstances.size
        while (idx < n) {
            val model = zoneGlbInstances[idx].model
            var groupEnd = idx + 1
            while (groupEnd < n && zoneGlbInstances[groupEnd].model === model) groupEnd++
            for (prim in model.primitives) {
                if (prim.vertexCount <= 0) continue
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (prim.textureId != 0) prim.textureId else texWhite)
                val stride = 11 * 4
                prim.buffer.position(0)
                GLES20.glEnableVertexAttribArray(sPosLoc)
                GLES20.glVertexAttribPointer(sPosLoc, 3, GLES20.GL_FLOAT, false, stride, prim.buffer)
                prim.buffer.position(9)
                GLES20.glEnableVertexAttribArray(sUvLoc)
                GLES20.glVertexAttribPointer(sUvLoc, 2, GLES20.GL_FLOAT, false, stride, prim.buffer)
                for (k in idx until groupEnd) {
                    val inst = zoneGlbInstances[k]
                    if (inst.trackS + inst.cullHalfSpan < shMin || inst.trackS - inst.cullHalfSpan > shMax) continue
                    Matrix.multiplyMM(shadowMvpMatrix, 0, lightVpMatrix, 0, inst.matrix, 0)
                    GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, shadowMvpMatrix, 0)
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, prim.vertexCount)
                }
                GLES20.glDisableVertexAttribArray(sPosLoc)
                GLES20.glDisableVertexAttribArray(sUvLoc)
            }
            idx = groupEnd
        }

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texWhite)
        val activeGlb = customSonicGlb ?: defaultSonicGlb
        if (activeGlb != null && snap.thirdPersonGlb) {
            val fwd = snap.playerForward.normalized()
            val up = snap.playerUp.normalized()
            val left = up.cross(fwd).normalized()
            val orthoUp = fwd.cross(left).normalized()
            val basis = FloatArray(16)
            basis[0] = left.x;    basis[1] = left.y;    basis[2] = left.z;    basis[3] = 0f
            basis[4] = orthoUp.x; basis[5] = orthoUp.y; basis[6] = orthoUp.z; basis[7] = 0f
            basis[8] = fwd.x;     basis[9] = fwd.y;     basis[10] = fwd.z;    basis[11] = 0f
            basis[12] = snap.playerGroundPos.x; basis[13] = snap.playerGroundPos.y; basis[14] = snap.playerGroundPos.z; basis[15] = 1f
            Matrix.multiplyMM(shadowMvpMatrix, 0, lightVpMatrix, 0, basis, 0)
            GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, shadowMvpMatrix, 0)
            for (prim in activeGlb.primitives) {
                drawShadowBuffer(prim.buffer, prim.vertexCount)
            }
        }

        for (entity in snap.zone.entities) {
            if (entity.collectedOrDestroyed) continue
            if (entity.trackS < shMin || entity.trackS > shMax) continue
            if (entity.type == EntityType.EGGPAWN || entity.type == EntityType.BEETON || entity.type == EntityType.SPINNER || entity.type == EntityType.MOTO_BOT) {
                val glb = when (entity.type) {
                    EntityType.SPINNER -> spinnerGlb
                    EntityType.EGGPAWN -> eggpawnGlb ?: motobotGlb
                    EntityType.BEETON -> beetonGlb ?: motobotGlb
                    else -> motobotGlb
                }
                if (glb != null) {
                    Matrix.setIdentityM(modelMatrix, 0)
                    val yOff = if (entity.type == EntityType.EGGPAWN) -0.85f else if (entity.type == EntityType.MOTO_BOT) -0.55f else 0f
                    Matrix.translateM(modelMatrix, 0, entity.pos.x, entity.pos.y + yOff, entity.pos.z)
                    Matrix.multiplyMM(shadowMvpMatrix, 0, lightVpMatrix, 0, modelMatrix, 0)
                    GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, shadowMvpMatrix, 0)
                    for (prim in glb.primitives) {
                        drawShadowBuffer(prim.buffer, prim.vertexCount)
                    }
                }
            }
        }

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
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

    private fun bindBufferAttribs(buf: FloatBuffer) {
        val stride = 11 * 4
        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormLoc)
        GLES20.glVertexAttribPointer(aNormLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(6)
        GLES20.glEnableVertexAttribArray(aColorLoc)
        GLES20.glVertexAttribPointer(aColorLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(9)
        GLES20.glEnableVertexAttribArray(aUvLoc)
        GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, stride, buf)
    }

    private fun unbindBufferAttribs() {
        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aNormLoc)
        GLES20.glDisableVertexAttribArray(aColorLoc)
        GLES20.glDisableVertexAttribArray(aUvLoc)
    }

    private fun drawTrianglesBuffer(buf: FloatBuffer, count: Int) {
        if (count <= 0) return
        bindBufferAttribs(buf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)
        unbindBufferAttribs()
    }

    private fun buildBasisMatrix(pos: Vec3, fwd: Vec3, up: Vec3): FloatArray {
        val f = fwd.normalized()
        val u = up.normalized()
        val l = u.cross(f).normalized()
        val oU = f.cross(l).normalized()
        val m = FloatArray(16)
        m[0] = l.x;    m[1] = l.y;    m[2] = l.z;    m[3] = 0f
        m[4] = oU.x;   m[5] = oU.y;   m[6] = oU.z;   m[7] = 0f
        m[8] = f.x;    m[9] = f.y;    m[10] = f.z;   m[11] = 0f
        m[12] = pos.x; m[13] = pos.y; m[14] = pos.z; m[15] = 1f
        return m
    }

    private fun rebuildZoneTrackMeshes(zone: BuiltZone) {
        val trackFloats = ArrayList<Float>()
        val bridgeFloats = ArrayList<Float>()
        val rampFloats = ArrayList<Float>()
        val wallFloats = ArrayList<Float>()
        val grindRailFloats = ArrayList<Float>()
        val dashPadFloats = ArrayList<Float>()
        val dashBeltFloats = ArrayList<Float>()
        val dashRingFloats = ArrayList<Float>()
        val barkFloats = ArrayList<Float>()
        val canopyFloats = ArrayList<Float>()
        val wfFloats = ArrayList<Float>()
        val hillFloats = ArrayList<Float>()
        val propFloats = ArrayList<Float>()
        val grassTuftFloats = ArrayList<Float>()
        val valleyTreeFloats = ArrayList<Float>()
        val canyonCliffFloats = ArrayList<Float>()
        val lanternFloats = ArrayList<Float>()
        palmTreeInstances.clear()
        zoneGlbInstances.clear()
        lanternGlowPositions.clear()

        val zoneId = zone.info.id
        val isForest = zoneId == "sakura_forest"
        val isCitadel = zoneId == "sky_citadel"
        val isHyper = zoneId == "mach_hypertunnel"
        val samples = zone.samples

        fun minDistToTrack(wx: Float, wz: Float): Float {
            var bestSq = Float.POSITIVE_INFINITY
            var k = 0
            while (k < samples.size) {
                val sp = samples[k].pos
                val dx = wx - sp.x
                val dz = wz - sp.z
                val dSq = dx * dx + dz * dz
                if (dSq < bestSq) bestSq = dSq
                k += 4
            }
            return kotlin.math.sqrt(bestSq)
        }

        if (isForest && samples.isNotEmpty()) {
            var minX = Float.POSITIVE_INFINITY
            var minZ = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxZ = Float.NEGATIVE_INFINITY
            for (sm in samples) {
                if (sm.pos.x < minX) minX = sm.pos.x
                if (sm.pos.x > maxX) maxX = sm.pos.x
                if (sm.pos.z < minZ) minZ = sm.pos.z
                if (sm.pos.z > maxZ) maxZ = sm.pos.z
            }
            val cx = (minX + maxX) * 0.5f
            val cz = (minZ + maxZ) * 0.5f
            val ext = (maxOf(maxX - minX, maxZ - minZ) * 0.5f + 340f).coerceIn(420f, 680f)
            fun calcIslandH(wx: Float, wz: Float): Float {
                val dx = wx - cx
                val dz = wz - cz
                val dist = kotlin.math.hypot(dx, dz)
                var h = -8.6f + sin(wx * 0.015f) * cos(wz * 0.015f) * 8.5f + sin(wx * 0.04f + wz * 0.03f) * 2.5f
                h += ((dist - 190f).coerceAtLeast(0f)) * 0.03f
                if (dist > ext - 120f) {
                    h -= (dist - (ext - 120f)) * 0.16f
                }
                return h
            }
            val vGrid = 44
            val vFloats = ArrayList<Float>(vGrid * vGrid * 6 * 11)
            val nUp = Vec3(0f, 1f, 0f)
            for (gxIdx in 0 until vGrid) {
                val x0 = cx - ext + (gxIdx.toFloat() / vGrid) * (ext * 2f)
                val x1 = cx - ext + ((gxIdx + 1).toFloat() / vGrid) * (ext * 2f)
                val u0 = (gxIdx.toFloat() / vGrid) * 48f
                val u1 = ((gxIdx + 1).toFloat() / vGrid) * 48f
                for (gzIdx in 0 until vGrid) {
                    val z0 = cz - ext + (gzIdx.toFloat() / vGrid) * (ext * 2f)
                    val z1 = cz - ext + ((gzIdx + 1).toFloat() / vGrid) * (ext * 2f)
                    val v0 = (gzIdx.toFloat() / vGrid) * 48f
                    val v1 = ((gzIdx + 1).toFloat() / vGrid) * 48f
                    val p00 = Vec3(x0, calcIslandH(x0, z0), z0)
                    val p10 = Vec3(x1, calcIslandH(x1, z0), z0)
                    val p11 = Vec3(x1, calcIslandH(x1, z1), z1)
                    val p01 = Vec3(x0, calcIslandH(x0, z1), z1)
                    pushTriUv(vFloats, p00, nUp, 0.94f, 0.98f, 0.94f, u0, v0, p10, nUp, 0.94f, 0.98f, 0.94f, u1, v0, p11, nUp, 0.94f, 0.98f, 0.94f, u1, v1)
                    pushTriUv(vFloats, p00, nUp, 0.94f, 0.98f, 0.94f, u0, v0, p11, nUp, 0.94f, 0.98f, 0.94f, u1, v1, p01, nUp, 0.94f, 0.98f, 0.94f, u0, v1)
                }
            }
            valleyFloorBuffer = toFloatBuffer(vFloats)
            valleyFloorVertexCount = vFloats.size / 11

            // Crossed-card 3D valley trees strictly on dry hilltops (well above -11.5 water) & >= 24m clear of track!
            val tRng = Random(202612)
            var placed = 0
            var attempts = 0
            while (placed < 340 && attempts < 4000) {
                attempts++
                val angle = tRng.nextFloat() * 2f * PI.toFloat()
                val rad = 36f + tRng.nextFloat() * (ext - 70f)
                val tx = cx + cos(angle) * rad
                val tz = cz + sin(angle) * rad
                val ty = calcIslandH(tx, tz)
                if (ty > -7.5f && minDistToTrack(tx, tz) >= 24.0f) {
                    val sc = 0.88f + tRng.nextFloat() * 0.42f
                    val halfW = 4.5f * sc
                    val h = 13.5f * sc
                    val yaw = tRng.nextFloat() * PI.toFloat()
                    val rAxis = Vec3(cos(yaw), 0f, sin(yaw))
                    val fAxis = Vec3(-sin(yaw), 0f, cos(yaw))
                    val base = Vec3(tx, ty - 0.8f, tz)
                    val upH = Vec3(0f, h, 0f)
                    val tintR = 1.0f
                    val tintG = 0.72f + (placed % 4) * 0.05f
                    val tintB = 0.88f + (placed % 3) * 0.03f
                    val a00 = base - rAxis * halfW
                    val a10 = base + rAxis * halfW
                    val a11 = a10 + upH
                    val a01 = a00 + upH
                    pushTriUv(valleyTreeFloats, a00, nUp, tintR, tintG, tintB, 0f, 1f, a10, nUp, tintR, tintG, tintB, 1f, 1f, a11, nUp, tintR, tintG, tintB, 1f, 0f)
                    pushTriUv(valleyTreeFloats, a00, nUp, tintR, tintG, tintB, 0f, 1f, a11, nUp, tintR, tintG, tintB, 1f, 0f, a01, nUp, tintR, tintG, tintB, 0f, 0f)
                    val b00 = base - fAxis * halfW
                    val b10 = base + fAxis * halfW
                    val b11 = b10 + upH
                    val b01 = b00 + upH
                    pushTriUv(valleyTreeFloats, b00, nUp, tintR, tintG, tintB, 0f, 1f, b10, nUp, tintR, tintG, tintB, 1f, 1f, b11, nUp, tintR, tintG, tintB, 1f, 0f)
                    pushTriUv(valleyTreeFloats, b00, nUp, tintR, tintG, tintB, 0f, 1f, b11, nUp, tintR, tintG, tintB, 1f, 0f, b01, nUp, tintR, tintG, tintB, 0f, 0f)
                    placed++
                }
            }
        } else if (!isForest) {
            // Ensure static rolling valley buffer is restored when switching back from sakura_forest
            val valF = ArrayList<Float>()
            val vGrid = 18
            val vExt = 360f
            val nUp = Vec3(0f, 1f, 0f)
            fun valleyH(vx: Float, vz: Float): Float {
                return sin(vx * 0.025f) * cos(vz * 0.025f) * 4.5f + ((kotlin.math.hypot(vx, vz) - 160f).coerceAtLeast(0f)) * 0.07f
            }
            for (gx in 0 until vGrid) {
                val x0 = -vExt + (gx.toFloat() / vGrid) * (vExt * 2f)
                val x1 = -vExt + ((gx + 1).toFloat() / vGrid) * (vExt * 2f)
                val u0 = (gx.toFloat() / vGrid) * 32f
                val u1 = ((gx + 1).toFloat() / vGrid) * 32f
                for (gz in 0 until vGrid) {
                    val z0 = -vExt + (gz.toFloat() / vGrid) * (vExt * 2f)
                    val z1 = -vExt + ((gz + 1).toFloat() / vGrid) * (vExt * 2f)
                    val v0 = (gz.toFloat() / vGrid) * 32f
                    val v1 = ((gz + 1).toFloat() / vGrid) * 32f
                    val p00 = Vec3(x0, valleyH(x0, z0), z0)
                    val p10 = Vec3(x1, valleyH(x1, z0), z0)
                    val p11 = Vec3(x1, valleyH(x1, z1), z1)
                    val p01 = Vec3(x0, valleyH(x0, z1), z1)
                    pushTriUv(valF, p00, nUp, 0.92f, 0.96f, 0.92f, u0, v0, p10, nUp, 0.92f, 0.96f, 0.92f, u1, v0, p11, nUp, 0.92f, 0.96f, 0.92f, u1, v1)
                    pushTriUv(valF, p00, nUp, 0.92f, 0.96f, 0.92f, u0, v0, p11, nUp, 0.92f, 0.96f, 0.92f, u1, v1, p01, nUp, 0.92f, 0.96f, 0.92f, u0, v1)
                }
            }
            valleyFloorBuffer = toFloatBuffer(valF)
            valleyFloorVertexCount = valF.size / 11
        }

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
            val isBridge = !a.isLoop && when (zoneId) {
                "sakura_forest" -> (s in 120f..164f) || (s in 630f..676f)
                "sky_citadel" -> (s in 110f..158f) || (s in 360f..425f) || (s in 760f..820f)
                "mach_hypertunnel" -> (s in 120f..160f) || (s in 590f..645f)
                else -> (s in 100f..136f) || (s in 596f..628f)
            }
            val isTunnel = !a.isLoop && when (zoneId) {
                "sakura_forest" -> (s in 224f..262f) || (s in 818f..854f)
                "sky_citadel" -> (s in 220f..256f) || (s in 870f..912f)
                "mach_hypertunnel" -> (s in 280f..340f) || (s in 760f..824f)
                else -> (s in 186f..220f) || (s in 410f..442f)
            }

            val v0 = i * 0.35f
            val v1 = (i + 1) * 0.35f

            if (isBridge) {
                pushTriUv(bridgeFloats, la, a.up, 1f, 1f, 1f, 0f, v0, mb, b.up, 1f, 1f, 1f, 0.5f, v1, ma, a.up, 1f, 1f, 1f, 0.5f, v0)
                pushTriUv(bridgeFloats, la, a.up, 1f, 1f, 1f, 0f, v0, lb, b.up, 1f, 1f, 1f, 0f, v1, mb, b.up, 1f, 1f, 1f, 0.5f, v1)
                pushTriUv(bridgeFloats, ma, a.up, 1f, 1f, 1f, 0.5f, v0, rb, b.up, 1f, 1f, 1f, 1f, v1, ra, a.up, 1f, 1f, 1f, 1f, v0)
                pushTriUv(bridgeFloats, ma, a.up, 1f, 1f, 1f, 0.5f, v0, mb, b.up, 1f, 1f, 1f, 0.5f, v1, rb, b.up, 1f, 1f, 1f, 1f, v1)
                if (i % 3 == 0) {
                    val pr = if (isCitadel) 0.55f else if (isHyper) 0.12f else 1f
                    val pg = if (isCitadel) 0.92f else if (isHyper) 0.88f else 0.9f
                    val pb = if (isCitadel) 1.0f else if (isHyper) 1.0f else 0.8f
                    addCylinder(barkFloats, la + a.up * 0.65f, 0.16f, 0.18f, 1.3f, 12, pr, pg, pb)
                    addCylinder(barkFloats, ra + a.up * 0.65f, 0.16f, 0.18f, 1.3f, 12, pr, pg, pb)
                }
            } else {
                val tintR = if (a.isBoostPad) 1.25f else 1.0f
                val tintG = if (a.isBoostPad) 1.15f else 1.0f
                val tintB = if (a.isBoostPad) 0.45f else 1.0f

                val laOuter = a.pos - a.right * (a.halfWidth * 1.08f) - a.up * 0.28f
                val lbOuter = b.pos - b.right * (b.halfWidth * 1.08f) - b.up * 0.28f
                val raOuter = a.pos + a.right * (a.halfWidth * 1.08f) - a.up * 0.28f
                val rbOuter = b.pos + b.right * (b.halfWidth * 1.08f) - b.up * 0.28f

                val nLaOuter = (a.up * 0.65f - a.right * 0.76f).normalized()
                val nLbOuter = (b.up * 0.65f - b.right * 0.76f).normalized()
                val nRaOuter = (a.up * 0.65f + a.right * 0.76f).normalized()
                val nRbOuter = (b.up * 0.65f + b.right * 0.76f).normalized()
                val nLa = (a.up * 0.96f - a.right * 0.22f).normalized()
                val nLb = (b.up * 0.96f - b.right * 0.22f).normalized()
                val nRa = (a.up * 0.96f + a.right * 0.22f).normalized()
                val nRb = (b.up * 0.96f + b.right * 0.22f).normalized()

                pushTriUv(trackFloats, laOuter, nLaOuter, 0.86f, 0.92f, 0.86f, 0f, v0, lb, nLb, tintR, tintG, tintB, 0.1f, v1, la, nLa, tintR, tintG, tintB, 0.1f, v0)
                pushTriUv(trackFloats, laOuter, nLaOuter, 0.86f, 0.92f, 0.86f, 0f, v0, lbOuter, nLbOuter, 0.86f, 0.92f, 0.86f, 0f, v1, lb, nLb, tintR, tintG, tintB, 0.1f, v1)
                pushTriUv(trackFloats, la, nLa, tintR, tintG, tintB, 0.1f, v0, mb, b.up, tintR, tintG, tintB, 0.5f, v1, ma, a.up, tintR, tintG, tintB, 0.5f, v0)
                pushTriUv(trackFloats, la, nLa, tintR, tintG, tintB, 0.1f, v0, lb, nLb, tintR, tintG, tintB, 0.1f, v1, mb, b.up, tintR, tintG, tintB, 0.5f, v1)
                pushTriUv(trackFloats, ma, a.up, tintR, tintG, tintB, 0.5f, v0, rb, nRb, tintR, tintG, tintB, 0.9f, v1, ra, nRa, tintR, tintG, tintB, 0.9f, v0)
                pushTriUv(trackFloats, ma, a.up, tintR, tintG, tintB, 0.5f, v0, mb, b.up, tintR, tintG, tintB, 0.5f, v1, rb, nRb, tintR, tintG, tintB, 0.9f, v1)
                pushTriUv(trackFloats, ra, nRa, tintR, tintG, tintB, 0.9f, v0, rbOuter, nRbOuter, 0.86f, 0.92f, 0.86f, 1f, v1, raOuter, nRaOuter, 0.86f, 0.92f, 0.86f, 1f, v0)
                pushTriUv(trackFloats, ra, nRa, tintR, tintG, tintB, 0.9f, v0, rb, nRb, tintR, tintG, tintB, 0.9f, v1, rbOuter, nRbOuter, 0.86f, 0.92f, 0.86f, 1f, v1)

                if (a.isBoostPad) {
                    val beltHw = a.halfWidth * 0.42f
                    val beltHwB = b.halfWidth * 0.42f
                    val baL = a.pos - a.right * beltHw + a.up * 0.03f
                    val baR = a.pos + a.right * beltHw + a.up * 0.03f
                    val bbL = b.pos - b.right * beltHwB + b.up * 0.03f
                    val bbR = b.pos + b.right * beltHwB + b.up * 0.03f
                    val bv0 = a.s * 0.35f
                    val bv1 = b.s * 0.35f
                    pushTriUv(dashBeltFloats, baL, a.up, 1f, 1f, 1f, 0f, bv0, bbR, b.up, 1f, 1f, 1f, 1f, bv1, baR, a.up, 1f, 1f, 1f, 1f, bv0)
                    pushTriUv(dashBeltFloats, baL, a.up, 1f, 1f, 1f, 0f, bv0, bbL, b.up, 1f, 1f, 1f, 0f, bv1, bbR, b.up, 1f, 1f, 1f, 1f, bv1)

                    if (i % 3 == 0) {
                        val padHw = a.halfWidth * 0.54f
                        val padHwB = b.halfWidth * 0.54f
                        val paL = a.pos - a.right * padHw + a.up * 0.048f
                        val paR = a.pos + a.right * padHw + a.up * 0.048f
                        val pbL = b.pos - b.right * padHwB + b.up * 0.048f
                        val pbR = b.pos + b.right * padHwB + b.up * 0.048f
                        pushTriUv(dashPadFloats, paL, a.up, 1f, 1f, 1f, 0f, 0f, pbR, b.up, 1f, 1f, 1f, 1f, 1f, paR, a.up, 1f, 1f, 1f, 1f, 0f)
                        pushTriUv(dashPadFloats, paL, a.up, 1f, 1f, 1f, 0f, 0f, pbL, b.up, 1f, 1f, 1f, 0f, 1f, pbR, b.up, 1f, 1f, 1f, 1f, 1f)
                    }

                    if (i == 0 || !samples[i - 1].isBoostPad) {
                        val rc = a.pos + a.up * 2.3f
                        val rHalf = 2.35f
                        val r00 = rc - a.right * rHalf - a.up * rHalf
                        val r10 = rc + a.right * rHalf - a.up * rHalf
                        val r11 = rc + a.right * rHalf + a.up * rHalf
                        val r01 = rc - a.right * rHalf + a.up * rHalf
                        val nF = a.forward
                        val nB = a.forward * -1f
                        pushTriUv(dashRingFloats, r00, nF, 1f, 1f, 1f, 0f, 1f, r10, nF, 1f, 1f, 1f, 1f, 1f, r11, nF, 1f, 1f, 1f, 1f, 0f)
                        pushTriUv(dashRingFloats, r00, nF, 1f, 1f, 1f, 0f, 1f, r11, nF, 1f, 1f, 1f, 1f, 0f, r01, nF, 1f, 1f, 1f, 0f, 0f)
                        pushTriUv(dashRingFloats, r00, nB, 1f, 1f, 1f, 0f, 1f, r11, nB, 1f, 1f, 1f, 1f, 0f, r10, nB, 1f, 1f, 1f, 1f, 1f)
                        pushTriUv(dashRingFloats, r00, nB, 1f, 1f, 1f, 0f, 1f, r01, nB, 1f, 1f, 1f, 0f, 0f, r11, nB, 1f, 1f, 1f, 1f, 0f)
                    }
                }

                if (!a.isLoop && !b.isLoop && !isCitadel) {
                    val dropMid = if (isForest) 4.6f else 4.2f
                    val flareMid = if (isForest) 7.4f else 3.2f
                    val dropBot = if (isForest) 14.5f else 12.2f
                    val flareBot = if (isForest) 22.0f else 8.4f

                    val laM = laOuter - Vec3(0f, dropMid, 0f) - a.right * flareMid
                    val lbM = lbOuter - Vec3(0f, dropMid, 0f) - b.right * flareMid
                    val raM = raOuter - Vec3(0f, dropMid, 0f) + a.right * flareMid
                    val rbM = rbOuter - Vec3(0f, dropMid, 0f) + b.right * flareMid

                    val laB = laOuter - Vec3(0f, dropBot, 0f) - a.right * flareBot
                    val lbB = lbOuter - Vec3(0f, dropBot, 0f) - b.right * flareBot
                    val raB = raOuter - Vec3(0f, dropBot, 0f) + a.right * flareBot
                    val rbB = rbOuter - Vec3(0f, dropBot, 0f) + b.right * flareBot

                    val leftMidN = (a.right * -0.78f + Vec3(0f, 0.62f, 0f)).normalized()
                    val leftMidNB = (b.right * -0.78f + Vec3(0f, 0.62f, 0f)).normalized()
                    val leftBotN = (a.right * -0.88f + Vec3(0f, 0.47f, 0f)).normalized()
                    val leftBotNB = (b.right * -0.88f + Vec3(0f, 0.47f, 0f)).normalized()

                    val rightMidN = (a.right * 0.78f + Vec3(0f, 0.62f, 0f)).normalized()
                    val rightMidNB = (b.right * 0.78f + Vec3(0f, 0.62f, 0f)).normalized()
                    val rightBotN = (a.right * 0.88f + Vec3(0f, 0.47f, 0f)).normalized()
                    val rightBotNB = (b.right * 0.88f + Vec3(0f, 0.47f, 0f)).normalized()

                    val topTint = if (isForest) 0.86f else if (isHyper) 0.96f else 0.95f
                    pushTriUv(wallFloats, laOuter, nLaOuter, topTint, 1f, topTint, v0, 0f, lbM, leftMidNB, 0.92f, 0.88f, 0.82f, v1, 0.45f, laM, leftMidN, 0.92f, 0.88f, 0.82f, v0, 0.45f)
                    pushTriUv(wallFloats, laOuter, nLaOuter, topTint, 1f, topTint, v0, 0f, lbOuter, nLbOuter, topTint, 1f, topTint, v1, 0f, lbM, leftMidNB, 0.92f, 0.88f, 0.82f, v1, 0.45f)
                    pushTriUv(wallFloats, laM, leftMidN, 0.92f, 0.88f, 0.82f, v0, 0.45f, lbB, leftBotNB, 0.72f, 0.68f, 0.62f, v1, 1f, laB, leftBotN, 0.72f, 0.68f, 0.62f, v0, 1f)
                    pushTriUv(wallFloats, laM, leftMidN, 0.92f, 0.88f, 0.82f, v0, 0.45f, lbM, leftMidNB, 0.92f, 0.88f, 0.82f, v1, 0.45f, lbB, leftBotNB, 0.72f, 0.68f, 0.62f, v1, 1f)

                    pushTriUv(wallFloats, raOuter, nRaOuter, topTint, 1f, topTint, v0, 0f, raM, rightMidN, 0.92f, 0.88f, 0.82f, v0, 0.45f, rbM, rightMidNB, 0.92f, 0.88f, 0.82f, v1, 0.45f)
                    pushTriUv(wallFloats, raOuter, nRaOuter, topTint, 1f, topTint, v0, 0f, rbM, rightMidNB, 0.92f, 0.88f, 0.82f, v1, 0.45f, rbOuter, nRbOuter, topTint, 1f, topTint, v1, 0f)
                    pushTriUv(wallFloats, raM, rightMidN, 0.92f, 0.88f, 0.82f, v0, 0.45f, raB, rightBotN, 0.72f, 0.68f, 0.62f, v0, 1f, rbB, rightBotNB, 0.72f, 0.68f, 0.62f, v1, 1f)
                    pushTriUv(wallFloats, raM, rightMidN, 0.92f, 0.88f, 0.82f, v0, 0.45f, rbB, rightBotNB, 0.72f, 0.68f, 0.62f, v1, 1f, rbM, rightMidNB, 0.92f, 0.88f, 0.82f, v1, 0.45f)
                }
            }

            // Signature Tunnel / Gate Structures per Biome
            if (isTunnel && ((isForest && i % 16 == 0) || (!isForest && i % 4 == 0))) {
                val archH = 6.2f
                when (zoneId) {
                    "sakura_forest" -> {
                        addCylinder(propFloats, la - a.right * 1.4f + a.up * (archH * 0.5f), 0.30f, 0.36f, archH, 12, 0.78f, 0.14f, 0.12f)
                        addCylinder(propFloats, ra + a.right * 1.4f + a.up * (archH * 0.5f), 0.30f, 0.36f, archH, 12, 0.78f, 0.14f, 0.12f)
                        addHorizontalBeam(propFloats, a.pos + a.up * archH, a.right, a.up, (a.halfWidth + 1.4f) * 2.4f, 0.34f, 0.14f, 0.14f, 0.18f)
                        addHorizontalBeam(propFloats, a.pos + a.up * (archH - 1.1f), a.right, a.up, (a.halfWidth + 1.4f) * 2.1f, 0.24f, 0.78f, 0.14f, 0.12f)
                        // Grounded stone lanterns at Torii gate entrance
                        for (sideSign in listOf(-1f, 1f)) {
                            val stPos = a.pos + a.right * (sideSign * (a.halfWidth + 1.9f)) - Vec3(0f, 0.25f, 0f)
                            addCylinder(wallFloats, stPos + Vec3(0f, 0.9f, 0f), 0.22f, 0.32f, 1.8f, 10, 0.82f, 0.84f, 0.80f)
                            val lanternMid = stPos + Vec3(0f, 2.02f, 0f)
                            addCylinder(lanternFloats, lanternMid, 0.28f, 0.28f, 0.45f, 8, 1.0f, 0.92f, 0.65f)
                            lanternGlowPositions.add(LanternGlowPos(a.s, lanternMid))
                            addCylinder(wallFloats, stPos + Vec3(0f, 2.45f, 0f), 0.08f, 0.62f, 0.52f, 8, 0.75f, 0.78f, 0.74f)
                        }
                    }
                    "sky_citadel" -> {
                        addCylinder(propFloats, la + a.up * (archH * 0.5f), 0.36f, 0.48f, archH, 12, 0.96f, 0.97f, 1.0f)
                        addCylinder(propFloats, ra + a.up * (archH * 0.5f), 0.36f, 0.48f, archH, 12, 0.96f, 0.97f, 1.0f)
                        addHorizontalBeam(propFloats, a.pos + a.up * archH, a.right, a.up, a.halfWidth * 2.35f, 0.32f, 0.98f, 0.84f, 0.26f)
                        addHorizontalBeam(propFloats, a.pos + a.up * (archH - 0.85f), a.right, a.up, a.halfWidth * 2.1f, 0.22f, 0.12f, 0.92f, 1.0f)
                    }
                    "mach_hypertunnel" -> {
                        addCylinder(propFloats, la + a.up * (archH * 0.5f), 0.28f, 0.34f, archH, 10, 0.10f, 0.92f, 1.0f)
                        addCylinder(propFloats, ra + a.up * (archH * 0.5f), 0.28f, 0.34f, archH, 10, 0.10f, 0.92f, 1.0f)
                        addHorizontalBeam(propFloats, a.pos + a.up * archH, a.right, a.up, a.halfWidth * 2.2f, 0.30f, 1.0f, 0.24f, 0.65f)
                    }
                    else -> {
                        addCylinder(wallFloats, la + a.up * (archH * 0.4f), 0.55f, 0.68f, archH * 0.8f, 14, 0.82f, 0.78f, 0.72f)
                        addCylinder(wallFloats, ra + a.up * (archH * 0.4f), 0.55f, 0.68f, archH * 0.8f, 14, 0.82f, 0.78f, 0.72f)
                        addSmoothSphere(canopyFloats, a.pos + a.up * (archH * 0.85f), a.halfWidth + 0.6f, 0.95f, 1.2f, 0.85f, 0.95f, 0.85f)
                    }
                }
            }

            // Distinct Roadside Props per Biome
            if (!a.isLoop && !isBridge && !isTunnel) {
                if (isForest && i % 2 == 0) {
                    // Dense 3D crossed grass tufts along meadow shoulders (never in center dirt footpath!)
                    for (side in listOf(-1f, 1f)) {
                        val latOff = side * (a.halfWidth * 0.74f + ((i * 7 + (if (side > 0) 3 else 1)) % 5) * 0.65f)
                        val gBase = a.pos + a.right * latOff - a.up * 0.05f
                        if (minDistToTrack(gBase.x, gBase.z) < 5.0f) continue
                        val w = 0.58f + ((i % 3) * 0.14f)
                        val h = 0.78f + ((i % 4) * 0.14f)
                        val nUp = a.up
                        val gR = a.right * w
                        val gF = a.forward * w
                        val gH = a.up * h
                        val p00 = gBase - gR
                        val p10 = gBase + gR
                        val p11 = gBase + gR + gH
                        val p01 = gBase - gR + gH
                        pushTriUv(grassTuftFloats, p00, nUp, 1f, 1f, 1f, 0f, 1f, p10, nUp, 1f, 1f, 1f, 1f, 1f, p11, nUp, 1f, 1f, 1f, 1f, 0f)
                        pushTriUv(grassTuftFloats, p00, nUp, 1f, 1f, 1f, 0f, 1f, p11, nUp, 1f, 1f, 1f, 1f, 0f, p01, nUp, 1f, 1f, 1f, 0f, 0f)
                        val q00 = gBase - gF
                        val q10 = gBase + gF
                        val q11 = gBase + gF + gH
                        val q01 = gBase - gF + gH
                        pushTriUv(grassTuftFloats, q00, nUp, 1f, 1f, 1f, 0f, 1f, q10, nUp, 1f, 1f, 1f, 1f, 1f, q11, nUp, 1f, 1f, 1f, 1f, 0f)
                        pushTriUv(grassTuftFloats, q00, nUp, 1f, 1f, 1f, 0f, 1f, q11, nUp, 1f, 1f, 1f, 1f, 0f, q01, nUp, 1f, 1f, 1f, 0f, 0f)
                    }
                }
                when {
                    isForest && i % 9 == 2 -> {
                        val sideSign = if ((i / 9) % 2 == 0) 1f else -1f
                        val distOff = a.halfWidth + 2.8f + (i % 4) * 1.4f
                        val edgeOff = a.halfWidth * 1.08f
                        val beyond = (distOff - edgeOff).coerceAtLeast(0f)
                        val slopeDrop = if (beyond <= 7.4f) 0.28f + (beyond / 7.4f) * 4.6f else 4.88f + ((beyond - 7.4f) / 14.6f) * 9.9f
                        val base = a.pos + a.right * (sideSign * distOff) - Vec3(0f, slopeDrop + 0.55f, 0f)
                        if (base.y > -7.5f && minDistToTrack(base.x, base.z) >= a.halfWidth + 2.4f) {
                            val sTree = sakuraPineGlb
                            if (sTree != null && i % 18 != 2) {
                                val mat = FloatArray(16)
                                Matrix.setIdentityM(mat, 0)
                                Matrix.translateM(mat, 0, base.x, base.y, base.z)
                                Matrix.rotateM(mat, 0, (i * 47f) % 360f, 0f, 1f, 0f)
                                val sc = 0.85f + (i % 4) * 0.10f
                                Matrix.scaleM(mat, 0, sc, sc, sc)
                                val (tr, tg, tb) = if (i % 5 == 0) Triple(0.88f, 0.65f, 1.0f) else Triple(1.0f, 0.76f, 0.90f)
                                zoneGlbInstances.add(GlbInstance(a.s, sTree, mat, tr, tg, tb, cullHalfSpan = 12f, specPow = 16f, specStr = 0.12f, rimStr = 0.28f, envStr = 0.06f))
                            } else {
                                // Sculpted multi-puff cherry blossom canopy
                                addCylinder(barkFloats, base + Vec3(0f, 3.8f, 0f), 0.36f, 0.64f, 7.6f, 12, 0.60f, 0.42f, 0.28f)
                                val cr = if (i % 3 == 0) 0.96f else 1.0f
                                val cg = if (i % 3 == 0) 0.68f else 0.76f
                                val cb = if (i % 3 == 0) 0.98f else 0.90f
                                addSmoothSphere(canopyFloats, base + Vec3(0f, 8.6f, 0f), 3.1f, 2.2f, 3.1f, cr, cg, cb)
                                addSmoothSphere(canopyFloats, base + Vec3(-1.8f, 7.6f, 1.0f), 2.1f, 1.5f, 2.1f, cr, cg, cb)
                                addSmoothSphere(canopyFloats, base + Vec3(1.9f, 7.8f, -0.9f), 2.2f, 1.6f, 2.2f, cr, cg, cb)
                            }
                        }
                    }
                    isCitadel && i % 9 == 2 -> {
                        val sideSign = if ((i / 9) % 2 == 0) 1f else -1f
                        val base = a.pos + a.right * (sideSign * (a.halfWidth + 3.2f))
                        addCylinder(propFloats, base + Vec3(0f, 2.8f, 0f), 0.55f, 0.72f, 5.6f, 12, 0.96f, 0.97f, 1.0f)
                        addSmoothSphere(propFloats, base + Vec3(0f, 6.4f, 0f), 0.85f, 1.95f, 0.85f, 0.15f, 0.92f, 1.0f)
                        addSmoothSphere(propFloats, base + Vec3(0f, 5.8f, 0f), 1.25f, 0.32f, 1.25f, 0.98f, 0.84f, 0.24f)
                    }
                    isHyper && i % 10 == 3 -> {
                        val sideSign = if ((i / 10) % 2 == 0) 1f else -1f
                        val base = a.pos + a.right * (sideSign * (a.halfWidth + 2.8f))
                        addCylinder(canopyFloats, base + Vec3(0f, 2.4f, 0f), 0.42f, 0.48f, 4.8f, 10, 0.42f, 0.88f, 0.40f)
                        addCylinder(canopyFloats, base + Vec3(0.7f, 2.9f, 0f), 0.26f, 0.28f, 1.8f, 8, 0.42f, 0.88f, 0.40f)
                        addSmoothSphere(propFloats, base + Vec3(0f, 5.1f, 0f), 0.45f, 0.45f, 0.45f, 0.1f, 0.95f, 1.0f)
                    }
                    !isForest && !isCitadel && !isHyper && i % 12 == 5 -> {
                        val sideSign = if ((i / 12) % 2 == 0) 1f else -1f
                        val base = a.pos + a.right * (sideSign * (a.halfWidth + 2.4f))
                        val mat = FloatArray(16)
                        Matrix.setIdentityM(mat, 0)
                        Matrix.translateM(mat, 0, base.x, base.y - 0.2f, base.z)
                        Matrix.rotateM(mat, 0, (i * 37f) % 360f, 0f, 1f, 0f)
                        palmTreeInstances.add(PalmInstance(a.s, mat))
                    }
                }
                if (i % 14 == 2 && !isForest) {
                    val sideSign = if ((i / 14) % 2 == 0) -1f else 1f
                    val fBase = a.pos + a.right * (sideSign * (a.halfWidth + 1.1f))
                    when (zoneId) {
                        "sky_citadel" -> {
                            addCylinder(propFloats, fBase + Vec3(0f, 1.1f, 0f), 0.14f, 0.22f, 2.2f, 8, 0.98f, 0.85f, 0.25f)
                            addSmoothSphere(propFloats, fBase + Vec3(0f, 2.5f, 0f), 0.36f, 0.55f, 0.36f, 0.22f, 0.94f, 1.0f)
                        }
                        "mach_hypertunnel" -> {
                            addCylinder(propFloats, fBase + Vec3(0f, 1.4f, 0f), 0.12f, 0.16f, 2.8f, 8, 0.18f, 0.22f, 0.30f)
                            addSmoothSphere(propFloats, fBase + Vec3(0f, 2.95f, 0f), 0.32f, 0.32f, 0.32f, 1.0f, 0.22f, 0.72f)
                        }
                        else -> {
                            addCylinder(barkFloats, fBase + Vec3(0f, 1.5f, 0f), 0.10f, 0.14f, 3.0f, 10, 0.5f, 0.9f, 0.4f)
                            addSmoothSphere(propFloats, fBase + Vec3(0f, 3.15f, 0f), 0.72f, 0.72f, 0.32f, 1.0f, 0.84f, 0.12f)
                            addSmoothSphere(propFloats, fBase + Vec3(0f, 3.15f, 0f), 0.32f, 0.32f, 0.38f, 0.35f, 0.16f, 0.05f)
                        }
                    }
                }
            }

            // Biome Cliffs / Floating Sky Islands / Sandstone Mesas (strict clearance from track!)
            if (i % 24 == 8) {
                val sideSign = if ((i / 24) % 2 == 0) -1f else 1f
                if (isCitadel) {
                    val center = a.pos + a.right * (sideSign * (a.halfWidth + 21f)) + Vec3(0f, 3f, 0f)
                    addSmoothSphere(hillFloats, center, 11.5f, 2.2f, 11.5f, 0.96f, 0.98f, 1.0f)
                    addCylinder(propFloats, center + Vec3(0f, 4.5f, 0f), 0.9f, 1.3f, 7.0f, 12, 0.98f, 0.86f, 0.28f)
                } else {
                    val center = a.pos + a.right * (sideSign * (a.halfWidth + 24f)) + Vec3(0f, -14f, 0f)
                    if (minDistToTrack(center.x, center.z) >= 24.0f) {
                        addSculptedHill(
                            hillFloats, center, 13.5f, 27f,
                            0.75f, 0.68f, 0.58f,
                            1.0f, 1.0f, 1.0f
                        )
                        if (!isHyper) {
                            val wfCenter = center + Vec3(0f, 12f, 0f) - a.right * (sideSign * 5.8f)
                            addCylinder(wfFloats, wfCenter, 1.5f, 2.2f, 22f, 12, 0.9f, 0.98f, 1.0f)
                            addSmoothSphere(propFloats, wfCenter - Vec3(0f, 10.5f, 0f), 2.8f, 0.95f, 2.8f, 0.88f, 0.97f, 1.0f)
                        }
                    }
                }
            }

            // Sunlit Fluffy Clouds
            if (i % 26 == 3) {
                val sideSign = if (i % 2 == 0) 1f else -1f
                val cPos = a.pos + a.right * (sideSign * 30f) + Vec3(0f, 26f, 0f)
                addSmoothSphere(propFloats, cPos, 6.6f, 2.4f, 4.6f, 1f, 1f, 1f)
                addSmoothSphere(propFloats, cPos + Vec3(4.5f, -0.4f, 0.5f), 4.4f, 1.9f, 3.6f, 0.96f, 0.98f, 1f)
            }

            // Virtua Sonic GLB Environment Props (Mossy Arches, Fences, Distant Rocks, Broken Ruins)
            if (!a.isLoop && !isBridge && !isTunnel && !a.isGap) {
                if (i % 56 == 22 && (pillarGlb != null || archMossGlb != null)) {
                    val span = a.halfWidth + 0.8f
                    val archBasis = buildBasisMatrix(a.pos, a.forward, a.up)
                    pillarGlb?.let { pModel ->
                        for (sideSign in listOf(-1f, 1f)) {
                            val local = FloatArray(16)
                            Matrix.setIdentityM(local, 0)
                            Matrix.translateM(local, 0, sideSign * span, 0f, 0f)
                            Matrix.scaleM(local, 0, 1.4f, 1.15f, 1.4f)
                            val world = FloatArray(16)
                            Matrix.multiplyMM(world, 0, archBasis, 0, local, 0)
                            zoneGlbInstances.add(GlbInstance(a.s, pModel, world, specPow = 32f, specStr = 0.35f, rimStr = 0.28f, envStr = 0.22f))
                        }
                    }
                    archMossGlb?.let { archModel ->
                        val local = FloatArray(16)
                        Matrix.setIdentityM(local, 0)
                        Matrix.translateM(local, 0, 0f, 6.4f, 0f)
                        Matrix.scaleM(local, 0, (span * 2.15f) / 4.2f, 1.2f, 1.4f)
                        val world = FloatArray(16)
                        Matrix.multiplyMM(world, 0, archBasis, 0, local, 0)
                        zoneGlbInstances.add(GlbInstance(a.s, archModel, world, specPow = 28f, specStr = 0.30f, rimStr = 0.26f, envStr = 0.18f))
                    }
                }

                if (i % 10 == 4) {
                    fenceGlb?.let { fModel ->
                        val side = if (i % 20 == 4) -1f else 1f
                        val fPos = a.pos + a.right * (side * (a.halfWidth - 0.15f))
                        val fBasis = buildBasisMatrix(fPos, a.forward, a.up)
                        Matrix.scaleM(fBasis, 0, 1.0f, 1.0f, 1.4f)
                        zoneGlbInstances.add(GlbInstance(a.s, fModel, fBasis, specPow = 20f, specStr = 0.22f, rimStr = 0.22f, envStr = 0.10f))
                        if (isForest) {
                            val lPos = fPos + a.up * 1.62f
                            addCylinder(lanternFloats, lPos, 0.22f, 0.18f, 0.40f, 8, 1.0f, 0.94f, 0.72f)
                            lanternGlowPositions.add(LanternGlowPos(a.s, lPos))
                        }
                    }
                }

                if (isForest && i % 16 == 8) {
                    sakuraPineGlb?.let { sTree ->
                        val side = if ((i / 16) % 2 == 0) -1f else 1f
                        val distOff2 = a.halfWidth + 9.5f + (i % 3) * 2.0f
                        val edgeOff = a.halfWidth * 1.08f
                        val beyond = (distOff2 - edgeOff).coerceAtLeast(0f)
                        val slopeDrop = if (beyond <= 7.4f) 0.28f + (beyond / 7.4f) * 4.6f else 4.88f + ((beyond - 7.4f) / 14.6f) * 9.9f
                        val tPos = a.pos + a.right * (side * distOff2) - Vec3(0f, slopeDrop + 0.65f, 0f)
                        if (tPos.y > -7.5f && minDistToTrack(tPos.x, tPos.z) >= a.halfWidth + 8.0f) {
                            val mat = FloatArray(16)
                            Matrix.setIdentityM(mat, 0)
                            Matrix.translateM(mat, 0, tPos.x, tPos.y, tPos.z)
                            Matrix.rotateM(mat, 0, (i * 41f) % 360f, 0f, 1f, 0f)
                            val sc = 0.95f + (i % 3) * 0.10f
                            Matrix.scaleM(mat, 0, sc, sc, sc)
                            zoneGlbInstances.add(GlbInstance(a.s, sTree, mat, 1.0f, 0.74f, 0.89f, cullHalfSpan = 14f, specPow = 16f, specStr = 0.12f, rimStr = 0.28f, envStr = 0.06f))
                        }
                    }
                }

                if (i % 18 == 6 && rockGlb != null) {
                    val rModel = rockGlb!!
                    val sides = if (isForest) listOf(-1f, 1f) else listOf(if (i % 36 == 6) 1f else -1f)
                    for (side in sides) {
                        val cliffDist = if (isForest) a.halfWidth + 34f + ((i * 7) % 10) else a.halfWidth + 8.5f + (i % 4)
                        val rkPos = a.pos + a.right * (side * cliffDist) - Vec3(0f, if (isForest) 6.5f else 1.4f, 0f)
                        if (isForest && minDistToTrack(rkPos.x, rkPos.z) < 30.0f) continue
                        val mat = FloatArray(16)
                        Matrix.setIdentityM(mat, 0)
                        Matrix.translateM(mat, 0, rkPos.x, rkPos.y, rkPos.z)
                        Matrix.rotateM(mat, 0, (i * 63f + side * 40f) % 360f, 0f, 1f, 0f)
                        val sc = if (isForest) 2.1f + (i % 3) * 0.45f else 0.95f + (i % 3) * 0.25f
                        Matrix.scaleM(mat, 0, sc * 1.15f, sc * 1.35f, sc * 1.15f)
                        val (rr, rg, rb) = when {
                            isForest -> Triple(0.82f, 0.88f, 0.78f)
                            isHyper -> Triple(1.0f, 0.68f, 0.42f)
                            isCitadel -> Triple(0.95f, 1.0f, 1.0f)
                            else -> Triple(1.0f, 1.0f, 1.0f)
                        }
                        zoneGlbInstances.add(GlbInstance(a.s, rModel, mat, rr, rg, rb, cullHalfSpan = if (isForest) 28f else 8f, specPow = 22f, specStr = 0.20f, rimStr = 0.22f, envStr = 0.12f))
                    }
                } else if (i % 34 == 11 && pillarBrokenGlb != null) {
                    val pbModel = pillarBrokenGlb!!
                    val side = if (i % 68 == 11) -1f else 1f
                    val pbPos = a.pos + a.right * (side * (a.halfWidth + 4.8f)) - Vec3(0f, 0.4f, 0f)
                    if (minDistToTrack(pbPos.x, pbPos.z) >= a.halfWidth + 3.0f) {
                        val mat = FloatArray(16)
                        Matrix.setIdentityM(mat, 0)
                        Matrix.translateM(mat, 0, pbPos.x, pbPos.y, pbPos.z)
                        Matrix.rotateM(mat, 0, (i * 34f) % 360f, 0f, 1f, 0f)
                        zoneGlbInstances.add(GlbInstance(a.s, pbModel, mat, specPow = 28f, specStr = 0.28f, rimStr = 0.24f, envStr = 0.16f))
                    }
                }
            }
        }

        fun sampleAtS(sVal: Float): com.example.game.model.TrackSample {
            val idx = (sVal / zone.stepMeters).toInt().coerceIn(0, samples.lastIndex)
            return samples[idx]
        }

        // 360° Helix Loop GLB Shell (loop_pHelix1_639.glb)
        val lr = zone.loopRange
        if (lr != null && loopHelixGlb != null) {
            val entrySample = sampleAtS(lr.sStart)
            val loopPos = entrySample.pos + entrySample.right * (lr.corkscrew * 0.5f)
            val loopMat = buildBasisMatrix(loopPos, entrySample.forward, entrySample.up)
            val targetDia = lr.radius * 2.18f
            Matrix.scaleM(loopMat, 0, targetDia, targetDia, targetDia)
            val (lrColR, lrColG, lrColB) = when {
                isForest -> Triple(0.74f, 0.91f, 0.72f)
                isCitadel -> Triple(0.75f, 0.94f, 1.0f)
                isHyper -> Triple(0.65f, 0.74f, 1.0f)
                else -> Triple(0.85f, 1.0f, 0.88f)
            }
            zoneGlbInstances.add(
                GlbInstance(
                    trackS = (lr.sStart + lr.sEnd) * 0.5f,
                    model = loopHelixGlb!!,
                    matrix = loopMat,
                    r = lrColR,
                    g = lrColG,
                    b = lrColB,
                    cullHalfSpan = 90f,
                    specPow = 34f,
                    specStr = 0.38f,
                    rimStr = 0.28f,
                    envStr = 0.22f
                )
            )
        }

        // Smooth Curved Wooden Launch Ramps (flush wedge decks following track spline)
        for (ramp in zone.ramps) {
            val segs = 10
            for (k in 0 until segs) {
                val f0 = k.toFloat() / segs
                val f1 = (k + 1).toFloat() / segs
                val s0 = ramp.sStart + (ramp.sEnd - ramp.sStart) * f0
                val s1 = ramp.sStart + (ramp.sEnd - ramp.sStart) * f1
                val sm0 = sampleAtS(s0)
                val sm1 = sampleAtS(s1)
                val lift0 = Math.pow(f0.toDouble(), 1.35).toFloat() * ramp.height
                val lift1 = Math.pow(f1.toDouble(), 1.35).toFloat() * ramp.height
                val c0 = sm0.pos + sm0.right * ramp.lateralOffset
                val c1 = sm1.pos + sm1.right * ramp.lateralOffset
                val tl0 = c0 - sm0.right * ramp.halfWidth + sm0.up * lift0
                val tr0 = c0 + sm0.right * ramp.halfWidth + sm0.up * lift0
                val tl1 = c1 - sm1.right * ramp.halfWidth + sm1.up * lift1
                val tr1 = c1 + sm1.right * ramp.halfWidth + sm1.up * lift1
                val bl0 = c0 - sm0.right * ramp.halfWidth - sm0.up * 0.05f
                val br0 = c0 + sm0.right * ramp.halfWidth - sm0.up * 0.05f
                val bl1 = c1 - sm1.right * ramp.halfWidth - sm1.up * 0.05f
                val br1 = c1 + sm1.right * ramp.halfWidth - sm1.up * 0.05f
                val v0 = f0 * 2.5f
                val v1 = f1 * 2.5f
                pushTriUv(rampFloats, tl0, sm0.up, 1f, 1f, 1f, 0f, v0, tr1, sm1.up, 1f, 1f, 1f, 1f, v1, tr0, sm0.up, 1f, 1f, 1f, 1f, v0)
                pushTriUv(rampFloats, tl0, sm0.up, 1f, 1f, 1f, 0f, v0, tl1, sm1.up, 1f, 1f, 1f, 0f, v1, tr1, sm1.up, 1f, 1f, 1f, 1f, v1)
                val nL = sm0.right * -1f
                val nR = sm0.right
                pushTriUv(wallFloats, bl0, nL, 0.78f, 0.74f, 0.68f, v0, 1f, tl1, nL, 0.88f, 0.84f, 0.78f, v1, 0f, tl0, nL, 0.88f, 0.84f, 0.78f, v0, 0f)
                pushTriUv(wallFloats, bl0, nL, 0.78f, 0.74f, 0.68f, v0, 1f, bl1, nL, 0.78f, 0.74f, 0.68f, v1, 1f, tl1, nL, 0.88f, 0.84f, 0.78f, v1, 0f)
                pushTriUv(wallFloats, br0, nR, 0.78f, 0.74f, 0.68f, v0, 1f, tr0, nR, 0.88f, 0.84f, 0.78f, v0, 0f, tr1, nR, 0.88f, 0.84f, 0.78f, v1, 0f)
                pushTriUv(wallFloats, br0, nR, 0.78f, 0.74f, 0.68f, v0, 1f, tr1, nR, 0.88f, 0.84f, 0.78f, v1, 0f, br1, nR, 0.78f, 0.74f, 0.68f, v1, 1f)
            }
        }

        // Sleek Metallic Cyan Grind Rails + Support Struts (Zero giant cyan slab walls!)
        val railStep = 2.5f
        for (rail in zone.rails) {
            var rs = rail.sStart
            var segCount = 0
            while (rs < rail.sEnd) {
                val sA = sampleAtS(rs)
                val sB = sampleAtS((rs + railStep).coerceAtMost(rail.sEnd))
                val pA = sA.pos + sA.right * rail.lateralOffset + sA.up * rail.lift
                val pB = sB.pos + sB.right * rail.lateralOffset + sB.up * rail.lift
                val mid = (pA + pB) * 0.5f
                val segVec = pB - pA
                val segLen = segVec.length().coerceAtLeast(0.4f)
                val segFwd = segVec.normalized()
                addHorizontalBeam(grindRailFloats, mid, segFwd, sA.up, segLen * 1.06f, 0.13f, 0.30f, 0.94f, 1.0f)
                if (segCount % 3 == 0) {
                    addCylinder(propFloats, sA.pos + sA.right * rail.lateralOffset + sA.up * (rail.lift * 0.5f), 0.08f, 0.11f, rail.lift, 8, 0.24f, 0.28f, 0.36f)
                }
                if (segCount == 0) {
                    addSmoothSphere(grindRailFloats, pA, 0.16f, 0.16f, 0.16f, 0.30f, 0.94f, 1.0f)
                }
                segCount++
                rs += railStep
            }
        }

        // Rolling Sculpted Horizon Hills / Floating Citadel Islands
        val endPos = samples.last().pos
        val midPos = samples[samples.size / 2].pos
        val horizonOffsets = listOf(
            Vec3(-165f, -16f, -185f), Vec3(175f, -14f, -155f),
            Vec3(-195f, -18f, 65f), Vec3(190f, -12f, 95f)
        )
        for (hOff in horizonOffsets) {
            if (isCitadel) {
                addSmoothSphere(hillFloats, midPos + hOff + Vec3(0f, 24f, 0f), 32f, 6f, 32f, 0.96f, 0.98f, 1f)
                addSmoothSphere(hillFloats, endPos + hOff + Vec3(0f, 24f, 0f), 28f, 5f, 28f, 0.96f, 0.98f, 1f)
            } else {
                addSculptedHill(hillFloats, midPos + hOff, 58f, 70f, 0.75f, 0.70f, 0.62f, 1f, 1f, 1f)
                addSculptedHill(hillFloats, endPos + hOff, 50f, 60f, 0.75f, 0.70f, 0.62f, 1f, 1f, 1f)
            }
        }

        zoneGlbInstances.sortBy { System.identityHashCode(it.model) }

        trackBuffer = toFloatBuffer(trackFloats); trackVertexCount = trackFloats.size / 11
        bridgeBuffer = toFloatBuffer(bridgeFloats); bridgeVertexCount = bridgeFloats.size / 11
        rampBuffer = toFloatBuffer(rampFloats); rampVertexCount = rampFloats.size / 11
        railBuffer = toFloatBuffer(wallFloats); railVertexCount = wallFloats.size / 11
        grindRailBuffer = toFloatBuffer(grindRailFloats); grindRailVertexCount = grindRailFloats.size / 11
        dashPadBuffer = toFloatBuffer(dashPadFloats); dashPadVertexCount = dashPadFloats.size / 11
        dashBeltBuffer = toFloatBuffer(dashBeltFloats); dashBeltVertexCount = dashBeltFloats.size / 11
        dashRingBuffer = toFloatBuffer(dashRingFloats); dashRingVertexCount = dashRingFloats.size / 11
        barkBuffer = toFloatBuffer(barkFloats); barkVertexCount = barkFloats.size / 11
        canopyBuffer = toFloatBuffer(canopyFloats); canopyVertexCount = canopyFloats.size / 11
        waterfallBuffer = toFloatBuffer(wfFloats); waterfallVertexCount = wfFloats.size / 11
        hillBuffer = toFloatBuffer(hillFloats); hillVertexCount = hillFloats.size / 11
        propBuffer = toFloatBuffer(propFloats); propVertexCount = propFloats.size / 11
        grassTuftBuffer = toFloatBuffer(grassTuftFloats); grassTuftVertexCount = grassTuftFloats.size / 11
        valleyTreeBuffer = toFloatBuffer(valleyTreeFloats); valleyTreeVertexCount = valleyTreeFloats.size / 11
        canyonCliffBuffer = toFloatBuffer(canyonCliffFloats); canyonCliffVertexCount = canyonCliffFloats.size / 11
        lanternBuffer = toFloatBuffer(lanternFloats); lanternVertexCount = lanternFloats.size / 11
    }

    private fun addHorizontalBeam(
        out: MutableList<Float>,
        center: Vec3,
        right: Vec3,
        up: Vec3,
        length: Float,
        radius: Float,
        r: Float,
        g: Float,
        b: Float
    ) {
        val segs = 10
        val half = length * 0.5f
        val fwd = Vec3(right.y * up.z - right.z * up.y, right.z * up.x - right.x * up.z, right.x * up.y - right.y * up.x).normalized()
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
            val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
            val n0 = (up * cos(a0) + fwd * sin(a0)).normalized()
            val n1 = (up * cos(a1) + fwd * sin(a1)).normalized()
            val l0 = center - right * half + n0 * radius
            val l1 = center - right * half + n1 * radius
            val r0 = center + right * half + n0 * radius
            val r1 = center + right * half + n1 * radius
            pushTriUv(out, l0, n0, r, g, b, 0f, 0f, r0, n0, r, g, b, 1f, 0f, r1, n1, r, g, b, 1f, 1f)
            pushTriUv(out, l0, n0, r, g, b, 0f, 0f, r1, n1, r, g, b, 1f, 1f, l1, n1, r, g, b, 0f, 1f)
        }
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
        val slices = 20
        fun hillProfile(t: Float): Pair<Float, Float> {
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
                val u0 = (j.toFloat() / slices) * 4f
                val u1 = ((j + 1).toFloat() / slices) * 4f
                val v0 = t0 * 4f
                val v1 = t1 * 4f
                val p00 = Vec3(baseCenter.x + r0 * cos(th0), baseCenter.y + y0, baseCenter.z + r0 * sin(th0))
                val p01 = Vec3(baseCenter.x + r0 * cos(th1), baseCenter.y + y0, baseCenter.z + r0 * sin(th1))
                val p10 = Vec3(baseCenter.x + r1 * cos(th0), baseCenter.y + y1, baseCenter.z + r1 * sin(th0))
                val p11 = Vec3(baseCenter.x + r1 * cos(th1), baseCenter.y + y1, baseCenter.z + r1 * sin(th1))
                val n00 = hillNormal(t0, th0)
                val n01 = hillNormal(t0, th1)
                val n10 = hillNormal(t1, th0)
                val n11 = hillNormal(t1, th1)

                pushTriUv(out, p00, n00, c0r, c0g, c0b, u0, v0, p10, n10, c1r, c1g, c1b, u0, v1, p11, n11, c1r, c1g, c1b, u1, v1)
                pushTriUv(out, p00, n00, c0r, c0g, c0b, u0, v0, p11, n11, c1r, c1g, c1b, u1, v1, p01, n01, c0r, c0g, c0b, u1, v0)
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
            val u0 = i.toFloat() / segs
            val u1 = (i + 1).toFloat() / segs
            val a0 = u0 * 2f * PI.toFloat()
            val a1 = u1 * 2f * PI.toFloat()
            val b0 = Vec3(c.x + botR * cos(a0), c.y - hy, c.z + botR * sin(a0))
            val b1 = Vec3(c.x + botR * cos(a1), c.y - hy, c.z + botR * sin(a1))
            val t0 = Vec3(c.x + topR * cos(a0), c.y + hy, c.z + topR * sin(a0))
            val t1 = Vec3(c.x + topR * cos(a1), c.y + hy, c.z + topR * sin(a1))
            val n0 = Vec3(cos(a0), slopeY, sin(a0)).normalized()
            val n1 = Vec3(cos(a1), slopeY, sin(a1)).normalized()
            pushTriUv(out, b0, n0, r, g, b, u0, 1f, b1, n1, r, g, b, u1, 1f, t1, n1, r, g, b, u1, 0f)
            pushTriUv(out, b0, n0, r, g, b, u0, 1f, t1, n1, r, g, b, u1, 0f, t0, n0, r, g, b, u0, 0f)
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
            val v0 = i.toFloat() / stacks
            val v1 = (i + 1).toFloat() / stacks
            val phi0 = (v0 - 0.5f) * PI.toFloat()
            val phi1 = (v1 - 0.5f) * PI.toFloat()
            for (j in 0 until slices) {
                val u0 = (j.toFloat() / slices) * 2f
                val u1 = ((j + 1).toFloat() / slices) * 2f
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
                pushTriUv(out, p00, n00, r, g, b, u0, v0, p10, n10, r, g, b, u0, v1, p11, n11, r, g, b, u1, v1)
                pushTriUv(out, p00, n00, r, g, b, u0, v0, p11, n11, r, g, b, u1, v1, p01, n01, r, g, b, u1, v0)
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
                pushTriUv(ringF, p00, n00, 1f, 1f, 1f, 0f, 0f, p10, n10, 1f, 1f, 1f, 1f, 0f, p11, n11, 1f, 1f, 1f, 1f, 1f)
                pushTriUv(ringF, p00, n00, 1f, 1f, 1f, 0f, 0f, p11, n11, 1f, 1f, 1f, 1f, 1f, p01, n01, 1f, 1f, 1f, 0f, 1f)
            }
        }
        ringBuffer = toFloatBuffer(ringF)
        ringVertexCount = ringF.size / 11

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
                pushTriUv(sphF, p00, p00, 1f, 1f, 1f, 0f, 0f, p10, p10, 1f, 1f, 1f, 0f, 1f, p11, p11, 1f, 1f, 1f, 1f, 1f)
                pushTriUv(sphF, p00, p00, 1f, 1f, 1f, 0f, 0f, p11, p11, 1f, 1f, 1f, 1f, 1f, p01, p01, 1f, 1f, 1f, 1f, 0f)
            }
        }
        sphereBuffer = toFloatBuffer(sphF)
        sphereVertexCount = sphF.size / 11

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
            pushTriUv(discF, topC, topN, 1f, 1f, 1f, 0.5f, 0.5f, t1, nt1, 1f, 1f, 1f, 1f, 0.5f, t0, nt0, 1f, 1f, 1f, 0f, 0.5f)
            pushTriUv(discF, b0, nb0, 0.9f, 0.9f, 0.9f, 0f, 1f, b1, nb1, 0.9f, 0.9f, 0.9f, 1f, 1f, t1, nt1, 0.9f, 0.9f, 0.9f, 1f, 0f)
            pushTriUv(discF, b0, nb0, 0.9f, 0.9f, 0.9f, 0f, 1f, t1, nt1, 0.9f, 0.9f, 0.9f, 1f, 0f, t0, nt0, 0.9f, 0.9f, 0.9f, 0f, 0f)
        }
        discBuffer = toFloatBuffer(discF)
        discVertexCount = discF.size / 11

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
            pushTriUv(coneF, b0, n0, 1f, 1f, 1f, 0f, 1f, b1, n1, 1f, 1f, 1f, 1f, 1f, apex, na, 1f, 1f, 1f, 0.5f, 0f)
        }
        coneBuffer = toFloatBuffer(coneF)
        coneVertexCount = coneF.size / 11

        val cylF = ArrayList<Float>()
        addCylinder(cylF, Vec3(0f, 0f, 0f), 1f, 1f, 1f, 14, 1f, 1f, 1f)
        cylinderBuffer = toFloatBuffer(cylF)
        cylinderVertexCount = cylF.size / 11

        val quadData = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        skyQuadBuffer = ByteBuffer.allocateDirect(quadData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(quadData); position(0) }

        val bqF = ArrayList<Float>(6 * 11)
        val bN = Vec3(0f, 0f, 1f)
        pushTriUv(bqF, Vec3(-0.5f, -0.5f, 0f), bN, 1f, 1f, 1f, 0f, 1f, Vec3(0.5f, -0.5f, 0f), bN, 1f, 1f, 1f, 1f, 1f, Vec3(0.5f, 0.5f, 0f), bN, 1f, 1f, 1f, 1f, 0f)
        pushTriUv(bqF, Vec3(-0.5f, -0.5f, 0f), bN, 1f, 1f, 1f, 0f, 1f, Vec3(0.5f, 0.5f, 0f), bN, 1f, 1f, 1f, 1f, 0f, Vec3(-0.5f, 0.5f, 0f), bN, 1f, 1f, 1f, 0f, 0f)
        billboardQuadBuffer = toFloatBuffer(bqF)

        // Smooth Sky Dome (zenith at v=0, bright horizon haze at v=1, wrapped U for skybox layers)
        val skyF = ArrayList<Float>()
        val sStacks = 12
        val sSlices = 24
        val sRad = 410f
        for (i in 0 until sStacks) {
            val f0 = i.toFloat() / sStacks
            val f1 = (i + 1).toFloat() / sStacks
            val phi0 = (-0.18f + f0 * 0.68f) * PI.toFloat()
            val phi1 = (-0.18f + f1 * 0.68f) * PI.toFloat()
            val v0 = 1.0f - f0
            val v1 = 1.0f - f1
            for (j in 0 until sSlices) {
                val u0 = j.toFloat() / sSlices
                val u1 = (j + 1).toFloat() / sSlices
                val th0 = u0 * 2f * PI.toFloat()
                val th1 = u1 * 2f * PI.toFloat()
                val p00 = spherePoint(phi0, th0) * sRad
                val p10 = spherePoint(phi1, th0) * sRad
                val p11 = spherePoint(phi1, th1) * sRad
                val p01 = spherePoint(phi0, th1) * sRad
                val nUp = Vec3(0f, 1f, 0f)
                pushTriUv(skyF, p00, nUp, 1f, 1f, 1f, u0, v0, p11, nUp, 1f, 1f, 1f, u1, v1, p10, nUp, 1f, 1f, 1f, u0, v1)
                pushTriUv(skyF, p00, nUp, 1f, 1f, 1f, u0, v0, p01, nUp, 1f, 1f, 1f, u1, v0, p11, nUp, 1f, 1f, 1f, u1, v1)
            }
        }
        skyDomeBuffer = toFloatBuffer(skyF)
        skyDomeVertexCount = skyF.size / 11

        // Textured shimmering ocean
        val oceanF = ArrayList<Float>()
        val oExt = 420f
        val nUp = Vec3(0f, 1f, 0f)
        pushTriUv(oceanF, Vec3(-oExt, 0f, -oExt), nUp, 1f, 1f, 1f, 0f, 0f, Vec3(oExt, 0f, -oExt), nUp, 1f, 1f, 1f, 28f, 0f, Vec3(oExt, 0f, oExt), nUp, 1f, 1f, 1f, 28f, 28f)
        pushTriUv(oceanF, Vec3(-oExt, 0f, -oExt), nUp, 1f, 1f, 1f, 0f, 0f, Vec3(oExt, 0f, oExt), nUp, 1f, 1f, 1f, 28f, 28f, Vec3(-oExt, 0f, oExt), nUp, 1f, 1f, 1f, 0f, 28f)
        oceanBuffer = toFloatBuffer(oceanF)

        // Rolling undulating valley meadows around the islands
        val valF = ArrayList<Float>()
        val vGrid = 18
        val vExt = 360f
        fun valleyH(vx: Float, vz: Float): Float {
            return sin(vx * 0.025f) * cos(vz * 0.025f) * 4.5f + ((kotlin.math.hypot(vx, vz) - 160f).coerceAtLeast(0f)) * 0.07f
        }
        for (gx in 0 until vGrid) {
            val x0 = -vExt + (gx.toFloat() / vGrid) * (vExt * 2f)
            val x1 = -vExt + ((gx + 1).toFloat() / vGrid) * (vExt * 2f)
            val u0 = (gx.toFloat() / vGrid) * 32f
            val u1 = ((gx + 1).toFloat() / vGrid) * 32f
            for (gz in 0 until vGrid) {
                val z0 = -vExt + (gz.toFloat() / vGrid) * (vExt * 2f)
                val z1 = -vExt + ((gz + 1).toFloat() / vGrid) * (vExt * 2f)
                val v0 = (gz.toFloat() / vGrid) * 32f
                val v1 = ((gz + 1).toFloat() / vGrid) * 32f
                val p00 = Vec3(x0, valleyH(x0, z0), z0)
                val p10 = Vec3(x1, valleyH(x1, z0), z0)
                val p11 = Vec3(x1, valleyH(x1, z1), z1)
                val p01 = Vec3(x0, valleyH(x0, z1), z1)
                pushTriUv(valF, p00, nUp, 0.92f, 0.96f, 0.92f, u0, v0, p10, nUp, 0.92f, 0.96f, 0.92f, u1, v0, p11, nUp, 0.92f, 0.96f, 0.92f, u1, v1)
                pushTriUv(valF, p00, nUp, 0.92f, 0.96f, 0.92f, u0, v0, p11, nUp, 0.92f, 0.96f, 0.92f, u1, v1, p01, nUp, 0.92f, 0.96f, 0.92f, u0, v1)
            }
        }
        valleyFloorBuffer = toFloatBuffer(valF)
        valleyFloorVertexCount = valF.size / 11
    }

    private fun buildTextures() {
        texWhite = uploadSolidTexture(255, 255, 255)
        val ghGrBmp = loadAssetBitmap("ghz_ground_Grass_238.png")
        texGrass = uploadGrassTexture(isForest = false, ghGrBmp = ghGrBmp)
        texForestGrass = uploadGrassTexture(isForest = true, ghGrBmp = ghGrBmp)
        texCliff = uploadCliffTexture()
        texWood = uploadWoodTexture()
        texBark = uploadBarkTexture()
        texWater = uploadWaterTexture()
        texLeafGreen = uploadFoliageTexture(isSakura = false)
        texLeafSakura = uploadFoliageTexture(isSakura = true)
        texMarble = uploadMarbleTexture()
        texHyperTrack = uploadHyperTrackTexture()
        texMesaCliff = uploadMesaCliffTexture()
        texSkyViolet = uploadSkyTexture(Color.rgb(24, 92, 208), Color.rgb(104, 178, 248), Color.rgb(220, 232, 255))
        texSkyForest = uploadSkyTexture(Color.rgb(124, 168, 248), Color.rgb(247, 178, 217), Color.rgb(255, 234, 244))
        texSkyHyper = uploadSkyTexture(Color.rgb(82, 28, 108), Color.rgb(198, 92, 114), Color.rgb(252, 168, 96))
        texSkyCitadel = uploadSkyTexture(Color.rgb(16, 76, 194), Color.rgb(90, 176, 246), Color.rgb(196, 236, 255))

        texGhGr = ghGrBmp?.let { uploadBitmapTexture(it) } ?: texWhite
        texRampWood = loadAssetBitmap("ghz_tn1_woodbridgewoodhold_001_dif_255.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texToonBark = loadAssetBitmap("ToonBark_237.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texTreeCutout = loadAssetBitmap("Tree_Cutout_293.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texFenceLod = loadAssetBitmap("Fence_LOD_285.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texPillarStone = loadAssetBitmap("qua_o_ty1_piller02_292.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texSonicShoes = loadAssetBitmap("chr_sonic_shoes_dif_HD_276.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texCheese = loadAssetBitmap("chr_cheese_office_dif_HD_260.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texDashPanel = loadAssetBitmap("cmn_metal_ms_dashpanel_pow_282.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texDashRing = loadAssetBitmap("cmn_dashring02_Emitj_262.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texDashBelt = loadAssetBitmap("cmn_metal_ms_dashbelt_pow_264.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texGoalBanner = loadAssetBitmap("GOAL_290.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texSparkle = loadAssetBitmap("Sparkle_283.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texSun = loadAssetBitmap("sun1_286.png")?.let { uploadBitmapTexture(it, clampEdge = true) } ?: texWhite
        texGloriousPinkSky = loadAssetBitmap("Epic_GloriousPink_Cam_5_Down-Y_259.png")?.let { uploadBitmapTexture(it) }
            ?: uploadSkyTexture(Color.rgb(155, 110, 235), Color.rgb(240, 140, 195), Color.rgb(252, 230, 242))
        texGrassTuft = loadAssetBitmap("cartoon-grass-transparent-3_BW_2_273.png")?.let { uploadBitmapTexture(it) } ?: texWhite
        texLantern = loadAssetBitmap("qua_b_ty1_lantern02_279.png")?.let { uploadBitmapTexture(it) } ?: texWhite
    }

    private fun uploadMarbleTexture(): Int {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(238, 244, 252))
        val rng = Random(4409)
        for (i in 0 until 60) {
            paint.color = if (i % 3 == 0) Color.argb(38, 130, 195, 240) else Color.argb(28, 212, 188, 132)
            paint.strokeWidth = 2f + rng.nextFloat() * 3f
            val x0 = rng.nextFloat() * sz
            val y0 = rng.nextFloat() * sz
            canvas.drawLine(x0, y0, x0 + (rng.nextFloat() - 0.5f) * 90f, y0 + rng.nextFloat() * 70f, paint)
        }
        paint.shader = LinearGradient(
            0f, 0f, sz.toFloat(), 0f,
            intArrayOf(Color.argb(220, 218, 180, 62), Color.argb(0, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(220, 218, 180, 62)),
            floatArrayOf(0f, 0.1f, 0.9f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, sz.toFloat(), sz.toFloat(), paint)
        paint.shader = null
        return uploadBitmapTexture(bmp)
    }

    private fun uploadHyperTrackTexture(): Int {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(24, 28, 44))
        paint.color = Color.rgb(16, 224, 255)
        canvas.drawRect(0f, 0f, 16f, sz.toFloat(), paint)
        canvas.drawRect(sz - 16f, 0f, sz.toFloat(), sz.toFloat(), paint)
        paint.color = Color.argb(120, 255, 214, 18)
        paint.strokeWidth = 4f
        canvas.drawLine(sz * 0.5f, 12f, sz * 0.5f, sz * 0.45f, paint)
        canvas.drawLine(sz * 0.5f, sz * 0.58f, sz * 0.5f, sz - 12f, paint)
        return uploadBitmapTexture(bmp)
    }

    private fun uploadMesaCliffTexture(): Int {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        paint.shader = LinearGradient(
            0f, 0f, 0f, sz.toFloat(),
            intArrayOf(Color.rgb(218, 122, 68), Color.rgb(184, 92, 48), Color.rgb(142, 64, 34), Color.rgb(206, 114, 62)),
            floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, sz.toFloat(), sz.toFloat(), paint)
        paint.shader = null
        return uploadBitmapTexture(bmp)
    }

    private fun uploadBitmapTexture(bmp: Bitmap, clampEdge: Boolean = false): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        val wrap = if (clampEdge) GLES20.GL_CLAMP_TO_EDGE else GLES20.GL_REPEAT
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bmp.recycle()
        return id
    }

    private fun uploadSkyTexture(topCol: Int, midCol: Int, horizonCol: Int): Int {
        val bmp = Bitmap.createBitmap(4, 128, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        paint.shader = LinearGradient(
            0f, 0f, 0f, 128f,
            intArrayOf(topCol, midCol, horizonCol, horizonCol),
            floatArrayOf(0f, 0.56f, 0.86f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, 4f, 128f, paint)
        return uploadBitmapTexture(bmp, clampEdge = true)
    }

    private fun uploadSolidTexture(r: Int, g: Int, b: Int): Int {
        val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(r, g, b))
        return uploadBitmapTexture(bmp)
    }

    private fun uploadGrassTexture(isForest: Boolean, ghGrBmp: Bitmap? = null): Int {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rng = Random(if (isForest) 7171 else 4242)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (ghGrBmp != null) {
            canvas.drawBitmap(ghGrBmp, null, android.graphics.Rect(0, 0, sz, sz), paint)
            canvas.drawColor(if (isForest) Color.argb(68, 28, 92, 42) else Color.argb(46, 36, 152, 52))
        } else {
            canvas.drawColor(if (isForest) Color.rgb(34, 92, 42) else Color.rgb(36, 138, 48))
        }
        for (i in 0 until 1400) {
            val gx = rng.nextFloat() * sz
            val gy = rng.nextFloat() * sz
            val len = 4f + rng.nextFloat() * 7f
            val lean = (rng.nextFloat() - 0.5f) * 4f
            val s = rng.nextFloat()
            paint.color = if (isForest) {
                if (s > 0.65f) Color.argb(135, 84, 174, 76) else if (s > 0.25f) Color.argb(120, 48, 126, 56) else Color.argb(110, 24, 72, 32)
            } else {
                if (s > 0.65f) Color.argb(140, 100, 218, 88) else if (s > 0.25f) Color.argb(120, 52, 168, 62) else Color.argb(110, 24, 108, 36)
            }
            paint.strokeWidth = 1.3f
            canvas.drawLine(gx, gy, gx + lean, gy - len, paint)
        }
        // Sun-worn natural footpath down the center
        paint.shader = LinearGradient(
            70f, 0f, 186f, 0f,
            intArrayOf(
                Color.argb(0, 140, 105, 68),
                Color.argb(185, 140, 105, 68),
                Color.argb(215, 178, 140, 92),
                Color.argb(185, 140, 105, 68),
                Color.argb(0, 140, 105, 68)
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(70f, 0f, 186f, sz.toFloat(), paint)
        paint.shader = null
        if (isForest) {
            for (i in 0 until 85) {
                paint.color = if (i % 2 == 0) Color.argb(190, 255, 175, 215) else Color.argb(190, 255, 220, 240)
                canvas.drawCircle(rng.nextFloat() * sz, rng.nextFloat() * sz, 2.2f, paint)
            }
        }
        return uploadBitmapTexture(bmp)
    }

    private fun uploadCliffTexture(): Int {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, 0f, sz.toFloat(),
            intArrayOf(Color.rgb(48, 134, 58), Color.rgb(112, 92, 64), Color.rgb(128, 92, 56), Color.rgb(78, 56, 36)),
            floatArrayOf(0f, 0.22f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, sz.toFloat(), sz.toFloat(), paint)
        paint.shader = null
        val rng = Random(1108)
        for (i in 0 until 260) {
            paint.color = if (rng.nextBoolean()) Color.argb(38, 225, 200, 170) else Color.argb(46, 32, 22, 14)
            val x = rng.nextFloat() * sz
            val y = 30f + rng.nextFloat() * (sz - 30f)
            canvas.drawOval(x - 18f, y - 6f, x + 18f, y + 6f, paint)
        }
        return uploadBitmapTexture(bmp)
    }

    private fun uploadWoodTexture(): Int {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        canvas.drawColor(Color.rgb(92, 52, 22))
        val rng = Random(3091)
        for (y in 0 until sz step 32) {
            paint.shader = LinearGradient(
                0f, y.toFloat(), 0f, (y + 28).toFloat(),
                Color.rgb(162, 102, 52), Color.rgb(104, 58, 24), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, (y + 2).toFloat(), sz.toFloat(), (y + 29).toFloat(), paint)
            paint.shader = null
            paint.color = Color.argb(70, 42, 20, 6)
            for (k in 0 until 8) {
                val kx = rng.nextFloat() * 210f
                val ky = y + 6f + rng.nextFloat() * 18f
                canvas.drawRect(kx, ky, kx + 28f, ky + 2f, paint)
            }
        }
        return uploadBitmapTexture(bmp)
    }

    private fun uploadBarkTexture(): Int {
        val sz = 128
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        canvas.drawColor(Color.rgb(92, 62, 40))
        val rng = Random(8812)
        for (i in 0 until 120) {
            paint.color = if (rng.nextBoolean()) Color.argb(95, 38, 22, 12) else Color.argb(65, 142, 104, 74)
            val x = rng.nextFloat() * sz
            val y = rng.nextFloat() * sz
            canvas.drawRect(x, y, x + 2f + rng.nextFloat() * 4f, y + 20f + rng.nextFloat() * 34f, paint)
        }
        return uploadBitmapTexture(bmp)
    }

    private fun uploadWaterTexture(): Int {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(16, 124, 218))
        val rng = Random(5151)
        for (i in 0 until 180) {
            paint.color = if (i % 3 == 0) Color.argb(75, 195, 245, 255) else Color.argb(55, 10, 74, 165)
            val x = rng.nextFloat() * sz
            val y = rng.nextFloat() * sz
            canvas.drawOval(x - 16f, y - 5f, x + 16f, y + 5f, paint)
        }
        return uploadBitmapTexture(bmp)
    }

    private fun uploadFoliageTexture(isSakura: Boolean): Int {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(if (isSakura) Color.rgb(245, 145, 200) else Color.rgb(32, 122, 44))
        val rng = Random(if (isSakura) 9012 else 3012)
        for (i in 0 until 520) {
            val x = rng.nextFloat() * sz
            val y = rng.nextFloat() * sz
            val rad = 5f + rng.nextFloat() * 9f
            paint.color = if (isSakura) {
                when (i % 3) {
                    0 -> Color.rgb(255, 196, 228)
                    1 -> Color.rgb(255, 134, 194)
                    else -> Color.rgb(255, 238, 248)
                }
            } else {
                when (i % 3) {
                    0 -> Color.rgb(66, 168, 62)
                    1 -> Color.rgb(22, 82, 30)
                    else -> Color.rgb(42, 134, 48)
                }
            }
            canvas.drawCircle(x, y, rad, paint)
        }
        return uploadBitmapTexture(bmp)
    }

    private fun torusPoint(R: Float, r: Float, theta: Float, phi: Float): Vec3 {
        val c = R + r * cos(phi)
        return Vec3(c * cos(theta), c * sin(theta), r * sin(phi))
    }

    private fun spherePoint(phi: Float, theta: Float): Vec3 {
        return Vec3(cos(phi) * cos(theta), sin(phi), cos(phi) * sin(theta))
    }

    private fun pushTriUv(
        out: MutableList<Float>,
        a: Vec3, na: Vec3, ra: Float, ga: Float, ba: Float, ua: Float, va: Float,
        b: Vec3, nb: Vec3, rb: Float, gb: Float, bb: Float, ub: Float, vb: Float,
        c: Vec3, nc: Vec3, rc: Float, gc: Float, bc: Float, uc: Float, vc: Float
    ) {
        out.add(a.x); out.add(a.y); out.add(a.z); out.add(na.x); out.add(na.y); out.add(na.z); out.add(ra); out.add(ga); out.add(ba); out.add(ua); out.add(va)
        out.add(b.x); out.add(b.y); out.add(b.z); out.add(nb.x); out.add(nb.y); out.add(nb.z); out.add(rb); out.add(gb); out.add(bb); out.add(ub); out.add(vb)
        out.add(c.x); out.add(c.y); out.add(c.z); out.add(nc.x); out.add(nc.y); out.add(nc.z); out.add(rc); out.add(gc); out.add(bc); out.add(uc); out.add(vc)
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
            uniform mat4 uModel;
            uniform mat4 uLightVp;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            attribute vec2 aUv;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec3 vColor;
            varying vec2 vUv;
            varying vec4 vLightPos;
            varying float vDepth;
            void main() {
                vec4 worldPos = uModel * vec4(aPos, 1.0);
                vWorldPos = worldPos.xyz;
                vNormal = mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal;
                vColor = aColor;
                vUv = aUv;
                vLightPos = uLightVp * worldPos;
                vec4 clip = uMvp * vec4(aPos, 1.0);
                vDepth = clip.w;
                gl_Position = clip;
            }
        """

        private const val FRAGMENT_SHADER_3D = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform vec4 uTintColor;
            uniform vec3 uLightDir;
            uniform vec3 uCameraPos;
            uniform float uUseLighting;
            uniform vec3 uFogColor;
            uniform vec2 uFogRange;
            uniform sampler2D uTex;
            uniform sampler2D uShadowTex;
            uniform sampler2D uEnvTex;
            uniform vec2 uUvOffset;
            uniform vec4 uMatSpecRim;
            uniform vec3 uRimColor;
            uniform vec3 uEmissive;
            uniform vec3 uAmbientSky;
            uniform vec3 uAmbientGround;
            uniform float uShadowEnabled;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec3 vColor;
            varying vec2 vUv;
            varying vec4 vLightPos;
            varying float vDepth;
            void main() {
                vec4 texSample = texture2D(uTex, vUv + uUvOffset);
                if (texSample.a < 0.35) discard;
                vec3 n = normalize(vNormal);
                vec3 l = normalize(uLightDir);
                vec3 v = normalize(uCameraPos - vWorldPos);
                float nDotL = max(dot(n, l), 0.0);

                float shadowFactor = 1.0;
                if (uShadowEnabled > 0.5 && uUseLighting > 0.5) {
                    vec3 projCoords = vLightPos.xyz / max(vLightPos.w, 0.0001);
                    projCoords = projCoords * 0.5 + 0.5;
                    if (projCoords.x > 0.01 && projCoords.x < 0.99 &&
                        projCoords.y > 0.01 && projCoords.y < 0.99 &&
                        projCoords.z > 0.0 && projCoords.z < 1.0) {
                        float bias = max(0.0032 * (1.0 - nDotL), 0.0014);
                        float curDepth = projCoords.z - bias;
                        float texel = 1.0 / 1024.0;
                        float sum = 0.0;
                        for (int sx = 0; sx <= 1; sx++) {
                            for (int sy = 0; sy <= 1; sy++) {
                                vec2 uvS = projCoords.xy + (vec2(float(sx), float(sy)) - 0.5) * texel;
                                vec2 rg = texture2D(uShadowTex, uvS).rg;
                                float sd = rg.r + rg.g / 255.0;
                                sum += (curDepth <= sd) ? 1.0 : 0.0;
                            }
                        }
                        shadowFactor = mix(0.36, 1.0, sum * 0.25);
                    }
                }

                float hemi = 0.5 + 0.5 * n.y;
                vec3 ambient = mix(uAmbientGround, uAmbientSky, hemi) * 0.62;
                vec3 h = normalize(l + v);
                float spec = pow(max(dot(n, h), 0.0), max(uMatSpecRim.x, 1.0)) * uMatSpecRim.y * shadowFactor;
                vec3 sunDiff = vec3(1.0, 0.97, 0.92) * (nDotL * 0.88 * shadowFactor);

                float fresnel = pow(1.0 - max(dot(n, v), 0.0), 3.0);
                vec3 rim = uRimColor * fresnel * uMatSpecRim.z * (0.45 + 0.55 * shadowFactor);

                vec3 rDir = reflect(-v, n);
                float envU = atan(rDir.z, rDir.x + 0.00001) * 0.15915494 + 0.5;
                float envV = clamp(0.5 - rDir.y * 0.48, 0.02, 0.98);
                vec3 envCol = texture2D(uEnvTex, vec2(envU, envV)).rgb;
                vec3 envTerm = envCol * (0.35 + 0.65 * fresnel) * uMatSpecRim.w;

                vec3 baseCol = texSample.rgb * vColor * uTintColor.rgb;
                vec3 litPbr = baseCol * (ambient + sunDiff)
                    + vec3(1.0, 0.96, 0.88) * spec
                    + envTerm * mix(vec3(1.0), baseCol, 0.45)
                    + rim
                    + uEmissive;
                vec3 unlitCol = baseCol + uEmissive;
                vec3 lit = mix(unlitCol, litPbr, uUseLighting);

                float fog = clamp((vDepth - uFogRange.x) / max(uFogRange.y - uFogRange.x, 0.001), 0.0, 1.0);
                vec3 col = mix(lit, uFogColor, fog * 0.90);
                gl_FragColor = vec4(col, texSample.a * uTintColor.a);
            }
        """

        private const val VERTEX_SHADER_SHADOW = """
            uniform mat4 uShadowMvp;
            attribute vec3 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            varying float vShadowDepth;
            void main() {
                vUv = aUv;
                vec4 clip = uShadowMvp * vec4(aPos, 1.0);
                vShadowDepth = clip.z / max(clip.w, 0.0001) * 0.5 + 0.5;
                gl_Position = clip;
            }
        """

        private const val FRAGMENT_SHADER_SHADOW = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform sampler2D uShadowDiffuseTex;
            varying vec2 vUv;
            varying float vShadowDepth;
            void main() {
                if (texture2D(uShadowDiffuseTex, vUv).a < 0.35) discard;
                float d = clamp(vShadowDepth, 0.0, 1.0);
                float hi = floor(d * 255.0) / 255.0;
                float lo = fract(d * 255.0);
                gl_FragColor = vec4(hi, lo, 0.0, 1.0);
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

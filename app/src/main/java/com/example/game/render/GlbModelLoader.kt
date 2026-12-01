package com.example.game.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.game.model.Vec3
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.sqrt

data class GlbPrimitiveMesh(
    val buffer: FloatBuffer,
    val vertexCount: Int,
    val bitmap: Bitmap?,
    var textureId: Int = 0,
    val firstPersonBuffer: FloatBuffer? = null,
    val firstPersonVertexCount: Int = 0,
    val fpLeftLegBuffer: FloatBuffer? = null,
    val fpLeftLegVertexCount: Int = 0,
    val fpRightLegBuffer: FloatBuffer? = null,
    val fpRightLegVertexCount: Int = 0,
    val fpLeftGloveBuffer: FloatBuffer? = null,
    val fpLeftGloveVertexCount: Int = 0,
    val fpRightGloveBuffer: FloatBuffer? = null,
    val fpRightGloveVertexCount: Int = 0,
    val matName: String = ""
)

class GlbModel(
    val name: String,
    val primitives: List<GlbPrimitiveMesh>,
    val totalTriangles: Int,
    val boundsSize: Vec3 = Vec3(1f, 1f, 1f)
) {
    val hasSplitFirstPersonLegs: Boolean
        get() = primitives.any { it.fpLeftLegBuffer != null || it.fpRightLegBuffer != null }

    val hasSplitFirstPersonGloves: Boolean
        get() = primitives.any { it.fpLeftGloveBuffer != null || it.fpRightGloveBuffer != null }

    fun uploadTextures(fallbackWhiteTexId: Int) {
        for (prim in primitives) {
            if (prim.textureId != 0) continue
            val bmp = prim.bitmap
            if (bmp == null || bmp.isRecycled) {
                prim.textureId = fallbackWhiteTexId
                continue
            }
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            val id = ids[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            prim.textureId = id
        }
    }

    fun uploadTreeTextures(barkTexId: Int, leafTexId: Int) {
        for (prim in primitives) {
            val isBark = prim.matName.contains("bark") || prim.matName.contains("trunk")
            prim.textureId = if (isBark) barkTexId else leafTexId
        }
    }
}

object GlbModelLoader {

    private const val GLB_MAGIC = 0x46546C67
    private const val CHUNK_JSON = 0x4E4F534A
    private const val CHUNK_BIN = 0x004E4942

    fun isValidGlbHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 20) return false
        val bb = ByteBuffer.wrap(bytes, 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        return bb.int == GLB_MAGIC && bb.int == 2
    }

    fun loadFromAsset(
        context: Context,
        assetPath: String,
        targetHeightMeters: Float = 1.48f,
        displayName: String = assetPath,
        preRotateXDeg: Float = 0f,
        preRotateYDeg: Float = 0f,
        centerY: Boolean = false,
        normalizeByMaxDim: Boolean = false,
        normalizeByHeightOnly: Boolean = false,
        mirrorX: Boolean = false,
        defaultTintRgb: Triple<Float, Float, Float>? = null,
        extractFirstPersonParts: Boolean = true
    ): GlbModel? {
        return runCatching {
            context.assets.open(assetPath).use { stream ->
                loadFromStream(
                    stream = stream,
                    targetHeightMeters = targetHeightMeters,
                    displayName = displayName,
                    preRotateXDeg = preRotateXDeg,
                    preRotateYDeg = preRotateYDeg,
                    centerY = centerY,
                    normalizeByMaxDim = normalizeByMaxDim,
                    normalizeByHeightOnly = normalizeByHeightOnly,
                    mirrorX = mirrorX,
                    defaultTintRgb = defaultTintRgb,
                    extractFirstPersonParts = extractFirstPersonParts
                )
            }
        }.getOrNull()
    }

    fun loadCombinedTreeFromAssets(
        context: Context,
        trunkAssetPath: String,
        leavesAssetPath: String,
        targetHeightMeters: Float = 12.5f,
        displayName: String = "combined_tree.glb",
        trunkTintRgb: Triple<Float, Float, Float> = Triple(0.55f, 0.36f, 0.24f),
        leavesTintRgb: Triple<Float, Float, Float> = Triple(1.0f, 0.72f, 0.88f)
    ): GlbModel? {
        return runCatching {
            val trunkBytes = context.assets.open(trunkAssetPath).use { it.readBytes() }
            val leavesBytes = context.assets.open(leavesAssetPath).use { it.readBytes() }
            val trunkRaw = loadFromBytes(
                bytes = trunkBytes,
                targetHeightMeters = 1.0f,
                displayName = trunkAssetPath,
                normalizeByHeightOnly = true,
                defaultTintRgb = trunkTintRgb,
                extractFirstPersonParts = false
            )
            val leavesRaw = loadFromBytes(
                bytes = leavesBytes,
                targetHeightMeters = 1.0f,
                displayName = leavesAssetPath,
                normalizeByHeightOnly = true,
                defaultTintRgb = leavesTintRgb,
                extractFirstPersonParts = false
            )
            // Compute raw bounds directly so both share the exact same origin and scale
            val parts = listOf(
                Triple(trunkBytes, "bark", trunkTintRgb),
                Triple(leavesBytes, "leaves", leavesTintRgb)
            )
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var minZ = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var maxZ = Float.NEGATIVE_INFINITY
            val rawBatches = ArrayList<Triple<FloatArray, Int, String>>()

            for ((bytes, forcedMatName, tint) in parts) {
                if (!isValidGlbHeader(bytes)) continue
                val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                bb.int; bb.int
                val totalLen = bb.int.coerceAtMost(bytes.size)
                var jsonText: String? = null
                var binBytes = ByteArray(0)
                while (bb.position() + 8 <= totalLen) {
                    val chunkLen = bb.int
                    val chunkType = bb.int
                    if (chunkLen < 0 || bb.position() + chunkLen > totalLen) break
                    val chunkData = ByteArray(chunkLen)
                    bb.get(chunkData)
                    if (chunkType == CHUNK_JSON) jsonText = String(chunkData, Charsets.UTF_8).trimEnd('\u0000', ' ')
                    else if (chunkType == CHUNK_BIN) binBytes = chunkData
                }
                if (jsonText.isNullOrEmpty() || binBytes.isEmpty()) continue
                val root = JSONObject(jsonText)
                val binBuf = ByteBuffer.wrap(binBytes).order(ByteOrder.LITTLE_ENDIAN)
                val bufferViews = root.optJSONArray("bufferViews") ?: continue
                val accessors = root.optJSONArray("accessors") ?: continue
                val meshes = root.optJSONArray("meshes") ?: continue
                val nodes = root.optJSONArray("nodes") ?: JSONArray()

                fun emitNodeMesh(meshIdx: Int, worldMat: FloatArray) {
                    if (meshIdx < 0 || meshIdx >= meshes.length()) return
                    val prims = meshes.getJSONObject(meshIdx).optJSONArray("primitives") ?: return
                    val normMat = FloatArray(16)
                    val invMat = FloatArray(16)
                    if (Matrix.invertM(invMat, 0, worldMat, 0)) Matrix.transposeM(normMat, 0, invMat, 0)
                    else Matrix.setIdentityM(normMat, 0)

                    for (pIdx in 0 until prims.length()) {
                        val prim = prims.getJSONObject(pIdx)
                        if (prim.optInt("mode", 4) != 4) continue
                        val attrs = prim.optJSONObject("attributes") ?: continue
                        val posAcc = attrs.optInt("POSITION", -1)
                        if (posAcc < 0) continue
                        val posArr = readVec3Accessor(accessors, bufferViews, binBuf, posAcc) ?: continue
                        val vCount = posArr.size / 3
                        if (vCount == 0) continue
                        val normAcc = attrs.optInt("NORMAL", -1)
                        val normArr = if (normAcc >= 0) readVec3Accessor(accessors, bufferViews, binBuf, normAcc) else null
                        val uvAcc = attrs.optInt("TEXCOORD_0", -1)
                        val uvArr = if (uvAcc >= 0) readVec2Accessor(accessors, bufferViews, binBuf, uvAcc) else null
                        val idxAcc = prim.optInt("indices", -1)
                        val indices = if (idxAcc >= 0) readIndicesAccessor(accessors, bufferViews, binBuf, idxAcc) ?: IntArray(vCount) { it } else IntArray(vCount) { it }
                        if (indices.size < 3) continue

                        val tPos = FloatArray(vCount * 3)
                        val tNrm = FloatArray(vCount * 3)
                        val tmpIn = FloatArray(4)
                        val tmpOut = FloatArray(4)
                        for (i in 0 until vCount) {
                            tmpIn[0] = posArr[i * 3]; tmpIn[1] = posArr[i * 3 + 1]; tmpIn[2] = posArr[i * 3 + 2]; tmpIn[3] = 1f
                            Matrix.multiplyMV(tmpOut, 0, worldMat, 0, tmpIn, 0)
                            tPos[i * 3] = tmpOut[0]; tPos[i * 3 + 1] = tmpOut[1]; tPos[i * 3 + 2] = tmpOut[2]
                            if (tmpOut[0] < minX) minX = tmpOut[0]; if (tmpOut[0] > maxX) maxX = tmpOut[0]
                            if (tmpOut[1] < minY) minY = tmpOut[1]; if (tmpOut[1] > maxY) maxY = tmpOut[1]
                            if (tmpOut[2] < minZ) minZ = tmpOut[2]; if (tmpOut[2] > maxZ) maxZ = tmpOut[2]
                            if (normArr != null && i * 3 + 2 < normArr.size) {
                                tmpIn[0] = normArr[i * 3]; tmpIn[1] = normArr[i * 3 + 1]; tmpIn[2] = normArr[i * 3 + 2]; tmpIn[3] = 0f
                                Matrix.multiplyMV(tmpOut, 0, normMat, 0, tmpIn, 0)
                                val l = sqrt(tmpOut[0] * tmpOut[0] + tmpOut[1] * tmpOut[1] + tmpOut[2] * tmpOut[2]).coerceAtLeast(1e-5f)
                                tNrm[i * 3] = tmpOut[0] / l; tNrm[i * 3 + 1] = tmpOut[1] / l; tNrm[i * 3 + 2] = tmpOut[2] / l
                            }
                        }
                        val out = FloatArray(indices.size * 11)
                        var o = 0
                        for (idx in indices) {
                            val safeIdx = idx.coerceIn(0, vCount - 1)
                            out[o++] = tPos[safeIdx * 3]
                            out[o++] = tPos[safeIdx * 3 + 1]
                            out[o++] = tPos[safeIdx * 3 + 2]
                            if (normArr != null && safeIdx * 3 + 2 < tNrm.size) {
                                out[o++] = tNrm[safeIdx * 3]; out[o++] = tNrm[safeIdx * 3 + 1]; out[o++] = tNrm[safeIdx * 3 + 2]
                            } else {
                                out[o++] = 0f; out[o++] = 1f; out[o++] = 0f
                            }
                            out[o++] = tint.first; out[o++] = tint.second; out[o++] = tint.third
                            if (uvArr != null && safeIdx * 2 + 1 < uvArr.size) {
                                out[o++] = uvArr[safeIdx * 2]; out[o++] = uvArr[safeIdx * 2 + 1]
                            } else {
                                out[o++] = 0f; out[o++] = 0f
                            }
                        }
                        rawBatches.add(Triple(out, indices.size / 3, forcedMatName))
                    }
                }

                fun walkNode(nodeIdx: Int, parentMat: FloatArray) {
                    if (nodeIdx < 0 || nodeIdx >= nodes.length()) return
                    val node = nodes.getJSONObject(nodeIdx)
                    val localMat = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
                    val matArr = node.optJSONArray("matrix")
                    if (matArr != null && matArr.length() == 16) {
                        for (k in 0 until 16) localMat[k] = matArr.getDouble(k).toFloat()
                    } else {
                        node.optJSONArray("translation")?.let { tr ->
                            if (tr.length() >= 3) Matrix.translateM(localMat, 0, tr.getDouble(0).toFloat(), tr.getDouble(1).toFloat(), tr.getDouble(2).toFloat())
                        }
                        node.optJSONArray("rotation")?.let { rot ->
                            if (rot.length() >= 4) {
                                val rotM = quatToMatrix(rot.getDouble(0).toFloat(), rot.getDouble(1).toFloat(), rot.getDouble(2).toFloat(), rot.getDouble(3).toFloat())
                                val tmp = FloatArray(16)
                                Matrix.multiplyMM(tmp, 0, localMat, 0, rotM, 0)
                                System.arraycopy(tmp, 0, localMat, 0, 16)
                            }
                        }
                        node.optJSONArray("scale")?.let { sc ->
                            if (sc.length() >= 3) Matrix.scaleM(localMat, 0, sc.getDouble(0).toFloat(), sc.getDouble(1).toFloat(), sc.getDouble(2).toFloat())
                        }
                    }
                    val worldMat = FloatArray(16)
                    Matrix.multiplyMM(worldMat, 0, parentMat, 0, localMat, 0)
                    val meshIdx = node.optInt("mesh", -1)
                    if (meshIdx >= 0) emitNodeMesh(meshIdx, worldMat)
                    node.optJSONArray("children")?.let { ch ->
                        for (c in 0 until ch.length()) walkNode(ch.getInt(c), worldMat)
                    }
                }

                val idMat = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
                val scenes = root.optJSONArray("scenes")
                val sceneIdx = root.optInt("scene", 0)
                if (scenes != null && sceneIdx in 0 until scenes.length()) {
                    val rootNodes = scenes.getJSONObject(sceneIdx).optJSONArray("nodes")
                    if (rootNodes != null) for (i in 0 until rootNodes.length()) walkNode(rootNodes.getInt(i), idMat)
                } else if (nodes.length() > 0) {
                    for (i in 0 until nodes.length()) walkNode(i, idMat)
                } else {
                    for (i in 0 until meshes.length()) emitNodeMesh(i, idMat)
                }
            }

            if (rawBatches.isEmpty() || !minX.isFinite()) return@runCatching trunkRaw ?: leavesRaw
            val cx = (minX + maxX) * 0.5f
            val cz = (minZ + maxZ) * 0.5f
            val totalH = (maxY - minY).coerceAtLeast(0.01f)
            val normScale = targetHeightMeters / totalH
            var totalTris = 0
            val finalPrims = rawBatches.map { (arr, triCount, matName) ->
                var idx = 0
                while (idx < arr.size) {
                    arr[idx] = (arr[idx] - cx) * normScale
                    arr[idx + 1] = (arr[idx + 1] - minY) * normScale
                    arr[idx + 2] = (arr[idx + 2] - cz) * normScale
                    idx += 11
                }
                val buf = ByteBuffer.allocateDirect(arr.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
                    .apply { put(arr); position(0) }
                totalTris += triCount
                GlbPrimitiveMesh(buffer = buf, vertexCount = arr.size / 11, bitmap = null, matName = matName)
            }
            GlbModel(
                name = displayName,
                primitives = finalPrims,
                totalTriangles = totalTris,
                boundsSize = Vec3((maxX - minX) * normScale, totalH * normScale, (maxZ - minZ) * normScale)
            )
        }.getOrNull()
    }

    fun loadFromStream(
        stream: InputStream,
        targetHeightMeters: Float = 1.48f,
        displayName: String = "model.glb",
        preRotateXDeg: Float = 0f,
        preRotateYDeg: Float = 0f,
        centerY: Boolean = false,
        normalizeByMaxDim: Boolean = false,
        normalizeByHeightOnly: Boolean = false,
        mirrorX: Boolean = false,
        defaultTintRgb: Triple<Float, Float, Float>? = null,
        extractFirstPersonParts: Boolean = true
    ): GlbModel? {
        return loadFromBytes(
            bytes = stream.readBytes(),
            targetHeightMeters = targetHeightMeters,
            displayName = displayName,
            preRotateXDeg = preRotateXDeg,
            preRotateYDeg = preRotateYDeg,
            centerY = centerY,
            normalizeByMaxDim = normalizeByMaxDim,
            normalizeByHeightOnly = normalizeByHeightOnly,
            mirrorX = mirrorX,
            defaultTintRgb = defaultTintRgb,
            extractFirstPersonParts = extractFirstPersonParts
        )
    }

    fun loadFromBytes(
        bytes: ByteArray,
        targetHeightMeters: Float = 1.48f,
        displayName: String = "model.glb",
        preRotateXDeg: Float = 0f,
        preRotateYDeg: Float = 0f,
        centerY: Boolean = false,
        normalizeByMaxDim: Boolean = false,
        normalizeByHeightOnly: Boolean = false,
        mirrorX: Boolean = false,
        defaultTintRgb: Triple<Float, Float, Float>? = null,
        extractFirstPersonParts: Boolean = true
    ): GlbModel? {
        if (!isValidGlbHeader(bytes)) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bb.int // magic
        bb.int // version
        val totalLen = bb.int.coerceAtMost(bytes.size)

        var jsonText: String? = null
        var binBytes: ByteArray = ByteArray(0)

        while (bb.position() + 8 <= totalLen) {
            val chunkLen = bb.int
            val chunkType = bb.int
            if (chunkLen < 0 || bb.position() + chunkLen > totalLen) break
            val chunkData = ByteArray(chunkLen)
            bb.get(chunkData)
            if (chunkType == CHUNK_JSON) {
                jsonText = String(chunkData, Charsets.UTF_8).trimEnd('\u0000', ' ')
            } else if (chunkType == CHUNK_BIN) {
                binBytes = chunkData
            }
        }
        if (jsonText.isNullOrEmpty() || binBytes.isEmpty()) return null

        val root = JSONObject(jsonText)
        val binBuf = ByteBuffer.wrap(binBytes).order(ByteOrder.LITTLE_ENDIAN)
        val bufferViews = root.optJSONArray("bufferViews") ?: return null
        val accessors = root.optJSONArray("accessors") ?: return null
        val meshes = root.optJSONArray("meshes") ?: return null
        val nodes = root.optJSONArray("nodes") ?: JSONArray()
        val materials = root.optJSONArray("materials") ?: JSONArray()
        val textures = root.optJSONArray("textures") ?: JSONArray()
        val images = root.optJSONArray("images") ?: JSONArray()

        val decodedImages = HashMap<Int, Bitmap?>()
        fun getImageBitmap(imageIdx: Int): Bitmap? {
            if (imageIdx < 0 || imageIdx >= images.length()) return null
            if (decodedImages.containsKey(imageIdx)) return decodedImages[imageIdx]
            val imgObj = images.optJSONObject(imageIdx) ?: return null
            val bvIdx = imgObj.optInt("bufferView", -1)
            val bmp = if (bvIdx in 0 until bufferViews.length()) {
                val bv = bufferViews.getJSONObject(bvIdx)
                val off = bv.optInt("byteOffset", 0)
                val len = bv.optInt("byteLength", 0)
                if (off >= 0 && len > 0 && off + len <= binBytes.size) {
                    BitmapFactory.decodeByteArray(binBytes, off, len)
                } else null
            } else null
            decodedImages[imageIdx] = bmp
            return bmp
        }

        data class RawBatch(
            val floats: MutableList<Float>,
            val bitmap: Bitmap?,
            val triCount: Int,
            val matName: String
        )

        val rawBatches = ArrayList<RawBatch>()
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        fun processMesh(meshIdx: Int, worldMat: FloatArray) {
            if (meshIdx < 0 || meshIdx >= meshes.length()) return
            val meshObj = meshes.getJSONObject(meshIdx)
            val meshName = meshObj.optString("name", "").lowercase()
            val primitives = meshObj.optJSONArray("primitives") ?: return

            val normMat = FloatArray(16)
            val invMat = FloatArray(16)
            if (Matrix.invertM(invMat, 0, worldMat, 0)) {
                Matrix.transposeM(normMat, 0, invMat, 0)
            } else {
                Matrix.setIdentityM(normMat, 0)
            }

            for (pIdx in 0 until primitives.length()) {
                val prim = primitives.getJSONObject(pIdx)
                val mode = prim.optInt("mode", 4)
                if (mode != 4) continue
                val attrs = prim.optJSONObject("attributes") ?: continue
                val posAccIdx = attrs.optInt("POSITION", -1)
                if (posAccIdx < 0) continue

                val posArr = readVec3Accessor(accessors, bufferViews, binBuf, posAccIdx) ?: continue
                val vCount = posArr.size / 3
                if (vCount == 0) continue

                val normAccIdx = attrs.optInt("NORMAL", -1)
                val normArr = if (normAccIdx >= 0) readVec3Accessor(accessors, bufferViews, binBuf, normAccIdx) else null
                val uvAccIdx = attrs.optInt("TEXCOORD_0", -1)
                val uvArr = if (uvAccIdx >= 0) readVec2Accessor(accessors, bufferViews, binBuf, uvAccIdx) else null

                val idxAccIdx = prim.optInt("indices", -1)
                val indices: IntArray = if (idxAccIdx >= 0) {
                    readIndicesAccessor(accessors, bufferViews, binBuf, idxAccIdx) ?: IntArray(vCount) { it }
                } else {
                    IntArray(vCount) { it }
                }
                if (indices.size < 3) continue

                var cr = 1f
                var cg = 1f
                var cb = 1f
                var bmp: Bitmap? = null
                var matName = meshName
                val matIdx = prim.optInt("material", -1)
                if (matIdx in 0 until materials.length()) {
                    val mat = materials.getJSONObject(matIdx)
                    val mName = mat.optString("name", "").lowercase()
                    if (mName.isNotEmpty()) matName = mName
                    val pbr = mat.optJSONObject("pbrMetallicRoughness")
                    if (pbr != null) {
                        val bcf = pbr.optJSONArray("baseColorFactor")
                        if (bcf != null && bcf.length() >= 3) {
                            cr = bcf.optDouble(0, 1.0).toFloat()
                            cg = bcf.optDouble(1, 1.0).toFloat()
                            cb = bcf.optDouble(2, 1.0).toFloat()
                        }
                        val bct = pbr.optJSONObject("baseColorTexture")
                        if (bct != null) {
                            val texIdx = bct.optInt("index", -1)
                            if (texIdx in 0 until textures.length()) {
                                val imgIdx = textures.getJSONObject(texIdx).optInt("source", -1)
                                bmp = getImageBitmap(imgIdx)
                            }
                        }
                    }
                }
                if (defaultTintRgb != null && bmp == null) {
                    cr = defaultTintRgb.first
                    cg = defaultTintRgb.second
                    cb = defaultTintRgb.third
                }

                val tPos = FloatArray(vCount * 3)
                val tNrm = FloatArray(vCount * 3)
                val tmpIn = FloatArray(4)
                val tmpOut = FloatArray(4)
                for (i in 0 until vCount) {
                    tmpIn[0] = posArr[i * 3]
                    tmpIn[1] = posArr[i * 3 + 1]
                    tmpIn[2] = posArr[i * 3 + 2]
                    tmpIn[3] = 1f
                    Matrix.multiplyMV(tmpOut, 0, worldMat, 0, tmpIn, 0)
                    val wx = if (mirrorX) -tmpOut[0] else tmpOut[0]
                    val wy = tmpOut[1]
                    val wz = tmpOut[2]
                    tPos[i * 3] = wx
                    tPos[i * 3 + 1] = wy
                    tPos[i * 3 + 2] = wz
                    if (wx < minX) minX = wx; if (wx > maxX) maxX = wx
                    if (wy < minY) minY = wy; if (wy > maxY) maxY = wy
                    if (wz < minZ) minZ = wz; if (wz > maxZ) maxZ = wz

                    if (normArr != null && i * 3 + 2 < normArr.size) {
                        tmpIn[0] = normArr[i * 3]
                        tmpIn[1] = normArr[i * 3 + 1]
                        tmpIn[2] = normArr[i * 3 + 2]
                        tmpIn[3] = 0f
                        Matrix.multiplyMV(tmpOut, 0, normMat, 0, tmpIn, 0)
                        val nx = if (mirrorX) -tmpOut[0] else tmpOut[0]
                        val l = sqrt(nx * nx + tmpOut[1] * tmpOut[1] + tmpOut[2] * tmpOut[2]).coerceAtLeast(1e-5f)
                        tNrm[i * 3] = nx / l
                        tNrm[i * 3 + 1] = tmpOut[1] / l
                        tNrm[i * 3 + 2] = tmpOut[2] / l
                    }
                }

                val outFloats = ArrayList<Float>(indices.size * 11)
                val triTotal = indices.size / 3
                for (t in 0 until triTotal) {
                    val i0 = indices[t * 3]
                    val i1 = indices[t * 3 + 1]
                    val i2 = indices[t * 3 + 2]
                    if (i0 >= vCount || i1 >= vCount || i2 >= vCount) continue

                    val p0x = tPos[i0 * 3]; val p0y = tPos[i0 * 3 + 1]; val p0z = tPos[i0 * 3 + 2]
                    val p1x = tPos[i1 * 3]; val p1y = tPos[i1 * 3 + 1]; val p1z = tPos[i1 * 3 + 2]
                    val p2x = tPos[i2 * 3]; val p2y = tPos[i2 * 3 + 1]; val p2z = tPos[i2 * 3 + 2]

                    var fx = 0f; var fy = 1f; var fz = 0f
                    if (normArr == null) {
                        val ux = p1x - p0x; val uy = p1y - p0y; val uz = p1z - p0z
                        val vx = p2x - p0x; val vy = p2y - p0y; val vz = p2z - p0z
                        val cx = uy * vz - uz * vy
                        val cy = uz * vx - ux * vz
                        val cz = ux * vy - uy * vx
                        val l = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-5f)
                        fx = cx / l; fy = cy / l; fz = cz / l
                    }

                    fun emit(idx: Int) {
                        outFloats.add(tPos[idx * 3])
                        outFloats.add(tPos[idx * 3 + 1])
                        outFloats.add(tPos[idx * 3 + 2])
                        if (normArr != null) {
                            outFloats.add(tNrm[idx * 3])
                            outFloats.add(tNrm[idx * 3 + 1])
                            outFloats.add(tNrm[idx * 3 + 2])
                        } else {
                            outFloats.add(fx); outFloats.add(fy); outFloats.add(fz)
                        }
                        outFloats.add(cr); outFloats.add(cg); outFloats.add(cb)
                        if (uvArr != null && idx * 2 + 1 < uvArr.size) {
                            outFloats.add(uvArr[idx * 2])
                            outFloats.add(uvArr[idx * 2 + 1])
                        } else {
                            outFloats.add(0f); outFloats.add(0f)
                        }
                    }
                    if (mirrorX) {
                        if (normArr == null) { fx = -fx; fy = -fy; fz = -fz }
                        emit(i0); emit(i2); emit(i1)
                    } else {
                        emit(i0); emit(i1); emit(i2)
                    }
                }
                if (outFloats.isNotEmpty()) {
                    rawBatches.add(RawBatch(outFloats, bmp, outFloats.size / 33, matName))
                }
            }
        }

        fun traverseNode(nodeIdx: Int, parentMat: FloatArray) {
            if (nodeIdx < 0 || nodeIdx >= nodes.length()) return
            val node = nodes.getJSONObject(nodeIdx)
            val localMat = FloatArray(16)
            Matrix.setIdentityM(localMat, 0)

            val matArr = node.optJSONArray("matrix")
            if (matArr != null && matArr.length() == 16) {
                for (k in 0 until 16) localMat[k] = matArr.getDouble(k).toFloat()
            } else {
                val tr = node.optJSONArray("translation")
                if (tr != null && tr.length() >= 3) {
                    Matrix.translateM(localMat, 0, tr.getDouble(0).toFloat(), tr.getDouble(1).toFloat(), tr.getDouble(2).toFloat())
                }
                val rot = node.optJSONArray("rotation")
                if (rot != null && rot.length() >= 4) {
                    val rotM = quatToMatrix(
                        rot.getDouble(0).toFloat(),
                        rot.getDouble(1).toFloat(),
                        rot.getDouble(2).toFloat(),
                        rot.getDouble(3).toFloat()
                    )
                    val tmp = FloatArray(16)
                    Matrix.multiplyMM(tmp, 0, localMat, 0, rotM, 0)
                    System.arraycopy(tmp, 0, localMat, 0, 16)
                }
                val sc = node.optJSONArray("scale")
                if (sc != null && sc.length() >= 3) {
                    Matrix.scaleM(localMat, 0, sc.getDouble(0).toFloat(), sc.getDouble(1).toFloat(), sc.getDouble(2).toFloat())
                }
            }

            val worldMat = FloatArray(16)
            Matrix.multiplyMM(worldMat, 0, parentMat, 0, localMat, 0)

            val meshIdx = node.optInt("mesh", -1)
            if (meshIdx >= 0) processMesh(meshIdx, worldMat)

            val children = node.optJSONArray("children")
            if (children != null) {
                for (c in 0 until children.length()) {
                    traverseNode(children.getInt(c), worldMat)
                }
            }
        }

        val rootMat = FloatArray(16).apply {
            Matrix.setIdentityM(this, 0)
            if (preRotateYDeg != 0f) Matrix.rotateM(this, 0, preRotateYDeg, 0f, 1f, 0f)
            if (preRotateXDeg != 0f) Matrix.rotateM(this, 0, preRotateXDeg, 1f, 0f, 0f)
        }
        val scenes = root.optJSONArray("scenes")
        val sceneIdx = root.optInt("scene", 0)
        if (scenes != null && sceneIdx in 0 until scenes.length()) {
            val rootNodes = scenes.getJSONObject(sceneIdx).optJSONArray("nodes")
            if (rootNodes != null) {
                for (i in 0 until rootNodes.length()) {
                    traverseNode(rootNodes.getInt(i), rootMat)
                }
            }
        } else if (nodes.length() > 0) {
            for (i in 0 until nodes.length()) traverseNode(i, rootMat)
        } else {
            for (i in 0 until meshes.length()) processMesh(i, rootMat)
        }

        if (rawBatches.isEmpty() || !minX.isFinite()) return null

        val cx = (minX + maxX) * 0.5f
        val cy = if (centerY) (minY + maxY) * 0.5f else minY
        val cz = (minZ + maxZ) * 0.5f
        val widthX = (maxX - minX).coerceAtLeast(0.001f)
        val height = (maxY - minY).coerceAtLeast(0.001f)
        val depthZ = (maxZ - minZ).coerceAtLeast(0.001f)
        val extent = max(height, max(widthX, depthZ)).coerceAtLeast(0.001f)
        val normScale = when {
            normalizeByMaxDim -> targetHeightMeters / extent
            normalizeByHeightOnly -> targetHeightMeters / height
            else -> targetHeightMeters / max(height, extent * 0.65f)
        }
        val boundsSize = Vec3(widthX * normScale, height * normScale, depthZ * normScale)

        // Normalize coordinates and find Left / Right Glove centroids across Cloth/Glove batches
        var lGlvSumX = 0f; var lGlvSumY = 0f; var lGlvSumZ = 0f; var lGlvN = 0
        var rGlvSumX = 0f; var rGlvSumY = 0f; var rGlvSumZ = 0f; var rGlvN = 0

        for (batch in rawBatches) {
            val f = batch.floats
            var idx = 0
            while (idx < f.size) {
                f[idx] = (f[idx] - cx) * normScale
                f[idx + 1] = (f[idx + 1] - cy) * normScale
                f[idx + 2] = (f[idx + 2] - cz) * normScale
                idx += 11
            }
            if (extractFirstPersonParts) {
                val isClothGlove = batch.matName.contains("cloth") || batch.matName.contains("glove") || batch.matName.contains("sole")
                if (isClothGlove) {
                    var tIdx = 0
                    while (tIdx + 32 < f.size) {
                        val tx = (f[tIdx] + f[tIdx + 11] + f[tIdx + 22]) / 3f
                        val ty = (f[tIdx + 1] + f[tIdx + 12] + f[tIdx + 23]) / 3f
                        val tz = (f[tIdx + 2] + f[tIdx + 13] + f[tIdx + 24]) / 3f
                        val minTriY = minOf(f[tIdx + 1], f[tIdx + 12], f[tIdx + 23])
                        if (ty in 0.36f..0.85f && minTriY >= 0.34f) {
                            if (tx > 0f) {
                                lGlvSumX += tx; lGlvSumY += ty; lGlvSumZ += tz; lGlvN++
                            } else {
                                rGlvSumX += tx; rGlvSumY += ty; rGlvSumZ += tz; rGlvN++
                            }
                        }
                        tIdx += 33
                    }
                }
            }
        }

        val lCx = if (lGlvN > 0) lGlvSumX / lGlvN else 0.36f
        val lCy = if (lGlvN > 0) lGlvSumY / lGlvN else 0.56f
        val lCz = if (lGlvN > 0) lGlvSumZ / lGlvN else 0f
        val rCx = if (rGlvN > 0) rGlvSumX / rGlvN else -0.36f
        val rCy = if (rGlvN > 0) rGlvSumY / rGlvN else 0.56f
        val rCz = if (rGlvN > 0) rGlvSumZ / rGlvN else 0f

        fun toDirectFloatBuffer(list: List<Float>): FloatBuffer? {
            if (list.isEmpty()) return null
            val arr = list.toFloatArray()
            return ByteBuffer.allocateDirect(arr.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(arr); position(0) }
        }

        var totalTris = 0
        val finalPrimitives = rawBatches.map { batch ->
            val f = batch.floats
            val arr = f.toFloatArray()
            val buf = ByteBuffer.allocateDirect(arr.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(arr); position(0) }

            val isHeadOrEye = batch.matName.contains("eye") || batch.matName.contains("head")
            val isClothGlove = batch.matName.contains("cloth") || batch.matName.contains("glove") || batch.matName.contains("sole")

            val fpAllLegs = ArrayList<Float>(if (extractFirstPersonParts) f.size / 3 else 0)
            val fpLeftLeg = ArrayList<Float>(if (extractFirstPersonParts) f.size / 4 else 0)
            val fpRightLeg = ArrayList<Float>(if (extractFirstPersonParts) f.size / 4 else 0)
            val fpLeftGlv = ArrayList<Float>(if (extractFirstPersonParts) f.size / 4 else 0)
            val fpRightGlv = ArrayList<Float>(if (extractFirstPersonParts) f.size / 4 else 0)

            if (extractFirstPersonParts && !isHeadOrEye) {
                var tIdx = 0
                while (tIdx + 32 < f.size) {
                    val tx = (f[tIdx] + f[tIdx + 11] + f[tIdx + 22]) / 3f
                    val ty = (f[tIdx + 1] + f[tIdx + 12] + f[tIdx + 23]) / 3f
                    val minTriY = minOf(f[tIdx + 1], f[tIdx + 12], f[tIdx + 23])
                    val maxTriY = max(f[tIdx + 1], max(f[tIdx + 12], f[tIdx + 23]))

                    if (isClothGlove && ty in 0.36f..0.85f && minTriY >= 0.34f) {
                        val isLeft = tx > 0f
                        val gcX = if (isLeft) lCx else rCx
                        val gcY = if (isLeft) lCy else rCy
                        val gcZ = if (isLeft) lCz else rCz
                        val dst = if (isLeft) fpLeftGlv else fpRightGlv
                        for (v in 0 until 3) {
                            val base = tIdx + v * 11
                            val dx = f[base] - gcX
                            val dy = f[base + 1] - gcY
                            val dz = f[base + 2] - gcZ
                            // Pure rotation: cuff (+Y) -> +Z wrist, knuckles (-Y) -> -Z forward, thumb (+Z) -> +Y up
                            dst.add(-dx * 0.94f)
                            dst.add(dz * 0.94f)
                            dst.add(dy * 0.94f)
                            dst.add(-f[base + 3])
                            dst.add(f[base + 5])
                            dst.add(f[base + 4])
                            dst.add(f[base + 6]); dst.add(f[base + 7]); dst.add(f[base + 8])
                            dst.add(f[base + 9]); dst.add(f[base + 10])
                        }
                    } else {
                        val legMaxY = if (isClothGlove) 0.35f else 0.58f
                        if (ty <= legMaxY && maxTriY <= legMaxY + 0.03f) {
                            for (k in 0 until 33) fpAllLegs.add(f[tIdx + k])
                            val isLeft = tx >= 0f
                            val pivX = if (isLeft) 0.105f else -0.105f
                            val pivY = 0.58f
                            val dst = if (isLeft) fpLeftLeg else fpRightLeg
                            for (v in 0 until 3) {
                                val base = tIdx + v * 11
                                dst.add(f[base] - pivX)
                                dst.add(f[base + 1] - pivY)
                                dst.add(f[base + 2])
                                for (k in 3 until 11) dst.add(f[base + k])
                            }
                        }
                    }
                    tIdx += 33
                }
            }

            totalTris += batch.triCount
            GlbPrimitiveMesh(
                buffer = buf,
                vertexCount = arr.size / 11,
                bitmap = batch.bitmap,
                firstPersonBuffer = toDirectFloatBuffer(fpAllLegs),
                firstPersonVertexCount = fpAllLegs.size / 11,
                fpLeftLegBuffer = toDirectFloatBuffer(fpLeftLeg),
                fpLeftLegVertexCount = fpLeftLeg.size / 11,
                fpRightLegBuffer = toDirectFloatBuffer(fpRightLeg),
                fpRightLegVertexCount = fpRightLeg.size / 11,
                fpLeftGloveBuffer = toDirectFloatBuffer(fpLeftGlv),
                fpLeftGloveVertexCount = fpLeftGlv.size / 11,
                fpRightGloveBuffer = toDirectFloatBuffer(fpRightGlv),
                fpRightGloveVertexCount = fpRightGlv.size / 11,
                matName = batch.matName
            )
        }

        return GlbModel(
            name = displayName,
            primitives = finalPrimitives,
            totalTriangles = totalTris,
            boundsSize = boundsSize
        )
    }

    private fun readAccessorMeta(
        accessors: JSONArray,
        bufferViews: JSONArray,
        accIdx: Int
    ): Triple<Int, Int, Int>? {
        if (accIdx < 0 || accIdx >= accessors.length()) return null
        val acc = accessors.getJSONObject(accIdx)
        val bvIdx = acc.optInt("bufferView", -1)
        if (bvIdx < 0 || bvIdx >= bufferViews.length()) return null
        val bv = bufferViews.getJSONObject(bvIdx)
        val baseOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val stride = bv.optInt("byteStride", 0)
        val count = acc.optInt("count", 0)
        return Triple(baseOffset, stride, count)
    }

    private fun readVec3Accessor(
        accessors: JSONArray,
        bufferViews: JSONArray,
        binBuf: ByteBuffer,
        accIdx: Int
    ): FloatArray? {
        val acc = accessors.optJSONObject(accIdx) ?: return null
        if (acc.optInt("componentType", 5126) != 5126) return null
        val (baseOffset, byteStride, count) = readAccessorMeta(accessors, bufferViews, accIdx) ?: return null
        val step = if (byteStride > 0) byteStride else 12
        val out = FloatArray(count * 3)
        for (i in 0 until count) {
            val pos = baseOffset + i * step
            if (pos + 12 > binBuf.limit()) break
            out[i * 3] = binBuf.getFloat(pos)
            out[i * 3 + 1] = binBuf.getFloat(pos + 4)
            out[i * 3 + 2] = binBuf.getFloat(pos + 8)
        }
        return out
    }

    private fun readVec2Accessor(
        accessors: JSONArray,
        bufferViews: JSONArray,
        binBuf: ByteBuffer,
        accIdx: Int
    ): FloatArray? {
        val acc = accessors.optJSONObject(accIdx) ?: return null
        if (acc.optInt("componentType", 5126) != 5126) return null
        val (baseOffset, byteStride, count) = readAccessorMeta(accessors, bufferViews, accIdx) ?: return null
        val step = if (byteStride > 0) byteStride else 8
        val out = FloatArray(count * 2)
        for (i in 0 until count) {
            val pos = baseOffset + i * step
            if (pos + 8 > binBuf.limit()) break
            out[i * 2] = binBuf.getFloat(pos)
            out[i * 2 + 1] = binBuf.getFloat(pos + 4)
        }
        return out
    }

    private fun readIndicesAccessor(
        accessors: JSONArray,
        bufferViews: JSONArray,
        binBuf: ByteBuffer,
        accIdx: Int
    ): IntArray? {
        val acc = accessors.optJSONObject(accIdx) ?: return null
        val compType = acc.optInt("componentType", 5123)
        val (baseOffset, byteStride, count) = readAccessorMeta(accessors, bufferViews, accIdx) ?: return null
        val out = IntArray(count)
        when (compType) {
            5121 -> { // UNSIGNED_BYTE
                val step = if (byteStride > 0) byteStride else 1
                for (i in 0 until count) out[i] = binBuf.get(baseOffset + i * step).toInt() and 0xFF
            }
            5123 -> { // UNSIGNED_SHORT
                val step = if (byteStride > 0) byteStride else 2
                for (i in 0 until count) out[i] = binBuf.getShort(baseOffset + i * step).toInt() and 0xFFFF
            }
            5125 -> { // UNSIGNED_INT
                val step = if (byteStride > 0) byteStride else 4
                for (i in 0 until count) out[i] = binBuf.getInt(baseOffset + i * step)
            }
            else -> return null
        }
        return out
    }

    private fun quatToMatrix(qx: Float, qy: Float, qz: Float, qw: Float): FloatArray {
        val m = FloatArray(16)
        val xx = qx * qx; val yy = qy * qy; val zz = qz * qz
        val xy = qx * qy; val xz = qx * qz; val yz = qy * qz
        val wx = qw * qx; val wy = qw * qy; val wz = qw * qz
        m[0] = 1f - 2f * (yy + zz); m[4] = 2f * (xy - wz); m[8] = 2f * (xz + wy); m[12] = 0f
        m[1] = 2f * (xy + wz); m[5] = 1f - 2f * (xx + zz); m[9] = 2f * (yz - wx); m[13] = 0f
        m[2] = 2f * (xz - wy); m[6] = 2f * (yz + wx); m[10] = 1f - 2f * (xx + yy); m[14] = 0f
        m[3] = 0f; m[7] = 0f; m[11] = 0f; m[15] = 1f
        return m
    }
}

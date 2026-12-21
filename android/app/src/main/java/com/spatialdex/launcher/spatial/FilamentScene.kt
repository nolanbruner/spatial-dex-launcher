package com.spatialdex.launcher.spatial

import android.view.SurfaceView
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.VertexBuffer
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PoseSource
import com.spatialdex.launcher.domain.ViewReferenceFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/**
 * Filament 3DoF scene: dark studio skybox, head-compensated camera, curved Dex panel mesh.
 */
class FilamentScene(
    surfaceView: SurfaceView,
    private val poseProvider: () -> HeadPoseSnapshot,
    private val viewReference: () -> ViewReferenceFrame,
) {
    private val modelViewer = ModelViewer(surfaceView)
    private val engine: Engine = modelViewer.engine
    private val scene: Scene = modelViewer.scene
    private val camera = modelViewer.camera
    private val ubershaderProvider = UbershaderProvider(engine)
    private val panelEntity = EntityManager.get().create()
    private var panelMaterial: com.google.android.filament.MaterialInstance? = null

    init {
        Utils.init()
        scene.skybox =
            Skybox.Builder().color(0.03f, 0.03f, 0.07f, 1f).build(engine)
        camera.setExposure(16f, 1 / 125f, 100f)
        camera.setLensProjection(45.0, 16.0 / 9.0, 0.1, 50.0)
        buildCurvedPanel()
    }

    fun onFrame(frameTimeNanos: Long) {
        updateCamera()
        modelViewer.render(frameTimeNanos)
    }

    private fun updateCamera() {
        val raw = poseProvider()
        if (raw.source == PoseSource.Stale) return
        val pose = viewReference().apply(raw)
        val (iqw, iqx, iqy, iqz) = inverseQuaternion(pose.qw, pose.qx, pose.qy, pose.qz)
        val forward = rotateVectorByQuat(0f, 0f, -1f, iqw, iqx, iqy, iqz)
        val up = rotateVectorByQuat(0f, 1f, 0f, iqw, iqx, iqy, iqz)
        val eyeX = -forward[0] * 0.05f
        val eyeY = -forward[1] * 0.05f
        val eyeZ = -forward[2] * 0.05f
        val tcx = eyeX + forward[0]
        val tcy = eyeY + forward[1]
        val tcz = eyeZ + forward[2]
        camera.lookAt(
            eyeX.toDouble(),
            eyeY.toDouble(),
            eyeZ.toDouble(),
            tcx.toDouble(),
            tcy.toDouble(),
            tcz.toDouble(),
            up[0].toDouble(),
            up[1].toDouble(),
            up[2].toDouble(),
        )
    }

    private fun buildCurvedPanel() {
        val segments = 28
        val arcDeg = 72f
        val radius = 2.6f
        val halfH = 0.65f
        val startRad = Math.toRadians((-arcDeg / 2f).toDouble())
        val stepRad = Math.toRadians((arcDeg / segments).toDouble())

        val verts = FloatArray((segments + 1) * 2 * 3)
        var vi = 0
        for (i in 0..segments) {
            val theta = startRad + stepRad * i
            val x = sin(theta) * radius
            val z = -cos(theta) * radius
            verts[vi++] = x.toFloat()
            verts[vi++] = -halfH
            verts[vi++] = z.toFloat()
            verts[vi++] = x.toFloat()
            verts[vi++] = halfH
            verts[vi++] = z.toFloat()
        }

        val vertCount = (segments + 1) * 2
        val indices = ShortArray(segments * 6)
        var ii = 0
        for (s in 0 until segments) {
            val lb = (s * 2).toShort()
            val lt = (s * 2 + 1).toShort()
            val rb = ((s + 1) * 2).toShort()
            val rt = ((s + 1) * 2 + 1).toShort()
            indices[ii++] = lb
            indices[ii++] = rb
            indices[ii++] = lt
            indices[ii++] = lt
            indices[ii++] = rb
            indices[ii++] = rt
        }

        val vertexBuffer =
            VertexBuffer.Builder()
                .vertexCount(vertCount)
                .bufferCount(1)
                .attribute(
                    VertexBuffer.VertexAttribute.POSITION,
                    0,
                    VertexBuffer.AttributeType.FLOAT3,
                    0,
                    12,
                )
                .build(engine)
        vertexBuffer.setBufferAt(
            engine,
            0,
            ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).also {
                it.asFloatBuffer().put(verts)
                it.rewind()
            },
        )

        val indexBuffer =
            IndexBuffer.Builder()
                .indexCount(indices.size)
                .bufferType(IndexBuffer.Builder.IndexType.USHORT)
                .build(engine)
        indexBuffer.setBuffer(
            engine,
            ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).also {
                it.asShortBuffer().put(indices)
                it.rewind()
            },
        )

        val materialKey =
            MaterialProvider.MaterialKey().apply {
                unlit = true
                doubleSided = true
            }
        val mat =
            checkNotNull(
                ubershaderProvider.createMaterialInstance(materialKey, intArrayOf(0), "", ""),
            ) { "UbershaderProvider failed to create panel material" }
        mat.setParameter("baseColorFactor", 0.12f, 0.16f, 0.32f, 1.0f)
        panelMaterial = mat
        RenderableManager.Builder(1)
            .boundingBox(Box(-3f, -1f, -4f, 3f, 1f, 0.5f))
            .material(0, mat)
            .geometry(
                0,
                RenderableManager.PrimitiveType.TRIANGLES,
                vertexBuffer,
                indexBuffer,
            )
            .culling(false)
            .receiveShadows(false)
            .castShadows(false)
            .build(engine, panelEntity)
        scene.addEntity(panelEntity)
    }

    fun destroy() {
        scene.removeEntity(panelEntity)
        panelMaterial?.let { engine.destroyMaterialInstance(it) }
        panelMaterial = null
        EntityManager.get().destroy(panelEntity)
        ubershaderProvider.destroyMaterials()
        ubershaderProvider.destroy()
        modelViewer.destroyModel()
    }

    private data class Quat4(val w: Float, val x: Float, val y: Float, val z: Float)

    private fun inverseQuaternion(w: Float, x: Float, y: Float, z: Float): Quat4 {
        val len2 = w * w + x * x + y * y + z * z
        if (len2 < 1e-8f) return Quat4(1f, 0f, 0f, 0f)
        val inv = 1f / len2
        return Quat4(w * inv, -x * inv, -y * inv, -z * inv)
    }

    private fun rotateVectorByQuat(
        vx: Float,
        vy: Float,
        vz: Float,
        qw: Float,
        qx: Float,
        qy: Float,
        qz: Float,
    ): FloatArray {
        val ix = qw * vx + qy * vz - qz * vy
        val iy = qw * vy + qz * vx - qx * vz
        val iz = qw * vz + qx * vy - qy * vx
        val iw = -qx * vx - qy * vy - qz * vz
        return floatArrayOf(
            ix * qw + iw * -qx + iy * -qz - iz * -qy,
            iy * qw + iw * -qy + iz * -qx - ix * -qz,
            iz * qw + iw * -qz + ix * -qy - iy * -qx,
        )
    }
}
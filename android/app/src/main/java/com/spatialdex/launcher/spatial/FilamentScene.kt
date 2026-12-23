package com.spatialdex.launcher.spatial

import android.view.Display
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Fence
import com.google.android.filament.IndexBuffer
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.UbershaderProvider
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.ViewReferenceFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/**
 * Filament 3DoF scene on a [SurfaceView]. Does not use [com.google.android.filament.utils.ModelViewer]
 * because its render path overwrites the camera from a fixed orbit manipulator each frame.
 */
class FilamentScene(
    private val surfaceView: SurfaceView,
    private val presentationDisplay: Display,
    private val poseProvider: () -> HeadPoseSnapshot,
    private val viewReference: () -> ViewReferenceFrame,
) {
    init {
        FilamentInit.ensureLoaded()
    }

    val engine: Engine = Engine.create()
    private val renderer: Renderer = engine.createRenderer()
    val scene: Scene = engine.createScene()
    val camera: Camera =
        engine.createCamera(engine.entityManager.create()).apply {
            setExposure(16f, 1 / 125f, 100f)
        }
    val view: View =
        engine.createView().apply {
            scene = this@FilamentScene.scene
            camera = this@FilamentScene.camera
            isPostProcessingEnabled = false
            bloomOptions = bloomOptions.apply { enabled = false }
        }

    private val ubershaderProvider = UbershaderProvider(engine)
    private val panelEntity = EntityManager.get().create()
    private var panelMaterial: com.google.android.filament.MaterialInstance? = null
    @Volatile private var destroyed = false

    private val displayHelper = DisplayHelper(surfaceView.context)
    private val uiHelper =
        UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
            renderCallback = SurfaceCallback()
            attachTo(surfaceView)
        }
    private var swapChain: SwapChain? = null

    init {
        scene.skybox = Skybox.Builder().color(0.12f, 0.14f, 0.22f, 1f).build(engine)
        camera.setLensProjection(45.0, 16.0 / 9.0, 0.1, 50.0)
        buildCurvedPanel()
    }

    fun onSurfaceResize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val aspect = width.toDouble() / height.toDouble()
        camera.setLensProjection(45.0, aspect, 0.1, 50.0)
        view.viewport = Viewport(0, 0, width, height)
    }

    fun onFrame(frameTimeNanos: Long) {
        if (destroyed || !uiHelper.isReadyToRender) return
        val swap = swapChain ?: return
        HeadPoseCamera.applyWorldLock(camera, poseProvider(), viewReference())
        if (renderer.beginFrame(swap, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    private fun buildCurvedPanel() {
        val segments = 28
        val arcDeg = 72f
        val radius = 2.6f
        val halfH = 0.65f
        val startRad = Math.toRadians((-arcDeg / 2f).toDouble())
        val stepRad = Math.toRadians((arcDeg / segments).toDouble())

        val vertCount = (segments + 1) * 2
        data class PanelVert(val x: Float, val y: Float, val z: Float, val u: Float, val v: Float)
        val panelVerts = ArrayList<PanelVert>(vertCount)
        for (i in 0..segments) {
            val theta = startRad + stepRad * i
            val x = sin(theta) * radius.toDouble()
            val z = -cos(theta) * radius.toDouble()
            val u = i.toFloat() / segments.toFloat()
            panelVerts.add(PanelVert(x.toFloat(), -halfH, z.toFloat(), u, 0f))
            panelVerts.add(PanelVert(x.toFloat(), halfH, z.toFloat(), u, 1f))
        }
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

        val packed =
            ByteBuffer.allocateDirect(vertCount * 28).order(ByteOrder.nativeOrder()).also { buf ->
                for (v in panelVerts) {
                    buf.putFloat(v.x)
                    buf.putFloat(v.y)
                    buf.putFloat(v.z)
                    buf.putFloat(v.u)
                    buf.putFloat(v.v)
                    repeat(4) {
                        buf.put(0xFF.toByte())
                    }
                }
                buf.rewind()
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
                    28,
                )
                .attribute(
                    VertexBuffer.VertexAttribute.UV0,
                    0,
                    VertexBuffer.AttributeType.FLOAT2,
                    12,
                    28,
                )
                .attribute(
                    VertexBuffer.VertexAttribute.COLOR,
                    0,
                    VertexBuffer.AttributeType.UBYTE4,
                    20,
                    28,
                )
                .normalized(VertexBuffer.VertexAttribute.COLOR)
                .build(engine)
        vertexBuffer.setBufferAt(engine, 0, packed)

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
                hasVertexColors = true
            }
        val mat =
            checkNotNull(
                ubershaderProvider.createMaterialInstance(materialKey, intArrayOf(), "panel", ""),
            ) { "UbershaderProvider failed to create panel material" }
        mat.setParameter("baseColorFactor", 0.10f, 0.26f, 0.86f, 1.0f)
        mat.setParameter("emissiveFactor", 0.08f, 0.14f, 0.35f)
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
        if (destroyed) return
        destroyed = true
        uiHelper.detach()
        scene.removeEntity(panelEntity)
        panelMaterial?.let { engine.destroyMaterialInstance(it) }
        panelMaterial = null
        EntityManager.get().destroy(panelEntity)
        ubershaderProvider.destroyMaterials()
        ubershaderProvider.destroy()
        swapChain?.let { engine.destroySwapChain(it) }
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(camera.entity)
        EntityManager.get().destroy(camera.entity)
        engine.destroy()
    }

    private inner class SurfaceCallback : UiHelper.RendererCallback {
        override fun onNativeWindowChanged(surface: Surface) {
            swapChain?.let { engine.destroySwapChain(it) }
            swapChain = engine.createSwapChain(surface)
            displayHelper.attach(renderer, presentationDisplay)
        }

        override fun onDetachedFromSurface() {
            displayHelper.detach()
            swapChain?.let {
                engine.destroySwapChain(it)
                engine.flushAndWait()
                swapChain = null
            }
        }

        override fun onResized(width: Int, height: Int) {
            onSurfaceResize(width, height)
            val fence = engine.createFence()
            fence.wait(Fence.Mode.FLUSH, Fence.WAIT_FOR_EVER)
            engine.destroyFence(fence)
        }
    }
}
package com.spatialdex.launcher.spatial

import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Fence
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.Stream
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.UbershaderProvider
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PanelContentMode
import com.spatialdex.launcher.domain.PanelGeometryMode
import com.spatialdex.launcher.domain.ViewReferenceFrame
import com.spatialdex.launcher.media.PanelVideoPlayer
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
    private val panelGeometryMode: PanelGeometryMode = PanelGeometryMode.Curved,
    private val onPanelModeChanged: (PanelContentMode) -> Unit = {},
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
    private var placeholderMaterial: MaterialInstance? = null
    @Volatile private var panelContentMode: PanelContentMode = PanelContentMode.PlaceholderSolid
    private var videoMaterial: Material? = null
    private var videoMaterialInstance: MaterialInstance? = null
    private var oesVideo: OesVideoSurface? = null
    private var panelVideoPlayer: PanelVideoPlayer? = null
    @Volatile private var pendingVideoActivation = false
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
        // Slightly wider than 45° so the cylindrical panel reads as one screen, not two facets.
        camera.setLensProjection(58.0, 16.0 / 9.0, 0.1, 50.0)
        when (panelGeometryMode) {
            PanelGeometryMode.Curved -> buildCurvedPanel()
            PanelGeometryMode.FlatDebug -> buildFlatPanel()
        }
        loadVideoMaterial()
        Log.i(TAG, "Scene init geometry=$panelGeometryMode")
    }

    fun bindPanelVideoPlayer(player: PanelVideoPlayer) {
        panelVideoPlayer = player
    }

    fun requestVideoActivation() {
        pendingVideoActivation = true
    }

    fun panelContentMode(): PanelContentMode = panelContentMode

    fun onSurfaceResize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val aspect = width.toDouble() / height.toDouble()
        camera.setLensProjection(58.0, aspect, 0.1, 50.0)
        view.viewport = Viewport(0, 0, width, height)
    }

    fun onFrame(frameTimeNanos: Long) {
        if (destroyed || !uiHelper.isReadyToRender) return
        val swap = swapChain ?: return
        if (pendingVideoActivation && panelContentMode == PanelContentMode.PlaceholderSolid) {
            pendingVideoActivation = false
            activateVideoPipeline()
        }
        HeadPoseCamera.applyWorldLock(camera, poseProvider(), viewReference())
        if (renderer.beginFrame(swap, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    fun detachVideoSurface() {
        panelVideoPlayer?.pause()
        panelVideoPlayer?.detachSurfaceBlocking()
    }

    private fun loadVideoMaterial() {
        try {
            val bytes =
                surfaceView.context.assets.open("materials/video_panel.filamat").use { stream ->
                    stream.readBytes()
                }
            val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
            buffer.put(bytes)
            buffer.flip()
            videoMaterial =
                Material.Builder().payload(buffer, buffer.remaining()).build(engine)
            videoMaterialInstance = videoMaterial?.createInstance()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load video_panel.filamat", t)
        }
    }

    private fun activateVideoPipeline() {
        val videoMatInst = videoMaterialInstance ?: return
        if (destroyed) return
        teardownOesVideo(keepPlaceholder = true)
        try {
            val surfaceTexture = SurfaceTexture(0).also { it.detachFromGLContext() }
            val surface = Surface(surfaceTexture)
            val stream = Stream.Builder().stream(surfaceTexture).build(engine)
            val texture =
                Texture.Builder()
                    .sampler(Texture.Sampler.SAMPLER_EXTERNAL)
                    .format(Texture.InternalFormat.RGB8)
                    .build(engine)
            texture.setExternalStream(engine, stream)
            val sampler =
                TextureSampler(
                    TextureSampler.MinFilter.LINEAR,
                    TextureSampler.MagFilter.LINEAR,
                    TextureSampler.WrapMode.CLAMP_TO_EDGE,
                )
            videoMatInst.setParameter("videoTexture", texture, sampler)
            val rm = engine.renderableManager
            val instance = rm.getInstance(panelEntity)
            rm.setMaterialInstanceAt(instance, 0, videoMatInst)
            oesVideo =
                OesVideoSurface(surfaceTexture, surface, stream, texture, ready = true).also {
                    Log.i(TAG, "OES video surface ready geometry=$panelGeometryMode")
                }
            panelContentMode = PanelContentMode.VideoOes
            onPanelModeChanged(panelContentMode)
            panelVideoPlayer?.attachSurface(surface)
        } catch (t: Throwable) {
            Log.e(TAG, "activateVideoPipeline failed", t)
        }
    }

    private fun teardownOesVideo(keepPlaceholder: Boolean) {
        oesVideo?.let { oes ->
            oes.ready = false
            panelVideoPlayer?.detachSurfaceBlocking()
            oes.surface.release()
            oes.surfaceTexture.release()
            engine.destroyStream(oes.filamentStream)
            engine.destroyTexture(oes.filamentTexture)
        }
        oesVideo = null
        val placeholder = placeholderMaterial
        if (keepPlaceholder && placeholder != null) {
            val rm = engine.renderableManager
            val instance = rm.getInstance(panelEntity)
            rm.setMaterialInstanceAt(instance, 0, placeholder)
            panelContentMode = PanelContentMode.PlaceholderSolid
            onPanelModeChanged(panelContentMode)
        }
    }

    private data class PanelVert(val x: Float, val y: Float, val z: Float, val u: Float, val v: Float)

    /**
     * OpenXR-style cylinder (same mapping as DisplayXR / XrCompositionLayerCylinderKHR):
     * x=sin(a)*r, z=-cos(a)*r, height=(centralAngle*r)/aspectRatio.
     * U continuous along the arc; V flipped for OES (bottom=1, top=0).
     */
    private fun buildCurvedPanel() {
        val segments = 64
        val centralAngle = Math.toRadians(90.0).toFloat()
        val radius = 2.0f
        val aspectRatio = 16f / 9f
        // OpenXR cylinder: total height = (centralAngle * radius) / aspectRatio
        val halfH = (centralAngle * radius) / aspectRatio * 0.5f
        val halfAngle = centralAngle * 0.5f

        val vertCount = (segments + 1) * 2
        val panelVerts = ArrayList<PanelVert>(vertCount)
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (i in 0..segments) {
            val t = i.toFloat() / segments.toFloat()
            val a = -halfAngle + t * centralAngle
            val x = sin(a.toDouble()).toFloat() * radius
            val z = -cos(a.toDouble()).toFloat() * radius
            val u = 1f - t
            panelVerts.add(PanelVert(x, -halfH, z, u, 0f))
            panelVerts.add(PanelVert(x, halfH, z, u, 1f))
            minX = minOf(minX, x)
            maxX = maxOf(maxX, x)
            minZ = minOf(minZ, z)
            maxZ = maxOf(maxZ, z)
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
        val cx = (minX + maxX) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val hx = (maxX - minX) * 0.5f + 0.05f
        val hz = (maxZ - minZ) * 0.5f + 0.05f
        mountPanelRenderable(panelVerts, indices, Box(cx, 0f, cz, hx, halfH + 0.05f, hz))
    }

    /** Single front-facing quad for A/B debug (same UV convention as curved). */
    private fun buildFlatPanel() {
        val halfW = 1.6f
        val halfH = halfW * 9f / 16f
        val z = -2.0f
        val panelVerts =
            listOf(
                PanelVert(-halfW, -halfH, z, 1f, 0f),
                PanelVert(halfW, -halfH, z, 0f, 0f),
                PanelVert(-halfW, halfH, z, 1f, 1f),
                PanelVert(halfW, halfH, z, 0f, 1f),
            )
        // Two triangles sharing the diagonal: LB-RB-LT and LT-RB-RT.
        val indices = shortArrayOf(0, 1, 2, 2, 1, 3)
        mountPanelRenderable(panelVerts, indices, Box(0f, 0f, z, halfW, halfH, 0.05f))
    }

    private fun mountPanelRenderable(
        panelVerts: List<PanelVert>,
        indices: ShortArray,
        bounds: Box,
    ) {
        val vertCount = panelVerts.size
        // float3 + float2 + ubyte4 = 24 bytes (was wrongly declared as 28 → scrambled mesh).
        val stride = 24
        val packed =
            ByteBuffer.allocateDirect(vertCount * stride).order(ByteOrder.nativeOrder()).also { buf ->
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
                    stride,
                )
                .attribute(
                    VertexBuffer.VertexAttribute.UV0,
                    0,
                    VertexBuffer.AttributeType.FLOAT2,
                    12,
                    stride,
                )
                .attribute(
                    VertexBuffer.VertexAttribute.UV1,
                    0,
                    VertexBuffer.AttributeType.FLOAT2,
                    12,
                    stride,
                )
                .attribute(
                    VertexBuffer.VertexAttribute.COLOR,
                    0,
                    VertexBuffer.AttributeType.UBYTE4,
                    20,
                    stride,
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
        placeholderMaterial = mat
        RenderableManager.Builder(1)
            .boundingBox(bounds)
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
        detachVideoSurface()
        teardownOesVideo(keepPlaceholder = false)
        videoMaterialInstance?.let { engine.destroyMaterialInstance(it) }
        videoMaterialInstance = null
        videoMaterial?.let { engine.destroyMaterial(it) }
        videoMaterial = null
        uiHelper.detach()
        scene.removeEntity(panelEntity)
        placeholderMaterial?.let { engine.destroyMaterialInstance(it) }
        placeholderMaterial = null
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

    companion object {
        private const val TAG = "FilamentScene"
    }
}
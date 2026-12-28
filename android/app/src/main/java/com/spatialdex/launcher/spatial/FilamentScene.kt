package com.spatialdex.launcher.spatial

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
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
    val engine: Engine =
        run {
            FilamentInit.ensureLoaded()
            Engine.create()
        }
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
    private var externalPanel: ExternalPanelSurface? = null
    private var panelVideoPlayer: PanelVideoPlayer? = null
    private var appSurfaceAttach: ((Surface) -> Unit)? = null
    private var appSurfaceDetach: (() -> Unit)? = null
    @Volatile private var pendingVideoActivation = false
    @Volatile private var pendingAppActivation = false
    @Volatile private var destroyed = false

    private val displayHelper = DisplayHelper(surfaceView.context)
    // Presentation owns SurfaceHolder; do not also attach UiHelper (double-owner → black HDMI).
    private var swapChain: SwapChain? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var frameLogCounter = 0
    private var framesDrawn = 0
    private var framesSkipped = 0
    /** Video OES needs U mirrored; VirtualDisplay content usually does not. */
    private var mirrorPanelU = true

    init {
        // Bright sky so a live Filament swap chain is obvious on glasses (not pure black).
        scene.skybox = Skybox.Builder().color(0.35f, 0.55f, 0.85f, 1f).build(engine)
        // Slightly wider than 45° so the cylindrical panel reads as one screen, not two facets.
        camera.setLensProjection(58.0, 16.0 / 9.0, 0.1, 50.0)
        remountPanelGeometry(mirrorU = true)
        loadVideoMaterial()
        Log.i(TAG, "Scene init geometry=$panelGeometryMode (no UiHelper)")
    }

    private fun remountPanelGeometry(mirrorU: Boolean) {
        mirrorPanelU = mirrorU
        when (panelGeometryMode) {
            PanelGeometryMode.Curved -> buildCurvedPanel(mirrorU)
            PanelGeometryMode.FlatDebug -> buildFlatPanel(mirrorU)
        }
    }

    fun isRenderReady(): Boolean = !destroyed && swapChain != null

    fun bindPresentationSurface(surface: Surface) {
        bindSwapChain(surface)
    }

    fun bindPanelVideoPlayer(player: PanelVideoPlayer) {
        panelVideoPlayer = player
    }

    fun requestVideoActivation() {
        pendingAppActivation = false
        pendingVideoActivation = true
        scheduleDrainActivations()
    }

    fun requestAppSurfaceActivation(
        onAttach: (Surface) -> Unit,
        onDetach: () -> Unit,
    ) {
        pendingVideoActivation = false
        appSurfaceAttach = onAttach
        appSurfaceDetach = onDetach
        pendingAppActivation = true
        Log.i(TAG, "requestAppSurfaceActivation queued swap=${swapChain != null}")
        scheduleDrainActivations()
    }

    private fun scheduleDrainActivations() {
        if (destroyed) return
        surfaceView.post {
            if (!destroyed) drainPendingActivations()
        }
    }

    fun panelContentMode(): PanelContentMode = panelContentMode

    fun externalPanelSurface(): ExternalPanelSurface? = externalPanel

    fun onSurfaceResize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val aspect = width.toDouble() / height.toDouble()
        camera.setLensProjection(58.0, aspect, 0.1, 50.0)
        view.viewport = Viewport(0, 0, width, height)
    }

    fun onFrame(frameTimeNanos: Long) {
        if (destroyed) return
        if (pendingVideoActivation || pendingAppActivation) {
            drainPendingActivations()
        }
        val swap = swapChain
        if (swap == null) {
            if (++frameLogCounter % 120 == 1) {
                Log.w(TAG, "onFrame: no SwapChain yet (HDMI Presentation surface not bound)")
            }
            return
        }
        externalPanel?.takeIf { it.ready }?.updateIfNeeded()
        HeadPoseCamera.applyWorldLock(camera, poseProvider(), viewReference())
        if (renderer.beginFrame(swap, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
            framesDrawn++
        } else {
            framesSkipped++
        }
        if (++frameLogCounter % 120 == 0) {
            Log.i(
                TAG,
                "frames drawn=$framesDrawn skipped=$framesSkipped " +
                    "viewport=${view.viewport.width}x${view.viewport.height} " +
                    "display=${presentationDisplay.displayId}",
            )
            Log.i(
                "SpatialDex",
                "Filament drawing display=${presentationDisplay.displayId} " +
                    "drawn=$framesDrawn skipped=$framesSkipped",
            )
        }
    }

    private fun drainPendingActivations() {
        if (destroyed || swapChain == null) return
        if (pendingVideoActivation && activateExternalPipeline(PanelContentMode.VideoOes)) {
            pendingVideoActivation = false
        }
        if (pendingAppActivation && activateExternalPipeline(PanelContentMode.AppSurface)) {
            pendingAppActivation = false
        }
    }

    fun detachVideoSurface() {
        panelVideoPlayer?.pause()
        panelVideoPlayer?.detachSurfaceBlocking()
        appSurfaceDetach?.let { detach ->
            mainHandler.post { detach() }
        }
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

    private fun activateExternalPipeline(mode: PanelContentMode): Boolean {
        val videoMatInst = videoMaterialInstance
        if (videoMatInst == null) {
            Log.w(TAG, "External pipeline not ready (video material missing) mode=$mode")
            return false
        }
        if (destroyed) return false
        teardownExternalPanel(keepPlaceholder = true)
        return try {
            // Remount UVs before binding the external material (remount resets placeholder mat).
            when (mode) {
                PanelContentMode.VideoOes -> remountPanelGeometry(mirrorU = true)
                PanelContentMode.AppSurface -> remountPanelGeometry(mirrorU = false)
                else -> Unit
            }
            val panel = ExternalPanelSurface.create(engine, videoMatInst)
            val rm = engine.renderableManager
            val instance = rm.getInstance(panelEntity)
            rm.setMaterialInstanceAt(instance, 0, videoMatInst)
            externalPanel = panel
            panelContentMode = mode
            onPanelModeChanged(panelContentMode)
            when (mode) {
                PanelContentMode.VideoOes ->
                    mainHandler.post { panelVideoPlayer?.attachSurface(panel.surface) }
                PanelContentMode.AppSurface -> {
                    val attach = appSurfaceAttach
                    if (attach != null) {
                        mainHandler.post {
                            Log.i(TAG, "App surface attach on main")
                            attach(panel.surface)
                        }
                    }
                }
                else -> Unit
            }
            Log.i(TAG, "External panel ready mode=$mode geometry=$panelGeometryMode")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "activateExternalPipeline failed mode=$mode", t)
            false
        }
    }

    private fun teardownExternalPanel(keepPlaceholder: Boolean) {
        externalPanel?.let { panel ->
            panel.ready = false
            panelVideoPlayer?.detachSurfaceBlocking()
            // Drop VirtualDisplay before releasing the OES Surface it writes into.
            appSurfaceDetach?.invoke()
            panel.release(engine)
        }
        externalPanel = null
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
     * [mirrorU] true for video/camera OES; false for VirtualDisplay (avoids RTL text).
     */
    private fun buildCurvedPanel(mirrorU: Boolean = true) {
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
            val u = if (mirrorU) 1f - t else t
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
    private fun buildFlatPanel(mirrorU: Boolean = true) {
        val halfW = 1.6f
        val halfH = halfW * 9f / 16f
        val z = -2.0f
        val uL = if (mirrorU) 1f else 0f
        val uR = if (mirrorU) 0f else 1f
        val panelVerts =
            listOf(
                PanelVert(-halfW, -halfH, z, uL, 0f),
                PanelVert(halfW, -halfH, z, uR, 0f),
                PanelVert(-halfW, halfH, z, uL, 1f),
                PanelVert(halfW, halfH, z, uR, 1f),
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
        mat.setParameter("baseColorFactor", 0.15f, 0.55f, 1.0f, 1.0f)
        mat.setParameter("emissiveFactor", 0.35f, 0.55f, 1.0f)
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
        teardownExternalPanel(keepPlaceholder = false)
        videoMaterialInstance?.let { engine.destroyMaterialInstance(it) }
        videoMaterialInstance = null
        videoMaterial?.let { engine.destroyMaterial(it) }
        videoMaterial = null
        releaseSwapChain()
        scene.removeEntity(panelEntity)
        placeholderMaterial?.let { engine.destroyMaterialInstance(it) }
        placeholderMaterial = null
        EntityManager.get().destroy(panelEntity)
        ubershaderProvider.destroyMaterials()
        ubershaderProvider.destroy()
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(camera.entity)
        EntityManager.get().destroy(camera.entity)
        engine.destroy()
    }

    private fun bindSwapChain(surface: Surface) {
        if (destroyed || !surface.isValid) return
        swapChain?.let { engine.destroySwapChain(it) }
        swapChain = engine.createSwapChain(surface)
        displayHelper.attach(renderer, presentationDisplay)
        Log.i(TAG, "SwapChain bound display=${presentationDisplay.displayId}")
        Log.i("SpatialDex", "SwapChain bound display=${presentationDisplay.displayId}")
        drainPendingActivations()
    }

    private fun releaseSwapChain() {
        displayHelper.detach()
        swapChain?.let {
            engine.destroySwapChain(it)
            engine.flushAndWait()
            swapChain = null
        }
    }

    companion object {
        private const val TAG = "FilamentScene"

        init {
            // Runs before any instance property initializers (Engine.create()).
            FilamentInit.ensureLoaded()
        }
    }
}
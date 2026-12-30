package com.spatialdex.launcher.spatial

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.SurfaceView
import android.opengl.Matrix
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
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
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.TextureHelper
import com.google.android.filament.gltfio.MaterialProvider
import com.google.android.filament.gltfio.UbershaderProvider
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PanelContentMode
import com.spatialdex.launcher.domain.PanelGeometryMode
import com.spatialdex.launcher.domain.ViewReferenceFrame
import com.spatialdex.launcher.media.PanelVideoPlayer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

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
    private val linearColorGrading: ColorGrading =
        ColorGrading.Builder()
            .toneMapping(ColorGrading.ToneMapping.LINEAR)
            .build(engine)
    val view: View =
        engine.createView().apply {
            scene = this@FilamentScene.scene
            camera = this@FilamentScene.camera
            isPostProcessingEnabled = true
            setColorGrading(linearColorGrading)
            bloomOptions = bloomOptions.apply { enabled = false }
        }

    private val ubershaderProvider = UbershaderProvider(engine)
    private val panelEntity = EntityManager.get().create()
    private val cursorEntity = EntityManager.get().create()
    private var placeholderMaterial: MaterialInstance? = null
    private var cursorMaterial: MaterialInstance? = null
    private var cursorVertexBuffer: VertexBuffer? = null
    private var cursorIndexBuffer: IndexBuffer? = null
    private var cursorTexture: Texture? = null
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

    /** Desktop pointer (VirtualDisplay UV). Drawn on the panel so it head-tracks in 3D. */
    @Volatile private var cursorNx = 0.5f
    @Volatile private var cursorNy = 0.5f
    @Volatile private var cursorVisible = false
    @Volatile private var cursorPressed = false
    private var cursorInScene = false
    private val cursorMatrix = FloatArray(16)

    // Cached panel geometry for UV → world (matches buildCurvedPanel / buildFlatPanel).
    private var panelRadius = 2.0f
    private var panelHalfAngle = (Math.toRadians(90.0) * 0.5).toFloat()
    private var panelCentralAngle = Math.toRadians(90.0).toFloat()
    private var panelHalfH = 0f
    private var panelFlatHalfW = 1.6f
    private var panelFlatZ = -2.0f
    private var viewportAspect = 16f / 9f

    init {
        // Bright sky so a live Filament swap chain is obvious on glasses (not pure black).
        scene.skybox = Skybox.Builder().color(0.06f, 0.07f, 0.09f, 1f).build(engine)
        // Slightly wider than 45° so the cylindrical panel reads as one screen, not two facets.
        camera.setLensProjection(VERTICAL_FOV_DEG, 16.0 / 9.0, 0.1, 50.0)
        remountPanelGeometry(mirrorU = true)
        loadVideoMaterial()
        buildCursorRenderable()
        Log.i(TAG, "Scene init geometry=$panelGeometryMode (no UiHelper)")
    }

    /**
     * Software cursor on the desktop panel (DeX-like pointer). Samsung VirtualDisplays
     * do not draw a system mouse pointer even when HOVER_MOVE inject succeeds.
     */
    fun setDesktopCursor(
        normalizedX: Float,
        normalizedY: Float,
        show: Boolean,
        pressed: Boolean = false,
    ) {
        cursorNx = normalizedX.coerceIn(0f, 1f)
        cursorNy = normalizedY.coerceIn(0f, 1f)
        cursorVisible = show
        cursorPressed = pressed
    }

    /**
     * HDMI screen UV → VirtualDisplay UV. The curved 3DoF panel does not fill the
     * vertical FOV, so a panel-UV cursor cannot reach the glasses screen bottom.
     * Returns null when the view ray misses the panel (margins around the desktop).
     */
    fun screenUvToPanelUv(
        screenNx: Float,
        screenNy: Float,
    ): Pair<Float, Float>? {
        val pose = HeadPoseCamera.viewPose(poseProvider(), viewReference())
        val aspect = viewportAspect.toDouble().coerceAtLeast(0.1)
        val tanHalfV = tan(Math.toRadians(VERTICAL_FOV_DEG) / 2.0)
        val tanHalfH = tanHalfV * aspect
        val ndcX = screenNx.coerceIn(0f, 1f) * 2.0 - 1.0
        val ndcY = 1.0 - screenNy.coerceIn(0f, 1f) * 2.0
        val rx = pose.fy * pose.uz - pose.fz * pose.uy
        val ry = pose.fz * pose.ux - pose.fx * pose.uz
        val rz = pose.fx * pose.uy - pose.fy * pose.ux
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-6)
        val dirX = pose.fx + (rx / rLen) * ndcX * tanHalfH + pose.ux * ndcY * tanHalfV
        val dirY = pose.fy + (ry / rLen) * ndcX * tanHalfH + pose.uy * ndcY * tanHalfV
        val dirZ = pose.fz + (rz / rLen) * ndcX * tanHalfH + pose.uz * ndcY * tanHalfV
        val dLen = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ).coerceAtLeast(1e-6)
        val dx = dirX / dLen
        val dy = dirY / dLen
        val dz = dirZ / dLen
        return when (panelGeometryMode) {
            PanelGeometryMode.Curved ->
                hitCurvedPanel(pose.ex, pose.ey, pose.ez, dx, dy, dz)
            PanelGeometryMode.FlatDebug ->
                hitFlatPanel(pose.ex, pose.ey, pose.ez, dx, dy, dz)
        }
    }

    private fun hitCurvedPanel(
        ox: Double,
        oy: Double,
        oz: Double,
        dx: Double,
        dy: Double,
        dz: Double,
    ): Pair<Float, Float>? {
        val radius = panelRadius.toDouble()
        val a = dx * dx + dz * dz
        if (a < 1e-10) return null
        val b = 2.0 * (ox * dx + oz * dz)
        val c = ox * ox + oz * oz - radius * radius
        val disc = b * b - 4.0 * a * c
        if (disc < 0.0) return null
        val sqrtDisc = sqrt(disc)
        val t0 = (-b - sqrtDisc) / (2.0 * a)
        val t1 = (-b + sqrtDisc) / (2.0 * a)
        val t = listOf(t0, t1).filter { it > 0.05 }.minOrNull() ?: return null
        val hx = ox + t * dx
        val hy = oy + t * dy
        val hz = oz + t * dz
        if (hz >= 0.0) return null
        val angle = atan2(hx, -hz)
        val halfAngle = panelHalfAngle.toDouble()
        if (kotlin.math.abs(angle) > halfAngle + 1e-4) return null
        val halfH = panelHalfH.toDouble()
        if (hy < -halfH || hy > halfH) return null
        val meshU = ((angle + halfAngle) / panelCentralAngle.toDouble()).toFloat().coerceIn(0f, 1f)
        val nx = if (mirrorPanelU) 1f - meshU else meshU
        val meshV = ((hy + halfH) / (2.0 * halfH)).toFloat().coerceIn(0f, 1f)
        val ny = 1f - meshV
        return nx to ny
    }

    private fun hitFlatPanel(
        ox: Double,
        oy: Double,
        oz: Double,
        dx: Double,
        dy: Double,
        dz: Double,
    ): Pair<Float, Float>? {
        if (kotlin.math.abs(dz) < 1e-8) return null
        val t = (panelFlatZ.toDouble() - oz) / dz
        if (t <= 0.05) return null
        val hx = ox + t * dx
        val hy = oy + t * dy
        val halfW = panelFlatHalfW.toDouble()
        val halfH = panelHalfH.toDouble()
        if (hx < -halfW || hx > halfW || hy < -halfH || hy > halfH) return null
        val meshU = ((hx + halfW) / (2.0 * halfW)).toFloat().coerceIn(0f, 1f)
        val nx = if (mirrorPanelU) 1f - meshU else meshU
        val meshV = ((hy + halfH) / (2.0 * halfH)).toFloat().coerceIn(0f, 1f)
        return nx to (1f - meshV)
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
        camera.setLensProjection(VERTICAL_FOV_DEG, aspect, 0.1, 50.0)
        view.viewport = Viewport(0, 0, width, height)
        val nextAspect = aspect.toFloat()
        if (panelGeometryMode == PanelGeometryMode.FlatDebug &&
            kotlin.math.abs(nextAspect - viewportAspect) > 0.01f
        ) {
            viewportAspect = nextAspect
            remountPanelGeometry(mirrorPanelU)
            restorePanelMaterialAfterRemount()
        } else {
            viewportAspect = nextAspect
        }
    }

    private fun restorePanelMaterialAfterRemount() {
        val rm = engine.renderableManager
        val instance = rm.getInstance(panelEntity)
        if (instance == 0) return
        val mat =
            when (panelContentMode) {
                PanelContentMode.AppSurface,
                PanelContentMode.VideoOes,
                -> videoMaterialInstance
                else -> placeholderMaterial
            } ?: return
        rm.setMaterialInstanceAt(instance, 0, mat)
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
        updateCursorTransform()
        HeadPoseCamera.applyWorldLock(camera, poseProvider(), viewReference())
        if (renderer.beginFrame(swap, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
            framesDrawn++
        } else {
            framesSkipped++
        }
        if (++frameLogCounter % 600 == 0) {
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
        val livePanel = externalPanel
        if (mode == PanelContentMode.AppSurface &&
            panelContentMode == PanelContentMode.AppSurface &&
            livePanel != null &&
            livePanel.ready &&
            livePanel.surface.isValid
        ) {
            val attach = appSurfaceAttach
            if (attach != null) {
                mainHandler.post {
                    Log.i(TAG, "App surface already active — reusing OES")
                    attach(livePanel.surface)
                }
            }
            return true
        }
        teardownExternalPanel(keepPlaceholder = true)
        return try {
            // Remount UVs before binding the external material (remount resets placeholder mat).
            when (mode) {
                PanelContentMode.VideoOes -> remountPanelGeometry(mirrorU = true)
                PanelContentMode.AppSurface -> remountPanelGeometry(mirrorU = false)
                else -> Unit
            }
            val bufW =
                if (mode == PanelContentMode.AppSurface) {
                    com.spatialdex.privilege.AppSurfaceSession.DEFAULT_WIDTH
                } else {
                    ExternalPanelSurface.DEFAULT_BUFFER_WIDTH
                }
            val bufH =
                if (mode == PanelContentMode.AppSurface) {
                    com.spatialdex.privilege.AppSurfaceSession.DEFAULT_HEIGHT
                } else {
                    ExternalPanelSurface.DEFAULT_BUFFER_HEIGHT
                }
            val panel =
                ExternalPanelSurface.create(
                    engine,
                    videoMatInst,
                    bufferWidth = bufW,
                    bufferHeight = bufH,
                )
            Log.i(TAG, "External panel buffer ${bufW}x$bufH mode=$mode")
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
            // Unbind VirtualDisplay before releasing the OES Surface it writes into.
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
        panelRadius = radius
        panelCentralAngle = centralAngle
        panelHalfAngle = halfAngle
        panelHalfH = halfH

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
        // Fill the camera frustum so Flat desktop UV 0–1 covers the HDMI view.
        val dist = 2.0f
        val halfH = (dist * kotlin.math.tan(Math.toRadians(58.0) / 2.0)).toFloat()
        val halfW = halfH * viewportAspect
        val z = -dist
        panelFlatHalfW = halfW
        panelHalfH = halfH
        panelFlatZ = z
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
        mat.setParameter("baseColorFactor", 0.07f, 0.08f, 0.10f, 1.0f)
        mat.setParameter("emissiveFactor", 0.04f, 0.05f, 0.07f)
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

    private fun buildCursorRenderable() {
        // Canvas-baked arrow on a textured quad. Vertex-colored ubershader meshes
        // previously rendered as a white/incomplete blob on this device.
        val texSize = 128
        val bitmap = Bitmap.createBitmap(texSize, texSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.TRANSPARENT)
        val path =
            Path().apply {
                moveTo(8f, 6f)
                lineTo(8f, 92f)
                lineTo(30f, 72f)
                lineTo(46f, 112f)
                lineTo(62f, 104f)
                lineTo(44f, 66f)
                lineTo(78f, 66f)
                close()
            }
        val outline =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 8f
                strokeJoin = Paint.Join.ROUND
                color = 0xFF101010.toInt()
            }
        val fill =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0xFFF4F7FF.toInt()
            }
        canvas.drawPath(path, outline)
        canvas.drawPath(path, fill)

        val texture =
            Texture.Builder()
                .width(texSize)
                .height(texSize)
                .levels(1)
                .sampler(Texture.Sampler.SAMPLER_2D)
                .format(Texture.InternalFormat.SRGB8_A8)
                .build(engine)
        TextureHelper.setBitmap(engine, texture, 0, bitmap)
        bitmap.recycle()
        cursorTexture = texture

        // Tip at local (0,0). Quad extends +X / -Y. Bitmap upload is top-row-first, so
        // GL v=0 samples the bitmap top (tip).
        val s = 0.11f
        val stride = 24
        val packed =
            ByteBuffer.allocateDirect(4 * stride).order(ByteOrder.nativeOrder()).also { buf ->
                fun vert(x: Float, y: Float, u: Float, v: Float) {
                    buf.putFloat(x)
                    buf.putFloat(y)
                    buf.putFloat(0f)
                    buf.putFloat(u)
                    buf.putFloat(v)
                    buf.put(0xFF.toByte())
                    buf.put(0xFF.toByte())
                    buf.put(0xFF.toByte())
                    buf.put(0xFF.toByte())
                }
                vert(0f, 0f, 0f, 0f)
                vert(s, 0f, 1f, 0f)
                vert(0f, -s, 0f, 1f)
                vert(s, -s, 1f, 1f)
                buf.rewind()
            }
        val vb =
            VertexBuffer.Builder()
                .vertexCount(4)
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
        vb.setBufferAt(engine, 0, packed)
        cursorVertexBuffer = vb
        val indices = shortArrayOf(0, 1, 2, 2, 1, 3)
        val ib =
            IndexBuffer.Builder()
                .indexCount(indices.size)
                .bufferType(IndexBuffer.Builder.IndexType.USHORT)
                .build(engine)
        ib.setBuffer(
            engine,
            ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).also {
                it.asShortBuffer().put(indices)
                it.rewind()
            },
        )
        cursorIndexBuffer = ib
        val materialKey =
            MaterialProvider.MaterialKey().apply {
                unlit = true
                doubleSided = true
                hasBaseColorTexture = true
                // MASK discards transparent texels so the quad does not read as a box.
                alphaMode = 1
            }
        val mat =
            checkNotNull(
                ubershaderProvider.createMaterialInstance(materialKey, intArrayOf(), "cursor", ""),
            ) { "cursor material failed" }
        val sampler =
            TextureSampler(
                TextureSampler.MinFilter.LINEAR,
                TextureSampler.MagFilter.LINEAR,
                TextureSampler.WrapMode.CLAMP_TO_EDGE,
            )
        mat.setParameter("baseColorFactor", 1f, 1f, 1f, 1f)
        if (mat.material.hasParameter("baseColorIndex")) {
            mat.setParameter("baseColorIndex", 0)
        }
        if (mat.material.hasParameter("baseColorMap")) {
            mat.setParameter("baseColorMap", texture, sampler)
        } else {
            Log.e(TAG, "cursor material missing baseColorMap — pointer will be wrong")
        }
        Log.i(
            TAG,
            "cursor material blend=${mat.material.blendingMode} " +
                "hasMap=${mat.material.hasParameter("baseColorMap")}",
        )
        cursorMaterial = mat
        val tcm = engine.transformManager
        tcm.create(cursorEntity)
        RenderableManager.Builder(1)
            .boundingBox(Box(s * 0.5f, -s * 0.5f, 0f, s * 0.55f, s * 0.55f, 0.05f))
            .material(0, mat)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib)
            .culling(false)
            .receiveShadows(false)
            .castShadows(false)
            .priority(7)
            .build(engine, cursorEntity)
        Matrix.setIdentityM(cursorMatrix, 0)
        tcm.setTransform(tcm.getInstance(cursorEntity), cursorMatrix)
    }

    private fun updateCursorTransform() {
        val want = cursorVisible && panelContentMode == PanelContentMode.AppSurface
        if (want != cursorInScene) {
            if (want) {
                scene.addEntity(cursorEntity)
                Log.i(TAG, "desktop cursor shown on panel uv=$cursorNx,$cursorNy")
            } else {
                scene.removeEntity(cursorEntity)
                Log.i(TAG, "desktop cursor hidden")
            }
            cursorInScene = want
        }
        if (!want) return
        val u = if (mirrorPanelU) 1f - cursorNx else cursorNx
        // Inject / Android: ny=0 is top. Mesh v=1 is top (+Y).
        val vTop = 1f - cursorNy
        val scale = if (cursorPressed) 1.15f else 1f
        val pt = panelUvToWorld(u, vTop)
        // Tip (hotspot) sits on the UV; push slightly toward viewer to avoid z-fight.
        val px = pt.x + pt.nx * 0.014f
        val py = pt.y + pt.ny * 0.014f
        val pz = pt.z + pt.nz * 0.014f
        val rx = -pt.nz
        val rz = pt.nx
        val rLen = kotlin.math.sqrt(rx * rx + rz * rz).coerceAtLeast(1e-4f)
        val rxi = (rx / rLen) * scale
        val rzi = (rz / rLen) * scale
        Matrix.setIdentityM(cursorMatrix, 0)
        cursorMatrix[0] = rxi
        cursorMatrix[2] = rzi
        cursorMatrix[5] = scale
        cursorMatrix[8] = -pt.nx * scale
        cursorMatrix[9] = -pt.ny * scale
        cursorMatrix[10] = -pt.nz * scale
        cursorMatrix[12] = px
        cursorMatrix[13] = py
        cursorMatrix[14] = pz
        val tcm = engine.transformManager
        val inst = tcm.getInstance(cursorEntity)
        if (inst != 0) tcm.setTransform(inst, cursorMatrix)
        cursorMaterial?.setParameter(
            "baseColorFactor",
            if (cursorPressed) 0.75f else 1f,
            if (cursorPressed) 0.90f else 1f,
            1f,
            1f,
        )
    }

    private data class WorldPoint(
        val x: Float,
        val y: Float,
        val z: Float,
        val nx: Float,
        val ny: Float,
        val nz: Float,
    )

    private fun panelUvToWorld(u: Float, v: Float): WorldPoint {
        val y = -panelHalfH + v * (2f * panelHalfH)
        return when (panelGeometryMode) {
            PanelGeometryMode.Curved -> {
                val a = -panelHalfAngle + u * panelCentralAngle
                val x = sin(a.toDouble()).toFloat() * panelRadius
                val z = -cos(a.toDouble()).toFloat() * panelRadius
                // Normal toward viewer (origin).
                val nx = -sin(a.toDouble()).toFloat()
                val nz = cos(a.toDouble()).toFloat()
                WorldPoint(x, y, z, nx, 0f, nz)
            }
            PanelGeometryMode.FlatDebug -> {
                val x = -panelFlatHalfW + u * (2f * panelFlatHalfW)
                WorldPoint(x, y, panelFlatZ, 0f, 0f, 1f)
            }
        }
    }

    // TODO: cleanup Filament teardown on HDMI unplug. Latest logs panic with
    // "destroying material base_unlit_opaque but 1 instances still alive"
    // because placeholder/cursor renderables still hold Ubershader instances
    // when destroyMaterials() runs.
    fun destroy() {
        if (destroyed) return
        destroyed = true
        detachVideoSurface()
        teardownExternalPanel(keepPlaceholder = false)
        if (cursorInScene) {
            scene.removeEntity(cursorEntity)
            cursorInScene = false
        }
        scene.removeEntity(panelEntity)
        cursorMaterial?.let { engine.destroyMaterialInstance(it) }
        cursorMaterial = null
        cursorVertexBuffer?.let { engine.destroyVertexBuffer(it) }
        cursorVertexBuffer = null
        cursorIndexBuffer?.let { engine.destroyIndexBuffer(it) }
        cursorIndexBuffer = null
        cursorTexture?.let { engine.destroyTexture(it) }
        cursorTexture = null
        EntityManager.get().destroy(cursorEntity)
        videoMaterialInstance?.let { engine.destroyMaterialInstance(it) }
        videoMaterialInstance = null
        videoMaterial?.let { engine.destroyMaterial(it) }
        videoMaterial = null
        placeholderMaterial?.let { engine.destroyMaterialInstance(it) }
        placeholderMaterial = null
        EntityManager.get().destroy(panelEntity)
        releaseSwapChain()
        ubershaderProvider.destroyMaterials()
        ubershaderProvider.destroy()
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyColorGrading(linearColorGrading)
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
        private const val VERTICAL_FOV_DEG = 58.0

        init {
            // Runs before any instance property initializers (Engine.create()).
            FilamentInit.ensureLoaded()
        }
    }
}

package com.realworldmagic.artoolbox.tools.ar

import android.app.Activity
import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Camera
import com.google.ar.core.Config
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.UnavailableException
import com.realworldmagic.artoolbox.history.HistoryStore
import com.realworldmagic.artoolbox.sensors.rememberSurfaceRotation
import com.realworldmagic.artoolbox.ui.components.ToolScaffold
import com.realworldmagic.artoolbox.ui.theme.OverlayColors
import com.realworldmagic.core.geom.Point2
import com.realworldmagic.core.history.MeasurementRecord
import com.realworldmagic.core.measure.ArMath
import com.realworldmagic.core.measure.Length
import com.realworldmagic.core.measure.Measure3D
import com.realworldmagic.core.measure.UnitSystem
import com.realworldmagic.core.measure.Vec3
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** ARCore availability as seen by the UI. */
enum class ArSupport { CHECKING, SUPPORTED, NEEDS_INSTALL, UNSUPPORTED }

fun checkArSupport(context: Context): ArSupport {
    val a = ArCoreApk.getInstance().checkAvailability(context)
    return when {
        a.isTransient -> ArSupport.CHECKING
        a == ArCoreApk.Availability.SUPPORTED_INSTALLED -> ArSupport.SUPPORTED
        a.isSupported -> ArSupport.NEEDS_INSTALL
        else -> ArSupport.UNSUPPORTED
    }
}

/** What the GL thread publishes to Compose each frame. */
data class ArOverlay(
    val tracking: Boolean,
    val coaching: String?,
    /** Anchored points in view pixels (null when off-screen / behind). */
    val points: List<Point2?>,
    /** Anchored points in world meters. */
    val world: List<Vec3>,
    /** Distance from camera to each point, for uncertainty. */
    val ranges: List<Double>,
    /** Whether the centre reticle currently hits a surface. */
    val reticleHit: Boolean,
    val closed: Boolean,
)

/**
 * Owns the ARCore session and anchors. All ARCore calls run on the GL thread; the UI sends commands
 * through [GLSurfaceView.queueEvent] and gets [ArOverlay] snapshots back on the main thread.
 */
private class ArController(private val context: Context, private val publish: (ArOverlay) -> Unit) : GLSurfaceView.Renderer {
    var session: Session? = null
        private set
    private val background = ArBackgroundRenderer()
    private val anchors = ArrayList<Anchor>()
    private val redo = ArrayList<Anchor>()
    private var closed = false
    private var viewWidth = 1
    private var viewHeight = 1
    private var displayRotation = Surface.ROTATION_0
    // The GL surface can come up before the session exists; push texture and geometry on the first frame instead.
    private var textureSet = false
    private var geometrySet = false
    private val main = Handler(Looper.getMainLooper())

    fun create(): Throwable? = try {
        val s = Session(context)
        val config = Config(s).apply {
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
            focusMode = Config.FocusMode.AUTO
            if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) depthMode = Config.DepthMode.AUTOMATIC
        }
        s.configure(config)
        session = s
        null
    } catch (t: UnavailableException) {
        t
    } catch (t: SecurityException) {
        t
    }

    fun close() {
        session?.close()
        session = null
        textureSet = false
        geometrySet = false
    }

    // --- commands (GL thread) ---

    private var pendingAdd = false

    fun requestAdd() {
        pendingAdd = true
    }

    fun undo() {
        if (closed) {
            closed = false
            return
        }
        anchors.removeLastOrNull()?.let { redo += it }
    }

    fun redoLast() {
        redo.removeLastOrNull()?.let { anchors += it }
    }

    fun clear() {
        anchors.forEach { it.detach() }
        redo.forEach { it.detach() }
        anchors.clear()
        redo.clear()
        closed = false
    }

    fun closeShape() {
        if (anchors.size >= 3) closed = true
    }

    // --- renderer ---

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        background.createOnGlThread()
        textureSet = false
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width
        viewHeight = height
        GLES20.glViewport(0, 0, width, height)
        displayRotation = displayRotation()
        geometrySet = false
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return
        if (!textureSet) {
            s.setCameraTextureName(background.textureId)
            textureSet = true
        }
        if (!geometrySet) {
            s.setDisplayGeometry(displayRotation, viewWidth, viewHeight)
            geometrySet = true
        }
        val frame: Frame = try {
            s.update()
        } catch (t: Throwable) {
            return
        }
        background.draw(frame)
        val camera = frame.camera
        val tracking = camera.trackingState == TrackingState.TRACKING

        val centerHit = if (tracking) bestHit(frame.hitTest(viewWidth / 2f, viewHeight / 2f)) else null
        if (pendingAdd) {
            pendingAdd = false
            if (centerHit != null && !closed) {
                anchors += centerHit.createAnchor()
                redo.forEach { it.detach() }
                redo.clear()
            }
        }
        publishOverlay(camera, tracking, centerHit != null, s)
    }

    /** Prefer real plane hits inside the plane polygon, then depth hits, then oriented feature points. */
    private fun bestHit(hits: List<HitResult>): HitResult? {
        hits.firstOrNull { val t = it.trackable; t is Plane && t.isPoseInPolygon(it.hitPose) && t.trackingState == TrackingState.TRACKING }
            ?.let { return it }
        hits.firstOrNull { it.trackable is DepthPoint }?.let { return it }
        return hits.firstOrNull {
            val t = it.trackable
            t is Point && t.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
        }
    }

    private fun publishOverlay(camera: Camera, tracking: Boolean, reticleHit: Boolean, s: Session) {
        val view = FloatArray(16)
        val proj = FloatArray(16)
        camera.getViewMatrix(view, 0)
        camera.getProjectionMatrix(proj, 0, 0.05f, 100f)
        val camPos = camera.pose.let { Vec3(it.tx().toDouble(), it.ty().toDouble(), it.tz().toDouble()) }
        val live = anchors.filter { it.trackingState != TrackingState.STOPPED }
        val world = live.map { a -> a.pose.let { Vec3(it.tx().toDouble(), it.ty().toDouble(), it.tz().toDouble()) } }
        val screen = world.map { ArMath.projectToView(view, proj, it, viewWidth, viewHeight) }
        val coaching = when {
            tracking && s.getAllTrackables(Plane::class.java).none { it.trackingState == TrackingState.TRACKING } ->
                "Move the phone slowly to find a surface"
            tracking -> null
            else -> when (camera.trackingFailureReason) {
                TrackingFailureReason.INSUFFICIENT_LIGHT -> "Too dark: turn on a light"
                TrackingFailureReason.EXCESSIVE_MOTION -> "Moving too fast: slow down"
                TrackingFailureReason.INSUFFICIENT_FEATURES -> "Point at a textured surface"
                TrackingFailureReason.CAMERA_UNAVAILABLE -> "Camera unavailable"
                else -> "Initializing AR…"
            }
        }
        val overlay = ArOverlay(tracking, coaching, screen, world, world.map { it.distanceTo(camPos) }, reticleHit, closed)
        main.post { publish(overlay) }
    }

    /** Called on the GL thread when the display turns without the surface size changing (180 degree flip). */
    fun onDisplayRotation(rotation: Int) {
        if (rotation != displayRotation) {
            displayRotation = rotation
            geometrySet = false
        }
    }

    private fun displayRotation(): Int {
        @Suppress("DEPRECATION")
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        return wm.defaultDisplay?.rotation ?: Surface.ROTATION_0
    }
}

@Composable
fun ArMeasureScreen(onBack: () -> Unit, units: UnitSystem, onFallback: () -> Unit, chips: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    var support by remember { mutableStateOf(checkArSupport(context)) }
    var installRequested by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Availability is often "transient" right after launch while ARCore asks its server; keep polling until it settles.
    LaunchedEffect(support) {
        var tries = 0
        while (support == ArSupport.CHECKING && tries++ < 50) {
            kotlinx.coroutines.delay(200)
            support = checkArSupport(context)
        }
        if (support == ArSupport.CHECKING) support = ArSupport.UNSUPPORTED
    }
    // After the Play Store install screen, the user comes back here; pick up the new state.
    LifecycleResumeEffect(installRequested) {
        if (installRequested && support == ArSupport.NEEDS_INSTALL) support = checkArSupport(context)
        onPauseOrDispose { }
    }

    when (support) {
        ArSupport.CHECKING -> ArMessage(onBack, "Checking AR support…", null, null, chips)
        ArSupport.UNSUPPORTED -> ArMessage(onBack, (error?.let { "AR unavailable: $it. " } ?: "This phone does not support ARCore. ") + "Card and Tilt modes still work.", "Use Card mode", onFallback, chips)
        ArSupport.NEEDS_INSTALL -> ArMessage(onBack, "Google Play Services for AR is needed for AR measuring.", "Install", {
            val activity = context as? Activity ?: return@ArMessage
            try {
                val status = ArCoreApk.getInstance().requestInstall(activity, !installRequested)
                installRequested = true
                if (status == ArCoreApk.InstallStatus.INSTALLED) support = ArSupport.SUPPORTED
            } catch (t: UnavailableException) {
                error = t.message
                support = ArSupport.UNSUPPORTED
            }
        }, chips)
        ArSupport.SUPPORTED -> ArSession(onBack, units, chips, onError = { error = it; support = ArSupport.UNSUPPORTED })
    }
}

@Composable
private fun ArMessage(onBack: () -> Unit, text: String, action: String?, onAction: (() -> Unit)?, chips: @Composable () -> Unit) {
    ToolScaffold(title = "AR Measure", onBack = onBack, status = text, bottom = { chips() }) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text, color = Color.White, style = MaterialTheme.typography.bodyLarge)
            if (action != null && onAction != null) Button(onClick = onAction, modifier = Modifier.padding(top = 16.dp)) { Text(action) }
        }
    }
}

@Composable
private fun ArSession(onBack: () -> Unit, units: UnitSystem, chips: @Composable () -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var overlay by remember { mutableStateOf<ArOverlay?>(null) }
    val controller = remember { ArController(context) { overlay = it } }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    val glView = remember {
        GLSurfaceView(context).apply {
            preserveEGLContextOnPause = true
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            setRenderer(controller)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    val rotation = rememberSurfaceRotation()
    LaunchedEffect(rotation) { glView.queueEvent { controller.onDisplayRotation(rotation) } }

    DisposableEffect(lifecycleOwner) {
        val main = Handler(Looper.getMainLooper())
        var disposed = false
        var resumed = false

        // Coming from Card or Tilt mode, CameraX may still be closing the camera; retry for a moment
        // before reporting AR as unavailable.
        fun resumeSession(attempt: Int = 0) {
            if (disposed || !resumed) return
            val s = controller.session ?: return
            try {
                s.resume()
                glView.onResume()
            } catch (e: CameraNotAvailableException) {
                if (attempt < 8) main.postDelayed({ resumeSession(attempt + 1) }, 250) else onError("Camera unavailable")
            } catch (e: Exception) {
                onError(e.message ?: "Camera unavailable")
            }
        }

        controller.create()?.let { onError(it.message ?: "AR unavailable") }
        // Adding the observer replays ON_RESUME when the screen is already resumed.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                    resumeSession()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    resumed = false
                    main.removeCallbacksAndMessages(null)
                    glView.onPause()
                    controller.session?.pause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            disposed = true
            main.removeCallbacksAndMessages(null)
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
            controller.close()
        }
    }

    val o = overlay
    val total = o?.world?.let { Measure3D.polylineLength(it, closed = o.closed) }
    val area = o?.takeIf { it.closed && it.world.size >= 3 }?.let { Measure3D.polygonAreaM2(it.world) }
    val status = savedMessage ?: o?.coaching ?: when {
        o == null -> "Starting AR…"
        o.world.isEmpty() -> if (o.reticleHit) "Tap + to drop the first point" else "Aim the dot at a surface"
        o.world.size == 1 -> "Move to the end point and tap +"
        else -> "Total ${total!!.formatAuto(units)}" + (area?.let { " · Area ${it.formatAuto(units)}" } ?: "")
    }

    ToolScaffold(
        title = "AR Measure",
        onBack = onBack,
        status = status,
        bottom = {
            chips()
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = o?.reticleHit == true && o.closed.not(), onClick = { glView.queueEvent { controller.requestAdd() } }) { Text("+ Point") }
                OutlinedButton(onClick = { glView.queueEvent { controller.undo() } }) { Text("Undo", color = Color.White) }
                OutlinedButton(onClick = { glView.queueEvent { controller.redoLast() } }) { Text("Redo", color = Color.White) }
                OutlinedButton(enabled = (o?.world?.size ?: 0) >= 3 && o?.closed == false, onClick = { glView.queueEvent { controller.closeShape() } }) {
                    Text("Close area", color = Color.White)
                }
                OutlinedButton(onClick = { glView.queueEvent { controller.clear() } }) { Text("Clear", color = Color.White) }
                OutlinedButton(enabled = (o?.world?.size ?: 0) >= 2, onClick = {
                    val ov = o ?: return@OutlinedButton
                    val entries = segmentsOf(ov).mapIndexed { i, (len, err) ->
                        MeasurementRecord.Entry("Segment ${i + 1}", "${len.formatAuto(units)} ± ${err.formatAuto(units)}", len.meters)
                    } + listOfNotNull(
                        total?.let { MeasurementRecord.Entry("Total", it.formatAuto(units), it.meters) },
                        area?.let { MeasurementRecord.Entry("Area", it.formatAuto(units)) },
                    )
                    HistoryStore.get(context).add(
                        MeasurementRecord(HistoryStore.newId(), System.currentTimeMillis(), "ar", "AR measurement", entries),
                    )
                    savedMessage = "Saved to history"
                }) { Text("Save", color = Color.White) }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            AndroidView(factory = { glView }, modifier = Modifier.fillMaxSize())
            ArOverlayCanvas(o, units)
        }
    }
    LaunchedEffect(savedMessage) {
        if (savedMessage != null) {
            kotlinx.coroutines.delay(2000)
            savedMessage = null
        }
    }
}

/** Length and 1-sigma uncertainty of each segment (plus the closing one). */
private fun segmentsOf(o: ArOverlay): List<Pair<Length, Length>> {
    val n = o.world.size
    val count = if (o.closed) n else n - 1
    return (0 until count.coerceAtLeast(0)).map { i ->
        val j = (i + 1) % n
        Length(o.world[i].distanceTo(o.world[j])) to Length(ArMath.segmentUncertaintyM(o.ranges[i], o.ranges[j]))
    }
}

@Composable
private fun ArOverlayCanvas(o: ArOverlay?, units: UnitSystem) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2, size.height / 2)
        val hit = o?.reticleHit == true
        drawCircle(if (hit) OverlayColors.Accent else Color.White.copy(alpha = 0.5f), radius = 22f, center = c, style = Stroke(4f))
        drawCircle(if (hit) OverlayColors.Accent else Color.White.copy(alpha = 0.5f), radius = 4f, center = c)
        val ov = o ?: return@Canvas
        val pts = ov.points
        // Rubber band from the last point to the reticle while measuring.
        val last = pts.lastOrNull()
        if (last != null && hit && !ov.closed) {
            drawLine(OverlayColors.Accent.copy(alpha = 0.5f), Offset(last.x.toFloat(), last.y.toFloat()), c, strokeWidth = 3f)
        }
        val segs = segmentsOf(ov)
        segs.forEachIndexed { i, (len, err) ->
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            if (a == null || b == null) return@forEachIndexed
            val pa = Offset(a.x.toFloat(), a.y.toFloat())
            val pb = Offset(b.x.toFloat(), b.y.toFloat())
            drawLine(Color.Black.copy(alpha = 0.5f), pa, pb, strokeWidth = 9f)
            drawLine(OverlayColors.Accent, pa, pb, strokeWidth = 5f)
            drawText(
                measurer, "${len.formatAuto(units)} ±${err.formatAuto(units)}",
                topLeft = Offset((pa.x + pb.x) / 2 + 8f, (pa.y + pb.y) / 2 - 36f),
                style = TextStyle(color = OverlayColors.Label, fontSize = 16.sp, background = OverlayColors.Scrim),
            )
        }
        pts.forEach { p -> if (p != null) drawCircle(OverlayColors.Warn, 10f, Offset(p.x.toFloat(), p.y.toFloat())) }
    }
}

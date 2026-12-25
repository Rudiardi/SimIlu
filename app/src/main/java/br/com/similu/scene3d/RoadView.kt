package br.com.similu.scene3d

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import br.com.similu.photometry.Metrics
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicReference

class RoadView(context: Context) : GLSurfaceView(context) {
    private val renderer3d = RoadRenderer()
    var onCameraChange: ((yaw: Float, pitch: Float, distance: Float) -> Unit)? = null
    var onCameraCommit: ((yaw: Float, pitch: Float, distance: Float) -> Unit)? = null
    private var attached = false
    private var renderingRequested = true
    private var resumed = false
    private var shutDown = false
    private var lastX = 0f
    private var lastY = 0f
    private var lastSpan = 0f
    private var dragging = false
    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 24, 0)
        setRenderer(renderer3d)
        renderer3d.requestFrame = { requestRender() }
        renderMode = RENDERMODE_WHEN_DIRTY
        preserveEGLContextOnPause = true
    }
    /** Encerra recursos auxiliares quando a AndroidView é definitivamente liberada. */
    private fun syncRenderingLifecycle() {
        val shouldResume = attached && renderingRequested && !shutDown
        if (shouldResume && !resumed) {
            onResume()
            resumed = true
        } else if (!shouldResume && resumed) {
            onPause()
            resumed = false
        }
    }

    /** Controla a renderização somente enquanto a view está anexada à janela. */
    fun setRenderingEnabled(enabled: Boolean) {
        if (shutDown) return
        renderingRequested = enabled
        syncRenderingLifecycle()
    }

    fun shutdown() {
        if (shutDown) return
        shutDown = true
        onCameraChange = null
        onCameraCommit = null
        syncRenderingLifecycle()
        renderer3d.shutdown()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        syncRenderingLifecycle()
    }

    override fun onDetachedFromWindow() {
        attached = false
        syncRenderingLifecycle()
        super.onDetachedFromWindow()
    }

    fun setMetrics(m: Metrics?) {
        if (renderer3d.metrics !== m) {
            renderer3d.metrics = m
            renderer3d.invalidateHeatmap()
            requestRender()
        }
    }
    fun setGeometry(road: Float, spacing: Float, height: Float, arm: Float, pole: Float, outreach: Float, sidewalk: Float, offset: Float, median: Float, arrangement: Int, lanes: Int, directions: Int, polePlacement: Int) {
        val values = floatArrayOf(road.coerceIn(4f,20f), spacing.coerceIn(2f,200f), height.coerceIn(4f,20f), arm.coerceIn(0.3f,5f), pole.coerceIn(1f,30f), outreach.coerceIn(0f,6f), sidewalk.coerceIn(0f,10f), offset.coerceIn(0f,5f), median.coerceIn(0f,20f))
        val ints = intArrayOf(arrangement.coerceIn(0,2), lanes.coerceIn(1,4), directions.coerceIn(1,2), polePlacement.coerceIn(0,2))
        val changed = values[0] != renderer3d.roadWidth || values[1] != renderer3d.spacing ||
            values[2] != renderer3d.mountingHeight || values[3] != renderer3d.armLength ||
            values[4] != renderer3d.poleHeight || values[5] != renderer3d.outreach ||
            values[6] != renderer3d.sidewalkWidth || values[7] != renderer3d.curbOffset ||
            values[8] != renderer3d.medianWidth || ints[0] != renderer3d.arrangement ||
            ints[1] != renderer3d.lanesPerDirection || ints[2] != renderer3d.trafficDirections ||
            ints[3] != renderer3d.polePlacement
        if (changed) {
            renderer3d.roadWidth=values[0]; renderer3d.spacing=values[1]; renderer3d.mountingHeight=values[2]
            renderer3d.armLength=values[3]; renderer3d.poleHeight=values[4]; renderer3d.outreach=values[5]
            renderer3d.sidewalkWidth=values[6]; renderer3d.curbOffset=values[7]; renderer3d.medianWidth=values[8]
            renderer3d.arrangement=ints[0]; renderer3d.lanesPerDirection=ints[1]; renderer3d.trafficDirections=ints[2]; renderer3d.polePlacement=ints[3]
            requestRender()
        }
    }
    fun getCameraState(): Triple<Float, Float, Float> =
        Triple(renderer3d.yaw, renderer3d.pitch, renderer3d.distance)

    fun setCameraState(yaw: Float, pitch: Float, distance: Float) {
        val nextYaw = ((yaw % 360f) + 360f) % 360f
        val nextPitch = pitch.coerceIn(8f, 88f)
        val nextDistance = distance.coerceIn(3f, 22f)
        val changed = abs(renderer3d.yaw - nextYaw) > 1e-4f ||
            abs(renderer3d.pitch - nextPitch) > 1e-4f ||
            abs(renderer3d.distance - nextDistance) > 1e-4f
        if (changed) {
            renderer3d.yaw = nextYaw
            renderer3d.pitch = nextPitch
            renderer3d.distance = nextDistance
            requestRender()
        }
    }

    /** Restaura um enquadramento inicial que privilegia a leitura da via e dos postes. */
    fun resetCamera() {
        setCameraState(35f, 48f, 7.5f)
    }

    fun setThemeDark(dark: Boolean) { if (renderer3d.darkTheme != dark) { renderer3d.darkTheme = dark; requestRender() } }
    fun setDisplayMode(top: Boolean, heat: Boolean) {
        if (renderer3d.topView != top || renderer3d.heatMode != heat) {
            renderer3d.topView = top
            renderer3d.heatMode = heat
            requestRender()
        }
    }
    fun setHeatLogarithmic(logarithmic: Boolean) {
        if (renderer3d.heatLogarithmic != logarithmic) {
            renderer3d.heatLogarithmic = logarithmic
            renderer3d.invalidateHeatmap()
            requestRender()
        }
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastX = e.x; lastY = e.y; dragging = true
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastSpan = span(e); dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                var cameraChanged = false
                if (e.pointerCount >= 2) {
                    val now = span(e)
                    if (lastSpan > 0f && now > 0f) {
                        renderer3d.distance = (renderer3d.distance * lastSpan / now).coerceIn(3f, 22f)
                        cameraChanged = true
                    }
                    lastSpan = now
                } else if (dragging) {
                    val dx = e.x - lastX; val dy = e.y - lastY
                    if (e.eventTime - e.downTime > 0 && (dx != 0f || dy != 0f)) {
                        renderer3d.yaw = (((renderer3d.yaw + dx * 0.45f) % 360f) + 360f) % 360f
                        renderer3d.pitch = (renderer3d.pitch - dy * 0.35f).coerceIn(8f, 88f)
                        cameraChanged = true
                    }
                }
                lastX = e.x; lastY = e.y
                if (cameraChanged) {
                    onCameraChange?.invoke(renderer3d.yaw, renderer3d.pitch, renderer3d.distance)
                    requestRender()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                lastSpan = 0f; dragging = false
                onCameraCommit?.invoke(renderer3d.yaw, renderer3d.pitch, renderer3d.distance)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                dragging = false; lastSpan = 0f
                onCameraCommit?.invoke(renderer3d.yaw, renderer3d.pitch, renderer3d.distance)
                return true
            }
        }
        return true
    }
    private fun span(e: MotionEvent): Float {
        if(e.pointerCount<2) return 0f
        val dx=e.getX(0)-e.getX(1); val dy=e.getY(0)-e.getY(1)
        return sqrt(dx*dx+dy*dy)
    }
}

private class RoadRenderer : GLSurfaceView.Renderer {
    @Volatile var yaw=35f
    @Volatile var pitch=48f
    @Volatile var distance=7.5f
    @Volatile var roadWidth=7f
    @Volatile var spacing=30f
    @Volatile var mountingHeight=9f
    @Volatile var poleHeight=9f
    @Volatile var armLength=2f
    @Volatile var outreach=1f
    @Volatile var sidewalkWidth=1.5f
    @Volatile var curbOffset=0.5f
    @Volatile var medianWidth=0f
    @Volatile var arrangement=0
    @Volatile var lanesPerDirection=2
    @Volatile var trafficDirections=1
    @Volatile var polePlacement=0
    @Volatile var topView=false
    @Volatile var darkTheme=true
    @Volatile var heatMode=false
    @Volatile var heatLogarithmic=false
    @Volatile var metrics: Metrics?=null
    private var program=0
    private var position=0
    private var matrixLocation=0
    private var colorLocation=0
    private var texCoordLocation=0
    private var textureLocation=0
    private var texturedLocation=0
    private var heatTextureIds=IntArray(2)
    private var heatSignature=0
    private var heatMetrics: Metrics? = null
    @Volatile private var isShutdown = false
    private val heatExecutor = Executors.newSingleThreadExecutor()
    private val pendingHeatPixels = AtomicReference<HeatPixels?>(null)
    @Volatile private var heatGeneration = 0
    @Volatile public var requestFrame: (() -> Unit)? = null
    private data class HeatPixels(val generation: Int, val width: Int, val height: Int, val bytes: ByteBuffer)
    private var aspect=1f
    fun invalidateHeatmap() {
        if (isShutdown) return
        heatSignature = 0
        heatMetrics = null
        heatGeneration++
    }
    fun shutdown() {
        if (isShutdown) return
        isShutdown = true
        heatGeneration++
        pendingHeatPixels.set(null)
        requestFrame = null
        heatExecutor.shutdownNow()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        applyBackground()
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        val vs="attribute vec3 p; attribute vec2 uv; uniform mat4 m; varying vec2 vUv; void main(){gl_Position=m*vec4(p,1.0);vUv=uv;}"
        val fs="precision mediump float; varying vec2 vUv; uniform vec4 color; uniform sampler2D heatTexture; uniform float textured; void main(){vec4 tex=texture2D(heatTexture,vUv);gl_FragColor=mix(color,tex,textured);}"
        val v=shader(GLES20.GL_VERTEX_SHADER,vs)
        val f=shader(GLES20.GL_FRAGMENT_SHADER,fs)
        program=GLES20.glCreateProgram()
        GLES20.glAttachShader(program,v); GLES20.glAttachShader(program,f); GLES20.glLinkProgram(program)
        position=GLES20.glGetAttribLocation(program,"p")
        matrixLocation=GLES20.glGetUniformLocation(program,"m")
        colorLocation=GLES20.glGetUniformLocation(program,"color")
        texCoordLocation=GLES20.glGetAttribLocation(program,"uv")
        textureLocation=GLES20.glGetUniformLocation(program,"heatTexture")
        texturedLocation=GLES20.glGetUniformLocation(program,"textured")
        heatTextureIds=IntArray(2)
        heatSignature=0
        heatMetrics=null
    }
    private fun applyBackground() { if (darkTheme) GLES20.glClearColor(0.035f,0.055f,0.09f,1f) else GLES20.glClearColor(0.96f,0.97f,0.985f,1f) }
    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GLES20.glViewport(0,0,w,h)
        aspect=w.toFloat()/h.coerceAtLeast(1)
    }
    override fun onDrawFrame(gl: GL10?) {
        applyBackground()
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        val projection=FloatArray(16)
        val halfW=roadWidth/2f
        val halfL=spacing*2f
        val totalW=roadWidth+2f*sidewalkWidth+medianWidth
        // Enquadramento baseado no volume real da via, incluindo largura e altura dos postes.
        // O fator menor aproxima a cena por padrão; o gesto de pinça continua ajustando distance.
        val sceneRadius = sqrt(halfL * halfL + (totalW * 0.5f).pow(2) + (poleHeight * 0.35f).pow(2)).coerceAtLeast(4f)
        val cameraDistance = (sceneRadius * 1.48f * (distance / 7.5f)).coerceIn(sceneRadius * 0.72f, sceneRadius * 4.5f)
        val farPlane = cameraDistance + sqrt((spacing * 2f) * (spacing * 2f) + totalW * totalW + poleHeight * poleHeight) * 2.5f + 20f
        perspective(projection, if(topView) 52f else 43f, aspect, 1.0f, farPlane)
        val view=FloatArray(16)
        val targetY = (poleHeight * 0.28f).coerceAtLeast(0.2f)
        val az=Math.toRadians(yaw.toDouble())
        val el=Math.toRadians(if(topView) 87.0 else pitch.toDouble())
        val ex=(cameraDistance*cos(el)*cos(az)).toFloat()
        val ey=(cameraDistance*sin(el)).toFloat()
        val ez=(cameraDistance*cos(el)*sin(az)).toFloat()
        lookAt(view, ex,targetY+ey,ez, 0f,targetY,0f, 0f,1f,0f)
        val m=FloatArray(16); multiply(m,projection,view)
        GLES20.glUniformMatrix4fv(matrixLocation,1,false,m,0)

        // Geometria em escala real: todas as dimensões abaixo estão em metros.
        val curbHeight=0.15f
        val curbWidth=0.15f
        val halfRoad=roadWidth/2f
        val halfLength=spacing*2f
        val sidewalkOuter=halfRoad+sidewalkWidth
        val totalHalfWidth=sidewalkOuter+medianWidth/2f

        if (heatMode) {
            // Em Lux, o falso colorido substitui integralmente o piso.
            // As regiões são contíguas e coplanares, sem superfícies ocultas abaixo.
            drawHeatmap(roadWidth/2f, spacing/2f)
        } else {
            // Leito carroçável: quando há canteiro, representa duas pistas separadas.
            if (medianWidth > 0.01f) {
                draw(floatArrayOf(-halfRoad,0f,-halfLength, -medianWidth/2f,0f,-halfLength, -medianWidth/2f,0f,halfLength, -halfRoad,0f,halfLength), GLES20.GL_TRIANGLE_FAN, 0.10f,0.14f,0.20f)
                draw(floatArrayOf(medianWidth/2f,0f,-halfLength, halfRoad,0f,-halfLength, halfRoad,0f,halfLength, medianWidth/2f,0f,halfLength), GLES20.GL_TRIANGLE_FAN, 0.10f,0.14f,0.20f)
            } else {
                draw(floatArrayOf(-halfRoad,0f,-halfLength, halfRoad,0f,-halfLength, halfRoad,0f,halfLength, -halfRoad,0f,halfLength), GLES20.GL_TRIANGLE_FAN, 0.10f,0.14f,0.20f)
            }
            // Calçadas laterais, com piso de concreto e meio-fio elevado.
            if(sidewalkWidth>0.01f) {
                draw(floatArrayOf(-sidewalkOuter,0.006f,-halfLength, -halfRoad-curbWidth,0.006f,-halfLength, -halfRoad-curbWidth,0.006f,halfLength, -sidewalkOuter,0.006f,halfLength),GLES20.GL_TRIANGLE_FAN,0.48f,0.51f,0.54f)
                draw(floatArrayOf(halfRoad+curbWidth,0.006f,-halfLength, sidewalkOuter,0.006f,-halfLength, sidewalkOuter,0.006f,halfLength, halfRoad+curbWidth,0.006f,halfLength),GLES20.GL_TRIANGLE_FAN,0.48f,0.51f,0.54f)
                drawBox(-halfRoad-curbWidth/2f,curbHeight/2f,0f,curbWidth,curbHeight,spacing,0.68f,0.70f,0.72f)
                drawBox(halfRoad+curbWidth/2f,curbHeight/2f,0f,curbWidth,curbHeight,spacing,0.68f,0.70f,0.72f)
                // Juntas transversais discretas nas placas de passeio.
                val joints=ArrayList<Float>()
                val jointStep=2f
                var z=-halfLength+jointStep
                while(z<halfLength) {
                    joints.addAll(listOf(-sidewalkOuter,0.014f,z,-halfRoad-curbWidth,0.014f,z))
                    joints.addAll(listOf(halfRoad+curbWidth,0.014f,z,sidewalkOuter,0.014f,z))
                    z+=jointStep
                }
                if (!heatMode) draw(joints.toFloatArray(),GLES20.GL_LINES,0.34f,0.37f,0.40f)
            }
            // Canteiro central opcional, respeitando sua largura real.
            if(medianWidth>0.01f) {
                draw(floatArrayOf(-medianWidth/2f,0.025f,-halfLength,medianWidth/2f,0.025f,-halfLength,medianWidth/2f,0.025f,halfLength,-medianWidth/2f,0.025f,halfLength),GLES20.GL_TRIANGLE_FAN,0.20f,0.34f,0.22f)
            }
            // Bordas e divisões de faixas tracejadas, respeitando cada pista.
            val laneLines = ArrayList<Float>()
            val laneCount = lanesPerDirection.coerceIn(1, 4)
            val directionCount = trafficDirections.coerceIn(1, 2)
            val medianForRoad = if (directionCount == 2) medianWidth else 0f
            val carriagewayWidth = (roadWidth - medianForRoad).coerceAtLeast(0.5f) / directionCount
            for (direction in 0 until directionCount) {
                val startX = -halfRoad + direction * (carriagewayWidth + medianForRoad)
                for (lane in 1 until laneCount) {
                    val x = startX + carriagewayWidth * lane / laneCount
                    var z = -halfLength
                    while (z < halfLength) {
                        val endZ = min(z + 1.8f, halfLength)
                        laneLines.addAll(listOf(x,0.022f,z,x,0.022f,endZ))
                        z += 3.6f
                    }
                }
            }
            if (!heatMode) {
                draw(laneLines.toFloatArray(),GLES20.GL_LINES,0.76f,0.75f,0.62f)
                draw(floatArrayOf(-halfRoad,0.018f,-halfLength,-halfRoad,0.018f,halfLength,halfRoad,0.018f,-halfLength,halfRoad,0.018f,halfLength),GLES20.GL_LINES,0.68f,0.72f,0.76f)
                if (medianWidth > 0.01f) draw(floatArrayOf(-medianWidth/2f,0.024f,-halfLength,-medianWidth/2f,0.024f,halfLength,medianWidth/2f,0.024f,-halfLength,medianWidth/2f,0.024f,halfLength),GLES20.GL_LINES,0.82f,0.78f,0.55f)
            }
    
    
        }

        val poleTop=poleHeight
        val mountY=mountingHeight.coerceAtMost(poleTop).coerceAtLeast(0.5f)
        val armReach=armLength+outreach
        val poleRadiusBase=0.13f
        val poleRadiusTop=0.085f
        // Poste de concreto com conicidade proporcional à altura real.
        fun addPole(side:Float,z:Float) {
            val x=side*(sidewalkOuter+curbOffset)
            val direction=if(side<0f) 1f else -1f
            drawCylinder(floatArrayOf(x,0.02f,z),floatArrayOf(x,poleTop,z),poleRadiusBase,poleRadiusTop,0.67f,0.68f,0.66f)
            // Braço de aço laranja com comprimento real configurado.
            val armStart=floatArrayOf(x,mountY,z)
            val armEnd=floatArrayOf(x+direction*armReach,mountY+0.10f,z)
            drawCylinder(armStart,armEnd,0.045f,0.04f,1.0f,0.34f,0.035f)
            // Luminária compacta: corpo, aro e difusor inferior em dimensões físicas aproximadas.
            val headCenterX=armEnd[0]+direction*0.28f
            val headY=mountY+0.075f
            drawBox(headCenterX,headY,z,0.62f,0.105f,0.19f,0.18f,0.21f,0.24f)
            drawBox(headCenterX,headY-0.058f,z,0.52f,0.018f,0.145f,0.78f,0.88f,0.91f)
        }
        // Desenha os mesmos pontos físicos entregues ao cálculo fotométrico.
        // A geometria visual sempre usa os controles atuais, sem aguardar o cálculo fotométrico.
        val renderedLuminaires = run {
            val generated = mutableListOf<br.com.similu.photometry.Luminaire>()
            val armReach = armLength + outreach
            val outerLeft = -roadWidth / 2f - sidewalkWidth - curbOffset
            val outerRight = roadWidth / 2f + sidewalkWidth + curbOffset
            for (i in 0..3) {
                val y = (i - 1.5f) * spacing
                val sides = when (arrangement) { 0 -> listOf(-1); 1 -> listOf(if (i % 2 == 0) -1 else 1); else -> listOf(-1, 1) }
                if (polePlacement != 1) for (side in sides) {
                    val px = if (side < 0) outerLeft else outerRight
                    val toward = if (side < 0) 1.0 else -1.0
                    generated += br.com.similu.photometry.Luminaire(px.toDouble() + toward * armReach, y.toDouble(), mountingHeight.toDouble(), toward)
                }
                if (polePlacement != 0 && medianWidth >= 0.8f) {
                    val dirs = when (arrangement) { 0 -> listOf(1.0); 1 -> listOf(if (i % 2 == 0) 1.0 else -1.0); else -> listOf(-1.0, 1.0) }
                    for (toward in dirs) generated += br.com.similu.photometry.Luminaire(toward * armReach.toDouble(), y.toDouble(), mountingHeight.toDouble(), toward)
                }
            }
            generated
        }
        val supports = renderedLuminaires.map { lum ->
            Triple(lum.x - lum.toward * (armLength + outreach), lum.y, lum.height)
        }.distinctBy { Triple((it.first*10000).roundToInt(),(it.second*10000).roundToInt(),(it.third*10000).roundToInt()) }
        for ((px,pz,_) in supports) {
            drawCylinder(floatArrayOf(px.toFloat(),0.02f,pz.toFloat()),
                floatArrayOf(px.toFloat(),poleTop,pz.toFloat()),
                poleRadiusBase,poleRadiusTop,0.67f,0.68f,0.66f)
        }
        for (lum in renderedLuminaires) {
            val px = lum.x - lum.toward * (armLength + outreach)
            val armEnd = floatArrayOf(lum.x.toFloat(),mountY+0.10f,lum.y.toFloat())
            drawCylinder(floatArrayOf(px.toFloat(),mountY,lum.y.toFloat()),armEnd,
                0.045f,0.04f,1.0f,0.34f,0.035f)
            val headX = lum.x.toFloat() + lum.toward.toFloat()*0.28f
            drawBox(headX,mountY+0.075f,lum.y.toFloat(),0.62f,0.105f,0.19f,0.18f,0.21f,0.24f)
            drawBox(headX,mountY+0.017f,lum.y.toFloat(),0.52f,0.018f,0.145f,0.78f,0.88f,0.91f)
        }
    }

    /**
     * Falso colorido baseado exclusivamente na malha visual (visualGrid/visualX/visualY).
     * Uma única textura representa toda a largura e os quatro vãos em coordenadas reais.
     */
    private fun drawHeatmap(hw: Float, hl: Float) {
        val m = metrics ?: return
        val nx=m.visualNx; val ny=m.visualNy
        if (nx<2 || ny<2 || m.visualGrid.size<nx*ny || m.visualX.size<nx || m.visualY.size<ny) return
        if (!isShutdown && heatMetrics !== m && heatSignature == 0) {
            heatMetrics = m
            val generation = ++heatGeneration
            val snapshot = m
            val logScale = heatLogarithmic
            try {
                heatExecutor.execute task@{
                    if (isShutdown) return@task
                    try {
                val outW=min(2048,max(512,nx*4)); val outH=min(2048,max(512,ny*4))
                val pixels=ByteBuffer.allocateDirect(outW*outH*4)
                val palette = arrayOf(
                    intArrayOf(0, 0, 0), intArrayOf(122, 0, 184), intArrayOf(0, 0, 255),
                    intArrayOf(0, 255, 255), intArrayOf(0, 255, 0), intArrayOf(255, 255, 0),
                    intArrayOf(255, 107, 0), intArrayOf(255, 0, 0), intArrayOf(255, 255, 255)
                )
                val logLevels = doubleArrayOf(0.0, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0)
                fun colorAt(lux: Double): IntArray {
                    val v = if (lux.isFinite()) lux.coerceAtLeast(0.0) else 0.0
                    val t = if (!logScale) {
                        v.coerceAtMost(10.0) / 10.0 * (palette.size - 1)
                    } else {
                        val segment = (0 until logLevels.lastIndex).firstOrNull { v <= logLevels[it + 1] }
                            ?: (logLevels.lastIndex - 1)
                        val fraction = ((v - logLevels[segment]) / (logLevels[segment + 1] - logLevels[segment]))
                            .coerceIn(0.0, 1.0)
                        (segment + fraction) / (logLevels.size - 1) * (palette.size - 1)
                    }
                    val bounded = t.coerceIn(0.0, (palette.size - 1).toDouble())
                    val i = bounded.toInt().coerceIn(0, palette.lastIndex - 1)
                    val f = bounded - i
                    return IntArray(3) { c ->
                        (palette[i][c] * (1.0 - f) + palette[i + 1][c] * f).roundToInt().coerceIn(0, 255)
                    }
                }
                val maxLuxLut = if (logScale) 30.0 else 10.0
                val lutScale = 100.0
                val lutSize = (maxLuxLut * lutScale).roundToInt()
                val lut = Array(lutSize + 1) { index -> colorAt(index / lutScale) }
                fun sample(px:Double,py:Double):Double {
                    val x=px.coerceIn(0.0,(nx-1).toDouble()); val y=py.coerceIn(0.0,(ny-1).toDouble())
                    val x0=floor(x).toInt(); val y0=floor(y).toInt()
                    val x1=(x0+1).coerceAtMost(nx-1); val y1=(y0+1).coerceAtMost(ny-1)
                    val fx=x-x0; val fy=y-y0
                    val a=snapshot.visualAt(x0,y0)*(1-fx)+snapshot.visualAt(x1,y0)*fx
                    val b=snapshot.visualAt(x0,y1)*(1-fx)+snapshot.visualAt(x1,y1)*fx
                    val v=a*(1-fy)+b*fy
                    return if (v.isFinite()) v else 0.0
                }
                for(py in 0 until outH) {
                    val sy=py.toDouble()*(ny-1)/(outH-1).coerceAtLeast(1)
                    for(px in 0 until outW) {
                        val sx=px.toDouble()*(nx-1)/(outW-1).coerceAtLeast(1)
                        val rgb=lut[(sample(sx,sy)*lutScale).roundToInt().coerceIn(0,lutSize)]
                        pixels.put(rgb[0].toByte()); pixels.put(rgb[1].toByte()); pixels.put(rgb[2].toByte()); pixels.put(0xFF.toByte())
                    }
                }
                pixels.position(0)
                if (!isShutdown && generation == heatGeneration) {
                    pendingHeatPixels.set(HeatPixels(generation,outW,outH,pixels))
                    if (!isShutdown) requestFrame?.invoke()
                }
                    } catch (_: Exception) {
                        if (generation == heatGeneration) pendingHeatPixels.set(null)
                    }
                }
            } catch (_: RejectedExecutionException) {
                // A view liberada pode receber o último frame da fila GL; não reenvia tarefas.
            }
        }
        if (isShutdown) return
        val ready=pendingHeatPixels.get()
        if (ready != null && ready.generation == heatGeneration) {
            if (heatTextureIds[0]==0) GLES20.glGenTextures(1,heatTextureIds,0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,heatTextureIds[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT,1)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,ready.width,ready.height,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,ready.bytes)
            heatSignature=ready.generation
            pendingHeatPixels.compareAndSet(ready,null)
        }
        if (heatSignature == 0) return
        val x0=m.visualX.first().toFloat(); val x1=m.visualX.last().toFloat()
        val z0=m.visualY.first().toFloat(); val z1=m.visualY.last().toFloat()
        drawTexturedQuad(x0,0f,x1,z0,z1,heatTextureIds[0])
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,0)
        GLES20.glUniform1f(texturedLocation,0f)
    }

    /** Uma superfície única, com UV cobrindo a extensão real da malha visual. */
    private fun drawTexturedQuad(x0: Float, y: Float, x1: Float, z0: Float, z1: Float, texture: Int) {
        val data = floatArrayOf(
            x0,y,z0, 0f,0f, x1,y,z0, 1f,0f, x1,y,z1, 1f,1f,
            x0,y,z0, 0f,0f, x1,y,z1, 1f,1f, x0,y,z1, 0f,1f
        )
        val buffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(data).position(0)
        val stride = 5 * 4
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glUniform1i(textureLocation, 0)
        GLES20.glUniform1f(texturedLocation, 1f)
        GLES20.glUniform4f(colorLocation, 1f,1f,1f,1f)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glEnableVertexAttribArray(texCoordLocation)
        GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, stride, buffer)
        buffer.position(3)
        GLES20.glVertexAttribPointer(texCoordLocation, 2, GLES20.GL_FLOAT, false, stride, buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(texCoordLocation)
    }

    /** Malha cilíndrica triangulada entre dois pontos, usada no fuste e no braço. */
    private fun drawCylinder(a:FloatArray,b:FloatArray,r0:Float,r1:Float,cr:Float,cg:Float,cb:Float) {
        val dx=b[0]-a[0]; val dy=b[1]-a[1]; val dz=b[2]-a[2]
        val len=sqrt(dx*dx+dy*dy+dz*dz).coerceAtLeast(0.0001f)
        val ux=dx/len; val uy=dy/len; val uz=dz/len
        var vx=uy; var vy=-ux; var vz=0f
        var vl=sqrt(vx*vx+vy*vy+vz*vz)
        if(vl<0.001f){vx=1f;vy=0f;vz=0f;vl=1f}
        vx/=vl;vy/=vl;vz/=vl
        val wx=uy*vz-uz*vy; val wy=uz*vx-ux*vz; val wz=ux*vy-uy*vx
        val verts=ArrayList<Float>()
        val steps=12
        for(i in 0 until steps) {
            val t0=2.0*PI*i/steps; val t1=2.0*PI*(i+1)/steps
            fun point(p:FloatArray,r:Float,t:Double):FloatArray {
                val c=cos(t).toFloat(); val s=sin(t).toFloat()
                return floatArrayOf(p[0]+r*(vx*c+wx*s),p[1]+r*(vy*c+wy*s),p[2]+r*(vz*c+wz*s))
            }
            val p0=point(a,r0,t0); val p1=point(a,r0,t1); val q0=point(b,r1,t0); val q1=point(b,r1,t1)
            verts.addAll(p0.toList());verts.addAll(p1.toList());verts.addAll(q1.toList())
            verts.addAll(p0.toList());verts.addAll(q1.toList());verts.addAll(q0.toList())
        }
        draw(verts.toFloatArray(),GLES20.GL_TRIANGLES,cr,cg,cb)
    }

    /** Paralelepípedo simples para a carcaça e o difusor da luminária. */
    private fun drawBox(cx:Float,cy:Float,cz:Float,l:Float,h:Float,w:Float,r:Float,g:Float,b:Float) {
        val x0=cx-l/2; val x1=cx+l/2; val y0=cy-h/2; val y1=cy+h/2; val z0=cz-w/2; val z1=cz+w/2
        val v=floatArrayOf(
            x0,y0,z0, x1,y0,z0, x1,y1,z0, x0,y0,z0, x1,y1,z0, x0,y1,z0,
            x0,y0,z1, x1,y1,z1, x1,y0,z1, x0,y0,z1, x0,y1,z1, x1,y1,z1,
            x0,y0,z0, x0,y1,z0, x0,y1,z1, x0,y0,z0, x0,y1,z1, x0,y0,z1,
            x1,y0,z0, x1,y0,z1, x1,y1,z1, x1,y0,z0, x1,y1,z1, x1,y1,z0,
            x0,y1,z0, x1,y1,z0, x1,y1,z1, x0,y1,z0, x1,y1,z1, x0,y1,z1,
            x0,y0,z0, x1,y0,z1, x1,y0,z0, x0,y0,z0, x0,y0,z1, x1,y0,z1
        )
        draw(v,GLES20.GL_TRIANGLES,r,g,b)
    }

    private fun draw(vertices:FloatArray, mode:Int, r:Float,g:Float,b:Float) {
        if(vertices.isEmpty()) return
        val buffer:FloatBuffer=ByteBuffer.allocateDirect(vertices.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(vertices).position(0)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(texCoordLocation)
        GLES20.glVertexAttrib2f(texCoordLocation,0f,0f)
        GLES20.glUniform1f(texturedLocation,0f)
        GLES20.glVertexAttribPointer(position,3,GLES20.GL_FLOAT,false,0,buffer)
        GLES20.glUniform4f(colorLocation,r,g,b,1f)
        GLES20.glLineWidth(2.2f)
        GLES20.glDrawArrays(mode,0,vertices.size/3)
        GLES20.glDisableVertexAttribArray(position)
    }
    private fun shader(type:Int,src:String):Int { val s=GLES20.glCreateShader(type); GLES20.glShaderSource(s,src); GLES20.glCompileShader(s); return s }
    private fun perspective(m:FloatArray,f:Float,a:Float,n:Float,far:Float) {
        m.fill(0f); val q=(1.0/tan(Math.toRadians((f/2).toDouble()))).toFloat()
        m[0]=q/a; m[5]=q; m[10]=-(far+n)/(far-n); m[11]=-1f; m[14]=-(2*far*n)/(far-n)
    }
    private fun lookAt(m:FloatArray, ex:Float,ey:Float,ez:Float,cx:Float,cy:Float,cz:Float,ux:Float,uy:Float,uz:Float) {
        val fx=cx-ex; val fy=cy-ey; val fz=cz-ez
        val fl=sqrt(fx*fx+fy*fy+fz*fz).coerceAtLeast(0.0001f)
        val fnx=fx/fl; val fny=fy/fl; val fnz=fz/fl
        var sx=fny*uz-fnz*uy; var sy=fnz*ux-fnx*uz; var sz=fnx*uy-fny*ux
        val sl=sqrt(sx*sx+sy*sy+sz*sz).coerceAtLeast(0.0001f); sx/=sl; sy/=sl; sz/=sl
        val ux2=sy*fnz-sz*fny; val uy2=sz*fnx-sx*fnz; val uz2=sx*fny-sy*fnx
        m[0]=sx; m[1]=ux2; m[2]=-fnx; m[3]=0f
        m[4]=sy; m[5]=uy2; m[6]=-fny; m[7]=0f
        m[8]=sz; m[9]=uz2; m[10]=-fnz; m[11]=0f
        m[12]=-(sx*ex+sy*ey+sz*ez); m[13]=-(ux2*ex+uy2*ey+uz2*ez); m[14]=fnx*ex+fny*ey+fnz*ez; m[15]=1f
    }
    private fun multiply(o:FloatArray,a:FloatArray,b:FloatArray) {
        for(i in 0..3) for(j in 0..3) { var s=0f; for(k in 0..3) s+=a[k*4+j]*b[i*4+k]; o[i*4+j]=s }
    }
}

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

class RoadView(context: Context) : GLSurfaceView(context) {
    private val renderer3d = RoadRenderer()
    private var lastX = 0f
    private var lastY = 0f
    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer3d)
        renderMode = RENDERMODE_CONTINUOUSLY
        preserveEGLContextOnPause = true
    }
    fun setMetrics(m: Metrics?) { renderer3d.metrics = m }
    fun setGeometry(road: Float, spacing: Float, height: Float, arm: Float, arrangement: Int) {
        renderer3d.roadWidth = road.coerceIn(4f, 20f)
        renderer3d.spacing = spacing.coerceIn(2f, 200f)
        renderer3d.mountingHeight = height.coerceIn(4f, 20f)
        renderer3d.armLength = arm.coerceIn(0.3f, 5f)
        renderer3d.arrangement = arrangement.coerceIn(0, 2)
    }
    fun setDisplayMode(top: Boolean, heat: Boolean) {
        renderer3d.topView = top
        renderer3d.heatMode = heat
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { lastX=e.x; lastY=e.y; return true }
            MotionEvent.ACTION_MOVE -> {
                if (!renderer3d.topView) {
                    renderer3d.yaw += (e.x-lastX)*0.5f
                    renderer3d.pitch=(renderer3d.pitch+(e.y-lastY)*0.35f).coerceIn(12f,82f)
                }
                lastX=e.x; lastY=e.y; return true
            }
        }
        return true
    }
}

private class RoadRenderer : GLSurfaceView.Renderer {
    @Volatile var yaw=35f
    @Volatile var pitch=48f
    @Volatile var roadWidth=7f
    @Volatile var spacing=30f
    @Volatile var mountingHeight=9f
    @Volatile var armLength=2f
    @Volatile var arrangement=0
    @Volatile var topView=false
    @Volatile var heatMode=false
    @Volatile var metrics: Metrics?=null
    private var program=0
    private var position=0
    private var matrixLocation=0
    private var colorLocation=0

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.035f,0.055f,0.09f,1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        val vs="attribute vec3 p; uniform mat4 m; void main(){gl_Position=m*vec4(p,1.0);}"
        val fs="precision mediump float; uniform vec4 color; void main(){gl_FragColor=color;}"
        val v=shader(GLES20.GL_VERTEX_SHADER,vs)
        val f=shader(GLES20.GL_FRAGMENT_SHADER,fs)
        program=GLES20.glCreateProgram()
        GLES20.glAttachShader(program,v); GLES20.glAttachShader(program,f); GLES20.glLinkProgram(program)
        position=GLES20.glGetAttribLocation(program,"p")
        matrixLocation=GLES20.glGetUniformLocation(program,"m")
        colorLocation=GLES20.glGetUniformLocation(program,"color")
    }
    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) { GLES20.glViewport(0,0,w,h) }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        val projection=FloatArray(16)
        perspective(projection, if(topView) 52f else 43f, 1f, 0.1f, 35f)
        val view=FloatArray(16)
        look(view)
        val m=FloatArray(16); multiply(m,projection,view)
        GLES20.glUniformMatrix4fv(matrixLocation,1,false,m,0)
        val halfW=(roadWidth/7f).coerceIn(0.55f,2.2f)*0.72f
        val halfL=(spacing/30f).coerceIn(0.55f,2.5f)*1.8f
        // Pavimento principal: a largura e o comprimento acompanham os controles geométricos.
        draw(floatArrayOf(-halfW,0f,-halfL, halfW,0f,-halfL, halfW,0f,halfL, -halfW,0f,halfL), GLES20.GL_TRIANGLE_FAN, 0.10f,0.14f,0.20f)
        // Bordas e eixo viário.
        draw(floatArrayOf(-halfW,0.012f,-halfL,-halfW,0.012f,halfL, halfW,0.012f,-halfL,halfW,0.012f,halfL), GLES20.GL_LINES,0.38f,0.48f,0.58f)
        draw(floatArrayOf(0f,0.018f,-halfL,0f,0.018f,halfL),GLES20.GL_LINES,0.82f,0.78f,0.55f)
        // Postes simplificados e braços: posição lateral conforme a disposição selecionada.
        val poleY=(mountingHeight/9f).coerceIn(0.45f,1.8f)
        val armX=(armLength/2f).coerceIn(0.15f,0.7f)
        val poles=ArrayList<Float>()
        fun addPole(x:Float,z:Float) {
            poles.addAll(listOf(x,0.02f,z,x,poleY,z))
            poles.addAll(listOf(x,poleY,z,x+armX,poleY,z))
            poles.addAll(listOf(x+armX,poleY,z,x+armX,poleY-0.07f,z))
        }
        when(arrangement) {
            0 -> { addPole(-halfW-0.22f,-halfL*0.78f); addPole(-halfW-0.22f,halfL*0.78f) }
            1 -> { addPole(-halfW-0.22f,-halfL*0.78f); addPole(halfW+0.22f,halfL*0.78f) }
            else -> { addPole(-halfW-0.22f,-halfL*0.78f); addPole(halfW+0.22f,-halfL*0.78f); addPole(-halfW-0.22f,halfL*0.78f); addPole(halfW+0.22f,halfL*0.78f) }
        }
        draw(poles.toFloatArray(),GLES20.GL_LINES,0.76f,0.82f,0.91f)
        if(heatMode && metrics != null) {
            draw(floatArrayOf(-halfW*0.75f,0.025f,-halfL*0.65f,halfW*0.75f,0.025f,-halfL*0.65f,halfW*0.75f,0.025f,halfL*0.65f,-halfW*0.75f,0.025f,halfL*0.65f),GLES20.GL_TRIANGLE_FAN,0.72f,0.58f,0.18f)
        }
    }
    private fun draw(vertices:FloatArray, mode:Int, r:Float,g:Float,b:Float) {
        if(vertices.isEmpty()) return
        val buffer:FloatBuffer=ByteBuffer.allocateDirect(vertices.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(vertices).position(0)
        GLES20.glEnableVertexAttribArray(position)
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
    private fun look(m:FloatArray) {
        val y=if(topView) 0.0 else Math.toRadians(yaw.toDouble())
        val p=if(topView) Math.toRadians(82.0) else Math.toRadians(pitch.toDouble())
        val cx=(cos(y)*cos(p)).toFloat()
        val cz=(sin(y)*cos(p)).toFloat()
        val cy=sin(p).toFloat()
        m.fill(0f); m[0]=1f; m[5]=1f; m[10]=1f
        m[12]=0f; m[13]=-0.28f-cy*0.3f; m[14]=-5.4f; m[15]=1f
    }
    private fun multiply(o:FloatArray,a:FloatArray,b:FloatArray) {
        for(i in 0..3) for(j in 0..3) { var s=0f; for(k in 0..3) s+=a[k*4+j]*b[i*4+k]; o[i*4+j]=s }
    }
}

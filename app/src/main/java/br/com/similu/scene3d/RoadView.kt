package br.com.similu.scene3d

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import br.com.similu.photometry.Metrics
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

class RoadView(context: Context) : GLSurfaceView(context) {
    private val renderer3d = RoadRenderer()
    private var lastX = 0f; private var lastY = 0f
    init { setEGLContextClientVersion(2); setRenderer(renderer3d); renderMode = RENDERMODE_CONTINUOUSLY }
    fun setMetrics(m: Metrics?) { renderer3d.metrics = m }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { lastX=e.x; lastY=e.y; return true }
            MotionEvent.ACTION_MOVE -> { renderer3d.yaw += (e.x-lastX)*0.5f; renderer3d.pitch=(renderer3d.pitch+(e.y-lastY)*0.35f).coerceIn(12f,82f); lastX=e.x;lastY=e.y; return true }
        }; return true
    }
}
private class RoadRenderer : GLSurfaceView.Renderer {
    var yaw=35f; var pitch=48f; var metrics: Metrics?=null
    private var program=0
    private val vertices = floatArrayOf(
        -1f,0f,-2f, 1f,0f,-2f, 1f,0f,2f, -1f,0f,2f,
        -1.35f,0f,-2f,-1.35f,0f,2f, 1.35f,0f,-2f,1.35f,0f,2f
    )
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.035f,0.045f,0.07f,1f); GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        val vs="attribute vec3 p; uniform mat4 m; void main(){gl_Position=m*vec4(p,1.0);}"
        val fs="precision mediump float; uniform vec4 color; void main(){gl_FragColor=color;}"
        val v=shader(GLES20.GL_VERTEX_SHADER,vs); val f=shader(GLES20.GL_FRAGMENT_SHADER,fs)
        program=GLES20.glCreateProgram(); GLES20.glAttachShader(program,v); GLES20.glAttachShader(program,f); GLES20.glLinkProgram(program)
    }
    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) { GLES20.glViewport(0,0,w,h) }
    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT); GLES20.glUseProgram(program)
        val matrix=FloatArray(16); perspective(matrix, 45f, 1.0f, 0.1f, 30f)
        val model=FloatArray(16); look(model)
        val m=FloatArray(16); multiply(m,matrix,model)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program,"m"),1,false,m,0)
        val pos=GLES20.glGetAttribLocation(program,"p"); GLES20.glEnableVertexAttribArray(pos)
        val b=java.nio.ByteBuffer.allocateDirect(vertices.size*4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();b.put(vertices).position(0)
        GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,b)
        draw(0,4,0.13f,0.16f,0.2f); draw(4,2,0.22f,0.24f,0.28f); draw(6,2,0.22f,0.24f,0.28f)
        GLES20.glDisableVertexAttribArray(pos)
    }
    private fun draw(first:Int,count:Int,r:Float,g:Float,b:Float){GLES20.glUniform4f(GLES20.glGetUniformLocation(program,"color"),r,g,b,1f);GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN,first,count)}
    private fun shader(type:Int,src:String):Int { val s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);return s }
    private fun perspective(m:FloatArray,f:Float,a:Float,n:Float,far:Float){m.fill(0f);val q=(1.0/tan(Math.toRadians((f/2).toDouble()))).toFloat();m[0]=q/a;m[5]=q;m[10]=-(far+n)/(far-n);m[11]=-1f;m[14]=-(2*far*n)/(far-n)}
    private fun look(m:FloatArray){val y=Math.toRadians(yaw.toDouble());val p=Math.toRadians(pitch.toDouble());val x=(cos(y)*cos(p)).toFloat();val z=(sin(y)*cos(p)).toFloat();val up=(sin(p)).toFloat();m.fill(0f);m[0]=1f;m[5]=1f;m[10]=1f;m[12]=0f;m[13]=-0.3f;m[14]=-5f;m[15]=1f}
    private fun multiply(o:FloatArray,a:FloatArray,b:FloatArray){for(i in 0..3)for(j in 0..3){var s=0f;for(k in 0..3)s+=a[k*4+j]*b[i*4+k];o[i*4+j]=s}}
}

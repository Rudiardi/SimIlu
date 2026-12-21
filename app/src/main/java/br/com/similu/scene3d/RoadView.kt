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
    private var lastSpan = 0f
    private var dragging = false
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
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX=e.x; lastY=e.y; dragging=true; return true }
            MotionEvent.ACTION_POINTER_DOWN -> { lastSpan=span(e); return true }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount >= 2) {
                    val now=span(e)
                    if(lastSpan>0f && now>0f) renderer3d.distance=(renderer3d.distance*lastSpan/now).coerceIn(3f,22f)
                    lastSpan=now
                } else if(dragging) {
                    val dx=e.x-lastX; val dy=e.y-lastY
                    if(e.eventTime-e.downTime>0) {
                        renderer3d.yaw=(renderer3d.yaw+dx*0.45f)%360f
                        renderer3d.pitch=(renderer3d.pitch-dy*0.35f).coerceIn(8f,88f)
                    }
                }
                lastX=e.x; lastY=e.y; return true
            }
            MotionEvent.ACTION_POINTER_UP -> { lastSpan=0f; return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging=false; lastSpan=0f; return true }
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
    @Volatile var armLength=2f
    @Volatile var arrangement=0
    @Volatile var topView=false
    @Volatile var heatMode=false
    @Volatile var metrics: Metrics?=null
    private var program=0
    private var position=0
    private var matrixLocation=0
    private var colorLocation=0
    private var aspect=1f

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
    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GLES20.glViewport(0,0,w,h)
        aspect=w.toFloat()/h.coerceAtLeast(1)
    }
    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        val projection=FloatArray(16)
        perspective(projection, if(topView) 52f else 43f, aspect, 0.1f, 80f)
        val view=FloatArray(16)
        val targetY=0.1f
        val az=Math.toRadians(yaw.toDouble())
        val el=Math.toRadians(if(topView) 87.0 else pitch.toDouble())
        val ex=(distance*cos(el)*cos(az)).toFloat()
        val ey=(distance*sin(el)).toFloat()
        val ez=(distance*cos(el)*sin(az)).toFloat()
        lookAt(view, ex,targetY+ey,ez, 0f,targetY,0f, 0f,1f,0f)
        val m=FloatArray(16); multiply(m,projection,view)
        GLES20.glUniformMatrix4fv(matrixLocation,1,false,m,0)

        val halfW=(roadWidth/7f).coerceIn(0.55f,2.2f)*0.72f
        val halfL=(spacing/30f).coerceIn(0.55f,2.5f)*1.8f
        draw(floatArrayOf(-halfW,0f,-halfL, halfW,0f,-halfL, halfW,0f,halfL, -halfW,0f,halfL), GLES20.GL_TRIANGLE_FAN, 0.10f,0.14f,0.20f)
        draw(floatArrayOf(-halfW,0.012f,-halfL,-halfW,0.012f,halfL, halfW,0.012f,-halfL,halfW,0.012f,halfL), GLES20.GL_LINES,0.38f,0.48f,0.58f)
        draw(floatArrayOf(0f,0.018f,-halfL,0f,0.018f,halfL),GLES20.GL_LINES,0.82f,0.78f,0.55f)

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
        if (heatMode) drawHeatmap(halfW, halfL)
    }

    /** Mapa interpolado por células e curvas de nível extraídas da mesma matriz de lux. */
    private fun drawHeatmap(hw: Float, hl: Float) {
        val m=metrics ?: return
        if(m.nx<2 || m.ny<2 || m.grid.size<m.nx*m.ny) return
        fun px(ix:Int)=(-hw + 2f*hw*ix/(m.nx-1)).toFloat()
        fun pz(iy:Int)=(-hl + 2f*hl*iy/(m.ny-1)).toFloat()
        val lo=m.minimum
        val hi=m.maximum.coerceAtLeast(lo+0.001)
        fun color(v:Double):FloatArray {
            val t=((v-lo)/(hi-lo)).toFloat().coerceIn(0f,1f)
            return when {
                t<0.25f -> floatArrayOf(0.05f,0.15f+2.8f*t,0.95f)
                t<0.5f -> floatArrayOf(0.05f,0.85f,0.95f-3.2f*(t-0.25f))
                t<0.75f -> floatArrayOf(3.2f*(t-0.5f),0.9f,0.05f)
                else -> floatArrayOf(1f,0.9f-2.8f*(t-0.75f),0.05f)
            }
        }
        // Duas faces triangulares por célula, coloridas pelos valores calculados nos vértices.
        for(y in 0 until m.ny-1) for(x in 0 until m.nx-1) {
            val coords=listOf(
                floatArrayOf(px(x),0.03f,pz(y)), floatArrayOf(px(x+1),0.03f,pz(y)),
                floatArrayOf(px(x+1),0.03f,pz(y+1)), floatArrayOf(px(x),0.03f,pz(y+1))
            )
            val avg=(m.valueAt(x,y)+m.valueAt(x+1,y)+m.valueAt(x+1,y+1)+m.valueAt(x,y+1))/4.0
            val c=color(avg)
            draw(floatArrayOf(
                coords[0][0],coords[0][1],coords[0][2], coords[1][0],coords[1][1],coords[1][2],
                coords[2][0],coords[2][1],coords[2][2], coords[3][0],coords[3][1],coords[3][2]
            ),GLES20.GL_TRIANGLE_FAN,c[0],c[1],c[2])
        }
        // Contornos de isolux: interpolação linear nas arestas de cada célula (marching squares simplificado).
        val levels=listOf(lo+(hi-lo)*0.25,lo+(hi-lo)*0.5,lo+(hi-lo)*0.75)
        for(level in levels) {
            val lines=ArrayList<Float>()
            for(y in 0 until m.ny-1) for(x in 0 until m.nx-1) {
                val v=listOf(m.valueAt(x,y),m.valueAt(x+1,y),m.valueAt(x+1,y+1),m.valueAt(x,y+1))
                val p=listOf(floatArrayOf(px(x),0.055f,pz(y)),floatArrayOf(px(x+1),0.055f,pz(y)),floatArrayOf(px(x+1),0.055f,pz(y+1)),floatArrayOf(px(x),0.055f,pz(y+1)))
                val hits=ArrayList<FloatArray>()
                for(edge in 0..3) {
                    val a=edge; val b=(edge+1)%4
                    if((v[a]<level && v[b]>=level)||(v[b]<level && v[a]>=level)) {
                        val t=((level-v[a])/(v[b]-v[a])).toFloat()
                        hits.add(floatArrayOf(p[a][0]+(p[b][0]-p[a][0])*t,0.06f,p[a][2]+(p[b][2]-p[a][2])*t))
                    }
                }
                if(hits.size>=2) { lines.addAll(hits[0].toList()); lines.addAll(hits[1].toList()) }
            }
            draw(lines.toFloatArray(),GLES20.GL_LINES,1f,1f,1f)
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
        GLES20.glPointSize(7f)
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

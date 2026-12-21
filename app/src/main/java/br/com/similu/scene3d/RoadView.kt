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
    fun setGeometry(road: Float, spacing: Float, height: Float, arm: Float, pole: Float, outreach: Float, sidewalk: Float, offset: Float, median: Float, arrangement: Int, lanes: Int, directions: Int, polePlacement: Int) {
        renderer3d.roadWidth = road.coerceIn(4f, 20f)
        renderer3d.spacing = spacing.coerceIn(2f, 200f)
        renderer3d.mountingHeight = height.coerceIn(4f, 20f)
        renderer3d.armLength = arm.coerceIn(0.3f, 5f)
        renderer3d.poleHeight = pole.coerceIn(1f, 30f)
        renderer3d.outreach = outreach.coerceIn(0f, 6f)
        renderer3d.sidewalkWidth = sidewalk.coerceIn(0f, 10f)
        renderer3d.curbOffset = offset.coerceIn(0f, 5f)
        renderer3d.medianWidth = median.coerceIn(0f, 20f)
        renderer3d.arrangement = arrangement.coerceIn(0, 2)
        renderer3d.lanesPerDirection = lanes.coerceIn(1, 4)
        renderer3d.trafficDirections = directions.coerceIn(1, 2)
        renderer3d.polePlacement = polePlacement.coerceIn(0, 2)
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
    @Volatile var heatMode=false
    @Volatile var metrics: Metrics?=null
    private var program=0
    private var position=0
    private var matrixLocation=0
    private var colorLocation=0
    private var vertexColorLocation=0
    private var aspect=1f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.035f,0.055f,0.09f,1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        val vs="attribute vec3 p; attribute vec4 vertexColor; uniform mat4 m; varying vec4 vColor; void main(){gl_Position=m*vec4(p,1.0);vColor=vertexColor;}"
        val fs="precision mediump float; varying vec4 vColor; uniform vec4 color; void main(){gl_FragColor=vColor;}"
        val v=shader(GLES20.GL_VERTEX_SHADER,vs)
        val f=shader(GLES20.GL_FRAGMENT_SHADER,fs)
        program=GLES20.glCreateProgram()
        GLES20.glAttachShader(program,v); GLES20.glAttachShader(program,f); GLES20.glLinkProgram(program)
        position=GLES20.glGetAttribLocation(program,"p")
        matrixLocation=GLES20.glGetUniformLocation(program,"m")
        colorLocation=GLES20.glGetUniformLocation(program,"color")
        vertexColorLocation=GLES20.glGetAttribLocation(program,"vertexColor")
    }
    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GLES20.glViewport(0,0,w,h)
        aspect=w.toFloat()/h.coerceAtLeast(1)
    }
    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        val projection=FloatArray(16)
        val halfW=roadWidth/2f
        val halfL=spacing/2f
        val totalW=roadWidth+2f*sidewalkWidth+medianWidth
        val sceneRadius=max(halfL,totalW/2f).coerceAtLeast(4f)
        val cameraDistance=(sceneRadius*2.8f*(distance/7.5f)).coerceIn(sceneRadius*0.9f,sceneRadius*8f)
        perspective(projection, if(topView) 52f else 43f, aspect, 0.1f, max(250f, spacing*5f))
        val view=FloatArray(16)
        val targetY=0.2f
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
        val halfLength=spacing/2f
        val sidewalkOuter=halfRoad+sidewalkWidth
        val totalHalfWidth=sidewalkOuter+medianWidth/2f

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
        if (polePlacement != 1) {
            when(arrangement) {
                0 -> { addPole(-1f,-halfLength); addPole(-1f,halfLength) }
                1 -> { addPole(-1f,-halfLength); addPole(1f,halfLength) }
                else -> { addPole(-1f,-halfLength); addPole(1f,-halfLength); addPole(-1f,halfLength); addPole(1f,halfLength) }
            }
        }
        if (polePlacement != 0 && medianWidth >= 0.8f) {
            fun addCentralPole(z: Float) {
                drawCylinder(floatArrayOf(0f,0.02f,z),floatArrayOf(0f,poleTop,z),poleRadiusBase,poleRadiusTop,0.67f,0.68f,0.66f)
                for (direction in listOf(-1f,1f)) {
                    val endX = direction * armReach
                    drawCylinder(floatArrayOf(0f,mountY,z),floatArrayOf(endX,mountY+0.10f,z),0.045f,0.04f,1.0f,0.34f,0.035f)
                    val headX = endX + direction*0.28f
                    drawBox(headX,mountY+0.075f,z,0.62f,0.105f,0.19f,0.18f,0.21f,0.24f)
                    drawBox(headX,mountY+0.017f,z,0.52f,0.018f,0.145f,0.78f,0.88f,0.91f)
                }
            }
            when(arrangement) {
                0 -> { addCentralPole(-halfLength); addCentralPole(halfLength) }
                1 -> { addCentralPole(-halfLength); addCentralPole(halfLength) }
                else -> { addCentralPole(-halfLength); addCentralPole(halfLength) }
            }
        }
        if (heatMode) drawHeatmap(roadWidth/2f, spacing/2f)
    }

    /** Falso colorido contínuo: malha de triângulos com interpolação de cores na GPU. */
    private fun drawHeatmap(hw: Float, hl: Float) {
        val m=metrics ?: return
        if(m.nx<2 || m.ny<2 || m.grid.size<m.nx*m.ny) return
        val directions=if(m.directionLabels.distinct().size>1) 2 else 1
        val median=if(directions==2) medianWidth else 0f
        val segmentWidth=(roadWidth-median).coerceAtLeast(0.1f)/directions
        val rowsPerDirection=m.ny/directions
        val lo=m.minimum
        val hi=m.maximum.coerceAtLeast(lo+0.001)
        fun color(v:Double):FloatArray {
            val t=((v-lo)/(hi-lo)).toFloat().coerceIn(0f,1f)
            return when {
                t<0.25f -> floatArrayOf(0.05f,0.15f+3.2f*t,1f,1f)
                t<0.5f -> floatArrayOf(0.05f+3.2f*(t-0.25f),0.95f,1f-3.8f*(t-0.25f),1f)
                t<0.75f -> floatArrayOf(0.85f+0.6f*(t-0.5f),0.95f,0.05f,1f)
                else -> floatArrayOf(1f,0.95f-3.4f*(t-0.75f),0.05f,1f)
            }
        }
        fun xAt(direction:Int,ix:Int):Float {
            val local=(m.xCoordinates.getOrNull(ix) ?: segmentWidth.toDouble()*(ix+0.5)/m.nx).toFloat()
            return -roadWidth/2f+direction*(segmentWidth+median)+local
        }
        fun zAt(iy:Int):Float = -spacing/2f+(m.yCoordinates.getOrNull(iy) ?: spacing.toDouble()*(iy+0.5)/m.ny).toFloat()
        val vertices=ArrayList<Float>((m.nx-1)*(m.ny-1)*6*7)
        fun vertex(x:Float,z:Float,c:FloatArray) {
            vertices.add(x); vertices.add(0.035f); vertices.add(z)
            vertices.add(c[0]); vertices.add(c[1]); vertices.add(c[2]); vertices.add(c[3])
        }
        fun triangle(x0:Float,z0:Float,c0:FloatArray,x1:Float,z1:Float,c1:FloatArray,x2:Float,z2:Float,c2:FloatArray) {
            vertex(x0,z0,c0); vertex(x1,z1,c1); vertex(x2,z2,c2)
        }
        for(direction in 0 until directions) {
            val first=direction*rowsPerDirection
            val last=(first+rowsPerDirection).coerceAtMost(m.ny)
            for(iy in first until last-1) for(ix in 0 until m.nx-1) {
                val x0=xAt(direction,ix); val x1=xAt(direction,ix+1)
                val z0=zAt(iy); val z1=zAt(iy+1)
                val c00=color(m.valueAt(ix,iy)); val c10=color(m.valueAt(ix+1,iy))
                val c11=color(m.valueAt(ix+1,iy+1)); val c01=color(m.valueAt(ix,iy+1))
                triangle(x0,z0,c00,x1,z0,c10,x1,z1,c11)
                triangle(x0,z0,c00,x1,z1,c11,x0,z1,c01)
            }
        }
        // Prolonga o gradiente até os dois passeios, sem linhas/juntas por cima.
        if(sidewalkWidth>0.01f) {
            for(iy in 0 until m.ny-1) {
                val direction=if(iy<rowsPerDirection) 0 else directions-1
                val rowStart=direction*rowsPerDirection
                if(iy<rowStart || iy>=rowStart+rowsPerDirection-1) continue
                val z0=zAt(iy); val z1=zAt(iy+1)
                val left0=color(m.valueAt(0,iy)); val left1=color(m.valueAt(0,iy+1))
                val right0=color(m.valueAt(m.nx-1,iy)); val right1=color(m.valueAt(m.nx-1,iy+1))
                val roadLeft=-roadWidth/2f; val roadRight=roadWidth/2f
                val outerLeft=roadLeft-sidewalkWidth; val outerRight=roadRight+sidewalkWidth
                triangle(outerLeft,z0,left0,roadLeft,z0,left0,roadLeft,z1,left1)
                triangle(outerLeft,z0,left0,roadLeft,z1,left1,outerLeft,z1,left1)
                triangle(roadRight,z0,right0,outerRight,z0,right0,outerRight,z1,right1)
                triangle(roadRight,z0,right0,outerRight,z1,right1,roadRight,z1,right1)
            }
        }
        if(vertices.isNotEmpty()) drawColored(vertices.toFloatArray())
    }

    /** Cada vértice contém posição XYZ e cor RGBA; a GPU interpola entre amostras. */
    private fun drawColored(data:FloatArray) {
        if(data.isEmpty()) return
        val buffer=ByteBuffer.allocateDirect(data.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(data).position(0)
        val stride=7*4
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glEnableVertexAttribArray(vertexColorLocation)
        GLES20.glVertexAttribPointer(position,3,GLES20.GL_FLOAT,false,stride,buffer)
        buffer.position(3)
        GLES20.glVertexAttribPointer(vertexColorLocation,4,GLES20.GL_FLOAT,false,stride,buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,data.size/7)
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(vertexColorLocation)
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
        GLES20.glDisableVertexAttribArray(vertexColorLocation)
        GLES20.glVertexAttrib4f(vertexColorLocation,r,g,b,1f)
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

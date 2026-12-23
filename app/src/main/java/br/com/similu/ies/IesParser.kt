package br.com.similu.ies

import kotlin.math.*

data class PhotometryInfo(
    val sourceFile: String? = null,
    val test: String? = null,
    val testLab: String? = null,
    val manufacturer: String? = null,
    val catalog: String? = null,
    val luminaire: String? = null,
    val lamp: String? = null,
    val other: String? = null,
    val units: Int? = null,
    val apertureWidthM: Double? = null,
    val apertureLengthM: Double? = null,
    val apertureHeightM: Double? = null,
    val luminaireNumber: String? = null,
    val fileName: String? = null,
    val dateUser: String? = null,
    val luminaireLengthM: Double? = null,
    val luminaireWidthM: Double? = null,
    val luminaireHeightM: Double? = null,
    val luminousAreaLengthM: Double? = null,
    val luminousAreaWidthM: Double? = null,
    val luminousAreaHeightC0M: Double? = null,
    val luminousAreaHeightC90M: Double? = null,
    val luminousAreaHeightC180M: Double? = null,
    val luminousAreaHeightC270M: Double? = null,
    val downwardFluxFraction: Double? = null,
    val luminaireOutputRatio: Double? = null,
    val conversionFactor: Double? = null,
    val measurementTiltDeg: Double? = null,
    val luminaireTypeIndicator: Int? = null,
    val symmetryIndicator: Int? = null,
    val cPlaneCount: Int? = null,
    val cPlaneSpacingDeg: Double? = null,
    val gammaAngleCount: Int? = null,
    val gammaSpacingDeg: Double? = null,
    val lampSetCount: Int? = null,
    val lampColorTemperatureK: Double? = null,
    val lampColorRenderingIndex: Double? = null,
    val directRatios: List<Double> = emptyList()
)

data class Photometry(
    val label: String, val lamps: Int, val lumensPerLamp: Double,
    val candelaMultiplier: Double, val verticalAngles: DoubleArray,
    val horizontalAngles: DoubleArray, val candela: Array<DoubleArray>,
    val tilt: String, val photometricType: Int = 1, val ballastFactor: Double = 1.0,
    val inputWatts: Double = 0.0,
    val info: PhotometryInfo = PhotometryInfo(),
    val warnings: List<String> = emptyList()
) {
    fun intensity(c: Double, gamma: Double): Double {
        val h = mapHorizontal(c)
        val g = gamma.coerceIn(verticalAngles.first(), verticalAngles.last())
        val (i,j) = bracket(horizontalAngles,h)
        val a = interpolate(candela[i],verticalAngles,g)
        val b = interpolate(candela[j],verticalAngles,g)
        val t = if(i==j) 0.0 else ((h-horizontalAngles[i])/(horizontalAngles[j]-horizontalAngles[i])).coerceIn(0.0,1.0)
        return (a+(b-a)*t)*candelaMultiplier
    }
    /** Integra a distribuição de candelas sobre o ângulo sólido para estimar lúmens. */
    fun integratedFluxLumens(): Double {
        if (verticalAngles.size < 2 || horizontalAngles.isEmpty()) return 0.0
        val vr = verticalAngles.map { Math.toRadians(it) }
        val hr = horizontalAngles.map { Math.toRadians(it) }
        val plane = candela.map { row ->
            var total = 0.0
            for (i in 0 until verticalAngles.lastIndex) {
                // Candela é interpolada linearmente entre os ângulos do IES.
                // Integração analítica de I(gamma) * sen(gamma), evitando
                // erro grande quando o arquivo contém poucos ângulos verticais.
                val a = vr[i]
                val b = vr[i + 1]
                val delta = b - a
                val c0 = row[i]
                val slope = (row[i + 1] - c0) / delta
                val weighted = c0 * (cos(a) - cos(b)) +
                    slope * (sin(b) - delta * cos(b) - sin(a))
                total += weighted
            }
            total
        }
        val integral = if (plane.size == 1) plane[0] * 2.0 * Math.PI else {
            var total = 0.0
            for (i in 0 until plane.lastIndex) total += (plane[i] + plane[i + 1]) * 0.5 * (hr[i + 1] - hr[i])
            when {
                horizontalAngles.first() == 0.0 && horizontalAngles.last() == 90.0 -> total * 4.0
                horizontalAngles.first() == 0.0 && horizontalAngles.last() == 180.0 -> total * 2.0
                horizontalAngles.first() == 90.0 && horizontalAngles.last() == 270.0 -> total * 2.0
                else -> total
            }
        }
        return (integral * candelaMultiplier).coerceAtLeast(0.0)
    }
    fun effectiveFluxLumens(): Double = if (lumensPerLamp >= 0.0) lamps * lumensPerLamp else integratedFluxLumens()

    fun mapHorizontal(angle: Double): Double {
        if(horizontalAngles.size==1) return horizontalAngles[0]
        val first=horizontalAngles.first(); val last=horizontalAngles.last()
        var a=((angle%360.0)+360.0)%360.0
        return when {
            first==0.0 && last==90.0 -> {
                a %= 180.0
                min(a,180.0-a).coerceIn(0.0,90.0)
            }
            first==0.0 && last==180.0 -> min(a,360.0-a)
            first==90.0 && last==270.0 -> {
                if(a<90.0) a+=360.0
                if(a>270.0) 540.0-a else a
            }
            first==0.0 && last==360.0 -> a
            else -> a.coerceIn(first,last)
        }
    }
    private fun bracket(a:DoubleArray,x:Double):Pair<Int,Int> {
        if(a.size<2||x<=a.first()) return 0 to 0
        if(x>=a.last()) return a.lastIndex to a.lastIndex
        val i=(0 until a.lastIndex).first { x>=a[it]&&x<=a[it+1] }
        return i to i+1
    }
    private fun interpolate(v:DoubleArray,a:DoubleArray,x:Double):Double {
        val(i,j)=bracket(a,x)
        if(i==j)return v[i]
        val t=((x-a[i])/(a[j]-a[i])).coerceIn(0.0,1.0)
        return v[i]+(v[j]-v[i])*t
    }
}

object IesParser {
    private val tagPattern = Regex("(?im)^\\[([^\\r\\n\\]]+)]\\s*(.*?)\\s*$")

    fun parse(text:String):Photometry {
        require(text.isNotBlank()) { "Arquivo IES vazio." }
        val clean=text.replace("\r","")
        val tags = tagPattern.findAll(clean).associate { it.groupValues[1].trim().uppercase() to it.groupValues[2].trim() }
        val tiltMatch=Regex("(?im)^TILT\\s*=\\s*([^\\n]+)").find(clean)
            ?:throw IllegalArgumentException("Cabeçalho LM-63 inválido: TILT não encontrado.")
        val tilt=tiltMatch.groupValues[1].trim()
        require(tilt.equals("NONE",true)) { "TILT=$tilt ainda não é suportado. Use IES com TILT=NONE." }
        val marker=Regex("(?i)TILT\\s*=\\s*[^\\n]+").find(clean)!!.range.last+1
        val tokens=clean.substring(marker).trim().split(Regex("\\s+"))
        var p=0
        fun next(name:String)=tokens.getOrNull(p++)?.toDoubleOrNull()
            ?:throw IllegalArgumentException("Dados IES incompletos ou inválidos ($name).")
        val lamps=next("lâmpadas").toInt()
        val lumens=next("lúmens")
        val multiplier=next("multiplicador")
        val nv=next("ângulos verticais").toInt()
        val nh=next("ângulos horizontais").toInt()
        val type=next("tipo fotométrico").toInt()
        val units=next("unidades").toInt()
        val rawWidth=next("largura")
        val rawLength=next("comprimento")
        val rawHeight=next("altura")
        val ballast=next("ballast factor")
        next("future use"); val inputWatts = next("input watts")
        require(units in 1..2) { "Unidade de dimensão IES desconhecida: $units." }
        require(type==1) { "Tipo fotométrico IES não suportado: encontrado tipo $type. Importe um arquivo LM-63 tipo C (valor 1)." }
        require(lamps>0&&nv in 2..721&&nh in 1..361) { "Dimensões IES fora do intervalo suportado." }
        val vertical=DoubleArray(nv){next("ângulo vertical")}
        val horizontal=DoubleArray(nh){next("ângulo horizontal")}
        require(vertical.asList().zipWithNext().all{(a,b)->a<b}&&horizontal.asList().zipWithNext().all{(a,b)->a<b}) { "Sequência de ângulos IES inválida ou não ordenada." }
        val cd=Array(nh){DoubleArray(nv){next("candela")}}
        val scale = if (units == 1) 0.3048 else 1.0
        val info = PhotometryInfo(
            test = tags["TEST"], testLab = tags["TESTLAB"], manufacturer = tags["MANUFAC"],
            catalog = tags["LUMCAT"], luminaire = tags["LUMINAIRE"], lamp = tags["LAMP"],
            other = tags["OTHER"], units = units,
            apertureWidthM = rawWidth * scale, apertureLengthM = rawLength * scale,
            apertureHeightM = rawHeight * scale
        )
        val provisional = Photometry(clean.substringBefore('\n').take(100),lamps,lumens,multiplier,vertical,horizontal,cd,tilt,type,ballast,inputWatts,info)
        val integrated = provisional.integratedFluxLumens()
        val declared = lamps * lumens
        val warnings = buildList {
            if (inputWatts <= 0.0) add("Potência de entrada ausente ou igual a zero.")
            if (cd.any { row -> row.any { it < 0.0 } }) add("O arquivo contém valores de candela negativos.")
            if (lumens >= 0.0 && declared > 0.0 && abs(integrated - declared) / declared > 0.05)
                add("Fluxo declarado (" + declared.toInt() + " lm) difere mais de 5% do fluxo integrado (" + integrated.toInt() + " lm).")
            if (vertical.first() > 0.0 || vertical.last() < 180.0)
                add("Distribuição vertical não cobre todo o intervalo de 0° a 180°.")
            if (abs(ballast - 1.0) > 1e-6) add("Ballast factor diferente de 1,0 (" + ballast + ").")
        }
        return provisional.copy(warnings = warnings)
    }
}

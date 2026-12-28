package br.com.similu.comparison.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import br.com.similu.ies.Photometry
import br.com.similu.ies.PhotometryInfo
import br.com.similu.navigation.CompareTabState
import br.com.similu.photometry.ComparisonAnalytics
import br.com.similu.photometry.MetricComparisonRow
import br.com.similu.photometry.analysis.PhotometricAnalysis
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.*

data class Phase9ReportOptions(
    val company: String = "", val project: String = "", val responsible: String = "",
    val logoUri: String = "", val hoursPerYear: Double? = 4200.0, val tariff: Double? = null,
    val reachThresholdLux: Double = 1.0, val logarithmicScale: Boolean = false,
    val standardReference: String = "", val lightingClass: String = "",
    val polarSmoothing: Boolean = true, val language: String = "pt-BR",
    val includeCandelaAppendix: Boolean = false,
    val responsibleCrea: String = "", val artNumber: String = "", val pavement: String = "",
    val deltaConvention: DeltaConvention = DeltaConvention.A_MINUS_B
)

enum class DeltaConvention { A_MINUS_B, B_MINUS_A }
enum class ReportCompleteness { PRESENT, MISSING, PENDING }

internal fun reportDelta(valueA: Double?, valueB: Double?, convention: DeltaConvention): Double? =
    when (convention) {
        DeltaConvention.A_MINUS_B -> valueA?.let { a -> valueB?.let { a - it } }
        DeltaConvention.B_MINUS_A -> valueB?.let { b -> valueA?.let { b - it } }
    }?.takeIf { it.isFinite() }

data class ReportMetadata(
    val standardReference: String, val lightingClass: String, val mfA: String, val mfB: String,
    val annualHours: Double?, val tariffPerKwh: Double?,
    val responsible: String = "", val responsibleCrea: String = "", val artNumber: String = "",
    val pavement: String = "", val mfAValue: Double? = null, val mfBValue: Double? = null
) {
    val hasNorm: Boolean get() = standardReference.isNotBlank() && lightingClass.isNotBlank()
    val normLabel: String get() = if (hasNorm) "$standardReference • Classe $lightingClass" else "SEM NORMA DEFINIDA"
    val maintenanceAStatus: ReportCompleteness get() = if (mfAValue?.let { it.isFinite() && it > 0.0 } == true) ReportCompleteness.PRESENT else ReportCompleteness.MISSING
    val maintenanceBStatus: ReportCompleteness get() = if (mfBValue?.let { it.isFinite() && it > 0.0 } == true) ReportCompleteness.PRESENT else ReportCompleteness.MISSING
    val tariffStatus: ReportCompleteness get() = if (tariffPerKwh?.let { it.isFinite() && it >= 0.0 } == true) ReportCompleteness.PRESENT else ReportCompleteness.MISSING
    val hoursStatus: ReportCompleteness get() = if (annualHours?.let { it.isFinite() && it in 0.0..8760.0 } == true) ReportCompleteness.PRESENT else ReportCompleteness.MISSING
    val missingMaintenance: Boolean get() = maintenanceAStatus != ReportCompleteness.PRESENT || maintenanceBStatus != ReportCompleteness.PRESENT
    val missingCostInputs: Boolean get() = hoursStatus != ReportCompleteness.PRESENT || tariffStatus != ReportCompleteness.PRESENT || missingMaintenance
    val costStatus: ReportCompleteness get() = if (missingCostInputs) ReportCompleteness.PENDING else ReportCompleteness.PRESENT
}

object Phase9ReportExporter {
    data class ReportPayload internal constructor(
        val state: CompareTabState,
        val options: Phase9ReportOptions,
        val indicatorsA: br.com.similu.photometry.ComparisonIndicators,
        val indicatorsB: br.com.similu.photometry.ComparisonIndicators,
        val rows: List<MetricComparisonRow>,
        val metadata: ReportMetadata,
        val photometryA: br.com.similu.photometry.analysis.PhotometricSummary,
        val photometryB: br.com.similu.photometry.analysis.PhotometricSummary,
        val profilesA: br.com.similu.photometry.ProfileSeries,
        val profilesB: br.com.similu.photometry.ProfileSeries,
        val energyA: Double?,
        val energyB: Double?,
        val costA: Double?,
        val costB: Double?,
        val costStatusText: String
    )

    /** Snapshot único consumido pelos exportadores PDF, CSV e HTML. */
    fun createPayload(s: CompareTabState, o: Phase9ReportOptions): ReportPayload {
        require(s.result != null && !s.stale) { "Atualize a comparação antes de exportar." }
        val result = requireNotNull(s.result)
        val a = s.indicatorsA ?: ComparisonAnalytics.indicators(
            result.a, requireNotNull(s.iesA), s.roadConfig,
            s.fluxA.replace(",", ".").toDoubleOrNull() ?: 1.0, s.powerA.replace(",", ".").toDoubleOrNull()
        )
        val b = s.indicatorsB ?: ComparisonAnalytics.indicators(
            result.b, requireNotNull(s.iesB), s.roadConfig,
            s.fluxB.replace(",", ".").toDoubleOrNull() ?: 1.0, s.powerB.replace(",", ".").toDoubleOrNull()
        )
        val state = s.copy(indicatorsA = a, indicatorsB = b)
        val factorA = s.fluxA.replace(",", ".").toDoubleOrNull() ?: 1.0
        val factorB = s.fluxB.replace(",", ".").toDoubleOrNull() ?: 1.0
        val rotationA = s.rotationA.replace(",", ".").toDoubleOrNull() ?: 0.0
        val rotationB = s.rotationB.replace(",", ".").toDoubleOrNull() ?: 0.0
        val photoA = PhotometricAnalysis.analyze(requireNotNull(s.iesA), factorA, s.roadConfig.mountingHeight, rotationA)
        val photoB = PhotometricAnalysis.analyze(requireNotNull(s.iesB), factorB, s.roadConfig.mountingHeight, rotationB)
        val meta = metadata(state, o)
        val energyA = meta.annualHours?.let { a.kwPerKm?.times(it) }?.takeIf { it.isFinite() }
        val energyB = meta.annualHours?.let { b.kwPerKm?.times(it) }?.takeIf { it.isFinite() }
        val costA = if (meta.missingCostInputs) null else energyA?.times(requireNotNull(meta.tariffPerKwh))?.takeIf { it.isFinite() }
        val costB = if (meta.missingCostInputs) null else energyB?.times(requireNotNull(meta.tariffPerKwh))?.takeIf { it.isFinite() }
        val costStatus = if (costA != null && costB != null) "ESTIMADO" else "PENDENTE"
        return ReportPayload(
            state, o, a, b, rowsFrom(a, b, state), meta, photoA, photoB,
            ComparisonAnalytics.profiles(result.a), ComparisonAnalytics.profiles(result.b),
            energyA, energyB, costA, costB, costStatus
        )
    }
    private val palette = intArrayOf(Color.BLACK,0xFF7A00B8.toInt(),Color.BLUE,Color.CYAN,Color.GREEN,Color.YELLOW,0xFFFF6B00.toInt(),Color.RED,Color.WHITE)
    private fun n(v:Double?):String = v?.takeIf{it.isFinite()}?.let{String.format(Locale.US,"%.4f",it)} ?: ""
    private fun q(v:String)="\"" + v.replace("\"","\"\"").replace("\n"," ") + "\""
    private fun positive(raw: String): Double? = raw.replace(",", ".").toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    private fun metadata(s:CompareTabState,o:Phase9ReportOptions)=ReportMetadata(
        o.standardReference,o.lightingClass,s.mfA.trim(),s.mfB.trim(),
        o.hoursPerYear?.takeIf { it.isFinite() && it in 0.0..8760.0 },
        o.tariff?.takeIf { it.isFinite() && it >= 0.0 },
        o.responsible,o.responsibleCrea,o.artNumber,o.pavement,positive(s.mfA),positive(s.mfB)
    )
    private fun delta(r: MetricComparisonRow, convention: DeltaConvention): Double? =
        reportDelta(r.valueA, r.valueB, convention)
    private fun deltaLabel(convention: DeltaConvention) =
        if (convention == DeltaConvention.A_MINUS_B) "Diferença (A - B)" else "Diferença (B - A)"
    private fun deltaNote(convention: DeltaConvention) =
        if (convention == DeltaConvention.A_MINUS_B) "Diferença = A menos B; positivo indica A maior e negativo indica B maior."
        else "Diferença = B menos A; positivo indica B maior e negativo indica A maior."
    private fun shown(v:Double?):String = v?.takeIf{it.isFinite()}?.let{n(it)} ?: "NÃO INFORMADO"
    private fun unit(label:String):String = when {
        "(lx)" in label -> "lx"
        "(lm/W)" in label -> "lm/W"
        "(cd/klm)" in label -> "cd/klm"
        "(lm)" in label -> "lm"
        "(W)" in label -> "W"
        "(kW/km)" in label -> "kW/km"
        "(kWh/km.ano)" in label -> "kWh/km.ano"
        "(W/m2)" in label -> "W/m²"
        "(W/(lx.m2))" in label -> "W/(lx·m²)"
        "(%)" in label -> "%"
        "(m)" in label -> "m"
        else -> "—"
    }
    private fun cleanLabel(label:String):String = label.replace(" (Ix)"," (lx)").replace(" (lux)"," (lx)")
    private fun indicators(s:CompareTabState):Pair<br.com.similu.photometry.ComparisonIndicators,br.com.similu.photometry.ComparisonIndicators>{
        val r=requireNotNull(s.result){"Calcule a comparacao antes de exportar."}
        return ComparisonAnalytics.indicators(r.a,s.iesA!!,s.roadConfig,s.fluxA.replace(",",".").toDoubleOrNull()?:1.0,s.powerA.replace(",",".").toDoubleOrNull()) to
            ComparisonAnalytics.indicators(r.b,s.iesB!!,s.roadConfig,s.fluxB.replace(",",".").toDoubleOrNull()?:1.0,s.powerB.replace(",",".").toDoubleOrNull())
    }
    private fun rows(s:CompareTabState):List<MetricComparisonRow>{
        val (a,b)=indicators(s)
        return rowsFrom(a,b,s)
    }

    private fun rowsFrom(a: br.com.similu.photometry.ComparisonIndicators, b: br.com.similu.photometry.ComparisonIndicators, s: CompareTabState): List<MetricComparisonRow> {
        val energyHours=s.energyHoursPerYear.replace(",",".").toDoubleOrNull()?.takeIf{it.isFinite() && it in 0.0..8760.0}
        return listOf(
            MetricComparisonRow("Em pista (lx)",a.roadSurface.average,b.roadSurface.average,true),
            MetricComparisonRow("Emin pista (lx)",a.roadSurface.minimum,b.roadSurface.minimum,true),
            MetricComparisonRow("Emax pista (lx)",a.roadSurface.maximum,b.roadSurface.maximum,null),
            MetricComparisonRow("U0 pista",a.roadSurface.u0,b.roadSurface.u0,true),
            MetricComparisonRow("Ud pista",a.roadSurface.ud,b.roadSurface.ud,true),
            MetricComparisonRow("Emax/Em pista",a.roadSurface.maxMean,b.roadSurface.maxMean,null),
            MetricComparisonRow("Em calcada (lx)",a.sidewalkSurface?.average,b.sidewalkSurface?.average,true),
            MetricComparisonRow("Emin calcada (lx)",a.sidewalkSurface?.minimum,b.sidewalkSurface?.minimum,true),
            MetricComparisonRow("Emax calcada (lx)",a.sidewalkSurface?.maximum,b.sidewalkSurface?.maximum,null),
            MetricComparisonRow("U0 calcada",a.sidewalkSurface?.u0,b.sidewalkSurface?.u0,true),
            MetricComparisonRow("Ud calcada",a.sidewalkSurface?.ud,b.sidewalkSurface?.ud,true),
            MetricComparisonRow("Emax/Em calcada",a.sidewalkSurface?.maxMean,b.sidewalkSurface?.maxMean,null),
            MetricComparisonRow("Fluxo efetivo (lm)",a.effectiveFluxLm,b.effectiveFluxLm,null),
            MetricComparisonRow("Potencia (W)",a.inputPowerW,b.inputPowerW,false),
            MetricComparisonRow("Eficacia (lm/W)",a.efficacyLmW,b.efficacyLmW,true),
            MetricComparisonRow("ULOR (%)",a.ulorPercent,b.ulorPercent,false),
            MetricComparisonRow("DLOR (%)",a.dlorPercent,b.dlorPercent,null),
            MetricComparisonRow("I70 (cd/klm)",a.i70CdKlM,b.i70CdKlM,false),
            MetricComparisonRow("I80 (cd/klm)",a.i80CdKlM,b.i80CdKlM,false),
            MetricComparisonRow("I90 (cd/klm)",a.i90CdKlM,b.i90CdKlM,false),
            MetricComparisonRow("Imax (cd/klm)",a.iMaxCdKlM,b.iMaxCdKlM,false),
            MetricComparisonRow("Fator de utilizacao",a.utilizationFactor,b.utilizationFactor,true),
            MetricComparisonRow("Potencia especifica (W/m2)",a.wattsPerSquareMeter,b.wattsPerSquareMeter,false),
            MetricComparisonRow("Dp (W/(lx.m2))",a.dp,b.dp,false),
            MetricComparisonRow("Postes/km",a.polesPerKm,b.polesPerKm,null),
            MetricComparisonRow("Potencia (kW/km)",a.kwPerKm,b.kwPerKm,false),
            MetricComparisonRow("Energia anual (kWh/km.ano)",energyHours?.let{a.kwPerKm?.times(it)},energyHours?.let{b.kwPerKm?.times(it)},false),
            MetricComparisonRow("Fluxo (lm/km)",a.lumensPerKm,b.lumensPerKm,null)
        )
    }

    fun createCsv(context:Context,s:CompareTabState,o:Phase9ReportOptions):File {
        val payload = createPayload(s, o)
        val a = payload.indicatorsA; val b = payload.indicatorsB
        val g=s.roadConfig; val m=payload.metadata
        val f=File(context.cacheDir,"similu-relatorio.csv")
        fun winner(r:MetricComparisonRow):String = when {
            r.valueA==null || r.valueB==null -> "NÃO DISPONÍVEL"
            r.higherIsBetter==null -> "NÃO SE APLICA"
            abs(r.valueA-r.valueB)<1e-9 -> "EMPATE"
            r.winner=="A" -> "A"
            else -> "B"
        }
        f.writeText(buildString {
            append('\uFEFF'); appendLine("SIMILU - RELATÓRIO TÉCNICO DE COMPARAÇÃO")
            appendLine("Empresa;"+q(o.company)); appendLine("Projeto;"+q(o.project)); appendLine("Responsável;"+q(o.responsible))
            appendLine("CREA/CAU;"+q(o.responsibleCrea.ifBlank { "NÃO INFORMADO" }))
            appendLine("ART/RRT;"+q(o.artNumber.ifBlank { "NÃO INFORMADO" }))
            appendLine("Pavimento;"+q(o.pavement.ifBlank { "NÃO INFORMADO" }))
            appendLine("Data;"+q(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(java.util.Date())))
            appendLine("Norma de referência;"+q(m.standardReference.ifBlank{"SEM NORMA DEFINIDA"}))
            appendLine("Classe de iluminação;"+q(m.lightingClass.ifBlank{"SEM NORMA DEFINIDA"}))
            appendLine("MF A;"+q(if (m.maintenanceAStatus == ReportCompleteness.PRESENT) m.mfA else "NÃO INFORMADO"))
            appendLine("MF B;"+q(if (m.maintenanceBStatus == ReportCompleteness.PRESENT) m.mfB else "NÃO INFORMADO"))
            appendLine("Horas anuais (h/ano);"+(m.annualHours?.let{n(it)}?:q("NÃO INFORMADO")))
            appendLine("Tarifa (R$/kWh);"+(m.tariffPerKwh?.let{n(it)}?:q("NÃO INFORMADO")))
            appendLine(); appendLine("GEOMETRIA E ARRANJO")
            appendLine("Largura pista (m);Vão (m);Altura montagem (m);Altura poste (m);Braço (m);Avanço (m);Inclinação braço (m);Calçada (m);Recuo (m);Mediana (m);Arranjo;Implantação;Sentidos;Faixas/sentido")
            appendLine(listOf(g.roadWidth,g.spacing,g.mountingHeight,g.poleHeight,g.armLength,g.outreach,g.armRise,g.sidewalkWidth,g.curbOffset,g.medianWidth).joinToString(";"){n(it)}+";"+g.arrangement.name+";"+g.polePlacement.name+";"+g.trafficDirections+";"+g.lanesPerDirection)
            appendLine(); appendLine("MÉTRICAS COMPARATIVAS")
            appendLine("Métrica;Unidade;Luminária A;Luminária B;"+deltaLabel(o.deltaConvention)+";Melhor")
            payload.rows.forEach { r ->
                appendLine(listOf(q(cleanLabel(r.label)),q(unit(r.label)),shown(r.valueA),shown(r.valueB),delta(r,o.deltaConvention)?.takeIf { it.isFinite() }?.let{String.format(Locale.US,"%+.4f",it)}?:"NÃO INFORMADO",winner(r)).joinToString(";"))
            }
            appendLine("Convenção da diferença;"+q(deltaNote(o.deltaConvention)))
            appendLine(); appendLine("ZONAS E CLASSIFICAÇÃO FOTOMÉTRICA")
            appendLine("Luminária;Código;Descrição;Fluxo (lm);Percentual (%)")
            listOf("A" to payload.photometryA,"B" to payload.photometryB).forEach{(label,z)->
                z.zones.forEach{appendLine(label+";"+it.gammaStartDeg+"-"+it.gammaEndDeg+";Zona angular;"+n(it.fluxLumens)+";"+n(it.percentOfLuminaireFlux))}
                z.lcsZones.forEach{appendLine(label+";"+it.code+";"+q(it.description)+";"+shown(it.fluxLumens)+";"+shown(it.percentOfLuminaireFlux))}
                appendLine(label+";Tipo IES;"+(z.iesType?:"N/A")+";"+q(z.iesTypeMeasured)+";")
                appendLine(label+";Alcance;"+(z.longitudinalReach?:"N/A")+";"+shown(z.longitudinalReachMeasured)+";")
                appendLine(label+";Cutoff;"+z.cutoffClass+";"+q(z.cutoffNote)+";")
                appendLine(label+";CIE;"+z.cieFluxCode+";"+q(z.cieDefinitionNote)+";")
            }
            appendLine(); appendLine("ENERGIA E CUSTO"); appendLine("Indicador;Luminária A;Luminária B")
            appendLine("Horas anuais (h/ano);"+(m.annualHours?.let{n(it)}?:"NÃO INFORMADO")+";"+(m.annualHours?.let{n(it)}?:"NÃO INFORMADO"))
            appendLine("Potência (kW/km);"+shown(a.kwPerKm)+";"+shown(b.kwPerKm))
            appendLine("Energia (kWh/km.ano);"+(payload.energyA?.let{shown(it)}?:"PENDENTE")+";"+(payload.energyB?.let{shown(it)}?:"PENDENTE"))
            appendLine("Tarifa (R$/kWh);"+(m.tariffPerKwh?.let{n(it)}?:"NÃO INFORMADO")+";"+(m.tariffPerKwh?.let{n(it)}?:"NÃO INFORMADO"))
            appendLine("Custo (R$/km.ano);"+(payload.costA?.let{n(it)}?:"PENDENTE")+";"+(payload.costB?.let{n(it)}?:"PENDENTE"))
            appendLine("Status de custo;"+q(if(payload.costStatusText=="PENDENTE")"PENDENTE — confira MF, horas, tarifa e potência disponível." else "ESTIMADO com os parâmetros informados."))
            appendLine("Status MF A;"+(if(m.maintenanceAStatus==ReportCompleteness.PRESENT)"INFORMADO" else "NÃO INFORMADO"))
            appendLine("Status MF B;"+(if(m.maintenanceBStatus==ReportCompleteness.PRESENT)"INFORMADO" else "NÃO INFORMADO"))
            appendLine("Status tarifa;"+(if(m.tariffStatus==ReportCompleteness.PRESENT)"INFORMADO" else "NÃO INFORMADO"))
            appendLine("Status horas;"+(if(m.hoursStatus==ReportCompleteness.PRESENT)"INFORMADO" else "NÃO INFORMADO"))
            appendLine(); appendLine("INTERPRETAÇÃO E LIMITAÇÕES")
            appendLine("Equivalência baseada em Em;estimativa com eficácia constante; exige nova simulação para validar.")
            appendLine("Norma;"+q(m.normLabel+" — indicação não constitui declaração automática de conformidade."))
            appendLine("Observação;Calçada e zonas derivadas da grade visual são estimativas; verificar método e requisitos normativos aplicáveis.")
        },Charsets.UTF_8)
        return f
    }

    fun createHtml(context:Context,s:CompareTabState,o:Phase9ReportOptions):File {
        val payload = createPayload(s, o)
        val m=payload.metadata; val g=s.roadConfig
        val indA=payload.indicatorsA; val indB=payload.indicatorsB
        fun esc(v:String)=v.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
        val chartImages=listOf("polar","cartesian","cartesian_c","isocandela_a","isocandela_b","map_a","map_b","map_difference","profiles").mapNotNull { key ->
            runCatching {
                val png=createChartPng(context,s,key,o,payload)
                val encoded=android.util.Base64.encodeToString(png.readBytes(),android.util.Base64.NO_WRAP)
                "<section><h2>"+esc(chartTitlePtBr(key,s))+"</h2><img alt=\""+esc(chartTitlePtBr(key,s))+"\" style=\"width:100%;max-width:720px;height:auto\" src=\"data:image/png;base64,"+encoded+"\"/></section>"
            }.getOrNull()
        }
        fun winner(r:MetricComparisonRow)=when {
            r.valueA==null||r.valueB==null -> "NÃO DISPONÍVEL"
            r.higherIsBetter==null -> "NÃO SE APLICA"
            abs(r.valueA-r.valueB)<1e-9 -> "EMPATE"
            r.winner=="A" -> "A"
            else -> "B"
        }
        val f=File(context.cacheDir,"similu-relatorio.html")
        f.writeText(buildString {
            append("<!doctype html><html lang=\"pt-BR\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Relatório SimIlu</title>")
            append("<style>body{font:14px Arial,sans-serif;color:#172033;margin:28px;line-height:1.45}h1,h2{color:#172554}table{border-collapse:collapse;width:100%;font-size:12px;margin:12px 0}th,td{border:1px solid #cbd5e1;padding:7px;text-align:left}th{background:#e8edf5}.warn{background:#fff2cc;padding:10px;border-left:4px solid #d99a00}.muted{color:#475569}img{display:block;width:100%;max-width:720px;height:auto;margin:12px auto}</style></head><body>")
            append("<h1>Relatório técnico de iluminação viária</h1><p>"+esc(o.company)+" • "+esc(o.project)+" • "+esc(o.responsible)+" • CREA/CAU: "+esc(o.responsibleCrea.ifBlank { "NÃO INFORMADO" })+" • ART/RRT: "+esc(o.artNumber.ifBlank { "NÃO INFORMADO" })+"</p>")
            append("<h2>Premissas e completude</h2><table>")
            listOf("Norma / classe" to m.normLabel,"Responsável" to m.responsible.ifBlank{"NÃO INFORMADO"},"CREA/CAU" to m.responsibleCrea.ifBlank{"NÃO INFORMADO"},"ART/RRT" to m.artNumber.ifBlank{"NÃO INFORMADO"},"Pavimento" to m.pavement.ifBlank{"NÃO INFORMADO"},"MF A" to (if(m.maintenanceAStatus==ReportCompleteness.PRESENT)m.mfA else "NÃO INFORMADO"),"MF B" to (if(m.maintenanceBStatus==ReportCompleteness.PRESENT)m.mfB else "NÃO INFORMADO"),"Horas anuais" to (m.annualHours?.let{n(it)+" h/ano"}?:"NÃO INFORMADO"),"Tarifa" to (m.tariffPerKwh?.let{"R$ "+n(it)+"/kWh"}?:"NÃO INFORMADO")).forEach{append("<tr><th>"+esc(it.first)+"</th><td>"+esc(it.second)+"</td></tr>")}
            append("<tr><th>Status MF A</th><td>"+(if(m.maintenanceAStatus==ReportCompleteness.PRESENT)"INFORMADO" else "NÃO INFORMADO")+"</td></tr><tr><th>Status MF B</th><td>"+(if(m.maintenanceBStatus==ReportCompleteness.PRESENT)"INFORMADO" else "NÃO INFORMADO")+"</td></tr><tr><th>Status tarifa</th><td>"+(if(m.tariffStatus==ReportCompleteness.PRESENT)"INFORMADO" else "NÃO INFORMADO")+"</td></tr><tr><th>Status horas</th><td>"+(if(m.hoursStatus==ReportCompleteness.PRESENT)"INFORMADO" else "NÃO INFORMADO")+"</td></tr>")
            append("</table><p>Geometria: pista "+g.roadWidth+" m; vão "+g.spacing+" m; altura "+g.mountingHeight+" m; calçada "+g.sidewalkWidth+" m; arranjo "+g.arrangement+"; implantação "+g.polePlacement+"; sentidos "+g.trafficDirections+"; faixas/sentido "+g.lanesPerDirection+".</p>")
            append("<div class=\"warn\">Custo anual: "+(if(m.missingCostInputs || indA.kwPerKm?.isFinite()!=true || indB.kwPerKm?.isFinite()!=true)"PENDENTE — confira MF, horas, tarifa e potência disponível." else "estimado com os parâmetros informados.")+" "+esc(deltaNote(o.deltaConvention))+" Equivalência baseada em Em é estimativa e exige nova simulação.</div>")
            append("<h2>Métricas comparativas</h2><table><thead><tr><th>Métrica</th><th>Unidade</th><th>Luminária A</th><th>Luminária B</th><th>"+deltaLabel(o.deltaConvention)+"</th><th>Melhor</th></tr></thead><tbody>")
            rows(s).forEach{r->append("<tr><td>"+esc(cleanLabel(r.label))+"</td><td>"+esc(unit(r.label))+"</td><td>"+esc(shown(r.valueA))+"</td><td>"+esc(shown(r.valueB))+"</td><td>"+esc(delta(r,o.deltaConvention)?.takeIf { it.isFinite() }?.let{String.format(Locale.US,"%+.4f",it)}?:"NÃO INFORMADO")+"</td><td>"+esc(winner(r))+"</td></tr>")}
            append("</tbody></table><p class=\"muted\">Sinal positivo: A maior que B. Sinal negativo: B maior que A. Melhor depende do critério da métrica; máximos e indicadores sem critério único não recebem vencedor.</p>")
            append("<h2>Energia e custo</h2><table><tr><th>Indicador</th><th>Luminária A</th><th>Luminária B</th></tr>")
            val energyRows=listOf("Potência (kW/km)" to shown(indA.kwPerKm) to shown(indB.kwPerKm),"Energia (kWh/km.ano)" to (payload.energyA?.let{shown(it)}?:"PENDENTE") to (payload.energyB?.let{shown(it)}?:"PENDENTE"),"Custo (R$/km.ano)" to (payload.costA?.let{n(it)}?:"PENDENTE") to (payload.costB?.let{n(it)}?:"PENDENTE"))
            energyRows.forEach { row -> append("<tr><td>"+esc(row.first.first)+"</td><td>"+esc(row.first.second)+"</td><td>"+esc(row.second)+"</td></tr>") }
            append("<tr><td>Status de custo</td><td colspan=\"2\">"+esc(payload.costStatusText)+"</td></tr>")
            append("</table>")
            append("<h2>Como ler este relatório</h2><p>Em: iluminância média; Emin/Emax: menor/maior iluminância; U0: Emin/Em; Ud: Emin/Emax; Emax/Em: relação entre pico e média. ULOR: fluxo emitido para o hemisfério superior. LCS: classificação de distribuição luminosa por zonas. Cutoff: classificação de controle da luz em altos ângulos. CIE N1–N3: frações do fluxo descendente em cones de 41,4°, 60° e 75,5°; N4: fluxo descendente/fluxo total; N5: fluxo total/fluxo das lâmpadas, conforme as definições implementadas no SimIlu.</p>")
            chartImages.forEach{append(it)}
            append("<p>As classes normativas devem ser avaliadas para a via e a edição normativa aplicável. Este relatório não certifica conformidade por si só.</p></body></html>")
        },Charsets.UTF_8)
        return f
    }

    fun createCandelaCsv(context:Context,s:CompareTabState):File{
        val f=File(context.cacheDir,"similu-tabela-candelas-cd-klm.csv")
        f.writeText(buildString{append('\uFEFF');appendLine("Luminária;C (graus);Gama (graus);Intensidade (cd/klm)")
            listOf("A" to s.iesA!!,"B" to s.iesB!!).forEach{(label,p)->val flux=p.effectiveFluxLumens().coerceAtLeast(1e-9)
                p.horizontalAngles.forEachIndexed{ci,c->p.verticalAngles.forEachIndexed{gi,g->appendLine(label+";"+n(c)+";"+n(g)+";"+n((p.candela.getOrNull(ci)?.getOrNull(gi)?:0.0)*p.candelaMultiplier*1000.0/flux))}}}
        },Charsets.UTF_8);return f
    }

    fun createPdf(context:Context,s:CompareTabState,o:Phase9ReportOptions):File{
        val payload = createPayload(s, o)
        val r=requireNotNull(s.result);val a=payload.indicatorsA;val b=payload.indicatorsB;val doc=PdfDocument();var pageNo=0
        fun page(title:String,draw:(Canvas,Paint)->Unit){
            pageNo++;val pg=doc.startPage(PdfDocument.PageInfo.Builder(595,842,pageNo).create())
            val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.BLACK;textSize=9f}
            val canvas = pg.canvas
            canvas.drawColor(Color.WHITE)
            txt(canvas,p,title,32f,40f,17f,true)
            p.color=0xFF9AA3B2.toInt();canvas.drawLine(32f,53f,563f,53f,p);p.color=Color.BLACK
            canvas.save()
            canvas.clipRect(28f,58f,567f,808f)
            draw(canvas,p)
            canvas.restore()
            txt(canvas,p,"SimIlu • "+o.project+" • "+pageNo+" • "+deltaNote(o.deltaConvention),32f,824f,6.2f)
            doc.finishPage(pg)
        }
        val date=java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.getDefault()).format(java.util.Date())
        page(if(o.language=="English")"PROJECT REPORT" else "RELATÓRIO TÉCNICO"){c,p->
            val g=s.roadConfig
            val meta=payload.metadata
            p.color=0xFF182B4D.toInt()
            c.drawRect(32f,86f,563f,94f,p)
            p.color=0xFF6B4DE6.toInt()
            c.drawRect(32f,94f,190f,99f,p)
            p.color=Color.BLACK
            if(o.logoUri.isNotBlank())runCatching{context.contentResolver.openInputStream(android.net.Uri.parse(o.logoUri))?.use{BitmapFactory.decodeStream(it)}}.getOrNull()?.let{bm->
                c.drawBitmap(bm,null,android.graphics.Rect(430,112,555,185),p);bm.recycle()
            }
            txt(c,p,o.company.ifBlank{"EMPRESA NÃO INFORMADA"},32f,145f,13f,true)
            txt(c,p,o.project.ifBlank{"Projeto não informado"},32f,225f,23f,true)
            txt(c,p,"ESTUDO COMPARATIVO DE ILUMINAÇÃO VIÁRIA",32f,253f,9f,true)
            p.color=0xFFE7EAF0.toInt();c.drawLine(32f,292f,563f,292f,p);p.color=Color.BLACK
            txt(c,p,"RESPONSABILIDADE TÉCNICA",32f,325f,9f,true)
            txt(c,p,"Responsável: "+o.responsible.ifBlank{"NÃO INFORMADO"},32f,350f,10f)
            txt(c,p,"CREA/CAU: "+o.responsibleCrea.ifBlank{"NÃO INFORMADO"},32f,372f,9f)
            txt(c,p,"ART/RRT: "+o.artNumber.ifBlank{"NÃO INFORMADO"},32f,392f,9f)
            txt(c,p,"Data de emissão: "+date,32f,414f,9f)
            p.color=0xFFF1F3F8.toInt();c.drawRoundRect(32f,462f,563f,610f,8f,8f,p);p.color=Color.BLACK
            txt(c,p,"ALTERNATIVAS ANALISADAS",48f,488f,9f,true)
            txt(c,p,"A — "+s.nameA,48f,520f,9f,true)
            txt(c,p,"B — "+s.nameB,48f,545f,9f,true)
            txt(c,p,"REFERÊNCIA E GEOMETRIA",32f,655f,9f,true)
            txt(c,p,"Norma/classe: "+meta.normLabel,32f,680f,8f)
            txt(c,p,"Pista: "+n(g.roadWidth)+" m  •  Vão: "+n(g.spacing)+" m  •  Altura de montagem: "+n(g.mountingHeight)+" m",32f,702f,8f)
            txt(c,p,"Arranjo: "+g.arrangement+"  •  Implantação: "+g.polePlacement,32f,724f,8f)
            txt(c,p,"Documento gerado a partir dos parâmetros e resultados da simulação no SimIlu.",32f,775f,7.5f)
        }
        page(if(o.language=="English")"COMPARATIVE SUMMARY" else "RESUMO COMPARATIVO"){c,p->
            txt(c,p,o.company.ifBlank{"Empresa nao informada"},32f,100f,15f,true)
            txt(c,p,"Projeto: "+o.project.ifBlank{"Nao informado"},32f,140f,12f)
            txt(c,p,"Responsável: "+o.responsible.ifBlank{"NÃO INFORMADO"},32f,165f,10f)
            txt(c,p,"CREA/CAU: "+o.responsibleCrea.ifBlank{"NÃO INFORMADO"}+" | ART/RRT: "+o.artNumber.ifBlank{"NÃO INFORMADO"},32f,180f,8f)
            txt(c,p,"Data: "+date,32f,195f,10f)
            if(o.logoUri.isNotBlank())runCatching{context.contentResolver.openInputStream(android.net.Uri.parse(o.logoUri))?.use{BitmapFactory.decodeStream(it)}}.getOrNull()?.let{bm->c.drawBitmap(bm,null,android.graphics.Rect(420,75,550,150),p);bm.recycle()}
            txt(c,p,"Luminaria A: "+s.nameA,32f,235f,9f,true);txt(c,p,"Luminaria B: "+s.nameB,32f,255f,9f,true)
            val g=s.roadConfig; val meta=metadata(s,o)
            txt(c,p,"GEOMETRIA E PREMISSAS",32f,292f,11f,true)
            listOf("Pista "+n(g.roadWidth)+" m | vão "+n(g.spacing)+" m | altura montagem "+n(g.mountingHeight)+" m | poste "+n(g.poleHeight)+" m","Braço "+n(g.armLength)+" m | avanço "+n(g.outreach)+" m | inclinação "+n(g.armRise)+" m","Calçada "+n(g.sidewalkWidth)+" m | recuo "+n(g.curbOffset)+" m | mediana "+n(g.medianWidth)+" m","Arranjo "+g.arrangement+" | implantação "+g.polePlacement+" | sentidos "+g.trafficDirections+" | faixas/sentido "+g.lanesPerDirection,"MF A: "+(if(meta.maintenanceAStatus==ReportCompleteness.PRESENT)meta.mfA else "NÃO INFORMADO")+" | MF B: "+(if(meta.maintenanceBStatus==ReportCompleteness.PRESENT)meta.mfB else "NÃO INFORMADO")+" | horas: "+(meta.annualHours?.let{n(it)+" h/ano"}?:"NÃO INFORMADO"),"Tarifa: "+(meta.tariffPerKwh?.let{"R$ "+n(it)+"/kWh"}?:"NÃO INFORMADO")+" | pavimento: "+meta.pavement.ifBlank{"NÃO INFORMADO"}+" | norma/classe: "+meta.normLabel).forEachIndexed{i,v->txt(c,p,v,32f,316f+i*15f,7.1f)}
            txt(c,p,"RESUMO COMPARATIVO • "+deltaLabel(o.deltaConvention).uppercase(Locale("pt","BR"))+"",32f,414f,10f,true)
            table(c,p,payload.rows.take(8),32f,448f,530f,14f,o.deltaConvention)
            p.color=0xFFFFF3D6.toInt();c.drawRect(32f,575f,563f,790f,p);p.color=0xFF8A5A00.toInt();c.drawRect(32f,575f,36f,790f,p);p.color=Color.BLACK
            txt(c,p,"COMO LER ESTE RELATÓRIO",45f,594f,9f,true)
            val notes=listOf("Em: iluminância média; Emin/Emax: menor/maior iluminância da malha.","U0 = Emin/Em (uniformidade geral); Ud = Emin/Emax (uniformidade extrema).","Emax/Em: relação pico/média; valores altos indicam maior concentração de luz.","ULOR: fluxo no hemisfério superior; menor tende a reduzir luz acima da horizontal.","LCS: zonas de distribuição luminosa; Cutoff: controle de intensidade em altos ângulos.","CIE N1–N3: fluxo descendente em cones 41,4°/60°/75,5°; N4: descendente/total; N5: fluxo total/fluxo das lâmpadas.","U0/Ud baixos merecem revisão frente à classe adotada; triagem visual, não limite normativo.")
            notes.forEachIndexed{i,v->txt(c,p,v,45f,614f+i*23f,7.2f)}
            if(meta.missingCostInputs || a.kwPerKm==null || b.kwPerKm==null)txt(c,p,"CUSTO PENDENTE: confira MF A/B, horas, tarifa e potência disponível.",45f,780f,7.5f,true)
        }
        page("CROQUI GEOMÉTRICO DA VIA"){c,p->
            val g = s.roadConfig
            RoadSectionSketch.draw(c, p, g, android.graphics.RectF(32f, 70f, 563f, 700f))
            txt(c, p, RoadSectionSketch.footer(g), 42f, 758f, 8f, true)
            txt(c, p, "Escala horizontal e vertical uniforme; posições dos conjuntos conforme o motor de iluminação.", 42f, 775f, 7f)
        }
        page("INDICADORES COMPLEMENTARES"){c,p->
            txt(c,p,"MÉTRICAS COMPLEMENTARES • "+deltaLabel(o.deltaConvention).uppercase(Locale("pt","BR"))+"",38f,78f,9f,true)
            table(c,p,payload.rows.drop(8),32f,122f,530f,20f,o.deltaConvention)
            val ia=payload.indicatorsA; val ib=payload.indicatorsB
            val u0Low=ia.roadSurface.u0<0.4 || ib.roadSurface.u0<0.4
            val udLow=ia.roadSurface.ud<0.5 || ib.roadSurface.ud<0.5
            val u0Diff=abs(ia.roadSurface.u0-ib.roadSurface.u0)>0.15
            val udDiff=abs(ia.roadSurface.ud-ib.roadSurface.ud)>0.15
            txt(c,p,"NOTAS DE AUDITORIA",38f,700f,9f,true)
            val alerts=listOf(if(u0Low)"U0 abaixo de 0,40 em pelo menos uma alternativa: revisar distribuição e classe aplicável." else "U0: comparar com o requisito da classe de iluminação adotada.",if(udLow)"Ud abaixo de 0,50 em pelo menos uma alternativa: verificar uniformidade extrema." else "Ud: avaliar junto ao critério normativo e à geometria da via.",if(u0Diff||udDiff)"Há divergência relevante de uniformidade entre A e B; revisar pontos críticos e mapas." else "Não foi detectada divergência absoluta superior a 0,15 em U0/Ud.")
            alerts.forEachIndexed{i,v->txt(c,p,"• "+v,38f,720f+i*20f,7.5f)}
            txt(c,p,"Os valores 0,40 / 0,50 e a diferença 0,15 são alertas internos de triagem, não limites normativos.",38f,790f,7f)
        }
        page("CURVAS FOTOMÉTRICAS E ISOCANDELA"){c,p->
            txt(c,p,"Diagrama polar — A/B • contínua C0–C180; tracejada C90–C270",32f,72f,7.2f,true)
            polar(c,p,s,32f,80f,248f,270f,o.polarSmoothing,7.2f)
            txt(c,p,"Curvas normalizadas por fluxo; observe simetria e direção dos maiores valores.",32f,363f,6.7f)
            txt(c,p,"Diagrama I×γ — média dos planos C",300f,72f,7.2f,true)
            cartesian(c,p,s,300f,80f,263f,270f,7.2f)
            txt(c,p,"Compare formato e picos; evite concentração excessiva fora das direções úteis.",300f,363f,6.7f)
            txt(c,p,"Isocandela A — cd/klm",32f,405f,7.2f,true)
            txt(c,p,"Mapa angular: áreas mais intensas indicam maior intensidade luminosa.",32f,416f,6.4f)
            iso(c,p,s.iesA!!,32f,425f,248f,330f,7.0f)
            txt(c,p,"Isocandela B — cd/klm",300f,405f,7.2f,true)
            txt(c,p,"Observe a direção do facho e o controle da emissão em altos ângulos.",300f,416f,6.4f)
            iso(c,p,s.iesB!!,300f,425f,263f,330f,7.0f)
        }
        page("DIAGRAMA CARTESIANO I×C"){c,p->
            txt(c,p,"Intensidade por ângulo C no plano γ mais próximo de 90°; observe picos e simetria.",32f,75f,7.6f)
            txt(c,p,"Em vias, priorize emissão nas direções úteis e controle de luz em ângulos elevados.",32f,88f,7.2f)
            cartesianC(c,p,s,32f,102f,530f,610f,8f)
        }
        page("MAPAS DE ILUMINÂNCIA"){c,p->
            txt(c,p,"Mapa A — iluminância (lx)",32f,72f,8f,true)
            heat(c,p,r.a.visualGrid,r.a.visualNx,r.a.visualNy,32f,82f,248f,310f,o,s.roadConfig,7f)
            txt(c,p,"Mapa B — iluminância (lx)",300f,72f,8f,true)
            heat(c,p,r.b.visualGrid,r.b.visualNx,r.b.visualNy,300f,82f,263f,310f,o,s.roadConfig,7f)
            txt(c,p,"Diferença absoluta |A−B| (lx)",32f,424f,8f,true)
            txt(c,p,"0 lx indica igualdade; valores maiores mostram maior divergência entre as alternativas.",32f,437f,7f)
            if(areMapGridsCompatible(r.a.visualGrid.size,r.a.visualNx,r.a.visualNy,r.b.visualGrid.size,r.b.visualNx,r.b.visualNy)){
                val d=r.a.visualGrid.indices.map{abs(r.a.visualGrid[it]-r.b.visualGrid[it])}
                heat(c,p,d,r.a.visualNx,r.a.visualNy,32f,447f,530f,327f,o,s.roadConfig,7f)
            } else txt(c,p,"Grades A e B incompatíveis para diferença ponto a ponto.",32f,455f,8f)
        }
        page("PERFIS E CLASSIFICAÇÃO"){c,p->
            val pa=payload.profilesA;val pb=payload.profilesB
            txt(c,p,"Perfil longitudinal — iluminância (lx)",32f,74f,8f,true)
            line(c,p,listOf(pa.longitudinal,pb.longitudinal),32f,82f,530f,190f,s.roadConfig.spacing,"posição longitudinal (m)",listOf(s.nameA,s.nameB),8f)
            txt(c,p,"Perfil transversal sob poste — iluminância (lx)",32f,308f,8f,true)
            line(c,p,listOf(pa.underPole,pb.underPole),32f,316f,530f,190f,s.roadConfig.roadWidth,"largura transversal (m)",listOf(s.nameA,s.nameB),8f)
            txt(c,p,"Perfil transversal no meio do vão — iluminância (lx)",32f,542f,8f,true)
            line(c,p,listOf(pa.midSpan,pb.midSpan),32f,550f,530f,190f,s.roadConfig.roadWidth,"largura transversal (m)",listOf(s.nameA,s.nameB),8f)
        }
        page("CLASSIFICAÇÃO FOTOMÉTRICA"){c,p->
            val sa=payload.photometryA
            val sb=payload.photometryB
            txt(c,p,"Indicador",38f,82f,9f,true)
            txt(c,p,"Luminária A",260f,82f,9f,true)
            txt(c,p,"Luminária B",420f,82f,9f,true)
            val classificationRows=listOf(
                "Tipo IES" to (sa.iesType ?: "NÃO INFORMADO") to (sb.iesType ?: "NÃO INFORMADO"),
                "Alcance longitudinal" to (sa.longitudinalReach ?: "NÃO INFORMADO") to (sb.longitudinalReach ?: "NÃO INFORMADO"),
                "Cutoff" to sa.cutoffClass to sb.cutoffClass,
                "Código CIE" to sa.cieFluxCode to sb.cieFluxCode
            )
            classificationRows.forEachIndexed { i,row ->
                val y=108f+i*30f
                txt(c,p,row.first.first,38f,y,8f,true)
                txt(c,p,row.first.second,260f,y,8f)
                txt(c,p,row.second,420f,y,8f)
            }
            txt(c,p,"As zonas angulares e a classificação LCS detalhada estão na página seguinte e no CSV.",38f,270f,8f)
        }
        page("ZONAS FOTOMÉTRICAS E CLASSIFICAÇÃO") { c,p ->
            val sa=payload.photometryA
            val sb=payload.photometryB
            txt(c,p,"Zona",38f,82f,8f,true);txt(c,p,"A (%)",280f,82f,8f,true);txt(c,p,"B (%)",410f,82f,8f,true)
            val zones=sa.zones.indices.map{i->sa.zones[i].gammaStartDeg.toString()+"-"+sa.zones[i].gammaEndDeg+" graus" to sa.zones[i].percentOfLuminaireFlux to sb.zones.getOrNull(i)?.percentOfLuminaireFlux}
            zones.forEachIndexed{i,v->txt(c,p,v.first.first,38f,101f+i*14f,7f);txt(c,p,n(v.first.second),280f,101f+i*14f,7f);txt(c,p,n(v.second),410f,101f+i*14f,7f)}
            txt(c,p,"ZONAS LCS",38f,380f,10f,true)
            txt(c,p,"Codigo / zona",38f,402f,8f,true);txt(c,p,"A (%)",280f,402f,8f,true);txt(c,p,"B (%)",410f,402f,8f,true)
            sa.lcsZones.forEachIndexed{i,z->
                val bz=sb.lcsZones.getOrNull(i)
                txt(c,p,z.code+" - "+z.description,38f,421f+i*20f,6.7f)
                txt(c,p,n(z.percentOfLuminaireFlux),280f,421f+i*20f,7f)
                txt(c,p,n(bz?.percentOfLuminaireFlux),410f,421f+i*20f,7f)
            }
            txt(c,p,"CIE A: "+sa.cieFluxCode+" | CIE B: "+sb.cieFluxCode,38f,700f,8f,true)
            txt(c,p,"Alcance A: "+(sa.longitudinalReach?:"N/A")+" | B: "+(sb.longitudinalReach?:"N/A"),38f,720f,8f)
            txt(c,p,"Cutoff A: "+sa.cutoffClass+" | B: "+sb.cutoffClass,38f,740f,8f)
        }
        page("EQUIVALÊNCIA E ENERGIA"){c,p->
            val ratio=if(b.mean>0.0)a.mean/b.mean else 0.0
            val meta=metadata(s,o)
            txt(c,p,"Fator de fluxo B para substituir A: "+n(ratio),38f,100f,10f,true)
            txt(c,p,"Fator de fluxo A para substituir B: "+n(if(ratio>0.0)1.0/ratio else null),38f,125f,10f,true)
            txt(c,p,"Estimativa baseada em Em e eficácia constante; exige nova simulação para validar.",38f,150f,8f)
            txt(c,p,"Indicador",38f,220f,9f,true);txt(c,p,"Luminária A",300f,220f,9f,true);txt(c,p,"Luminária B",430f,220f,9f,true)
            val h=meta.annualHours
            val data=listOf("Postes/km" to n(a.polesPerKm) to n(b.polesPerKm),"Potência (kW/km)" to shown(a.kwPerKm) to shown(b.kwPerKm),"Horas/ano" to (h?.let{n(it)}?:"NÃO INFORMADO") to (h?.let{n(it)}?:"NÃO INFORMADO"),"Energia (kWh/km.ano)" to (payload.energyA?.let{shown(it)}?:"PENDENTE") to (payload.energyB?.let{shown(it)}?:"PENDENTE"),"Tarifa (R$/kWh)" to (meta.tariffPerKwh?.let{n(it)}?:"NÃO INFORMADO") to (meta.tariffPerKwh?.let{n(it)}?:"NÃO INFORMADO"),"Custo (R$/km.ano)" to (payload.costA?.let{n(it)}?:"PENDENTE") to (payload.costB?.let{n(it)}?:"PENDENTE"))
            data.forEachIndexed{i,v->txt(c,p,v.first.first,38f,245f+i*28f,8f);txt(c,p,v.first.second,300f,245f+i*28f,8f);txt(c,p,v.second,430f,245f+i*28f,8f)}
            txt(c,p,"Norma/classe: "+meta.normLabel,38f,455f,8f,true)
            if(payload.costStatusText=="PENDENTE")txt(c,p,"CUSTO PENDENTE — confira MF A/B, horas, tarifa e potência disponível.",38f,480f,8f,true)
            txt(c,p,"A indicação de norma/classe não representa certificação automática de conformidade.",38f,510f,7.5f)
        }
        if(o.includeCandelaAppendix){
            val all=listOf("A" to s.iesA!!,"B" to s.iesB!!)
            val data=all.flatMap{(label,ies)->val flux=ies.effectiveFluxLumens().coerceAtLeast(1e-9);ies.horizontalAngles.indices.flatMap{ci->ies.verticalAngles.indices.map{gi->label+" | "+ies.horizontalAngles[ci]+" | "+ies.verticalAngles[gi]+" | "+n(ies.candela[ci][gi]*ies.candelaMultiplier*1000.0/flux)}}}
            data.chunked(48).forEachIndexed{idx,chunk->page("ANEXO DE CANDELAS "+(idx+1)){c,p->txt(c,p,"Luminaria | C (graus) | Gamma (graus) | cd/klm",38f,82f,8f,true);chunk.forEachIndexed{i,v->txt(c,p,v,38f,102f+i*14f,6.5f)}}}
        }
        val f=File(context.cacheDir,"similu-relatorio.pdf");try{FileOutputStream(f).use{doc.writeTo(it)}}finally{doc.close()};return f
    }

    private fun txt(c:Canvas,p:Paint,t:String,x:Float,y:Float,size:Float=9f,bold:Boolean=false){p.color=if(t.contains("NÃO INFORMADO")||t.contains("PENDENTE"))0xFF9A6500.toInt() else Color.BLACK;p.textSize=size;p.typeface=if(bold)Typeface.create(Typeface.DEFAULT,Typeface.BOLD)else Typeface.DEFAULT;c.drawText(t.take(125),x,y,p)}
    private fun table(c:Canvas,p:Paint,rs:List<MetricComparisonRow>,x:Float,y:Float,w:Float,h:Float,convention:DeltaConvention){
        val headerY=y-12f
        p.color=0xFFE3E8F0.toInt();c.drawRect(x,headerY-10f,x+w,headerY+4f,p)
        txt(c,p,"Métrica",x+3f,headerY,6.4f,true);txt(c,p,"Unidade",x+157f,headerY,6.4f,true)
        txt(c,p,"Luminária A",x+204f,headerY,6.4f,true);txt(c,p,"Luminária B",x+268f,headerY,6.4f,true)
        txt(c,p,if(convention==DeltaConvention.A_MINUS_B)"Diferença (A-B)" else "Diferença (B-A)",x+332f,headerY,5.7f,true);txt(c,p,"Melhor",x+433f,headerY,6.4f,true)
        rs.forEachIndexed{i,r->
            val yy=y+i*h;p.color=if(i%2==0)0xFFF0F2F6.toInt()else Color.WHITE;c.drawRect(x,yy-10f,x+w,yy+3f,p)
            val metric=cleanLabel(r.label).replace(Regex("""\s*\([^()]*\)$"""),"")
            val better=when{r.valueA==null||r.valueB==null->"N/D";r.higherIsBetter==null->"N/A";abs(r.valueA-r.valueB)<1e-9->"Empate";r.winner=="A"->"A";else->"B"}
            txt(c,p,metric,x+3f,yy,6.3f);txt(c,p,unit(r.label),x+157f,yy,6.3f)
            txt(c,p,shown(r.valueA),x+204f,yy,6.3f);txt(c,p,shown(r.valueB),x+268f,yy,6.3f)
            txt(c,p,delta(r,convention)?.takeIf { it.isFinite() }?.let{String.format(Locale.US,"%+.3f",it)}?:"PENDENTE",x+338f,yy,6.3f)
            txt(c,p,better,x+433f,yy,6.3f)
        };p.color=Color.BLACK
    }
    private fun line(c:Canvas,p:Paint,ss:List<List<Double>>,x:Float,y:Float,w:Float,h:Float,xLength:Double,xLabel:String,seriesNames:List<String> = listOf("A","B"),labelSize:Float=8f){
        val max=ss.flatten().filter { it.isFinite() }.maxOrNull()?.coerceAtLeast(1e-9)?:1.0
        val plotHeight=h-60f
        ChartAnnotations.drawAxes(c,p,x,y,w,plotHeight,(0..4).map{ChartAnnotations.formatPtBr(xLength*it/4.0)},
            (0..4).map{ChartAnnotations.formatPtBr(max*it/4.0)},xLabel,"iluminancia (lx)",labelSize)
        ss.forEachIndexed{si,v->if(v.size>1){
            p.color=if(si==0)0xFFE34B4B.toInt()else 0xFF2678D5.toInt();p.strokeWidth=1.8f;p.style=Paint.Style.STROKE
            val path=Path();v.forEachIndexed{i,z->
                val safeZ=z.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
                val px=x+w*i/(v.size-1).toFloat();val py=y+plotHeight-plotHeight*(safeZ/max).toFloat()
                if(i==0)path.moveTo(px,py)else path.lineTo(px,py)
            };c.drawPath(path,p)
        }}
        p.style=Paint.Style.FILL
        ChartAnnotations.drawColorLegend(c,p,x,y+h-32f,w,intArrayOf(0xFFE34B4B.toInt(),0xFF2678D5.toInt()),seriesNames.map{it.take(18)},"lx",labelSize)
    }
    private fun color(t:Float):Int {
        val v = t.coerceIn(0f,1f) * (palette.size - 1)
        val i = v.toInt().coerceIn(0,palette.lastIndex-1)
        val f = v-i
        fun channel(shift:Int):Int {
            return (((palette[i] shr shift) and 255) * (1-f) + ((palette[i+1] shr shift) and 255) * f).toInt()
        }
        return Color.rgb(channel(16),channel(8),channel(0))
    }

    private fun heat(c:Canvas,p:Paint,v:List<Double>,nx:Int,ny:Int,x:Float,y:Float,w:Float,h:Float,o:Phase9ReportOptions,config:br.com.similu.photometry.RoadConfig,labelSize:Float=7f){
        val count = nx.toLong() * ny.toLong()
        if(nx<2||ny<2||count<=0L||count>Int.MAX_VALUE||v.size<count.toInt()){txt(c,p,"Grade de iluminância indisponível",x,y+16f,9f);return}
        val values=v.take(count.toInt()).filter{it.isFinite()}
        if(values.isEmpty()){txt(c,p,"Sem valores válidos para o mapa",x,y+16f,9f);return}
        val minValue=values.minOrNull()?:0.0
        val maxValue=(values.maxOrNull()?:minValue).coerceAtLeast(minValue+1e-9)
        val plotHeight=h-72f;val cw=w/nx;val ch=plotHeight/ny
        fun normalized(z:Double):Float {
            val raw=if(o.logarithmicScale) ln1p(z.coerceAtLeast(0.0))/ln1p(maxValue.coerceAtLeast(1e-9))
                else (z-minValue)/(maxValue-minValue).coerceAtLeast(1e-9)
            return raw.coerceIn(0.0,1.0).toFloat()
        }
        for(iy in 0 until ny)for(ix in 0 until nx){
            val z=v[iy*nx+ix].takeIf{it.isFinite()}?:minValue
            p.color=color(normalized(z));c.drawRect(x+ix*cw,y+iy*ch,x+(ix+1)*cw+.3f,y+(iy+1)*ch+.3f,p)
        }
        drawHeatContours(c,p,v,nx,ny,x,y,w,plotHeight,minValue,maxValue)
        p.color=0x556B7890;p.strokeWidth=.45f;p.style=Paint.Style.STROKE
        for(ix in 1 until nx)if(ix%5==0)c.drawLine(x+ix*cw,y,x+ix*cw,y+plotHeight,p)
        for(iy in 1 until ny)if(iy%5==0)c.drawLine(x,y+iy*ch,x+w,y+iy*ch,p)
        p.color=Color.BLACK;c.drawRect(x,y,x+w,y+plotHeight,p);p.style=Paint.Style.FILL
        val worldW=config.roadWidth+2.0*config.sidewalkWidth;val worldL=4.0*config.spacing
        ChartAnnotations.drawAxes(c,p,x,y,w,plotHeight,(0..4).map{ChartAnnotations.formatPtBr(worldW*it/4.0)},
            (0..4).map{ChartAnnotations.formatPtBr(worldL*it/4.0)},"x transversal (m)","y longitudinal (m)",labelSize)
        val labels=listOf(minValue,minValue+(maxValue-minValue)*.25,minValue+(maxValue-minValue)*.5,minValue+(maxValue-minValue)*.75,maxValue).map{ChartAnnotations.formatPtBr(it)}
        ChartAnnotations.drawColorLegend(c,p,x,y+h-37f,w,palette,labels,"lx",labelSize)
        p.color=0xFF8A5A00.toInt();p.textSize=labelSize
        val scaleName=if(o.logarithmicScale)"log" else "linear"
        c.drawText("Escala "+scaleName+" • mín "+ChartAnnotations.formatPtBr(minValue)+" lx • máx "+ChartAnnotations.formatPtBr(maxValue)+" lx • limiar "+ChartAnnotations.formatPtBr(o.reachThresholdLux)+" lx",x,y+h-3f,p)
        p.color=Color.BLACK
    }

    private fun drawHeatContours(
        c: Canvas, p: Paint, values: List<Double>, nx: Int, ny: Int,
        x: Float, y: Float, w: Float, h: Float, minValue: Double, maxValue: Double
    ) {
        if (nx < 2 || ny < 2 || values.size < nx.toLong() * ny.toLong() || !minValue.isFinite() || !maxValue.isFinite() || maxValue <= minValue) return
        val cw = w / nx
        val ch = h / ny
        val levels = (1..3).map { minValue + (maxValue - minValue) * it / 4.0 }
        p.color = 0xAA172033.toInt()
        p.strokeWidth = 0.75f
        p.style = Paint.Style.STROKE
        levels.forEach { threshold ->
            for (row in 0 until ny - 1) for (col in 0 until nx - 1) {
                val indexes = intArrayOf(row * nx + col, row * nx + col + 1, (row + 1) * nx + col + 1, (row + 1) * nx + col)
                val vals = indexes.map { values[it].takeIf { value -> value.isFinite() } ?: Double.NaN }
                if (vals.any { !it.isFinite() }) continue
                val points = listOf(
                    android.graphics.PointF(x + col * cw, y + row * ch),
                    android.graphics.PointF(x + (col + 1) * cw, y + row * ch),
                    android.graphics.PointF(x + (col + 1) * cw, y + (row + 1) * ch),
                    android.graphics.PointF(x + col * cw, y + (row + 1) * ch)
                )
                val crossings = mutableListOf<android.graphics.PointF>()
                for (edge in 0..3) {
                    val next = (edge + 1) % 4
                    val v0 = vals[edge]
                    val v1 = vals[next]
                    if ((v0 < threshold && v1 >= threshold) || (v0 >= threshold && v1 < threshold)) {
                        val denominator = v1 - v0
                        if (kotlin.math.abs(denominator) > 1e-12) {
                            val t = ((threshold - v0) / denominator).toFloat().coerceIn(0f, 1f)
                            crossings += android.graphics.PointF(
                                points[edge].x + (points[next].x - points[edge].x) * t,
                                points[edge].y + (points[next].y - points[edge].y) * t
                            )
                        }
                    }
                }
                if (crossings.size >= 2) c.drawLine(crossings[0].x, crossings[0].y, crossings[1].x, crossings[1].y, p)
                if (crossings.size == 4) c.drawLine(crossings[2].x, crossings[2].y, crossings[3].x, crossings[3].y, p)
            }
        }
        p.style = Paint.Style.FILL
    }

    private fun iso(c:Canvas,p:Paint,ies:Photometry,x:Float,y:Float,w:Float,h:Float,labelSize:Float=7f){
        val values=ies.candela.asSequence().flatMap { row -> row.asSequence() }.toList()
        if(ies.horizontalAngles.isEmpty()||ies.verticalAngles.isEmpty()||values.isEmpty()){
            txt(c,p,"Matriz de candelas vazia ou indisponível",x,y+16f,9f);return
        }
        val flux=ies.effectiveFluxLumens().coerceAtLeast(1e-9)
        val peak=values.maxOrNull()?.times(ies.candelaMultiplier*1000.0/flux)?.coerceAtLeast(1e-9)?:1e-9
        val plotHeight=h-58f;val cw=w/ies.horizontalAngles.size;val ch=plotHeight/ies.verticalAngles.size
        ies.horizontalAngles.indices.forEach{ci->ies.verticalAngles.indices.forEach{gi->
            val cd=(ies.candela.getOrNull(ci)?.getOrNull(gi)?:0.0).takeIf { it.isFinite() && it > 0.0 } ?: 0.0
            p.color=color((cd*ies.candelaMultiplier*1000.0/flux/peak).toFloat())
            c.drawRect(x+ci*cw,y+plotHeight-(gi+1)*ch,x+(ci+1)*cw,y+plotHeight-gi*ch,p)
        }}
        p.color=Color.BLACK;p.style=Paint.Style.STROKE;c.drawRect(x,y,x+w,y+plotHeight,p);p.style=Paint.Style.FILL
        val cMin=ies.horizontalAngles.minOrNull()?:0.0;val cMax=ies.horizontalAngles.maxOrNull()?:360.0
        val gMin=ies.verticalAngles.minOrNull()?:0.0;val gMax=ies.verticalAngles.maxOrNull()?:180.0
        ChartAnnotations.drawAxes(c,p,x,y,w,plotHeight,(0..4).map{"${ChartAnnotations.formatPtBr(cMin+(cMax-cMin)*it/4.0)}°"},
            (0..4).map{"${ChartAnnotations.formatPtBr(gMin+(gMax-gMin)*it/4.0)}°"},"ângulo C (°)","ângulo γ (°)",labelSize)
        ChartAnnotations.drawColorLegend(c,p,x,y+h-34f,w,palette,
            (0..4).map{ChartAnnotations.formatPtBr(peak*it/4.0)},"cd/klm",labelSize)
    }

    private fun polar(c:Canvas,p:Paint,s:CompareTabState,x:Float,y:Float,w:Float,h:Float,smooth:Boolean=true,labelSize:Float=8f){
        val plotHeight=h-34f
        val cx=x+w/2f
        val cy=y+plotHeight/2f
        val radius=min(w,plotHeight)*.40f
        val series=listOf(s.iesA!! to 0xFFE34B4B.toInt(),s.iesB!! to 0xFF2678D5.toInt())
        val peak=series.maxOf { (ies,_) ->
            val flux=ies.effectiveFluxLumens().coerceAtLeast(1e-9)
            ies.candela.maxOfOrNull { row -> row.maxOrNull() ?: 0.0 }?.times(ies.candelaMultiplier*1000.0/flux) ?: 0.0
        }.coerceAtLeast(1e-9)
        val label=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; textSize=labelSize; textAlign=Paint.Align.CENTER }
        p.color=0xFFCCD2DD.toInt();p.style=Paint.Style.STROKE
        for(i in 1..4){
            val rr=radius*i/4f
            c.drawCircle(cx,cy,rr,p)
            label.textAlign=Paint.Align.LEFT
            c.drawText(String.format(Locale("pt","BR"),"%.1f cd/klm",peak*i/4.0),cx+3f,cy-rr+labelSize,label)
        }
        label.textAlign=Paint.Align.CENTER
        for(angle in 0..360 step 45){
            val rad=Math.toRadians(angle.toDouble()-90.0)
            c.drawText("$angle°",cx+cos(rad).toFloat()*(radius+labelSize+3f),cy+sin(rad).toFloat()*(radius+labelSize+3f),label)
        }
        series.forEach { (ies,seriesColor) ->
            val factor=1000.0/ies.effectiveFluxLumens().coerceAtLeast(1e-9)
            val planes=listOf(0.0 to 180.0,90.0 to 270.0)
            planes.forEachIndexed { planeIndex, pair ->
                val raw=(0..360 step 2).map { gamma ->
                    ((ies.intensity(pair.first,gamma.toDouble())+ies.intensity(pair.second,gamma.toDouble()))*.5*factor)
                        .takeIf { it.isFinite() && it>0.0 } ?: 0.0
                }
                val values=if(smooth)raw.indices.map { i ->
                    (raw[(i-1).coerceAtLeast(0)]+2.0*raw[i]+raw[(i+1).coerceAtMost(raw.lastIndex)])/4.0
                } else raw
                p.color=seriesColor;p.strokeWidth=1.7f;p.style=Paint.Style.STROKE
                p.pathEffect=if(planeIndex==0)null else DashPathEffect(floatArrayOf(5f,3f),0f)
                val path=Path()
                values.forEachIndexed { i,cd ->
                    val rr=(cd/peak).coerceIn(0.0,1.0).toFloat()*radius
                    val angle=Math.toRadians(i*2.0-90.0)
                    val px=cx+cos(angle).toFloat()*rr
                    val py=cy+sin(angle).toFloat()*rr
                    if(i==0)path.moveTo(px,py)else path.lineTo(px,py)
                }
                c.drawPath(path,p)
            }
        }
        p.pathEffect=null;p.style=Paint.Style.FILL
        ChartAnnotations.drawColorLegend(c,p,x,y+h-30f,w,
            intArrayOf(0xFFE34B4B.toInt(),0xFF2678D5.toInt()),
            listOf(s.nameA.take(18),s.nameB.take(18)),"cd/klm",labelSize)
    }
    private fun cartesian(c:Canvas,p:Paint,s:CompareTabState,x:Float,y:Float,w:Float,h:Float,labelSize:Float=8f){
        val ps=listOf(s.iesA!! to 0xFFE34B4B.toInt(),s.iesB!! to 0xFF2678D5.toInt())
        val peak=ps.maxOf{pair->pair.first.candela.maxOf{row->row.maxOrNull()?:0.0}*pair.first.candelaMultiplier*1000.0/pair.first.effectiveFluxLumens().coerceAtLeast(1e-9)}.coerceAtLeast(1e-9)
        val plotHeight=h-60f
        ChartAnnotations.drawAxes(c,p,x,y,w,plotHeight,(0..4).map { "${it * 45}°" },
            (0..4).map{ChartAnnotations.formatPtBr(peak*it/4.0)},"Ângulo gama (°)","Intensidade (cd/klm)",labelSize)
        ps.forEach{(ies,col)->
            val factor=1000.0/ies.effectiveFluxLumens().coerceAtLeast(1e-9)
            p.color=col;p.strokeWidth=1.6f;p.style=Paint.Style.STROKE
            val path=Path();(0..180).forEachIndexed{i,g->
                val cd=((ies.intensity(0.0,g.toDouble())+ies.intensity(180.0,g.toDouble())+ies.intensity(90.0,g.toDouble())+ies.intensity(270.0,g.toDouble()))*.25*ies.candelaMultiplier*factor).takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                val px=x+w*i/180f;val py=y+plotHeight-plotHeight*(cd/peak).toFloat()
                if(i==0)path.moveTo(px,py)else path.lineTo(px,py)
            };c.drawPath(path,p)
        }
        p.style=Paint.Style.FILL
        ChartAnnotations.drawColorLegend(c,p,x,y+h-32f,w,intArrayOf(0xFFE34B4B.toInt(),0xFF2678D5.toInt()),listOf(s.nameA.take(18),s.nameB.take(18)),"cd/klm",labelSize)
    }
    /** Diagrama I×C para gamma mais próximo de 90°, com comparação A/B. */
    private fun cartesianC(c:Canvas,p:Paint,s:CompareTabState,x:Float,y:Float,w:Float,h:Float,labelSize:Float=8f){
        val iesList=listOf(s.iesA!! to 0xFFE34B4B.toInt(),s.iesB!! to 0xFF2678D5.toInt())
        val gamma=iesList.flatMap { it.first.verticalAngles.toList() }.minByOrNull { abs(it-90.0) } ?: 90.0
        val data=iesList.map { (ies,_) ->
            ies.horizontalAngles.map { angle ->
                (ies.intensity(angle,gamma)*ies.candelaMultiplier*1000.0/ies.effectiveFluxLumens().coerceAtLeast(1e-9))
                    .takeIf { it.isFinite() && it>=0.0 } ?: 0.0
            }
        }
        val maxValue=data.flatten().maxOrNull()?.coerceAtLeast(1e-9) ?: 1.0
        val cMin=iesList.minOf { it.first.horizontalAngles.minOrNull() ?: 0.0 }
        val cMax=iesList.maxOf { it.first.horizontalAngles.maxOrNull() ?: 360.0 }
        val plotHeight=h-60f
        ChartAnnotations.drawAxes(c,p,x,y,w,plotHeight,
            (0..4).map { ChartAnnotations.formatPtBr(cMin+(cMax-cMin)*it/4.0)+"°" },
            (0..4).map { ChartAnnotations.formatPtBr(maxValue*it/4.0) },
            "Ângulo C (°)","Intensidade (cd/klm) • γ≈${ChartAnnotations.formatPtBr(gamma)}°",labelSize)
        data.forEachIndexed { index,values ->
            if(values.size<2)return@forEachIndexed
            p.color=iesList[index].second;p.strokeWidth=1.8f;p.style=Paint.Style.STROKE
            val path=Path()
            iesList[index].first.horizontalAngles.forEachIndexed { i,angle ->
                val px=x+w*((angle-cMin)/(cMax-cMin).coerceAtLeast(1e-9)).toFloat()
                val py=y+plotHeight-plotHeight*(values[i]/maxValue).toFloat()
                if(i==0)path.moveTo(px,py)else path.lineTo(px,py)
            }
            c.drawPath(path,p)
        }
        p.style=Paint.Style.FILL
        ChartAnnotations.drawColorLegend(c,p,x,y+h-32f,w,
            intArrayOf(0xFFE34B4B.toInt(),0xFF2678D5.toInt()),
            listOf(s.nameA.take(18),s.nameB.take(18)),"cd/klm",labelSize)
    }

    private fun chartTitlePtBr(chart:String,s:CompareTabState):String = when(chart){
        "polar" -> "Diagrama polar — cd/klm"
        "cartesian" -> "Diagrama I×γ — cd/klm"
        "cartesian_c" -> "Diagrama I×C — cd/klm"
        "isocandela_a" -> "Mapa de isocandela — ${s.nameA}"
        "isocandela_b" -> "Mapa de isocandela — ${s.nameB}"
        "map_a" -> "Mapa de iluminância — A • ${s.nameA}"
        "map_b" -> "Mapa de iluminância — B • ${s.nameB}"
        "map_difference" -> "Diferença absoluta |A−B| — lux"
        "profiles" -> "Perfis de iluminância — lx"
        else -> "Gráfico fotométrico"
    }

    fun createChartPng(context:Context,s:CompareTabState,chart:String,o:Phase9ReportOptions,payload: ReportPayload? = null):File{
        val r=requireNotNull(s.result)
        val profiles=chart=="profiles"
        // PNG responsivo para HTML a partir de 360 px: tipografia dimensionada para a largura final.
        val bitmap=Bitmap.createBitmap(720,if(profiles)960 else 480,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap);canvas.drawColor(Color.WHITE);canvas.save();canvas.scale(2f,2f)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        txt(canvas,p,"SimIlu • "+chartTitlePtBr(chart,s),12f,20f,14f,true)
        when(chart){
            "polar" -> {
                txt(canvas,p,"Contínua: C0–C180 • tracejada: C90–C270",12f,34f,9f,true)
                polar(canvas,p,s,12f,40f,336f,180f,o.polarSmoothing,10f)
            }
            "cartesian" -> cartesian(canvas,p,s,12f,30f,336f,190f,10f)
            "cartesian_c" -> { txt(canvas,p,"Curva por ângulo C no plano γ próximo de 90°; observe picos e simetria.",12f,28f,8f); cartesianC(canvas,p,s,12f,38f,336f,180f,10f) }
            "isocandela_a" -> { txt(canvas,p,"Mapa angular de intensidade: observe direção do facho e regiões de maior emissão.",12f,28f,8f); iso(canvas,p,s.iesA!!,12f,38f,336f,180f,10f) }
            "isocandela_b" -> { txt(canvas,p,"Mapa angular de intensidade: observe direção do facho e regiões de maior emissão.",12f,28f,8f); iso(canvas,p,s.iesB!!,12f,38f,336f,180f,10f) }
            "map_a" -> heat(canvas,p,r.a.visualGrid,r.a.visualNx,r.a.visualNy,12f,30f,336f,190f,o,s.roadConfig,10f)
            "map_b" -> heat(canvas,p,r.b.visualGrid,r.b.visualNx,r.b.visualNy,12f,30f,336f,190f,o,s.roadConfig,10f)
            "map_difference" -> {
                txt(canvas,p,"Diferença absoluta: 0 lx = iguais; valores maiores = maior divergência.",12f,34f,8f,true)
                if(areMapGridsCompatible(r.a.visualGrid.size,r.a.visualNx,r.a.visualNy,r.b.visualGrid.size,r.b.visualNx,r.b.visualNy)){
                    val d=r.a.visualGrid.indices.map{abs(r.a.visualGrid[it]-r.b.visualGrid[it])}
                    heat(canvas,p,d,r.a.visualNx,r.a.visualNy,12f,44f,336f,176f,o,s.roadConfig,10f)
                } else txt(canvas,p,"Grades A e B incompatíveis",12f,52f,11f,true)
            }
            "profiles" -> {
                val pa=payload?.profilesA ?: ComparisonAnalytics.profiles(r.a)
                val pb=payload?.profilesB ?: ComparisonAnalytics.profiles(r.b)
                txt(canvas,p,"Perfil longitudinal",12f,42f,10f,true)
                line(canvas,p,listOf(pa.longitudinal,pb.longitudinal),12f,46f,336f,130f,s.roadConfig.spacing,"posição longitudinal (m)",listOf(s.nameA,s.nameB),10f)
                txt(canvas,p,"Perfil transversal sob poste",12f,192f,10f,true)
                line(canvas,p,listOf(pa.underPole,pb.underPole),12f,196f,336f,130f,s.roadConfig.roadWidth,"largura transversal (m)",listOf(s.nameA,s.nameB),10f)
                txt(canvas,p,"Perfil transversal no meio do vão",12f,342f,10f,true)
                line(canvas,p,listOf(pa.midSpan,pb.midSpan),12f,346f,336f,130f,s.roadConfig.roadWidth,"largura transversal (m)",listOf(s.nameA,s.nameB),10f)
            }
            else -> txt(canvas,p,"Gráfico não disponível",12f,48f,11f,true)
        }
        canvas.restore()
        val fileKey=when(chart){"polar"->"diagrama-polar";"cartesian"->"diagrama-i-gamma";"cartesian_c"->"diagrama-i-c";"isocandela_a"->"isocandela-a";"isocandela_b"->"isocandela-b";"map_a"->"mapa-a";"map_b"->"mapa-b";"map_difference"->"diferenca-mapas";"profiles"->"perfis";else->"grafico"}
        val file=File(context.cacheDir,"similu-grafico-"+fileKey+".png")
        FileOutputStream(file).use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        bitmap.recycle()
        return file
    }

    fun encodeComparison(s:CompareTabState):String{
        val j=JSONObject().put("format","similu-comparison").put("version",1)
        j.put("nameA",s.nameA).put("nameB",s.nameB).put("fluxA",s.fluxA).put("mfA",s.mfA).put("rotationA",s.rotationA).put("powerA",s.powerA)
        j.put("fluxB",s.fluxB).put("mfB",s.mfB).put("rotationB",s.rotationB).put("powerB",s.powerB)
        j.put("roadConfig",roadJson(s.roadConfig)).put("iesA",iesJson(s.iesA!!)).put("iesB",iesJson(s.iesB!!))
        j.put("energyHoursPerYear",s.energyHoursPerYear).put("energyTariff",s.energyTariff)
        j.put("targets",JSONObject().put("em",s.targetEm).put("emin",s.targetEmin).put("u0",s.targetU0).put("ud",s.targetUd))
        return j.toString(2)
    }
    fun decodeComparison(raw:String):CompareTabState{
        val j=JSONObject(raw);require(j.optString("format")=="similu-comparison"){"Arquivo nao reconhecido como comparacao SimIlu."}
        val d=br.com.similu.photometry.RoadConfig();val g=j.getJSONObject("roadConfig");val t=j.optJSONObject("targets")?:JSONObject()
        val cfg=d.copy(roadWidth=g.optDouble("roadWidth",d.roadWidth),spacing=g.optDouble("spacing",d.spacing),mountingHeight=g.optDouble("mountingHeight",d.mountingHeight),poleHeight=g.optDouble("poleHeight",d.poleHeight),armLength=g.optDouble("armLength",d.armLength),outreach=g.optDouble("outreach",d.outreach),armRise=g.optDouble("armRise",d.armRise),sidewalkWidth=g.optDouble("sidewalkWidth",d.sidewalkWidth),curbOffset=g.optDouble("curbOffset",d.curbOffset),medianWidth=g.optDouble("medianWidth",d.medianWidth),arrangement=runCatching{br.com.similu.photometry.Arrangement.valueOf(g.optString("arrangement"))}.getOrDefault(d.arrangement),trafficDirections=g.optInt("trafficDirections",d.trafficDirections),lanesPerDirection=g.optInt("lanesPerDirection",d.lanesPerDirection),polePlacement=runCatching{br.com.similu.photometry.PolePlacement.valueOf(g.optString("polePlacement"))}.getOrDefault(d.polePlacement))
        return CompareTabState(fluxA=j.optString("fluxA","1,0"),mfA=j.optString("mfA","0,8"),rotationA=j.optString("rotationA","0"),powerA=j.optString("powerA",""),fluxB=j.optString("fluxB","1,0"),mfB=j.optString("mfB","0,8"),rotationB=j.optString("rotationB","0"),powerB=j.optString("powerB",""),iesA=iesFromJson(j.getJSONObject("iesA")),iesB=iesFromJson(j.getJSONObject("iesB")),nameA=j.optString("nameA","Luminaria A"),nameB=j.optString("nameB","Luminaria B"),roadConfig=cfg,configInitialized=true,targetEm=t.optString("em",""),targetEmin=t.optString("emin",""),targetU0=t.optString("u0",""),targetUd=t.optString("ud",""),energyHoursPerYear=j.optString("energyHoursPerYear","4200"),energyTariff=j.optString("energyTariff",""),result=null,stale=true)
    }
    private fun roadJson(c:br.com.similu.photometry.RoadConfig)=JSONObject().put("roadWidth",c.roadWidth).put("spacing",c.spacing).put("mountingHeight",c.mountingHeight).put("poleHeight",c.poleHeight).put("armLength",c.armLength).put("outreach",c.outreach).put("armRise",c.armRise).put("sidewalkWidth",c.sidewalkWidth).put("curbOffset",c.curbOffset).put("medianWidth",c.medianWidth).put("arrangement",c.arrangement.name).put("trafficDirections",c.trafficDirections).put("lanesPerDirection",c.lanesPerDirection).put("polePlacement",c.polePlacement.name)
    private fun iesJson(p:Photometry):JSONObject{val cd=JSONArray();p.candela.forEach{row->cd.put(JSONArray().also{a->row.forEach{a.put(it)}})};val info=JSONObject().put("manufacturer",p.info.manufacturer).put("catalog",p.info.catalog).put("luminaire",p.info.luminaire).put("lamp",p.info.lamp).put("test",p.info.test).put("testLab",p.info.testLab);return JSONObject().put("label",p.label).put("lamps",p.lamps).put("lumensPerLamp",p.lumensPerLamp).put("candelaMultiplier",p.candelaMultiplier).put("verticalAngles",JSONArray(p.verticalAngles.toList())).put("horizontalAngles",JSONArray(p.horizontalAngles.toList())).put("candela",cd).put("tilt",p.tilt).put("photometricType",p.photometricType).put("ballastFactor",p.ballastFactor).put("inputWatts",p.inputWatts).put("info",info).put("warnings",JSONArray(p.warnings))}
    private fun iesFromJson(j:JSONObject):Photometry {
        val va = j.getJSONArray("verticalAngles")
        val ha = j.getJSONArray("horizontalAngles")
        val source = j.getJSONArray("candela")
        val cd = Array(source.length()) { i ->
            val row = source.getJSONArray(i)
            DoubleArray(row.length()) { k -> row.getDouble(k) }
        }
        val info = j.optJSONObject("info") ?: JSONObject()
        val warnings = j.optJSONArray("warnings")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        fun infoValue(key:String):String? = info.optString(key).takeIf { it.isNotBlank() }
        return Photometry(
            j.optString("label","IES"), j.optInt("lamps",1), j.optDouble("lumensPerLamp",0.0),
            j.optDouble("candelaMultiplier",1.0), DoubleArray(va.length()) { va.getDouble(it) },
            DoubleArray(ha.length()) { ha.getDouble(it) }, cd, j.optString("tilt","NONE"),
            j.optInt("photometricType",1), j.optDouble("ballastFactor",1.0), j.optDouble("inputWatts",0.0),
            PhotometryInfo(
                test=infoValue("test"), testLab=infoValue("testLab"), manufacturer=infoValue("manufacturer"),
                catalog=infoValue("catalog"), luminaire=infoValue("luminaire"), lamp=infoValue("lamp")
            ), warnings
        )
    }

    fun open(context:Context,file:File,mime:String="application/pdf"){
        val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",file)
        val intent=Intent(Intent.ACTION_VIEW).apply{
            setDataAndType(uri,mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent,"Abrir com leitor de PDF").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun share(context:Context,file:File,mime:String,title:String="Compartilhar arquivo SimIlu"){val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",file);val i=Intent(Intent.ACTION_SEND).apply{type=mime;putExtra(Intent.EXTRA_STREAM,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)};context.startActivity(Intent.createChooser(i,title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
}

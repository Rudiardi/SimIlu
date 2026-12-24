package br.com.similu.comparison.ui

import android.content.Context

data class ReportPreferences(
    val company:String="",
    val project:String="",
    val responsible:String="",
    val logoUri:String="",
    val hoursPerYear:String="4200",
    val tariff:String="",
    val reachThresholdLux:String="1,0",
    val logarithmicScale:Boolean=false,
    val polarSmoothing:Boolean=true,
    val language:String="Português",
    val includeCandelaAppendix:Boolean=false,
    val standardReference:String="",
    val lightingClass:String="",
    val responsibleCrea:String="", val artNumber:String="", val pavement:String="",
    val deltaConvention:String="A_MINUS_B"
) {
    fun options()=Phase9ReportOptions(
        company=company,project=project,responsible=responsible,logoUri=logoUri,
        hoursPerYear=hoursPerYear.replace(",",".").toDoubleOrNull()?.takeIf{it in 0.0..8760.0},
        tariff=tariff.replace(",",".").toDoubleOrNull()?.takeIf{it>=0.0},
        reachThresholdLux=reachThresholdLux.replace(",",".").toDoubleOrNull()?.coerceIn(0.01,100000.0)?:1.0,
        logarithmicScale=logarithmicScale,polarSmoothing=polarSmoothing,
        language=if(language=="English")"English" else "pt-BR",
        includeCandelaAppendix=includeCandelaAppendix,
        standardReference=standardReference.trim(),
        lightingClass=lightingClass.trim(),
        responsibleCrea=responsibleCrea.trim(), artNumber=artNumber.trim(), pavement=pavement.trim(),
        deltaConvention=runCatching { DeltaConvention.valueOf(deltaConvention) }.getOrDefault(DeltaConvention.A_MINUS_B)
    )
}

object ReportPreferencesStore {
    private const val FILE="similu_report_preferences"
    fun load(context:Context):ReportPreferences {
        val p=context.getSharedPreferences(FILE,Context.MODE_PRIVATE)
        return ReportPreferences(
            company=p.getString("company","")?:"",
            project=p.getString("project","")?:"",
            responsible=p.getString("responsible","")?:"",
            logoUri=p.getString("logoUri","")?:"",
            hoursPerYear=p.getString("hoursPerYear","4200")?:"4200",
            tariff=p.getString("tariff","")?:"",
            reachThresholdLux=p.getString("reachThresholdLux","1,0")?:"1,0",
            logarithmicScale=p.getBoolean("logarithmicScale",false),
            polarSmoothing=p.getBoolean("polarSmoothing",true),
            language=p.getString("language","Português")?:"Português",
            includeCandelaAppendix=p.getBoolean("includeCandelaAppendix",false),
            standardReference=p.getString("standardReference","")?:"",
            lightingClass=p.getString("lightingClass","")?:"",
            responsibleCrea=p.getString("responsibleCrea","")?:"",
            artNumber=p.getString("artNumber","")?:"",
            pavement=p.getString("pavement","")?:"",
            deltaConvention=p.getString("deltaConvention","A_MINUS_B")?:"A_MINUS_B"
        )
    }
    fun save(context:Context,value:ReportPreferences) {
        context.getSharedPreferences(FILE,Context.MODE_PRIVATE).edit()
            .putString("company",value.company).putString("project",value.project)
            .putString("responsible",value.responsible).putString("logoUri",value.logoUri)
            .putString("hoursPerYear",value.hoursPerYear).putString("tariff",value.tariff)
            .putString("reachThresholdLux",value.reachThresholdLux)
            .putBoolean("logarithmicScale",value.logarithmicScale)
            .putBoolean("polarSmoothing",value.polarSmoothing).putString("language",value.language)
            .putBoolean("includeCandelaAppendix",value.includeCandelaAppendix)
            .putString("standardReference",value.standardReference).putString("lightingClass",value.lightingClass)
            .putString("responsibleCrea",value.responsibleCrea).putString("artNumber",value.artNumber)
            .putString("pavement",value.pavement).putString("deltaConvention",value.deltaConvention).apply()
    }
}

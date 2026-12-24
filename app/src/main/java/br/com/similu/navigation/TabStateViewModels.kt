package br.com.similu.navigation

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CompareSection { RESUMO, CURVAS, SOLIDO_3D, VIA, RENDER, CLASSIFICACAO, UTILIZACAO, EQUIVALENCIA, RELATORIO, PERFIS, VAO_MAXIMO, METAS }
enum class CompareMapMode { LADO_A_LADO, CORTINA, DIFERENCA, RAZAO }

data class CompareTabState(
    val fluxA: String = "1,0", val mfA: String = "0,8", val rotationA: String = "0",
    val fluxB: String = "1,0", val mfB: String = "0,8", val rotationB: String = "0",
    val powerA: String = "", val powerB: String = "",
    val iesA: br.com.similu.ies.Photometry? = null,
    val iesB: br.com.similu.ies.Photometry? = null,
    val nameA: String = "Aguardando IES A",
    val nameB: String = "Aguardando IES B",
    val roadConfig: br.com.similu.photometry.RoadConfig = br.com.similu.photometry.RoadConfig(),
    val configInitialized: Boolean = false,
    val geometryExpanded: Boolean = false,
    val section: CompareSection = CompareSection.RESUMO,
    val targetEm: String = "",
    val targetEmin: String = "",
    val targetU0: String = "",
    val targetUd: String = "",
    val result: br.com.similu.photometry.LuminaireComparison? = null,
    val stale: Boolean = true,
    val calculationRunning: Boolean = false,
    val calculationError: String? = null,
    val generation: Long = 0L,
    val spanSweep: List<br.com.similu.photometry.SpanSweepPoint> = emptyList(),
    val spanSweepRunning: Boolean = false,
    val spanSweepProgress: Int = 0,
    val mapMode: CompareMapMode = CompareMapMode.LADO_A_LADO,
    val curtainPosition: Float = 0.5f,
    val differenceLimitLux: String = "5",
    val logarithmicMapScale: Boolean = false,
    val selectedMapIndex: Int? = null,
    val show3d: Boolean = false,
    val selected3dA: Boolean = true,
    val heat3d: Boolean = false,
    val map3dExpanded: Boolean = false,
    val map3dCompact: Boolean = false,
    val curveA0Visible: Boolean = true,
    val curveA90Visible: Boolean = true,
    val curveB0Visible: Boolean = true,
    val curveB90Visible: Boolean = true,
    val curvesNormalized: Boolean = true,
    val cameraYaw: Float = 35f,
    val cameraPitch: Float = 48f,
    val cameraDistance: Float = 7.5f,
    val spanSweepByHeight: Boolean = false,
    val indicatorsA: br.com.similu.photometry.ComparisonIndicators? = null,
    val indicatorsB: br.com.similu.photometry.ComparisonIndicators? = null,
    val profileColumn: Int = 8,
    val autoRecalcPending: Boolean = false,
    val autoRecalcDelayMs: Long = 2000L,
    val energyHoursPerYear: String = "4200",
    val energyTariff: String = ""
)

class CompareViewModel : ViewModel() {
    private val mutable = MutableStateFlow(CompareTabState())
    val state: StateFlow<CompareTabState> = mutable.asStateFlow()
    fun update(transform: (CompareTabState) -> CompareTabState) { mutable.value = transform(mutable.value) }

    fun initializeGeometry(config: br.com.similu.photometry.RoadConfig) {
        if (!mutable.value.configInitialized) {
            mutable.value = mutable.value.copy(roadConfig = config, configInitialized = true)
        }
    }

    fun beginCalculation(): Long {
        val next = mutable.value.generation + 1L
        mutable.value = mutable.value.copy(generation = next, calculationRunning = true, calculationError = null)
        return next
    }

    fun finishCalculation(token: Long, result: br.com.similu.photometry.LuminaireComparison) {
        if (mutable.value.generation == token) {
            mutable.value = mutable.value.copy(result = result, stale = false, calculationRunning = false, selectedMapIndex = null, indicatorsA = null, indicatorsB = null)
        }
    }

    fun failCalculation(token: Long, message: String) {
        if (mutable.value.generation == token) {
            mutable.value = mutable.value.copy(calculationRunning = false, calculationError = message)
        }
    }

    fun cancelCalculation() {
        mutable.value = mutable.value.copy(generation = mutable.value.generation + 1L, calculationRunning = false)
    }
}

data class MeasurementTabState(
    val rows: Int = 5, val columns: Int = 5,
    val lengthMeters: String = "30", val widthMeters: String = "7",
    val originX: String = "0", val originY: String = "0",
    val cells: Map<Int, String> = emptyMap(),
    val generated: Boolean = false,
    val result: br.com.similu.measurement.MeasurementMetrics? = null,
    val luxCalibration: String = "1,00",
    val luxLive: Double? = null,
    val luxHeld: Double? = null,
    val luxHoldEnabled: Boolean = false,
    val luxSessionMin: Double? = null,
    val luxSessionMax: Double? = null,
    val luxSessionSum: Double = 0.0,
    val luxSessionSamples: Long = 0L,
    val luxTargetCell: String = "1"
)

class MeasurementViewModel : ViewModel() {
    private val mutable = MutableStateFlow(MeasurementTabState())
    val state: StateFlow<MeasurementTabState> = mutable.asStateFlow()
    fun update(transform: (MeasurementTabState) -> MeasurementTabState) { mutable.value = transform(mutable.value) }
}

data class AppSettingsState(
    val decimalSeparator: String = "Vírgula",
    val fixedDialuxScale: Boolean = true,
    val customMaximumLux: String = "10",
    val defaultMf: String = "0,8",
    val defaultFlux: String = "1,0",
    val refinedGrid: Boolean = false,
    val normalDelayMs: Long = 2000,
    val rotationDelayMs: Long = 300
)

class SettingsViewModel : ViewModel() {
    private val mutable = MutableStateFlow(AppSettingsState())
    val state: StateFlow<AppSettingsState> = mutable.asStateFlow()
    fun update(transform: (AppSettingsState) -> AppSettingsState) { mutable.value = transform(mutable.value) }
}

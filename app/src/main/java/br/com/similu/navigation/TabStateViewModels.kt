package br.com.similu.navigation

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CompareTabState(
    val fluxA: String = "1,0", val mfA: String = "0,8", val rotationA: String = "0",
    val fluxB: String = "1,0", val mfB: String = "0,8", val rotationB: String = "0",
    val iesA: br.com.similu.ies.Photometry? = null,
    val iesB: br.com.similu.ies.Photometry? = null,
    val nameA: String = "Aguardando IES A",
    val nameB: String = "Aguardando IES B",
    val result: br.com.similu.photometry.LuminaireComparison? = null,
    val stale: Boolean = true
)

class CompareViewModel : ViewModel() {
    private val mutable = MutableStateFlow(CompareTabState())
    val state: StateFlow<CompareTabState> = mutable.asStateFlow()
    fun update(transform: (CompareTabState) -> CompareTabState) { mutable.value = transform(mutable.value) }
}

data class MeasurementTabState(
    val rows: Int = 5, val columns: Int = 5,
    val lengthMeters: String = "30", val widthMeters: String = "7",
    val originX: String = "0", val originY: String = "0",
    val cells: Map<Int, String> = emptyMap(),
    val generated: Boolean = false,
    val result: br.com.similu.measurement.MeasurementMetrics? = null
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

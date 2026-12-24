package br.com.similu.settings

/** Converte os valores persistidos (Int) para o tipo usado pelo debounce das telas. */
internal fun normalCalculationDelayMs(settings: PersistedSettings): Long =
    settings.normalDelayMs.coerceIn(200, 10_000).toLong()

internal fun rotationCalculationDelayMs(settings: PersistedSettings): Long =
    settings.rotationDelayMs.coerceIn(100, 2_000).toLong()

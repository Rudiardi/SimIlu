package br.com.similu.comparison.ui

/** Retorna somente índices válidos; grade vazia nunca produz intervalo invertido. */
internal fun safeSelectedMapIndex(selected: Int?, gridSize: Int): Int? {
    if (selected == null || gridSize <= 0) return null
    return selected.coerceIn(0, gridSize - 1)
}

/** Assinatura estável dos dados geométricos usados para renderizar um mapa. */
internal fun mapRenderSignature(
    nx: Int,
    ny: Int,
    gridSize: Int,
    gridContentHash: Int,
    secondaryContentHash: Int = 0,
    modeParameter: Float = 0f,
    roadWidth: Double,
    spacing: Double,
    mountingHeight: Double,
    mapMode: String,
    logarithmic: Boolean,
    selectedIndex: Int?,
    sidewalkWidth: Double = 0.0
): String = listOf(
    nx, ny, gridSize, gridContentHash, secondaryContentHash, modeParameter.toBits(),
    roadWidth.toBits(), spacing.toBits(), mountingHeight.toBits(), sidewalkWidth.toBits(),
    mapMode, logarithmic, selectedIndex ?: -1
).joinToString("|")


/** Confere a coerência da malha visual antes de qualquer índice ou renderização. */
internal fun isValidVisualGrid(
    nx: Int,
    ny: Int,
    gridSize: Int,
    xSize: Int,
    ySize: Int
): Boolean {
    if (nx < 2 || ny < 2 || gridSize <= 0) return false
    val expected = nx.toLong() * ny.toLong()
    return expected <= Int.MAX_VALUE.toLong() &&
        expected == gridSize.toLong() &&
        xSize == nx && ySize == ny
}

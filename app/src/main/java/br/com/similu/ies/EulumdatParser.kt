package br.com.similu.ies

import kotlin.math.abs

/**
 * Leitor EULUMDAT/LDT clássico.
 *
 * Os valores de intensidade do LDT são cd/klm. Eles são convertidos para cd
 * usando o fluxo total declarado no conjunto de lâmpadas e o fator de conversão.
 * A matriz compactada por simetria é expandida para todos os planos C.
 */
object EulumdatParser {
    fun parse(text: String, sourceName: String? = null): Photometry {
        require(text.isNotBlank()) { "Arquivo LDT vazio." }
        val lines = text.removePrefix("\uFEFF").replace("\r", "").lines()
        fun field(index: Int, name: String): String =
            lines.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalArgumentException("Arquivo LDT incompleto: campo $name ausente (linha ${index + 1}).")
        fun number(index: Int, name: String): Double = parseNumber(field(index, name), name)
        fun parseNumber(raw: String, name: String): Double {
            val value = raw.trim().replace(',', '.').toDoubleOrNull()
                ?: throw IllegalArgumentException("Campo LDT inválido ($name): $raw.")
            require(value.isFinite()) { "Campo LDT não finito ($name)." }
            return value
        }
        fun integer(index: Int, name: String): Int {
            val value = number(index, name)
            require(value == value.toInt().toDouble()) { "Campo LDT deve ser inteiro ($name)." }
            return value.toInt()
        }

        val identification = field(0, "identificação")
        val luminaireType = integer(1, "Ityp")
        val symmetry = integer(2, "Isym")
        val mc = integer(3, "Mc")
        val dc = number(4, "Dc")
        val ng = integer(5, "Ng")
        val dg = number(6, "Dg")
        require(luminaireType in 1..3) { "Ityp=$luminaireType não é um tipo EULUMDAT clássico suportado (1 a 3)." }
        require(symmetry in 0..4) { "Isym=$symmetry desconhecido. O LDT deve usar simetria de 0 a 4." }
        require(mc in 4..361 && ng in 2..721) { "Dimensões LDT fora do intervalo suportado (Mc=$mc, Ng=$ng)." }
        require(dc >= 0.0 && dg >= 0.0) { "Espaçamento angular LDT não pode ser negativo." }
        if (symmetry in 2..4) require(mc % 4 == 0) { "Mc deve ser múltiplo de 4 para Isym=$symmetry." }
        if (symmetry == 2) require(mc % 2 == 0) { "Mc deve ser par para Isym=2." }

        val report = field(7, "relatório de medição")
        val luminaireName = field(8, "nome da luminária")
        val luminaireNumber = field(9, "número da luminária")
        val fileName = field(10, "nome do arquivo")
        val dateUser = field(11, "data/usuário")
        val mm = (12..20).mapIndexed { i, line -> number(line, "dimensão ${i + 13}") }
        val dff = number(21, "DFF")
        val lor = number(22, "LORL")
        val conversion = number(23, "fator de conversão")
        val measurementTilt = number(24, "inclinação de medição")
        val setCount = integer(25, "número de conjuntos de lâmpadas")
        require(setCount in 1..20) { "Quantidade de conjuntos de lâmpadas LDT inválida: $setCount." }

        val lampBase = 26
        val lampRecordsEnd = lampBase + setCount * 6
        require(lines.size >= lampRecordsEnd) { "Dados dos conjuntos de lâmpadas LDT incompletos." }
        val lampCountRaw = parseNumber(field(lampBase, "quantidade de lâmpadas"), "quantidade de lâmpadas")
        require(lampCountRaw == lampCountRaw.toInt().toDouble() && lampCountRaw != 0.0) {
            "Quantidade de lâmpadas LDT inválida."
        }
        val lampCount = kotlin.math.abs(lampCountRaw.toInt())
        val lampType = field(lampBase + 1, "tipo de lâmpada")
        val totalFlux = parseNumber(field(lampBase + 2, "fluxo total das lâmpadas"), "fluxo total das lâmpadas")
        val colorTemperature = parseNumber(field(lampBase + 3, "temperatura de cor"), "temperatura de cor")
        val cri = parseNumber(field(lampBase + 4, "índice de reprodução de cor"), "índice de reprodução de cor")
        val systemPower = parseNumber(field(lampBase + 5, "potência do sistema"), "potência do sistema")
        require(totalFlux > 0.0) { "Fluxo luminoso total LDT deve ser maior que zero." }
        require(conversion > 0.0) { "Fator de conversão LDT deve ser maior que zero." }

        val numericTail = lines.drop(lampRecordsEnd)
            .flatMap { it.trim().split(Regex("\\s+")).filter(String::isNotBlank) }
        var cursor = 0
        fun takeValues(count: Int, name: String): DoubleArray {
            require(count >= 0 && cursor + count <= numericTail.size) {
                "Dados LDT incompletos em $name: esperados $count valores."
            }
            return DoubleArray(count) { offset ->
                parseNumber(numericTail[cursor++], name)
            }
        }
        val directRatios = takeValues(10, "razões diretas").toList()
        val cAngles = takeValues(mc, "ângulos C")
        val gammaAngles = takeValues(ng, "ângulos gama")
        require(cAngles.first() >= 0.0 && cAngles.last() < 360.0 &&
            cAngles.asList().zipWithNext().all { (a, b) -> a < b }) {
            "Lista de ângulos C LDT inválida: deve ser crescente e estar entre 0° e 360°."
        }
        require(gammaAngles.first() >= 0.0 && gammaAngles.last() <= 180.0 &&
            gammaAngles.asList().zipWithNext().all { (a, b) -> a < b }) {
            "Lista de ângulos gama LDT inválida: deve ser crescente e estar entre 0° e 180°."
        }

        val sourceIndices = when (symmetry) {
            0 -> (0 until mc).toList()
            1 -> listOf(0)
            2 -> (0..mc / 2).toList()
            3 -> (3 * mc / 4 until mc).toList() + (0..mc / 4).toList()
            else -> (0..mc / 4).toList()
        }
        val storedPlaneCount = sourceIndices.size
        val rawIntensities = takeValues(storedPlaneCount * ng, "intensidades cd/klm")
        val sourceRows = Array(storedPlaneCount) { plane ->
            DoubleArray(ng) { gamma -> rawIntensities[plane * ng + gamma] }
        }

        val sourceAngles = sourceIndices.map { index ->
            val angle = cAngles[index]
            if (symmetry == 3 && angle < 270.0) angle + 360.0 else angle
        }.toDoubleArray()
        require(sourceAngles.asList().zipWithNext().all { (a, b) -> a < b }) {
            "Sequência de planos C armazenados incompatível com Isym=$symmetry."
        }

        fun normalized(angle: Double): Double = ((angle % 360.0) + 360.0) % 360.0
        fun canonicalAngle(angle: Double): Double {
            val c = normalized(angle)
            return when (symmetry) {
                0, 1 -> c
                2 -> if (c > 180.0) 360.0 - c else c
                3 -> {
                    val reflected = if (c in 90.0..270.0) normalized(180.0 - c) else c
                    if (reflected < 270.0) reflected + 360.0 else reflected
                }
                else -> when {
                    c <= 90.0 -> c
                    c <= 180.0 -> 180.0 - c
                    c <= 270.0 -> c - 180.0
                    else -> 360.0 - c
                }
            }
        }
        fun rowAt(angle: Double): DoubleArray {
            if (symmetry == 1) return sourceRows[0]
            var target = canonicalAngle(angle)
            if (symmetry == 0 && target < sourceAngles.first()) target += 360.0
            if (symmetry == 3 && target < sourceAngles.first()) target += 360.0
            if (target <= sourceAngles.first()) return sourceRows.first()
            if (target >= sourceAngles.last()) {
                if (symmetry == 0 && target > sourceAngles.last()) {
                    val end = sourceAngles.first() + 360.0
                    val t = ((target - sourceAngles.last()) / (end - sourceAngles.last())).coerceIn(0.0, 1.0)
                    return DoubleArray(ng) { g ->
                        sourceRows.last()[g] + (sourceRows.first()[g] - sourceRows.last()[g]) * t
                    }
                }
                return sourceRows.last()
            }
            val index = (0 until sourceAngles.lastIndex).first { target >= sourceAngles[it] && target <= sourceAngles[it + 1] }
            val t = ((target - sourceAngles[index]) / (sourceAngles[index + 1] - sourceAngles[index])).coerceIn(0.0, 1.0)
            return DoubleArray(ng) { g ->
                sourceRows[index][g] + (sourceRows[index + 1][g] - sourceRows[index][g]) * t
            }
        }

        val expandedRows = Array(mc + 1) { index ->
            if (index == mc) rowAt(0.0) else rowAt(cAngles[index])
        }
        val horizontal = cAngles + 360.0
        val candelaScale = totalFlux / 1000.0 * conversion
        val info = PhotometryInfo(
            sourceFile = sourceName,
            test = report,
            manufacturer = identification,
            catalog = luminaireNumber,
            luminaire = luminaireName,
            lamp = lampType,
            luminaireNumber = luminaireNumber,
            fileName = fileName,
            dateUser = dateUser,
            luminaireLengthM = mm[0] / 1000.0,
            luminaireWidthM = mm[1] / 1000.0,
            luminaireHeightM = mm[2] / 1000.0,
            luminousAreaLengthM = mm[3] / 1000.0,
            luminousAreaWidthM = mm[4] / 1000.0,
            luminousAreaHeightC0M = mm[5] / 1000.0,
            luminousAreaHeightC90M = mm[6] / 1000.0,
            luminousAreaHeightC180M = mm[7] / 1000.0,
            luminousAreaHeightC270M = mm[8] / 1000.0,
            downwardFluxFraction = dff,
            luminaireOutputRatio = lor,
            conversionFactor = conversion,
            measurementTiltDeg = measurementTilt,
            luminaireTypeIndicator = luminaireType,
            symmetryIndicator = symmetry,
            cPlaneCount = mc,
            cPlaneSpacingDeg = dc,
            gammaAngleCount = ng,
            gammaSpacingDeg = dg,
            lampSetCount = setCount,
            lampColorTemperatureK = colorTemperature,
            lampColorRenderingIndex = cri,
            directRatios = directRatios
        )
        val warnings = buildList {
            if (systemPower <= 0.0) add("Potência de entrada ausente ou igual a zero.")
            if (rawIntensities.any { it < 0.0 }) add("O arquivo contém valores de intensidade negativos.")
            if (gammaAngles.first() > 0.0 || gammaAngles.last() < 180.0)
                add("Distribuição gama não cobre todo o intervalo de 0° a 180°.")
            if (abs(measurementTilt) > 1e-6)
                add("O LDT informa inclinação de medição de ${measurementTilt}°. A rotação não foi aplicada automaticamente.")
            if (setCount > 1) add("O arquivo contém $setCount conjuntos de lâmpadas; foi usado o primeiro conjunto.")
            if (lampCountRaw < 0.0) add("Fotometria absoluta detectada: o número negativo de emissores foi normalizado.")
            if (luminaireType == 2) add("Ityp=2: luminária linear. A distribuição foi importada, mas a extensão física da fonte não é modelada no motor pontual.")
            if (dff !in 0.0..100.0 || lor !in 0.0..100.0) add("DFF ou LORL fora da faixa usual de 0 a 100%.")
        }
        return Photometry(
            label = luminaireName.ifBlank { fileName },
            lamps = lampCount,
            lumensPerLamp = totalFlux / lampCount,
            candelaMultiplier = candelaScale,
            verticalAngles = gammaAngles,
            horizontalAngles = horizontal,
            candela = expandedRows,
            tilt = measurementTilt.toString(),
            photometricType = 1,
            ballastFactor = 1.0,
            inputWatts = systemPower,
            info = info,
            warnings = warnings
        )
    }
}

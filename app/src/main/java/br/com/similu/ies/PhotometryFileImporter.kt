package br.com.similu.ies

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

data class ImportedPhotometryFile(val name: String, val photometry: Photometry)

object PhotometryFileImporter {
    private const val MAX_ENTRIES = 200
    private const val MAX_UNCOMPRESSED_BYTES = 20L * 1024L * 1024L

    fun parse(bytes: ByteArray, sourceName: String): Photometry {
        require(bytes.isNotEmpty()) { "Arquivo fotométrico vazio." }
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
        return parseText(text, sourceName)
    }

    fun parseText(text: String, sourceName: String? = null): Photometry {
        val normalized = text.removePrefix("\uFEFF").trimStart()
        return when {
            normalized.startsWith("IESNA", ignoreCase = true) ||
                Regex("(?im)^TILT\\s*=").containsMatchIn(normalized) -> IesParser.parse(normalized)
            looksLikeEulumdat(normalized) -> EulumdatParser.parse(normalized, sourceName)
            else -> throw IllegalArgumentException("Formato fotométrico não reconhecido pelo conteúdo do arquivo.")
        }
    }

    fun readZip(bytes: ByteArray): List<ImportedPhotometryFile> {
        require(bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte()) {
            "O arquivo selecionado não é um ZIP válido."
        }
        val found = mutableListOf<ImportedPhotometryFile>()
        var total = 0L
        var entries = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= MAX_ENTRIES) { "ZIP rejeitado: mais de 200 entradas." }
                val name = entry.name.replace('\\', '/')
                require(!name.startsWith("/") && !Regex("^[A-Za-z]:").containsMatchIn(name) &&
                    name.split('/').none { it == ".." }) {
                    "ZIP rejeitado: caminho inseguro na entrada '$name'."
                }
                if (!entry.isDirectory) {
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_UNCOMPRESSED_BYTES) {
                            "ZIP rejeitado: conteúdo descompactado excede 20 MB."
                        }
                        out.write(buffer, 0, count)
                    }
                    val payload = out.toByteArray()
                    val text = payload.toString(Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
                    if (text.startsWith("IESNA", true) ||
                        Regex("(?im)^TILT\\s*=").containsMatchIn(text) ||
                        looksLikeEulumdat(text)) {
                        found += ImportedPhotometryFile(name.substringAfterLast('/'),
                            parseText(text, name.substringAfterLast('/')))
                    }
                }
                zip.closeEntry()
            }
        }
        require(found.isNotEmpty()) { "O ZIP não contém arquivos IES ou LDT reconhecíveis." }
        return found
    }

    private fun looksLikeEulumdat(text: String): Boolean {
        val lines = text.removePrefix("\uFEFF").replace("\r", "").lines()
        if (lines.size < 32) return false
        val type = lines.getOrNull(1)?.trim()?.toIntOrNull()
        val symmetry = lines.getOrNull(2)?.trim()?.toIntOrNull()
        val mc = lines.getOrNull(3)?.trim()?.toIntOrNull()
        val ng = lines.getOrNull(5)?.trim()?.toIntOrNull()
        return type in 1..3 && symmetry in 0..4 && mc in 4..361 && ng in 2..721
    }
}

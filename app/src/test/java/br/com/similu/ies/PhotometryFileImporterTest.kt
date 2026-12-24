package br.com.similu.ies

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PhotometryFileImporterTest {
    private val validIes = """IESNA:LM-63-2002
TILT=NONE
1 1000 1 2 1 1 1 0 0 0 1 0 50
0 90
0
100 0
"""

    @Test fun importsIesDirectlyAndFromZip() {
        val direct = PhotometryFileImporter.parse(validIes.toByteArray(), "fixture.ies")
        assertEquals(1, direct.lamps)
        val bytes = zip("folder/sample.ies", validIes)
        val imported = PhotometryFileImporter.readZip(bytes)
        assertEquals(1, imported.size)
        assertEquals("sample.ies", imported.single().name)
        assertEquals(2, imported.single().photometry.verticalAngles.size)
    }

    @Test fun rejectsZipWithUnsafeEntryPath() {
        val bytes = zip("../escape.ies", validIes)
        try {
            PhotometryFileImporter.readZip(bytes)
            fail("ZIP path traversal deveria ser rejeitado")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("caminho inseguro"))
        }
    }

    private fun zip(name: String, content: String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { stream ->
            stream.putNextEntry(ZipEntry(name))
            stream.write(content.toByteArray())
            stream.closeEntry()
        }
        return output.toByteArray()
    }
}

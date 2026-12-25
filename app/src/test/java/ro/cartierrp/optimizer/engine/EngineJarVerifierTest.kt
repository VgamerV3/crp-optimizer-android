package ro.cartierrp.optimizer.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import ro.cartierrp.optimizer.backup.ChecksumUtil
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EngineJarVerifierTest {

    @Test
    fun acceptsCleanRoomCrpEngineJar() {
        val jar = buildMockJar(
            mapOf(
                "fabric.mod.json" to """{"schemaVersion":1,"id":"crpoptimizerengine","version":"1.0.2+mc26.3"}""".toByteArray(),
                "ro/cartierrp/engine/CartierEngineMod.class" to byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte()),
            ),
        )
        val sha = ChecksumUtil.sha256Hex(jar)
        val inspection = EngineJarVerifier.inspectAndVerifyCleanRoom(jar, sha)
        assertEquals("crpoptimizerengine", inspection.modId)
        assertEquals("1.0.2+mc26.3", inspection.modVersion)
        assertEquals(sha, inspection.sha256)
    }

    @Test
    fun rejectsJarWithBundledCartierPackAssets() {
        val jarWithTextures = buildMockJar(
            mapOf(
                "fabric.mod.json" to """{"schemaVersion":1,"id":"crpoptimizerengine","version":"1.0.2+mc26.3"}""".toByteArray(),
                "assets/crprealism/shaders/composite.fsh" to "// shader".toByteArray(),
            ),
        )
        assertThrows(EngineVerificationException::class.java) {
            EngineJarVerifier.inspectAndVerifyCleanRoom(jarWithTextures)
        }

        val jarWithPackMcmeta = buildMockJar(
            mapOf(
                "fabric.mod.json" to """{"schemaVersion":1,"id":"crpoptimizerengine","version":"1.0.2+mc26.3"}""".toByteArray(),
                "pack.mcmeta" to "{}".toByteArray(),
            ),
        )
        assertThrows(EngineVerificationException::class.java) {
            EngineJarVerifier.inspectAndVerifyCleanRoom(jarWithPackMcmeta)
        }
    }

    @Test
    fun rejectsSha256MismatchOrWrongModId() {
        val jar = buildMockJar(
            mapOf(
                "fabric.mod.json" to """{"schemaVersion":1,"id":"wrongmod","version":"1.0.0"}""".toByteArray(),
            ),
        )
        assertThrows(EngineVerificationException::class.java) {
            EngineJarVerifier.inspectAndVerifyCleanRoom(jar)
        }

        val validJar = buildMockJar(
            mapOf(
                "fabric.mod.json" to """{"schemaVersion":1,"id":"crpoptimizerengine","version":"1.0.2+mc26.3"}""".toByteArray(),
            ),
        )
        assertThrows(EngineVerificationException::class.java) {
            EngineJarVerifier.inspectAndVerifyCleanRoom(validJar, "0".repeat(64))
        }
    }

    companion object {
        fun buildMockJar(entries: Map<String, ByteArray>): ByteArray {
            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zos ->
                for ((name, data) in entries) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
            }
            return baos.toByteArray()
        }
    }
}

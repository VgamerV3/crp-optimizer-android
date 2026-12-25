package ro.cartierrp.optimizer.engine

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class EngineVerificationException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class EngineJarInspection(
    val modId: String,
    val modVersion: String,
    val entryCount: Int,
    val sha256: String,
)

object EngineJarVerifier {
    const val REQUIRED_MOD_ID = "crpoptimizerengine"

    private val FORBIDDEN_PACK_PREFIXES = listOf(
        "assets/minecraft/",
        "assets/cartier",
        "assets/crprealism/",
        "assets/crphaine/",
        "assets/crpvehicule/",
        "assets/crparme/",
        "assets/crpuis/",
        "assets/crpjobs/",
        "assets/crptelefon/",
        "assets/crphud/",
        "assets/nexo/",
        "assets/itemsadder/",
        "resourcepack/",
    )

    private val FORBIDDEN_EXACT_ENTRIES = setOf(
        "pack.mcmeta",
        "pack.png",
    )

    fun inspectAndVerifyCleanRoom(
        jarBytes: ByteArray,
        expectedSha256: String? = null,
    ): EngineJarInspection {
        if (jarBytes.isEmpty()) {
            throw EngineVerificationException("Fisierul crpoptimizerengine JAR este gol.")
        }

        val actualSha256 = ro.cartierrp.optimizer.backup.ChecksumUtil.sha256Hex(jarBytes)
        if (!expectedSha256.isNullOrBlank() && !actualSha256.equals(expectedSha256, ignoreCase = true)) {
            throw EngineVerificationException(
                "SHA-256 invalid pentru crpoptimizerengine JAR: asteptat $expectedSha256, gasit $actualSha256",
            )
        }

        var fabricModJsonBytes: ByteArray? = null
        var entryCount = 0

        ZipInputStream(ByteArrayInputStream(jarBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                val name = entry.name.replace('\\', '/').trimStart('/')
                val lower = name.lowercase()

                if (lower in FORBIDDEN_EXACT_ENTRIES ||
                    FORBIDDEN_PACK_PREFIXES.any { lower.startsWith(it) }
                ) {
                    throw EngineVerificationException(
                        "JAR respins: contine asset-uri de resource pack nepermise ($name).",
                    )
                }

                if (name == "fabric.mod.json") {
                    fabricModJsonBytes = zis.readBytes()
                }
                zis.closeEntry()
            }
        }

        val modJsonRaw = fabricModJsonBytes?.toString(Charsets.UTF_8)
            ?: throw EngineVerificationException("JAR invalid: lipseste fabric.mod.json.")

        val modJson = runCatching { JSONObject(modJsonRaw) }.getOrElse { ex ->
            throw EngineVerificationException("fabric.mod.json invalid in crpoptimizerengine JAR.", ex)
        }

        val modId = modJson.optString("id")
        if (modId != REQUIRED_MOD_ID) {
            throw EngineVerificationException(
                "Mod ID invalid in JAR: asteptat '$REQUIRED_MOD_ID', gasit '$modId'.",
            )
        }

        val modVersion = modJson.optString("version", "1.0.0+mc26.3")

        return EngineJarInspection(
            modId = modId,
            modVersion = modVersion,
            entryCount = entryCount,
            sha256 = actualSha256,
        )
    }
}

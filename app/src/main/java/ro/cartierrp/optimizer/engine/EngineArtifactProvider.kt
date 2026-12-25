package ro.cartierrp.optimizer.engine

import android.content.Context

object EngineArtifactProvider {
    const val MOD_FILENAME = "crpoptimizerengine-1.0.2+mc26.3.jar"
    const val ASSET_PATH = "mods/$MOD_FILENAME"
    const val MOD_VERSION = "1.0.2+mc26.3"
    const val MC_VERSION = "26.3"
    const val FABRIC_LOADER_VERSION = "0.20.1"

    // Pinned SHA-256 of clean-room crpoptimizerengine-1.0.2+mc26.3.jar (verified 0 bundled pack assets).
    const val PINNED_SHA256 = "eac9c2f09b14bcd770feeb30f11f54d1ea60f4adf2095c75507506142e94eaa3"

    fun loadVerifiedEngineJar(
        context: Context,
        customOverrideBytes: ByteArray? = null,
    ): Pair<ByteArray, EngineJarInspection> {
        val bytes = customOverrideBytes ?: runCatching {
            context.assets.open(ASSET_PATH).use { it.readBytes() }
        }.getOrElse { ex ->
            throw EngineVerificationException(
                "Nu s-a gasit modulul $MOD_FILENAME in pachetul aplicatiei.",
                ex,
            )
        }

        val expected = if (customOverrideBytes == null) PINNED_SHA256.takeIf { it.isNotBlank() } else null
        val inspection = EngineJarVerifier.inspectAndVerifyCleanRoom(bytes, expected)
        return bytes to inspection
    }
}

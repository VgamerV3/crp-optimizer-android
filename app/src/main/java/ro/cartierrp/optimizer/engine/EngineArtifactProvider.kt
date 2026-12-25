package ro.cartierrp.optimizer.engine

import android.content.Context

object EngineArtifactProvider {
    const val MOD_FILENAME = "crpengine-1.0.0+mc26.3.jar"
    const val ASSET_PATH = "mods/$MOD_FILENAME"
    const val MOD_VERSION = "1.0.0+mc26.3"
    const val MC_VERSION = "26.3"
    const val FABRIC_LOADER_VERSION = "0.20.1"

    // Pinned SHA-256 of clean-room crpengine-1.0.0+mc26.3.jar (verified 0 bundled pack assets).
    const val PINNED_SHA256 = "7598833dd9eaa4b08ea1a70be598e1ee8fe947dad5b8e07f858746844e89bd0f"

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

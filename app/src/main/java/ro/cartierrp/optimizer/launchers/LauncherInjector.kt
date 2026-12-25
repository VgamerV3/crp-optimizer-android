package ro.cartierrp.optimizer.launchers

import ro.cartierrp.optimizer.backup.BackupManager
import ro.cartierrp.optimizer.backup.RollbackReceipt
import ro.cartierrp.optimizer.engine.EngineArtifactProvider
import ro.cartierrp.optimizer.engine.EngineJarInspection
import ro.cartierrp.optimizer.engine.EngineJarVerifier
import ro.cartierrp.optimizer.hardware.HardwareProfile
import ro.cartierrp.optimizer.hardware.RendererBackend
import ro.cartierrp.optimizer.storage.LauncherStorage

data class InjectionReceipt(
    val launcherType: LauncherType,
    val mcBasePath: String,
    val renderer: RendererBackend,
    val xmxMb: Int,
    val engineInspection: EngineJarInspection,
    val writtenFiles: List<String>,
    val backupEntryCount: Int,
)

object LauncherInjector {

    fun injectAndOptimize(
        storage: LauncherStorage,
        launcherType: LauncherType,
        profile: HardwareProfile,
        renderer: RendererBackend,
        engineJarBytes: ByteArray,
        expectedSha256: String? = null,
    ): InjectionReceipt {
        // 1. Strictly verify clean-room crpoptimizerengine JAR (zero Cartier RP pack assets!)
        val inspection = EngineJarVerifier.inspectAndVerifyCleanRoom(engineJarBytes, expectedSha256)

        val mcBase = LauncherDetector.resolveMinecraftBasePath(storage)
        fun mcPath(rel: String): String = if (mcBase.isEmpty()) rel else "$mcBase/$rel"

        // 2. Load or create first-write-wins checksummed backup manifest
        val manifest = BackupManager.beginOrLoadManifest(storage, launcherType.id)

        // 2.0. Detect legacy crppackoptimizer / crpengine jars for clean replacement (backed up first)
        val modsRelDir = mcPath("mods")
        val legacyJarsToRemove = storage.listNames(modsRelDir).filter { name ->
            val lower = name.lowercase()
            lower.endsWith(".jar") &&
                !name.equals(EngineArtifactProvider.MOD_FILENAME, ignoreCase = true) &&
                (lower.startsWith("crppackoptimizer-") || lower.startsWith("crpengine-") || lower.startsWith("crpoptimizerengine-"))
        }.map { "$modsRelDir/$it" }

        val targets = mutableListOf<Pair<String, ByteArray>>()

        // 2a. Clean-room engine JAR -> <mc>/mods/crpoptimizerengine-1.0.3+mc26.3.jar
        targets += mcPath("mods/${EngineArtifactProvider.MOD_FILENAME}") to engineJarBytes

        // 2b. Mobile 4096x4096 1-worker engine config -> <mc>/config/crpoptimizerengine.json
        targets += mcPath("config/crpoptimizerengine.json") to
            MinecraftConfigGenerator.buildCrpEngineJson(renderer).toByteArray(Charsets.UTF_8)

        // 2c. Mobile-tuned Sodium config -> <mc>/config/sodium-options.json
        targets += mcPath("config/sodium-options.json") to
            MinecraftConfigGenerator.buildSodiumOptionsJson(profile).toByteArray(Charsets.UTF_8)

        // 2d. Tuned options.txt (preserving user keybinds/language)
        val optionsRel = mcPath("options.txt")
        val existingOptions = storage.readBytes(optionsRel)?.toString(Charsets.UTF_8).orEmpty()
        targets += optionsRel to
            MinecraftConfigGenerator.mergeOptionsTxt(existingOptions, profile).toByteArray(Charsets.UTF_8)

        // 2e. servers.dat NBT with Cartier RP (play.cartier-rp.com)
        val serversRel = mcPath("servers.dat")
        val existingServers = storage.readBytes(serversRel)
        targets += serversRel to ServersDatCodec.upsertCartierServer(existingServers)

        // 2f. launcher_profiles.json with Fabric 26.3 + LMK-proof JVM args
        val profilesRel = mcPath("launcher_profiles.json")
        val existingProfiles = storage.readBytes(profilesRel)?.toString(Charsets.UTF_8)
        targets += profilesRel to
            MinecraftConfigGenerator.mergeLauncherProfilesJson(existingProfiles, profile, renderer)
                .toByteArray(Charsets.UTF_8)

        // 2g. Launcher-specific renderer & JVM args configuration
        val jvmArgsBytes = (MinecraftConfigGenerator.buildJvmArgs(profile, renderer) + "\n")
            .toByteArray(Charsets.UTF_8)

        when (launcherType) {
            LauncherType.MJ_LAUNCHER -> {
                targets += mcPath("overrideargs.txt") to jvmArgsBytes
                val mjConfigRel = if (storage.exists("mj_config.json")) "mj_config.json" else "config_ver.json"
                val existingCfg = storage.readBytes(mjConfigRel)?.toString(Charsets.UTF_8)
                targets += mjConfigRel to
                    MinecraftConfigGenerator.mergePojavOrMjConfigJson(existingCfg, profile, renderer)
                        .toByteArray(Charsets.UTF_8)
                if (mcBase.isNotEmpty()) {
                    targets += "overrideargs.txt" to jvmArgsBytes
                }
            }

            LauncherType.POJAV_LAUNCHER -> {
                targets += mcPath("overrideargs.txt") to jvmArgsBytes
                val pojavCfgRel = if (storage.exists("pojav_settings.json")) "pojav_settings.json" else "config_ver.json"
                val existingCfg = storage.readBytes(pojavCfgRel)?.toString(Charsets.UTF_8)
                targets += pojavCfgRel to
                    MinecraftConfigGenerator.mergePojavOrMjConfigJson(existingCfg, profile, renderer)
                        .toByteArray(Charsets.UTF_8)
                if (mcBase.isNotEmpty()) {
                    targets += "overrideargs.txt" to jvmArgsBytes
                }
            }

            LauncherType.ZALITH_LAUNCHER -> {
                targets += mcPath("overrideargs.txt") to jvmArgsBytes
                val zalithCfgRel = if (storage.exists("version_config.json")) "version_config.json" else "zalith_settings.json"
                val existingCfg = storage.readBytes(zalithCfgRel)?.toString(Charsets.UTF_8)
                targets += zalithCfgRel to
                    MinecraftConfigGenerator.mergeZalithConfigJson(existingCfg, profile, renderer)
                        .toByteArray(Charsets.UTF_8)
                if (mcBase.isNotEmpty()) {
                    targets += "zalith_settings.json" to
                        MinecraftConfigGenerator.mergeZalithConfigJson(
                            storage.readBytes("zalith_settings.json")?.toString(Charsets.UTF_8),
                            profile,
                            renderer,
                        ).toByteArray(Charsets.UTF_8)
                }
            }
        }

        // 3. Backup every target and legacy jar BEFORE writing/deleting, then save manifest
        for ((relPath, _) in targets) {
            BackupManager.backupFileOnce(storage, manifest, relPath)
        }
        for (legacyPath in legacyJarsToRemove) {
            BackupManager.backupFileOnce(storage, manifest, legacyPath)
        }
        BackupManager.saveManifest(storage, manifest)

        // 4. Write all optimized configuration & engine JAR files, then remove legacy engine jars
        val written = mutableListOf<String>()
        for ((relPath, bytes) in targets) {
            storage.writeBytes(relPath, bytes)
            written += relPath
        }
        for (legacyPath in legacyJarsToRemove) {
            storage.delete(legacyPath)
        }

        return InjectionReceipt(
            launcherType = launcherType,
            mcBasePath = mcBase.ifEmpty { "." },
            renderer = renderer,
            xmxMb = profile.recommendedXmxMb,
            engineInspection = inspection,
            writtenFiles = written,
            backupEntryCount = manifest.records.size,
        )
    }

    fun rollback(storage: LauncherStorage): RollbackReceipt {
        return BackupManager.restoreAll(storage)
    }
}

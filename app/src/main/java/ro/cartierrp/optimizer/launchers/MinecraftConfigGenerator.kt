package ro.cartierrp.optimizer.launchers

import org.json.JSONObject
import ro.cartierrp.optimizer.engine.EngineArtifactProvider
import ro.cartierrp.optimizer.hardware.HardwareProfile
import ro.cartierrp.optimizer.hardware.RamTier
import ro.cartierrp.optimizer.hardware.RendererBackend

object MinecraftConfigGenerator {
    const val MC_DATA_VERSION_26_3 = "5023"
    const val PROFILE_ID = "cartier-rp-26-3"
    const val PROFILE_NAME = "Cartier RP 26.3 (Optimisat)"
    const val FABRIC_VERSION_ID = "fabric-loader-${EngineArtifactProvider.FABRIC_LOADER_VERSION}-${EngineArtifactProvider.MC_VERSION}"

    /**
     * Generates `config/crpengine.json` matching Lane 4A's exact mobile `4096x4096` 1-worker schema.
     */
    fun buildCrpEngineJson(renderer: RendererBackend): String {
        return JSONObject().apply {
            put("configVersion", 1)
            put("mobileLowRamMode", true)
            put("maxAtlasSize", 4096)
            put("workerThreads", 1)
            put("rendererBackend", renderer.engineBackend)
            put("shaderCompileBudgetMs", 4)
            put("keepaliveIntervalMs", 1500)
            put("displayCullDistance", 48)
            put("entityAnimLodDistance", 20)
            put("sliceCacheMaxMb", 256)
        }.toString(2) + "\n"
    }

    /**
     * Generates mobile-safe `config/sodium-options.json` (1 worker thread, nearest filtering, spherical fog on low RAM).
     */
    fun buildSodiumOptionsJson(profile: HardwareProfile): String {
        val lowRam = profile.ramTier != RamTier.TIER_8GB_PLUS
        return JSONObject().apply {
            put(
                "quality",
                JSONObject().apply {
                    put("hidden_fluid_culling", true)
                    put("improved_fluid_shaping", false)
                    put("use_closest_point_entity_sort", false)
                    put("pixel_filtering_mode", "NEAREST")
                },
            )
            put(
                "performance",
                JSONObject().apply {
                    put("chunk_builder_threads", 1)
                    put("chunk_build_defer_mode", "ALWAYS")
                    put("animate_only_visible_textures", true)
                    put("use_entity_culling", true)
                    put("use_fog_occlusion", true)
                    put("use_spherical_render_fog", lowRam)
                    put("use_block_face_culling", true)
                    put("use_no_error_g_l_context", true)
                    put("quad_splitting_mode", "OFF")
                },
            )
        }.toString(2) + "\n"
    }

    /**
     * Merges mobile-tuned `options.txt` settings while preserving user keybinds, sensitivity, and language.
     */
    fun mergeOptionsTxt(existing: String, profile: HardwareProfile): String {
        val tier = profile.ramTier
        val updates = linkedMapOf(
            "version" to MC_DATA_VERSION_26_3,
            "tutorialStep" to "none",
            "renderDistance" to tier.renderDistance.toString(),
            "simulationDistance" to tier.simulationDistance.toString(),
            "entityDistanceScaling" to if (tier == RamTier.TIER_4GB) "0.5" else "0.75",
            "graphicsMode" to "0",
            "improvedTransparency" to "false",
            "enableVsync" to "false",
            "prioritizeChunkUpdates" to "2",
            "ao" to "false",
            "mipmapLevels" to "0",
            "textureFiltering" to "0",
            "maxAnisotropyBit" to "0",
            "renderClouds" to "\"false\"",
            "particles" to tier.particleMode.toString(),
            "biomeBlendRadius" to "0",
            "entityShadows" to "false",
            "menuBackgroundBlurriness" to "0",
            "glintStrength" to if (tier == RamTier.TIER_4GB) "0.0" else "0.5",
            "maxFps" to if (tier == RamTier.TIER_8GB_PLUS) "90" else "60",
        )

        val seen = HashSet<String>()
        val result = ArrayList<String>()

        for (line in existing.lineSequence()) {
            if (line.isEmpty() && result.isNotEmpty()) continue
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx)
                val replacement = updates[key]
                if (replacement != null) {
                    result.add("$key:$replacement")
                    seen.add(key)
                    continue
                }
            }
            if (line.isNotEmpty()) {
                result.add(line)
            }
        }

        for ((key, value) in updates) {
            if (key !in seen) {
                result.add("$key:$value")
            }
        }

        return result.joinToString("\n") + "\n"
    }

    /**
     * Builds LMK-proof Java 25 / mobile JVM arguments with mobile `4096` atlas & `1` worker properties.
     */
    fun buildJvmArgs(profile: HardwareProfile, renderer: RendererBackend): String {
        val xmx = profile.recommendedXmxMb
        val xms = profile.recommendedXmsMb
        val soft = (xmx * 3 / 4).coerceAtLeast(xms)
        val directMem = when (profile.ramTier) {
            RamTier.TIER_4GB -> 192
            RamTier.TIER_6GB -> 256
            RamTier.TIER_8GB_PLUS -> 384
        }

        return listOf(
            "-Dfile.encoding=UTF-8",
            "-Xms${xms}M",
            "-Xmx${xmx}M",
            "-XX:SoftMaxHeapSize=${soft}M",
            "-XX:+UseG1GC",
            "-XX:+UseStringDeduplication",
            "-XX:G1HeapRegionSize=4M",
            "-XX:MaxGCPauseMillis=75",
            "-XX:InitiatingHeapOccupancyPercent=35",
            "-XX:MinHeapFreeRatio=15",
            "-XX:MaxHeapFreeRatio=30",
            "-XX:G1PeriodicGCInterval=30000",
            "-XX:+G1PeriodicGCInvokesConcurrent",
            "-XX:CICompilerCount=2",
            "-XX:ReservedCodeCacheSize=96M",
            "-Xss512k",
            "-XX:MaxDirectMemorySize=${directMem}M",
            "-Dio.netty.allocator.numDirectArenas=1",
            "-Dio.netty.allocator.maxOrder=3",
            "-Dcrp.engine.mobile=true",
            "-Dcrp.engine.atlasLimit=4096",
            "-Dcrp.engine.workers=1",
            "-Dcrp.engine.renderer=${renderer.engineBackend}",
        ).joinToString(" ")
    }

    fun mergeLauncherProfilesJson(
        existingRaw: String?,
        profile: HardwareProfile,
        renderer: RendererBackend,
    ): String {
        val root = existingRaw?.takeIf { it.isNotBlank() }?.let {
            runCatching { JSONObject(it) }.getOrNull()
        } ?: JSONObject()

        val profiles = root.optJSONObject("profiles") ?: JSONObject().also {
            root.put("profiles", it)
        }

        val entry = JSONObject().apply {
            put("name", PROFILE_NAME)
            put("type", "custom")
            put("lastVersionId", FABRIC_VERSION_ID)
            put("javaArgs", buildJvmArgs(profile, renderer))
        }
        profiles.put(PROFILE_ID, entry)
        root.put("selectedProfile", PROFILE_ID)
        return root.toString(2) + "\n"
    }

    fun mergePojavOrMjConfigJson(
        existingRaw: String?,
        profile: HardwareProfile,
        renderer: RendererBackend,
    ): String {
        val root = existingRaw?.takeIf { it.isNotBlank() }?.let {
            runCatching { JSONObject(it) }.getOrNull()
        } ?: JSONObject()

        root.put("renderer", renderer.pojavKey)
        root.put("ram_allocation", profile.recommendedXmxMb)
        root.put("javaArgs", buildJvmArgs(profile, renderer))
        root.put("crp_optimizer_profile", "mobile_4096_1w")
        root.put("crp_target_server", ServersDatCodec.CARTIER_SERVER_IP)
        return root.toString(2) + "\n"
    }

    fun mergeZalithConfigJson(
        existingRaw: String?,
        profile: HardwareProfile,
        renderer: RendererBackend,
    ): String {
        val root = existingRaw?.takeIf { it.isNotBlank() }?.let {
            runCatching { JSONObject(it) }.getOrNull()
        } ?: JSONObject()

        root.put("renderer", renderer.zalithKey)
        root.put("ramAllocation", profile.recommendedXmxMb)
        root.put("customJavaArgs", buildJvmArgs(profile, renderer))
        root.put("crpOptimizerProfile", "mobile_4096_1w")
        root.put("crpTargetServer", ServersDatCodec.CARTIER_SERVER_IP)
        return root.toString(2) + "\n"
    }
}

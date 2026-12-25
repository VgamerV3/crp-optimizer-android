package ro.cartierrp.optimizer.launchers

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.cartierrp.optimizer.backup.BackupException
import ro.cartierrp.optimizer.backup.BackupManager
import ro.cartierrp.optimizer.backup.ChecksumUtil
import ro.cartierrp.optimizer.engine.EngineArtifactProvider
import ro.cartierrp.optimizer.engine.EngineJarVerifierTest
import ro.cartierrp.optimizer.hardware.HardwareProfiler
import ro.cartierrp.optimizer.hardware.RendererBackend
import ro.cartierrp.optimizer.storage.DirectFileStorage

class LauncherInjectorAndRollbackTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val cleanEngineJar: ByteArray by lazy {
        EngineJarVerifierTest.buildMockJar(
            mapOf(
                "fabric.mod.json" to """{"schemaVersion":1,"id":"crpoptimizerengine","version":"1.0.2+mc26.3"}""".toByteArray(),
                "ro/cartierrp/engine/CartierEngineMod.class" to byteArrayOf(1, 2, 3, 4),
            ),
        )
    }

    @Test
    fun injectsAndRollsBackAllThreeLaunchersWithChecksumVerification() {
        val profile = HardwareProfiler.buildProfileFromRaw(
            socName = "Snapdragon 7+ Gen 2",
            cpuAbi = "arm64-v8a",
            cpuCores = 8,
            gpuRenderer = "Adreno (TM) 725",
            gpuVendor = "Qualcomm",
            vulkanSupported = true,
            vulkanMajor = 1,
            vulkanMinor = 3,
            totalRamMb = 6144,
            availableRamMb = 3200,
        )

        for (launcher in LauncherType.entries) {
            val root = tempFolder.newFolder(launcher.id)
            val storage = DirectFileStorage(root)
            storage.mkdirs(".minecraft")

            val originalOptions = "lang:ro_ro\nkey_key.jump:key.keyboard.space\nrenderDistance:14\n".toByteArray()
            val originalServers = ServersDatCodec.encodeServers(
                listOf(ServersDatCodec.ServerEntry("Existing", "mc.test.ro", 1)),
            )
            val originalLauncherCfg = """{"renderer":"opengles2","ram_allocation":2048,"customKey":42}""".toByteArray()

            storage.writeBytes(".minecraft/options.txt", originalOptions)
            storage.writeBytes(".minecraft/servers.dat", originalServers)
            storage.writeBytes(".minecraft/mods/crppackoptimizer-1.4.10.jar", "legacy-packopt".toByteArray())
            storage.writeBytes(".minecraft/mods/crpengine-1.0.0+mc26.3.jar", "legacy-engine".toByteArray())
            when (launcher) {
                LauncherType.MJ_LAUNCHER, LauncherType.POJAV_LAUNCHER ->
                    storage.writeBytes("config_ver.json", originalLauncherCfg)
                LauncherType.ZALITH_LAUNCHER ->
                    storage.writeBytes("zalith_settings.json", originalLauncherCfg)
            }

            val receipt = LauncherInjector.injectAndOptimize(
                storage = storage,
                launcherType = launcher,
                profile = profile,
                renderer = RendererBackend.MOBILE_GLUES,
                engineJarBytes = cleanEngineJar,
            )

            assertEquals(launcher, receipt.launcherType)
            assertEquals(1664, receipt.xmxMb)

            // Verify engine JAR replaced legacy mods
            val injectedJar = storage.readBytes(".minecraft/mods/${EngineArtifactProvider.MOD_FILENAME}")
            assertNotNull(injectedJar)
            assertFalse(storage.exists(".minecraft/mods/crppackoptimizer-1.4.10.jar"))
            assertFalse(storage.exists(".minecraft/mods/crpengine-1.0.0+mc26.3.jar"))
            assertEquals(ChecksumUtil.sha256Hex(cleanEngineJar), ChecksumUtil.sha256Hex(injectedJar!!))

            // Verify 4096x4096 1-worker mobile config
            val engineCfg = JSONObject(storage.readBytes(".minecraft/config/crpoptimizerengine.json")!!.toString(Charsets.UTF_8))
            assertTrue(engineCfg.getBoolean("mobileLowRamMode"))
            assertEquals(4096, engineCfg.getInt("maxAtlasSize"))
            assertEquals(1, engineCfg.getInt("workerThreads"))
            assertEquals("mobileglues", engineCfg.getString("rendererBackend"))

            // Verify options.txt preserved user keys and applied tuned values
            val opts = storage.readBytes(".minecraft/options.txt")!!.toString(Charsets.UTF_8)
            assertTrue(opts.contains("key_key.jump:key.keyboard.space"))
            assertTrue(opts.contains("version:5023"))
            assertTrue(opts.contains("renderDistance:6"))
            assertTrue(opts.contains("mipmapLevels:0"))

            // Verify servers.dat contains play.cartier-rp.com + preserved Existing server
            val servers = ServersDatCodec.decodeServers(storage.readBytes(".minecraft/servers.dat")!!)
            assertEquals(2, servers.size)
            assertEquals("play.cartier-rp.com", servers[0].ip)
            assertEquals("mc.test.ro", servers[1].ip)

            // Verify overrideargs.txt LMK-proof heap & mobile sysprops
            val overrideArgs = storage.readBytes(".minecraft/overrideargs.txt")!!.toString(Charsets.UTF_8)
            assertTrue(overrideArgs.contains("-Xmx1664M"))
            assertTrue(overrideArgs.contains("-Dcrp.engine.mobile=true"))
            assertTrue(overrideArgs.contains("-Dcrp.engine.atlasLimit=4096"))
            assertTrue(overrideArgs.contains("-Dcrp.engine.workers=1"))

            // Re-injecting with a different renderer must NOT clobber original baseline backup!
            LauncherInjector.injectAndOptimize(
                storage = storage,
                launcherType = launcher,
                profile = profile,
                renderer = RendererBackend.HOLY_GL4ES,
                engineJarBytes = cleanEngineJar,
            )

            // 1-tap full checksummed rollback restores exact original bytes and deletes new files
            val rollback = LauncherInjector.rollback(storage)
            assertEquals(5, rollback.restoredFiles)
            assertEquals(5, rollback.verifiedChecksums)
            assertTrue(rollback.deletedNewFiles >= 4)
            assertTrue(storage.exists(".minecraft/mods/crppackoptimizer-1.4.10.jar"))
            assertTrue(storage.exists(".minecraft/mods/crpengine-1.0.0+mc26.3.jar"))

            assertArrayEquals(originalOptions, storage.readBytes(".minecraft/options.txt"))
            assertArrayEquals(originalServers, storage.readBytes(".minecraft/servers.dat"))
            when (launcher) {
                LauncherType.MJ_LAUNCHER, LauncherType.POJAV_LAUNCHER ->
                    assertArrayEquals(originalLauncherCfg, storage.readBytes("config_ver.json"))
                LauncherType.ZALITH_LAUNCHER ->
                    assertArrayEquals(originalLauncherCfg, storage.readBytes("zalith_settings.json"))
            }
            assertFalse(storage.exists(".minecraft/mods/${EngineArtifactProvider.MOD_FILENAME}"))
            assertFalse(storage.exists(".minecraft/config/crpoptimizerengine.json"))
            assertFalse(storage.exists(".minecraft/overrideargs.txt"))
            assertFalse(storage.exists(BackupManager.MANIFEST_PATH))
        }
    }

    @Test
    fun rollbackFailsLoudlyIfBackupFileIsCorrupted() {
        val root = tempFolder.newFolder("corrupt_test")
        val storage = DirectFileStorage(root)
        storage.writeBytes(".minecraft/options.txt", "renderDistance:12\n".toByteArray())

        val profile = HardwareProfiler.buildProfileFromRaw(
            socName = "Test",
            cpuAbi = "arm64-v8a",
            cpuCores = 4,
            gpuRenderer = "PowerVR",
            gpuVendor = "Imagination",
            vulkanSupported = false,
            vulkanMajor = 0,
            vulkanMinor = 0,
            totalRamMb = 4096,
            availableRamMb = 2000,
        )

        LauncherInjector.injectAndOptimize(
            storage = storage,
            launcherType = LauncherType.MJ_LAUNCHER,
            profile = profile,
            renderer = RendererBackend.HOLY_GL4ES,
            engineJarBytes = cleanEngineJar,
        )

        val manifest = BackupManager.loadManifest(storage)!!
        val optRecord = manifest.records.first { it.relativePath == ".minecraft/options.txt" }
        storage.writeBytes(optRecord.backupRelativePath!!, "tampered!".toByteArray())

        assertThrows(BackupException::class.java) {
            LauncherInjector.rollback(storage)
        }
    }
}

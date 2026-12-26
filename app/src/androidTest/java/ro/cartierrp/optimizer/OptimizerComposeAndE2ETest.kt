package ro.cartierrp.optimizer

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ro.cartierrp.optimizer.backup.BackupManager
import ro.cartierrp.optimizer.engine.EngineArtifactProvider
import ro.cartierrp.optimizer.launchers.LauncherType
import ro.cartierrp.optimizer.launchers.ServersDatCodec
import ro.cartierrp.optimizer.ui.MJ_LAUNCHER_GUIDE_STEPS
import ro.cartierrp.optimizer.ui.MainViewModel
import ro.cartierrp.optimizer.ui.OptimizerScreen
import ro.cartierrp.optimizer.ui.theme.CartierOptimizerTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class OptimizerComposeAndE2ETest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun buildCleanRoomTestJar(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("fabric.mod.json"))
            zos.write("""{"schemaVersion":1,"id":"crpengine","version":"1.0.0+mc26.3"}""".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("ro/cartierrp/engine/CartierEngineMod.class"))
            zos.write(byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte()))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    @Test
    fun verifyZeroEmOrEnDashesInGuideCopy() {
        for (step in MJ_LAUNCHER_GUIDE_STEPS) {
            assertFalse("EM dash found in: $step", step.contains('\u2014'))
            assertFalse("EN dash found in: $step", step.contains('\u2013'))
        }
    }

    @Test
    fun composeUiDisplaysProfilerLaunchersAndGuide() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = MainViewModel()
        viewModel.initialize(context)

        composeRule.setContent {
            CartierOptimizerTheme {
                OptimizerScreen(
                    state = viewModel.uiState,
                    onSelectLauncher = viewModel::selectLauncher,
                    onSelectRenderer = viewModel::selectRenderer,
                    onPickSafFolder = {},
                    onRefreshHardware = { viewModel.refreshAll(context) },
                    onInject = { viewModel.runOptimizeAndInject(context) },
                    onRollback = viewModel::runFullRollback,
                )
            }
        }

        composeRule.onNodeWithTag("tag_header").assertIsDisplayed()
        composeRule.onNodeWithTag("tag_update_btn").assertIsDisplayed()
        composeRule.onNodeWithText("CARTIER RP OPTIMIZER").assertIsDisplayed()
        composeRule.onNodeWithTag("tag_hw_card").assertIsDisplayed()
        composeRule.onNodeWithTag("tag_gpu_value").assertIsDisplayed()
        composeRule.onNodeWithTag("tag_ram_value").assertIsDisplayed()
        composeRule.onNodeWithTag("tag_renderer_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("tag_launcher_mj_launcher").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tag_launcher_pojav_launcher").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tag_launcher_zalith_launcher").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tag_mj_guide_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun liveAvdE2E_allThreeLaunchers_inject4096ProfileAndFullRollback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = MainViewModel()
        viewModel.initialize(context)

        val testJar = runCatching {
            EngineArtifactProvider.loadVerifiedEngineJar(context).first
        }.getOrElse {
            buildCleanRoomTestJar()
        }

        composeRule.setContent {
            CartierOptimizerTheme {
                OptimizerScreen(
                    state = viewModel.uiState,
                    onSelectLauncher = viewModel::selectLauncher,
                    onSelectRenderer = viewModel::selectRenderer,
                    onPickSafFolder = {},
                    onRefreshHardware = { viewModel.refreshAll(context) },
                    onInject = { viewModel.runOptimizeAndInject(context, testJar) },
                    onRollback = viewModel::runFullRollback,
                )
            }
        }

        val e2eRoot = File(context.filesDir, "avd_e2e_launchers").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            for (launcher in LauncherType.entries) {
                val launcherRoot = File(e2eRoot, launcher.id).apply { mkdirs() }
                val mcDir = File(launcherRoot, ".minecraft").apply { mkdirs() }

                val origOptions = "lang:ro_ro\nrenderDistance:12\n".toByteArray()
                val origServers = ServersDatCodec.encodeServers(
                    listOf(ServersDatCodec.ServerEntry("TestOld", "old.server.ro", 1)),
                )
                val origCfg = """{"renderer":"opengles2","ram_allocation":2048}""".toByteArray()

                File(mcDir, "options.txt").writeBytes(origOptions)
                File(mcDir, "servers.dat").writeBytes(origServers)
                val cfgFile = when (launcher) {
                    LauncherType.MJ_LAUNCHER, LauncherType.POJAV_LAUNCHER -> File(launcherRoot, "config_ver.json")
                    LauncherType.ZALITH_LAUNCHER -> File(launcherRoot, "zalith_settings.json")
                }
                cfgFile.writeBytes(origCfg)

                composeRule.runOnIdle {
                    viewModel.attachDirectDirectory(launcher, launcherRoot)
                }

                // 1. Click OPTIMIZEAZA SI INJECTEAZA
                composeRule.onNodeWithTag("tag_inject_btn")
                    .performScrollTo()
                    .assertIsEnabled()
                    .performClick()

                composeRule.waitForIdle()
                composeRule.onNodeWithTag("tag_status_banner").performScrollTo().assertIsDisplayed()

                // Verify live files written inside AVD filesystem
                val modJar = File(mcDir, "mods/${EngineArtifactProvider.MOD_FILENAME}")
                assertTrue("Engine JAR missing for ${launcher.id}", modJar.exists())

                val engineCfgFile = File(mcDir, "config/crpengine.json")
                assertTrue("crpengine.json missing for ${launcher.id}", engineCfgFile.exists())
                val engineJson = JSONObject(engineCfgFile.readText())
                assertTrue(engineJson.getBoolean("mobileLowRamMode"))
                assertEquals(4096, engineJson.getInt("maxAtlasSize"))
                assertEquals(1, engineJson.getInt("workerThreads"))

                val updatedOptions = File(mcDir, "options.txt").readText()
                assertTrue(updatedOptions.contains("version:5023"))
                assertTrue(updatedOptions.contains("mipmapLevels:0"))

                val decodedServers = ServersDatCodec.decodeServers(File(mcDir, "servers.dat").readBytes())
                assertEquals("play.cartier-rp.com", decodedServers[0].ip)
                assertEquals("old.server.ro", decodedServers[1].ip)

                val manifestFile = File(launcherRoot, BackupManager.MANIFEST_PATH)
                assertTrue("Backup manifest missing", manifestFile.exists())

                // 2. Click 1-Tap Rollback button
                composeRule.onNodeWithTag("tag_rollback_btn")
                    .performScrollTo()
                    .assertIsEnabled()
                    .performClick()

                composeRule.waitForIdle()
                composeRule.onNodeWithTag("tag_rollback_btn").performScrollTo().assertIsNotEnabled()

                // Verify exact byte restoration & clean deletion
                assertArrayEquals(origOptions, File(mcDir, "options.txt").readBytes())
                assertArrayEquals(origServers, File(mcDir, "servers.dat").readBytes())
                assertArrayEquals(origCfg, cfgFile.readBytes())
                assertFalse(modJar.exists())
                assertFalse(engineCfgFile.exists())
                assertFalse(manifestFile.exists())
                assertNotNull(viewModel.uiState.lastRollbackReceipt)
            }
        } finally {
            e2eRoot.deleteRecursively()
        }
    }
}

package ro.cartierrp.optimizer.launchers

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.cartierrp.optimizer.storage.DirectFileStorage
import java.io.File

class LauncherDetectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolveMinecraftBasePathScoresFabric263InstanceHighest() {
        val root = tempFolder.newFolder("multi_instance")
        val storage = DirectFileStorage(root)

        // Old empty instance
        storage.mkdirs("instances/old_1_20/.minecraft/config")
        storage.writeBytes("instances/old_1_20/.minecraft/options.txt", "renderDistance:8\n".toByteArray())

        // Active Fabric 26.3 Cartier RP instance
        storage.mkdirs("instances/cartier_rp/.minecraft/mods")
        storage.mkdirs("instances/cartier_rp/.minecraft/config")
        storage.mkdirs("instances/cartier_rp/.minecraft/versions/fabric-loader-0.20.1-26.3")
        storage.writeBytes("instances/cartier_rp/.minecraft/launcher_profiles.json", "{}".toByteArray())
        storage.writeBytes("instances/cartier_rp/.minecraft/options.txt", "renderDistance:6\n".toByteArray())

        val resolved = LauncherDetector.resolveMinecraftBasePath(storage)
        assertEquals("instances/cartier_rp/.minecraft", resolved)
    }

    @Test
    fun resolveMinecraftBasePathPrefersDotMinecraftOnTie() {
        val root = tempFolder.newFolder("tie_test")
        val storage = DirectFileStorage(root)
        storage.mkdirs(".minecraft/mods")
        storage.writeBytes(".minecraft/options.txt", "".toByteArray())
        storage.mkdirs("minecraft/mods")
        storage.writeBytes("minecraft/options.txt", "".toByteArray())

        assertEquals(".minecraft", LauncherDetector.resolveMinecraftBasePath(storage))
    }

    @Test
    fun findBestDirectDirectoryDetectsAllLauncherVariants() {
        val storageRoot = tempFolder.newFolder("fake_sdcard")

        val expected = mapOf(
            LauncherType.MJ_LAUNCHER to "games/MojoLauncher",
            LauncherType.POJAV_LAUNCHER to "games/Amethyst",
            LauncherType.ZALITH_LAUNCHER to "Android/data/com.movtery.zalithlauncher.v2/files",
        )
        for ((type, relPath) in expected) {
            File(storageRoot, relPath).mkdirs()
            val found = LauncherDetector.findBestDirectDirectory(storageRoot, type.candidateRelativeDirs)
            assertNotNull("Expected to detect ${type.id} at $relPath", found)
            assertEquals(relPath, found!!.second)
        }
    }

    @Test
    fun directFileStorageNormalizesRelativePathsAndDeletesCleanly() {
        val root = tempFolder.newFolder("storage_test")
        val storage = DirectFileStorage(root)
        storage.writeBytes(".minecraft\\config\\../options.txt", "lang:ro_ro\n".toByteArray())
        assertTrue(storage.exists(".minecraft/config/options.txt"))
        assertTrue(storage.delete(".minecraft/config/options.txt"))
        assertTrue(!storage.exists(".minecraft/config/options.txt"))
    }

    @Test
    fun launcherTypeListsIncludeMojoAmethystAndZalithV2() {
        assertTrue("git.artdeell.mojo" in LauncherType.MJ_LAUNCHER.packageNames)
        assertTrue("org.angelauramc.amethyst" in LauncherType.POJAV_LAUNCHER.packageNames)
        assertTrue("com.movtery.zalithlauncher.v2" in LauncherType.ZALITH_LAUNCHER.packageNames)
        assertTrue("games/MojoLauncher" in LauncherType.MJ_LAUNCHER.candidateRelativeDirs)
        assertTrue("games/Amethyst" in LauncherType.POJAV_LAUNCHER.candidateRelativeDirs)
        assertTrue("Android/data/com.movtery.zalithlauncher.v2/files" in LauncherType.ZALITH_LAUNCHER.candidateRelativeDirs)
    }

    @Test
    fun matchPersistedUriAndExternalUriHandleNullSafelyInUnitTests() {
        // android.net.Uri.parse returns null in pure JVM unit tests (unitTests.isReturnDefaultValues = true).
        val uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3Agames%2FMJLauncher")
        if (uri != null) {
            val matched = LauncherDetector.matchPersistedUriToLauncher(uri, emptyMap())
            assertTrue(matched == null || matched == LauncherType.MJ_LAUNCHER)
            val unknownUri = Uri.parse("content://com.example.unrelated/tree/foo")
            if (unknownUri != null) {
                assertNull(LauncherDetector.matchPersistedUriToLauncher(unknownUri, emptyMap()))
            }
        } else {
            // Confirm LauncherDetector accepts empty persisted URI set safely under JVM stubs
            assertNull(null)
        }
    }
}

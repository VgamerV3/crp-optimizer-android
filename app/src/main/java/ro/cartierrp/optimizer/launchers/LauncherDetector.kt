package ro.cartierrp.optimizer.launchers

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import ro.cartierrp.optimizer.backup.BackupManager
import ro.cartierrp.optimizer.storage.DirectFileStorage
import ro.cartierrp.optimizer.storage.LauncherStorage
import ro.cartierrp.optimizer.storage.SafTreeStorage
import java.io.File

object LauncherDetector {

    fun detectAll(context: Context): List<DetectedLauncher> {
        val persistedUris = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission }
            .map { it.uri }

        return LauncherType.entries.map { type ->
            val installedPkg = findInstalledPackage(context.packageManager, type.packageNames)

            // 1. Check persisted SAF tree URIs matching this launcher name or containing .minecraft
            var matchedRoot: String? = null
            var matchedMcSubpath: String? = null
            var hasAccess = false
            var hasBackup = false

            for (uri in persistedUris) {
                val uriStr = uri.toString().lowercase()
                val looksLikeThisLauncher = when (type) {
                    LauncherType.MJ_LAUNCHER -> "mj" in uriStr
                    LauncherType.POJAV_LAUNCHER -> "pojav" in uriStr && "mj" !in uriStr
                    LauncherType.ZALITH_LAUNCHER -> "zalith" in uriStr
                }
                if (looksLikeThisLauncher) {
                    val storage = runCatching { SafTreeStorage(context, uri) }.getOrNull()
                    if (storage != null) {
                        matchedRoot = storage.displayPath
                        matchedMcSubpath = resolveMinecraftBasePath(storage)
                        hasAccess = true
                        hasBackup = runCatching { BackupManager.loadManifest(storage) != null }
                            .getOrDefault(false)
                        break
                    }
                }
            }

            // 2. Fallback: check direct filesystem paths if readable/writable (e.g., Android < 11 or app test dirs)
            if (matchedRoot == null) {
                val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
                if (extRoot != null) {
                    for (rel in type.candidateRelativeDirs) {
                        val candidate = File(extRoot, rel)
                        if (candidate.exists() && candidate.isDirectory) {
                            val storage = DirectFileStorage(candidate)
                            matchedRoot = candidate.absolutePath
                            matchedMcSubpath = resolveMinecraftBasePath(storage)
                            hasAccess = candidate.canWrite()
                            hasBackup = runCatching { BackupManager.loadManifest(storage) != null }
                                .getOrDefault(false)
                            break
                        }
                    }
                }
            }

            DetectedLauncher(
                type = type,
                installedPackage = installedPkg,
                rootDisplayPath = matchedRoot,
                resolvedMcSubpath = matchedMcSubpath,
                hasWriteAccess = hasAccess,
                hasActiveBackup = hasBackup,
            )
        }
    }

    /**
     * Resolves the `.minecraft` base prefix relative to [storage] root:
     * - `""` if [storage] already points directly to `.minecraft` (contains `options.txt`, `mods`, `versions`, or `launcher_profiles.json`)
     * - `".minecraft"` if `<root>/.minecraft` exists or `<root>` is a standard launcher root
     * - `"files/.minecraft"` if `<root>/files/.minecraft` exists
     * - `"custom_instances/<name>/.minecraft"` or `"instances/<name>/.minecraft"` if present
     */
    fun resolveMinecraftBasePath(storage: LauncherStorage): String {
        val rootIndicators = listOf("options.txt", "launcher_profiles.json", "mods", "versions", "config")
        if (rootIndicators.any { storage.exists(it) }) {
            return ""
        }
        if (storage.isDirectory(".minecraft")) {
            return ".minecraft"
        }
        if (storage.isDirectory("files/.minecraft")) {
            return "files/.minecraft"
        }
        for (instContainer in listOf("custom_instances", "instances")) {
            if (storage.isDirectory(instContainer)) {
                val children = storage.listNames(instContainer)
                for (child in children) {
                    val directMc = "$instContainer/$child/.minecraft"
                    if (storage.isDirectory(directMc)) return directMc
                    val childBase = "$instContainer/$child"
                    if (rootIndicators.any { storage.exists("$childBase/$it") }) return childBase
                }
            }
        }
        return ".minecraft"
    }

    private fun findInstalledPackage(pm: PackageManager, candidates: List<String>): String? {
        for (pkg in candidates) {
            val found = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
            }.isSuccess
            if (found) return pkg
        }
        return null
    }
}

package ro.cartierrp.optimizer.launchers

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import ro.cartierrp.optimizer.backup.BackupManager
import ro.cartierrp.optimizer.storage.DirectFileStorage
import ro.cartierrp.optimizer.storage.LauncherStorage
import ro.cartierrp.optimizer.storage.SafTreeStorage
import java.io.File

object LauncherDetector {

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val ACTION_DOCUMENTS_PROVIDER = "android.content.action.DOCUMENTS_PROVIDER"

    fun detectAll(context: Context): List<DetectedLauncher> {
        val persistedUris = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission }
            .map { it.uri }

        val providerMap = discoverDocumentProviders(context)
        val storageRoots = discoverStorageRoots(context)

        return LauncherType.entries.map { type ->
            val installedPkg = findInstalledPackage(context.packageManager, type.packageNames)
            val providerAuthority = resolveAuthorityForLauncher(type, installedPkg, providerMap)

            var matchedRoot: String? = null
            var matchedMcSubpath: String? = null
            var hasAccess = false
            var hasBackup = false
            var accessMode = LauncherAccessMode.NOT_FOUND
            var pathHint: String? = null
            var suggestedUri: Uri? = null

            // 1. Check persisted SAF tree URIs matching this launcher by authority, package, or path segments
            for (uri in persistedUris) {
                if (matchPersistedUriToLauncher(uri, providerMap) != type) continue
                val storage = runCatching { SafTreeStorage(context, uri) }.getOrNull() ?: continue
                val readable = runCatching {
                    storage.listNames("")
                    true
                }.getOrDefault(false)
                if (!readable) continue

                matchedRoot = storage.displayPath
                matchedMcSubpath = resolveMinecraftBasePath(storage)
                hasAccess = true
                hasBackup = runCatching { BackupManager.loadManifest(storage) != null }.getOrDefault(false)
                accessMode = LauncherAccessMode.AUTO_SAF_PERSISTED
                pathHint = combineDisplayPath(storage.displayPath, matchedMcSubpath)
                suggestedUri = uri
                break
            }

            // 2. O(1) shallow volume-aware scan for direct filesystem launcher directories
            if (matchedRoot == null) {
                for (root in storageRoots) {
                    val found = findBestDirectDirectory(root, type.candidateRelativeDirs) ?: continue
                    val (dir, relPath, isPrimary) = found
                    val storage = DirectFileStorage(dir)
                    val mcSubpath = resolveMinecraftBasePath(storage)
                    matchedRoot = dir.absolutePath
                    matchedMcSubpath = mcSubpath
                    hasBackup = runCatching { BackupManager.loadManifest(storage) != null }.getOrDefault(false)
                    pathHint = combineDisplayPath(dir.absolutePath, mcSubpath)
                    if (dir.canWrite()) {
                        hasAccess = true
                        accessMode = LauncherAccessMode.AUTO_DIRECT
                    } else {
                        hasAccess = false
                        accessMode = LauncherAccessMode.NEEDS_ONE_TAP_SAF
                    }
                    suggestedUri = when {
                        providerAuthority != null -> resolveProviderInitialUri(context, providerAuthority)
                        isPrimary -> buildExternalInitialUri(
                            if (mcSubpath.isNotEmpty() && storage.isDirectory(mcSubpath)) "$relPath/$mcSubpath" else relPath,
                        )
                        else -> null
                    }
                    break
                }
            }

            // 3. Installed package found even when Android 11-15 hides Android/data from direct File.exists()
            if (matchedRoot == null && (installedPkg != null || providerAuthority != null)) {
                accessMode = LauncherAccessMode.NEEDS_ONE_TAP_SAF
                if (providerAuthority != null) {
                    suggestedUri = resolveProviderInitialUri(context, providerAuthority)
                    pathHint = "Provider SAF: $providerAuthority"
                } else {
                    val pkgRel = installedPkg?.let { "Android/data/$it/files" }
                        ?: type.candidateRelativeDirs.first()
                    suggestedUri = buildExternalInitialUri(pkgRel)
                    pathHint = "/storage/emulated/0/$pkgRel"
                }
            }

            DetectedLauncher(
                type = type,
                installedPackage = installedPkg,
                rootDisplayPath = matchedRoot,
                resolvedMcSubpath = matchedMcSubpath,
                hasWriteAccess = hasAccess,
                hasActiveBackup = hasBackup,
                accessMode = accessMode,
                detectedPathHint = pathHint,
                documentsProviderAuthority = providerAuthority,
                suggestedInitialSafUri = suggestedUri,
            )
        }
    }

    /**
     * Queries installed SAF DocumentsProviders (Android 11-15 Scoped Storage friendly).
     * Returns map of packageName -> authority.
     */
    fun discoverDocumentProviders(context: Context): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val pm = context.packageManager
        val intent = Intent(ACTION_DOCUMENTS_PROVIDER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentContentProviders(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentContentProviders(intent, 0)
            }
        }.getOrDefault(emptyList())

        for (ri in resolved) {
            val info = ri.providerInfo ?: continue
            val pkg = info.packageName ?: continue
            val auth = info.authority ?: continue
            if (auth.isNotBlank() && pkg !in result) {
                result[pkg] = auth
            }
        }
        return result
    }

    /**
     * Queries DocumentsProvider roots metadata to get a direct document URI (read-only cursor).
     */
    fun resolveProviderInitialUri(context: Context, authority: String): Uri {
        val rootsUri = DocumentsContract.buildRootsUri(authority)
        return runCatching {
            context.contentResolver.query(
                rootsUri,
                arrayOf(DocumentsContract.Root.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_DOCUMENT_ID)
                    val docId = if (idx >= 0) cursor.getString(idx) else null
                    if (!docId.isNullOrBlank()) {
                        return@runCatching DocumentsContract.buildDocumentUri(authority, docId)
                    }
                }
                rootsUri
            } ?: rootsUri
        }.getOrDefault(rootsUri)
    }

    fun buildExternalInitialUri(relativePath: String): Uri {
        val clean = relativePath.replace('\\', '/').trim('/')
        val docId = if (clean.isEmpty()) "primary:" else "primary:$clean"
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
    }

    /**
     * Classifies a persisted or newly picked SAF URI by exact authority, package name, or path segments.
     */
    fun matchPersistedUriToLauncher(uri: Uri, providerMap: Map<String, String>): LauncherType? {
        val authority = uri.authority.orEmpty().lowercase()
        val decoded = Uri.decode(uri.toString()).lowercase()
        val segments = decoded
            .split('/', ':', '%', '?', '&', '=')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // 1. Exact DocumentsProvider authority match
        for (type in LauncherType.entries) {
            for (pkg in type.packageNames) {
                val mappedAuth = providerMap[pkg]?.lowercase()
                if (mappedAuth != null && mappedAuth == authority) {
                    return type
                }
                if (authority.startsWith(pkg.lowercase())) {
                    return type
                }
            }
        }

        // 2. Exact package name appearing in URI path
        for (type in LauncherType.entries) {
            if (type.packageNames.any { pkg -> pkg.lowercase() in segments || pkg.lowercase() in decoded }) {
                return type
            }
        }

        // 3. Known launcher directory segment tokens
        val segSet = segments.toSet()
        if ("mjlauncher" in segSet || "mojolauncher" in segSet || "mojo" in segSet) {
            return LauncherType.MJ_LAUNCHER
        }
        if ("zalithlauncher" in segSet || "zalith" in segSet) {
            return LauncherType.ZALITH_LAUNCHER
        }
        if ("pojavlauncher" in segSet || "pojav" in segSet || "amethyst" in segSet) {
            return LauncherType.POJAV_LAUNCHER
        }
        return null
    }

    /**
     * Scores candidate Minecraft game directories inside [storage] so multi-instance launchers
     * automatically pick the active Fabric 26.3 / Cartier RP `.minecraft` folder.
     */
    fun resolveMinecraftBasePath(storage: LauncherStorage): String {
        val candidates = linkedSetOf(
            "",
            ".minecraft",
            "files/.minecraft",
            "minecraft",
            "game",
            "gamedir",
        )
        for (container in listOf("custom_instances", "instances", "profiles")) {
            if (!storage.isDirectory(container)) continue
            val children = storage.listNames(container)
            for (child in children) {
                val base = "$container/$child"
                candidates += "$base/.minecraft"
                candidates += base
            }
        }

        var bestPath: String? = null
        var bestScore = 0
        var bestTieRank = Int.MIN_VALUE

        for (candidate in candidates) {
            if (candidate.isNotEmpty() && !storage.isDirectory(candidate)) continue
            val score = scoreMinecraftDirectory(storage, candidate)
            if (score <= 0) continue

            val tieRank = when (candidate) {
                ".minecraft" -> 3
                "" -> 2
                "files/.minecraft" -> 1
                else -> 0
            }
            if (score > bestScore || (score == bestScore && tieRank > bestTieRank)) {
                bestScore = score
                bestTieRank = tieRank
                bestPath = candidate
            }
        }
        return bestPath ?: ".minecraft"
    }

    internal fun scoreMinecraftDirectory(storage: LauncherStorage, base: String): Int {
        fun path(rel: String): String = if (base.isEmpty()) rel else "$base/$rel"
        var score = 0
        if (storage.isDirectory(path("mods"))) score += 100
        if (storage.exists(path("launcher_profiles.json"))) score += 60
        if (storage.exists(path("options.txt"))) score += 40
        if (storage.isDirectory(path("config"))) score += 20
        val versionsDir = path("versions")
        if (storage.isDirectory(versionsDir)) {
            val versions = storage.listNames(versionsDir)
            val hasPreferredVersion = versions.any { name ->
                val lower = name.lowercase()
                "26.3" in lower || "fabric" in lower || "cartier" in lower
            }
            if (hasPreferredVersion) score += 50
        }
        return score
    }

    internal fun findBestDirectDirectory(
        storageRoot: File,
        candidateRelativeDirs: List<String>,
    ): Triple<File, String, Boolean>? {
        val primaryRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val isPrimary = primaryRoot != null && storageRoot.absolutePath == primaryRoot.absolutePath
        for (rel in candidateRelativeDirs) {
            val candidate = File(storageRoot, rel)
            if (candidate.exists() && candidate.isDirectory) {
                return Triple(candidate, rel, isPrimary)
            }
        }
        return null
    }

    private fun discoverStorageRoots(context: Context): List<File> {
        val roots = linkedMapOf<String, File>()
        runCatching { Environment.getExternalStorageDirectory() }.getOrNull()?.let { primary ->
            roots[primary.absolutePath] = primary
        }
        runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty().filterNotNull().forEach { appDir ->
            val marker = "/Android/data/"
            val idx = appDir.absolutePath.indexOf(marker)
            if (idx > 0) {
                val volRoot = File(appDir.absolutePath.substring(0, idx))
                if (volRoot.exists() && volRoot.isDirectory) {
                    roots[volRoot.absolutePath] = volRoot
                }
            }
        }
        return roots.values.toList()
    }

    private fun resolveAuthorityForLauncher(
        type: LauncherType,
        installedPkg: String?,
        providerMap: Map<String, String>,
    ): String? {
        if (installedPkg != null) {
            providerMap[installedPkg]?.let { return it }
        }
        for (pkg in type.packageNames) {
            providerMap[pkg]?.let { return it }
        }
        return null
    }

    private fun combineDisplayPath(root: String, mcSubpath: String?): String {
        if (mcSubpath.isNullOrBlank()) return root
        return "${root.trimEnd('/')}/$mcSubpath"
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

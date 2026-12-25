package ro.cartierrp.optimizer.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import ro.cartierrp.optimizer.backup.BackupManager
import ro.cartierrp.optimizer.backup.RollbackReceipt
import ro.cartierrp.optimizer.engine.EngineArtifactProvider
import ro.cartierrp.optimizer.hardware.HardwareProfile
import ro.cartierrp.optimizer.hardware.HardwareProfiler
import ro.cartierrp.optimizer.hardware.RendererBackend
import ro.cartierrp.optimizer.launchers.DetectedLauncher
import ro.cartierrp.optimizer.launchers.InjectionReceipt
import ro.cartierrp.optimizer.launchers.LauncherDetector
import ro.cartierrp.optimizer.launchers.LauncherInjector
import ro.cartierrp.optimizer.launchers.LauncherType
import ro.cartierrp.optimizer.storage.DirectFileStorage
import ro.cartierrp.optimizer.storage.LauncherStorage
import ro.cartierrp.optimizer.storage.SafTreeStorage
import java.io.File

enum class BannerTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

data class StatusBanner(
    val tone: BannerTone,
    val title: String,
    val message: String,
)

data class OptimizerUiState(
    val hardwareProfile: HardwareProfile? = null,
    val selectedRenderer: RendererBackend = RendererBackend.HOLY_GL4ES,
    val detectedLaunchers: List<DetectedLauncher> = emptyList(),
    val selectedLauncher: LauncherType = LauncherType.MJ_LAUNCHER,
    val activeStorageDisplay: String? = null,
    val hasActiveBackup: Boolean = false,
    val backupEntryCount: Int = 0,
    val isBusy: Boolean = false,
    val statusBanner: StatusBanner? = null,
    val lastReceipt: InjectionReceipt? = null,
    val lastRollbackReceipt: RollbackReceipt? = null,
)

class MainViewModel : ViewModel() {

    var uiState by mutableStateOf(OptimizerUiState())
        private set

    private var activeStorage: LauncherStorage? = null
    private val launcherStorages = mutableMapOf<LauncherType, LauncherStorage>()

    fun initialize(context: Context) {
        if (uiState.hardwareProfile != null) return
        refreshAll(context)
    }

    fun refreshAll(context: Context) {
        val hw = HardwareProfiler.probeDevice(context)
        val detected = LauncherDetector.detectAll(context)
        rebuildStorageMap(context, detected)

        val preferred = detected.firstOrNull { it.type == LauncherType.MJ_LAUNCHER && it.hasWriteAccess }
            ?: detected.firstOrNull { it.hasWriteAccess }
            ?: detected.firstOrNull { it.installedPackage != null }
            ?: detected.first()

        val storage = launcherStorages[preferred.type]
        activeStorage = storage
        val backupManifest = storage?.let {
            runCatching { BackupManager.loadManifest(it) }.getOrNull()
        }

        uiState = uiState.copy(
            hardwareProfile = hw,
            selectedRenderer = hw.recommendedRenderer,
            detectedLaunchers = detected,
            selectedLauncher = preferred.type,
            activeStorageDisplay = storage?.displayPath,
            hasActiveBackup = backupManifest != null,
            backupEntryCount = backupManifest?.records?.size ?: 0,
        )
    }

    fun selectLauncher(type: LauncherType) {
        val storage = launcherStorages[type]
        activeStorage = storage
        val backupManifest = storage?.let {
            runCatching { BackupManager.loadManifest(it) }.getOrNull()
        }
        uiState = uiState.copy(
            selectedLauncher = type,
            activeStorageDisplay = storage?.displayPath,
            hasActiveBackup = backupManifest != null,
            backupEntryCount = backupManifest?.records?.size ?: 0,
            statusBanner = null,
        )
    }

    fun selectRenderer(renderer: RendererBackend) {
        uiState = uiState.copy(selectedRenderer = renderer)
    }

    fun attachSafTreeUri(context: Context, uri: Uri) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }

            val storage = SafTreeStorage(context, uri)
            val currentType = uiState.selectedLauncher
            launcherStorages[currentType] = storage
            activeStorage = storage

            val manifest = runCatching { BackupManager.loadManifest(storage) }.getOrNull()
            uiState = uiState.copy(
                activeStorageDisplay = storage.displayPath,
                hasActiveBackup = manifest != null,
                backupEntryCount = manifest?.records?.size ?: 0,
                statusBanner = StatusBanner(
                    tone = BannerTone.INFO,
                    title = "Folder selectat prin SAF",
                    message = "${currentType.displayName}: ${storage.displayPath} (acces Scoped Storage activ).",
                ),
            )
        }.onFailure { ex ->
            uiState = uiState.copy(
                statusBanner = StatusBanner(
                    tone = BannerTone.ERROR,
                    title = "Eroare la selectarea folderului",
                    message = ex.message ?: "Nu s-a putut accesa folderul selectat.",
                ),
            )
        }
    }

    fun attachDirectDirectory(launcherType: LauncherType, directory: File) {
        val storage = DirectFileStorage(directory)
        launcherStorages[launcherType] = storage
        activeStorage = storage
        val manifest = runCatching { BackupManager.loadManifest(storage) }.getOrNull()
        uiState = uiState.copy(
            selectedLauncher = launcherType,
            activeStorageDisplay = storage.displayPath,
            hasActiveBackup = manifest != null,
            backupEntryCount = manifest?.records?.size ?: 0,
            statusBanner = StatusBanner(
                tone = BannerTone.INFO,
                title = "Folder pregatit",
                message = "${launcherType.displayName}: ${directory.absolutePath}",
            ),
        )
    }

    fun runOptimizeAndInject(
        context: Context,
        customEngineJarBytes: ByteArray? = null,
    ) {
        val profile = uiState.hardwareProfile ?: HardwareProfiler.probeDevice(context)
        val storage = activeStorage
        if (storage == null) {
            uiState = uiState.copy(
                statusBanner = StatusBanner(
                    tone = BannerTone.WARNING,
                    title = "Selecteaza folderul launcher-ului",
                    message = "Apasa pe 'Selecteaza folderul (SAF)' si alege folderul ${uiState.selectedLauncher.displayName} (ex. Android/data/.../files sau .minecraft).",
                ),
            )
            return
        }

        uiState = uiState.copy(isBusy = true, statusBanner = null)
        runCatching {
            val (jarBytes, _) = EngineArtifactProvider.loadVerifiedEngineJar(
                context = context,
                customOverrideBytes = customEngineJarBytes,
            )
            val expectedSha = if (customEngineJarBytes == null) {
                EngineArtifactProvider.PINNED_SHA256.takeIf { it.isNotBlank() }
            } else {
                null
            }
            LauncherInjector.injectAndOptimize(
                storage = storage,
                launcherType = uiState.selectedLauncher,
                profile = profile,
                renderer = uiState.selectedRenderer,
                engineJarBytes = jarBytes,
                expectedSha256 = expectedSha,
            )
        }.onSuccess { receipt ->
            val manifest = runCatching { BackupManager.loadManifest(storage) }.getOrNull()
            uiState = uiState.copy(
                isBusy = false,
                hasActiveBackup = manifest != null,
                backupEntryCount = manifest?.records?.size ?: receipt.backupEntryCount,
                lastReceipt = receipt,
                lastRollbackReceipt = null,
                statusBanner = StatusBanner(
                    tone = BannerTone.SUCCESS,
                    title = "Optimizare si injectare completa",
                    message = "CRP Optimizer Engine (${receipt.engineInspection.modVersion}) + profil mobil 4096x4096 / 1 worker + ${receipt.renderer.displayName} + -Xmx${receipt.xmxMb}M aplicate in ${receipt.launcherType.displayName} (${receipt.writtenFiles.size} fisiere, backup SHA-256 salvat).",
                ),
            )
        }.onFailure { ex ->
            uiState = uiState.copy(
                isBusy = false,
                statusBanner = StatusBanner(
                    tone = BannerTone.ERROR,
                    title = "Injectarea a esuat",
                    message = ex.message ?: "Eroare necunoscuta la scrierea fisierelor.",
                ),
            )
        }
    }

    fun runFullRollback() {
        val storage = activeStorage
        if (storage == null) {
            uiState = uiState.copy(
                statusBanner = StatusBanner(
                    tone = BannerTone.WARNING,
                    title = "Niciun folder activ",
                    message = "Selecteaza folderul launcher-ului pentru a rula restaurarea.",
                ),
            )
            return
        }

        uiState = uiState.copy(isBusy = true, statusBanner = null)
        runCatching {
            LauncherInjector.rollback(storage)
        }.onSuccess { receipt ->
            uiState = uiState.copy(
                isBusy = false,
                hasActiveBackup = false,
                backupEntryCount = 0,
                lastReceipt = null,
                lastRollbackReceipt = receipt,
                statusBanner = StatusBanner(
                    tone = BannerTone.SUCCESS,
                    title = "Restaurare completa verificata",
                    message = "Restaurate ${receipt.restoredFiles} fisiere originale (${receipt.verifiedChecksums} checksum-uri SHA-256 verificate) si sterse ${receipt.deletedNewFiles} fisiere adaugate.",
                ),
            )
        }.onFailure { ex ->
            uiState = uiState.copy(
                isBusy = false,
                statusBanner = StatusBanner(
                    tone = BannerTone.ERROR,
                    title = "Eroare la restaurare",
                    message = ex.message ?: "Verificarea SHA-256 sau stergerea a esuat.",
                ),
            )
        }
    }

    private fun rebuildStorageMap(context: Context, detected: List<DetectedLauncher>) {
        val persistedUris = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission }
            .map { it.uri }

        for (item in detected) {
            var resolved: LauncherStorage? = null
            for (uri in persistedUris) {
                val uriStr = uri.toString().lowercase()
                val matches = when (item.type) {
                    LauncherType.MJ_LAUNCHER -> "mj" in uriStr
                    LauncherType.POJAV_LAUNCHER -> "pojav" in uriStr && "mj" !in uriStr
                    LauncherType.ZALITH_LAUNCHER -> "zalith" in uriStr
                }
                if (matches) {
                    resolved = runCatching { SafTreeStorage(context, uri) }.getOrNull()
                    if (resolved != null) break
                }
            }
            if (resolved == null && item.hasWriteAccess && item.rootDisplayPath != null) {
                val dir = File(item.rootDisplayPath)
                if (dir.exists() && dir.canWrite()) {
                    resolved = DirectFileStorage(dir)
                }
            }
            if (resolved == null) {
                val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
                if (extRoot != null) {
                    for (rel in item.type.candidateRelativeDirs) {
                        val f = File(extRoot, rel)
                        if (f.exists() && f.isDirectory && f.canWrite()) {
                            resolved = DirectFileStorage(f)
                            break
                        }
                    }
                }
            }
            if (resolved != null) {
                launcherStorages[item.type] = resolved
            }
        }
    }
}

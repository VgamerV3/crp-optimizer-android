package ro.cartierrp.optimizer.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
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
import ro.cartierrp.optimizer.updater.AppUpdater
import ro.cartierrp.optimizer.updater.UpdateCheckResult
import ro.cartierrp.optimizer.updater.UpdateDownloadResult
import ro.cartierrp.optimizer.updater.UpdateInfo
import java.io.File
import java.util.concurrent.Executors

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
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Int? = null,
    val availableUpdate: UpdateInfo? = null,
    val stagedUpdateApk: File? = null,
)

class MainViewModel : ViewModel() {

    var uiState by mutableStateOf(OptimizerUiState())
        private set

    private var activeStorage: LauncherStorage? = null
    private val launcherStorages = mutableMapOf<LauncherType, LauncherStorage>()
    private val updateExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCleared() {
        updateExecutor.shutdownNow()
        super.onCleared()
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (uiState.isCheckingUpdate || uiState.isDownloadingUpdate) return
        uiState = uiState.copy(isCheckingUpdate = true)
        updateExecutor.execute {
            val result = AppUpdater.checkForUpdates()
            mainHandler.post {
                when (result) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        val existingStaged = uiState.stagedUpdateApk
                            ?.takeIf { it.isFile && uiState.availableUpdate?.latestVersion == result.info.latestVersion }
                        uiState = uiState.copy(
                            isCheckingUpdate = false,
                            availableUpdate = result.info,
                            stagedUpdateApk = existingStaged,
                            statusBanner = StatusBanner(
                                tone = BannerTone.INFO,
                                title = "Actualizare disponibila: ${result.info.latestVersion}",
                                message = "Apasa butonul Actualizeaza ${result.info.latestVersion} din antet pentru descarcare si verificare SHA-256.",
                            ),
                        )
                    }
                    is UpdateCheckResult.UpToDate -> {
                        uiState = uiState.copy(
                            isCheckingUpdate = false,
                            availableUpdate = null,
                            stagedUpdateApk = null,
                            statusBanner = if (manual) {
                                StatusBanner(
                                    tone = BannerTone.SUCCESS,
                                    title = "Aplicatia este la zi",
                                    message = "Folosesti deja cea mai recenta versiune (v${result.currentVersion}).",
                                )
                            } else {
                                uiState.statusBanner
                            },
                        )
                    }
                    is UpdateCheckResult.Error -> {
                        uiState = uiState.copy(
                            isCheckingUpdate = false,
                            statusBanner = if (manual) {
                                StatusBanner(
                                    tone = BannerTone.WARNING,
                                    title = "Verificarea actualizarii a esuat",
                                    message = result.message,
                                )
                            } else {
                                uiState.statusBanner
                            },
                        )
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context, onReadyToInstall: (File) -> Unit) {
        val info = uiState.availableUpdate ?: return
        if (uiState.isDownloadingUpdate || uiState.isCheckingUpdate) return

        val alreadyStaged = uiState.stagedUpdateApk
        if (alreadyStaged != null && alreadyStaged.isFile) {
            onReadyToInstall(alreadyStaged)
            return
        }

        val appContext = context.applicationContext
        uiState = uiState.copy(
            isDownloadingUpdate = true,
            updateDownloadProgress = 0,
            statusBanner = StatusBanner(
                tone = BannerTone.INFO,
                title = "Se descarca actualizarea ${info.latestVersion}",
                message = "Pachetul APK se descarca prin HTTPS si va fi verificat SHA-256 inainte de instalare.",
            ),
        )

        updateExecutor.execute {
            val result = AppUpdater.downloadAndVerifyUpdate(
                context = appContext,
                info = info,
                onProgress = { pct ->
                    mainHandler.post {
                        if (uiState.isDownloadingUpdate) {
                            uiState = uiState.copy(updateDownloadProgress = pct)
                        }
                    }
                },
            )
            mainHandler.post {
                when (result) {
                    is UpdateDownloadResult.Ready -> {
                        uiState = uiState.copy(
                            isDownloadingUpdate = false,
                            updateDownloadProgress = null,
                            stagedUpdateApk = result.apkFile,
                            statusBanner = StatusBanner(
                                tone = BannerTone.SUCCESS,
                                title = "Actualizare verificata SHA-256",
                                message = "Versiunea ${result.version} este pregatita pentru instalare.",
                            ),
                        )
                        onReadyToInstall(result.apkFile)
                    }
                    is UpdateDownloadResult.Error -> {
                        uiState = uiState.copy(
                            isDownloadingUpdate = false,
                            updateDownloadProgress = null,
                            statusBanner = StatusBanner(
                                tone = BannerTone.ERROR,
                                title = "Actualizarea a esuat",
                                message = result.message,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun notifyInstallPermissionNeeded() {
        uiState = uiState.copy(
            statusBanner = StatusBanner(
                tone = BannerTone.WARNING,
                title = "Permisiune necesara pentru instalare",
                message = "Activeaza 'Permite din aceasta sursa' in setarile Android, apoi revino in aplicatie pentru a instala actualizarea.",
            ),
        )
    }

    fun notifyInstallLaunchError(message: String) {
        uiState = uiState.copy(
            statusBanner = StatusBanner(
                tone = BannerTone.ERROR,
                title = "Eroare la lansarea installer-ului",
                message = message,
            ),
        )
    }

    fun initialize(context: Context) {
        if (uiState.hardwareProfile != null) return
        refreshAll(context)
    }

    fun refreshAll(context: Context) {
        val hw = HardwareProfiler.probeDevice(context)
        val detected = LauncherDetector.detectAll(context)
        rebuildStorageMap(context, detected)

        val preferred = detected
            .sortedBy { launcherPriorityRank(it) }
            .first()

        val storage = launcherStorages[preferred.type]
        activeStorage = storage
        val backupManifest = storage?.let {
            runCatching { BackupManager.loadManifest(it) }.getOrNull()
        }

        val autoBanner = when {
            preferred.hasWriteAccess && !preferred.detectedPathHint.isNullOrBlank() -> StatusBanner(
                tone = BannerTone.INFO,
                title = "${preferred.type.displayName} detectat automat",
                message = "Calea gasita: ${preferred.detectedPathHint}. Poti apasa direct Optimizeaza si Injecteaza.",
            )
            preferred.suggestedInitialSafUri != null && !preferred.detectedPathHint.isNullOrBlank() -> StatusBanner(
                tone = BannerTone.INFO,
                title = "${preferred.type.displayName} detectat (1 tap SAF)",
                message = "Folder tinta pre-selectat: ${preferred.detectedPathHint}. Apasa butonul SAF pentru confirmare rapida.",
            )
            else -> uiState.statusBanner
        }

        uiState = uiState.copy(
            hardwareProfile = hw,
            selectedRenderer = hw.recommendedRenderer,
            detectedLaunchers = detected,
            selectedLauncher = preferred.type,
            activeStorageDisplay = formatActiveStorage(storage, preferred.resolvedMcSubpath),
            hasActiveBackup = backupManifest != null,
            backupEntryCount = backupManifest?.records?.size ?: 0,
            statusBanner = autoBanner,
        )
    }

    fun suggestedInitialSafUriForSelected(): Uri? =
        uiState.detectedLaunchers.firstOrNull { it.type == uiState.selectedLauncher }?.suggestedInitialSafUri

    fun selectLauncher(type: LauncherType) {
        val storage = launcherStorages[type]
        activeStorage = storage
        val detected = uiState.detectedLaunchers.firstOrNull { it.type == type }
        val backupManifest = storage?.let {
            runCatching { BackupManager.loadManifest(it) }.getOrNull()
        }
        uiState = uiState.copy(
            selectedLauncher = type,
            activeStorageDisplay = formatActiveStorage(storage, detected?.resolvedMcSubpath),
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

            val providerMap = LauncherDetector.discoverDocumentProviders(context)
            val classifiedType = LauncherDetector.matchPersistedUriToLauncher(uri, providerMap)
                ?: uiState.selectedLauncher

            val storage = SafTreeStorage(context, uri)
            val mcSubpath = LauncherDetector.resolveMinecraftBasePath(storage)
            launcherStorages[classifiedType] = storage
            activeStorage = storage

            val updatedDetected = LauncherDetector.detectAll(context).map { item ->
                if (item.type == classifiedType) {
                    item.copy(
                        rootDisplayPath = storage.displayPath,
                        resolvedMcSubpath = mcSubpath,
                        hasWriteAccess = true,
                        accessMode = ro.cartierrp.optimizer.launchers.LauncherAccessMode.AUTO_SAF_PERSISTED,
                        detectedPathHint = combinePath(storage.displayPath, mcSubpath),
                        suggestedInitialSafUri = uri,
                    )
                } else {
                    item
                }
            }

            val manifest = runCatching { BackupManager.loadManifest(storage) }.getOrNull()
            val displayPath = formatActiveStorage(storage, mcSubpath)
            uiState = uiState.copy(
                detectedLaunchers = updatedDetected,
                selectedLauncher = classifiedType,
                activeStorageDisplay = displayPath,
                hasActiveBackup = manifest != null,
                backupEntryCount = manifest?.records?.size ?: 0,
                statusBanner = StatusBanner(
                    tone = BannerTone.INFO,
                    title = "Folder selectat si detectat automat",
                    message = "${classifiedType.displayName}: ${displayPath ?: storage.displayPath} (acces Scoped Storage activ).",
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

    private fun launcherPriorityRank(item: DetectedLauncher): Int {
        val typeOrder = when (item.type) {
            LauncherType.MJ_LAUNCHER -> 0
            LauncherType.POJAV_LAUNCHER -> 1
            LauncherType.ZALITH_LAUNCHER -> 2
        }
        val modeOrder = when {
            item.hasWriteAccess -> 0
            item.suggestedInitialSafUri != null || item.installedPackage != null -> 10
            else -> 20
        }
        return modeOrder + typeOrder
    }

    private fun combinePath(root: String, mcSubpath: String?): String =
        if (mcSubpath.isNullOrBlank()) root else "${root.trimEnd('/')}/$mcSubpath"

    private fun formatActiveStorage(storage: LauncherStorage?, mcSubpath: String?): String? {
        if (storage == null) return null
        return combinePath(storage.displayPath, mcSubpath)
    }

    private fun rebuildStorageMap(context: Context, detected: List<DetectedLauncher>) {
        val persistedUris = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission }
            .map { it.uri }
        val providerMap = LauncherDetector.discoverDocumentProviders(context)

        for (item in detected) {
            var resolved: LauncherStorage? = null
            for (uri in persistedUris) {
                if (LauncherDetector.matchPersistedUriToLauncher(uri, providerMap) == item.type) {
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

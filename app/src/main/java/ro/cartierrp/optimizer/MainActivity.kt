package ro.cartierrp.optimizer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ro.cartierrp.optimizer.launchers.LauncherType
import ro.cartierrp.optimizer.ui.MainViewModel
import ro.cartierrp.optimizer.ui.OptimizerScreen
import ro.cartierrp.optimizer.ui.theme.CartierOptimizerTheme
import ro.cartierrp.optimizer.updater.AppUpdater
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val targetDirExtra = intent?.getStringExtra(EXTRA_LAUNCHER_DIR)
        val targetTypeExtra = intent?.getStringExtra(EXTRA_LAUNCHER_TYPE)

        setContent {
            CartierOptimizerTheme {
                var pendingInstallApk by remember { mutableStateOf<File?>(null) }

                val safLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree(),
                ) { uri ->
                    if (uri != null) {
                        viewModel.attachSafTreeUri(this, uri)
                    }
                }

                val unknownSourcesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult(),
                ) {
                    val apk = pendingInstallApk
                    if (apk != null && apk.isFile && packageManager.canRequestPackageInstalls()) {
                        pendingInstallApk = null
                        runCatching {
                            startActivity(AppUpdater.buildInstallIntent(this@MainActivity, apk))
                        }.onFailure { ex ->
                            viewModel.notifyInstallLaunchError(
                                ex.message ?: "Nu s-a putut deschide installer-ul APK.",
                            )
                        }
                    }
                }

                fun launchApkInstall(apkFile: File) {
                    if (!packageManager.canRequestPackageInstalls()) {
                        pendingInstallApk = apkFile
                        viewModel.notifyInstallPermissionNeeded()
                        val settingsIntent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName"),
                        )
                        runCatching {
                            unknownSourcesLauncher.launch(settingsIntent)
                        }.onFailure { ex ->
                            viewModel.notifyInstallLaunchError(
                                ex.message ?: "Nu s-au putut deschide setarile pentru surse necunoscute.",
                            )
                        }
                        return
                    }
                    runCatching {
                        startActivity(AppUpdater.buildInstallIntent(this@MainActivity, apkFile))
                    }.onFailure { ex ->
                        viewModel.notifyInstallLaunchError(
                            ex.message ?: "Nu s-a putut deschide installer-ul APK.",
                        )
                    }
                }

                LaunchedEffect(Unit) {
                    viewModel.initialize(this@MainActivity)
                    if (!targetDirExtra.isNullOrBlank()) {
                        val dir = File(targetDirExtra)
                        if (dir.exists() && dir.isDirectory) {
                            val type = LauncherType.entries.firstOrNull { it.id == targetTypeExtra }
                                ?: LauncherType.MJ_LAUNCHER
                            viewModel.attachDirectDirectory(type, dir)
                        }
                    }
                    viewModel.checkForUpdates(manual = false)
                }

                OptimizerScreen(
                    state = viewModel.uiState,
                    onSelectLauncher = viewModel::selectLauncher,
                    onSelectRenderer = viewModel::selectRenderer,
                    onPickSafFolder = { safLauncher.launch(viewModel.suggestedInitialSafUriForSelected()) },
                    onRefreshHardware = { viewModel.refreshAll(this@MainActivity) },
                    onInject = { viewModel.runOptimizeAndInject(this@MainActivity) },
                    onRollback = viewModel::runFullRollback,
                    onCheckUpdates = { viewModel.checkForUpdates(manual = true) },
                    onInstallUpdate = {
                        viewModel.downloadAndInstallUpdate(this@MainActivity) { apkFile ->
                            launchApkInstall(apkFile)
                        }
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_LAUNCHER_DIR = "ro.cartierrp.optimizer.EXTRA_LAUNCHER_DIR"
        const val EXTRA_LAUNCHER_TYPE = "ro.cartierrp.optimizer.EXTRA_LAUNCHER_TYPE"
    }
}

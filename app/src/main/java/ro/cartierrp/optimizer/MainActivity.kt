package ro.cartierrp.optimizer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import ro.cartierrp.optimizer.launchers.LauncherType
import ro.cartierrp.optimizer.ui.MainViewModel
import ro.cartierrp.optimizer.ui.OptimizerScreen
import ro.cartierrp.optimizer.ui.theme.CartierOptimizerTheme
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
                val safLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree(),
                ) { uri ->
                    if (uri != null) {
                        viewModel.attachSafTreeUri(this, uri)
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
                }

                OptimizerScreen(
                    state = viewModel.uiState,
                    onSelectLauncher = viewModel::selectLauncher,
                    onSelectRenderer = viewModel::selectRenderer,
                    onPickSafFolder = { safLauncher.launch(viewModel.suggestedInitialSafUriForSelected()) },
                    onRefreshHardware = { viewModel.refreshAll(this@MainActivity) },
                    onInject = { viewModel.runOptimizeAndInject(this@MainActivity) },
                    onRollback = viewModel::runFullRollback,
                )
            }
        }
    }

    companion object {
        const val EXTRA_LAUNCHER_DIR = "ro.cartierrp.optimizer.EXTRA_LAUNCHER_DIR"
        const val EXTRA_LAUNCHER_TYPE = "ro.cartierrp.optimizer.EXTRA_LAUNCHER_TYPE"
    }
}

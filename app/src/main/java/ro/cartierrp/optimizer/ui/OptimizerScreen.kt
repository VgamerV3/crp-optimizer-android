package ro.cartierrp.optimizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ro.cartierrp.optimizer.BuildConfig
import ro.cartierrp.optimizer.R
import ro.cartierrp.optimizer.engine.EngineArtifactProvider
import ro.cartierrp.optimizer.hardware.HardwareProfile
import ro.cartierrp.optimizer.hardware.RendererBackend
import ro.cartierrp.optimizer.launchers.DetectedLauncher
import ro.cartierrp.optimizer.launchers.LauncherAccessMode
import ro.cartierrp.optimizer.launchers.LauncherType
import ro.cartierrp.optimizer.launchers.ServersDatCodec
import ro.cartierrp.optimizer.ui.theme.CartierColors

val MJ_LAUNCHER_GUIDE_STEPS = listOf(
    "1. Instaleaza MJ Launcher si porneste o data profilul Fabric 26.3 (loader 0.20.1), apoi inchide jocul.",
    "2. Deschide Cartier RP Optimizer: folderul launcher-ului este detectat automat (confirma printr-un tap daca Android cere acces SAF).",
    "3. Apasa Optimizeaza si Injecteaza, apoi porneste MJ Launcher si conecteaza-te pe play.cartier-rp.com.",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptimizerScreen(
    state: OptimizerUiState,
    onSelectLauncher: (LauncherType) -> Unit,
    onSelectRenderer: (RendererBackend) -> Unit,
    onPickSafFolder: () -> Unit,
    onRefreshHardware: () -> Unit,
    onInject: () -> Unit,
    onRollback: () -> Unit,
    onCheckUpdates: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
) {
    val scroll = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(CartierColors.Ground, CartierColors.Void),
                ),
            )
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HeaderSection(
                state = state,
                onRefreshHardware = onRefreshHardware,
                onCheckUpdates = onCheckUpdates,
                onInstallUpdate = onInstallUpdate,
            )

            state.statusBanner?.let { banner ->
                StatusBannerCard(banner = banner)
            }

            state.hardwareProfile?.let { hw ->
                HardwareProfilerCard(
                    profile = hw,
                    selectedRenderer = state.selectedRenderer,
                    onSelectRenderer = onSelectRenderer,
                )
            }

            LauncherSelectorCard(
                launchers = state.detectedLaunchers,
                selectedLauncher = state.selectedLauncher,
                activeStorageDisplay = state.activeStorageDisplay,
                onSelectLauncher = onSelectLauncher,
                onPickSafFolder = onPickSafFolder,
            )

            InjectionProfileCard(
                state = state,
                onInject = onInject,
                onRollback = onRollback,
            )

            MjLauncherGuideCard()

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HeaderSection(
    state: OptimizerUiState,
    onRefreshHardware: () -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tag_header"),
        color = CartierColors.Panel,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.5.dp, CartierColors.Violet),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.brand_icon),
                    contentDescription = "Cartier RP",
                    modifier = Modifier.size(44.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CARTIER RP OPTIMIZER",
                        style = MaterialTheme.typography.headlineSmall,
                        color = CartierColors.GoldBright,
                    )
                    Text(
                        text = "Android v${BuildConfig.VERSION_NAME} | Fabric ${EngineArtifactProvider.MC_VERSION} | Zero Root",
                        style = MaterialTheme.typography.bodySmall,
                        color = CartierColors.Ink2,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onRefreshHardware,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, CartierColors.LineStrong),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = "Rescaneaza",
                        style = MaterialTheme.typography.labelSmall,
                        color = CartierColors.Cyan,
                    )
                }

                when {
                    state.isDownloadingUpdate -> {
                        Button(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier
                                .weight(1.35f)
                                .testTag("tag_update_btn"),
                            colors = ButtonDefaults.buttonColors(
                                disabledContainerColor = CartierColors.VioletDeep,
                                disabledContentColor = CartierColors.GoldBright,
                            ),
                            border = BorderStroke(1.dp, CartierColors.Gold),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = CartierColors.GoldBright,
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Descarca ${state.updateDownloadProgress ?: 0}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = CartierColors.GoldBright,
                            )
                        }
                    }
                    state.availableUpdate != null -> {
                        val label = if (state.stagedUpdateApk != null) {
                            "Instaleaza ${state.availableUpdate.latestVersion}"
                        } else {
                            "Actualizeaza ${state.availableUpdate.latestVersion}"
                        }
                        Button(
                            onClick = onInstallUpdate,
                            modifier = Modifier
                                .weight(1.35f)
                                .testTag("tag_update_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CartierColors.VioletDeep,
                                contentColor = CartierColors.GoldBright,
                            ),
                            border = BorderStroke(1.5.dp, CartierColors.Gold),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = CartierColors.GoldBright,
                            )
                        }
                    }
                    state.isCheckingUpdate -> {
                        OutlinedButton(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier
                                .weight(1.35f)
                                .testTag("tag_update_btn"),
                            border = BorderStroke(1.dp, CartierColors.LineStrong),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = CartierColors.Cyan,
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Se verifica...",
                                style = MaterialTheme.typography.labelSmall,
                                color = CartierColors.Ink2,
                            )
                        }
                    }
                    else -> {
                        OutlinedButton(
                            onClick = onCheckUpdates,
                            modifier = Modifier
                                .weight(1.35f)
                                .testTag("tag_update_btn"),
                            border = BorderStroke(1.dp, CartierColors.Violet),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = "Verifica actualizari",
                                style = MaterialTheme.typography.labelSmall,
                                color = CartierColors.GoldBright,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBannerCard(banner: StatusBanner) {
    val (bg, border, fg) = when (banner.tone) {
        BannerTone.SUCCESS -> Triple(CartierColors.SuccessBg, CartierColors.Success, CartierColors.Success)
        BannerTone.WARNING -> Triple(CartierColors.WarningBg, CartierColors.Warning, CartierColors.Warning)
        BannerTone.ERROR -> Triple(CartierColors.DangerBg, CartierColors.Danger, CartierColors.Danger)
        BannerTone.INFO -> Triple(CartierColors.Panel2, CartierColors.Cyan, CartierColors.Cyan)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tag_status_banner"),
        color = bg,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.5.dp, border),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = banner.title,
                style = MaterialTheme.typography.titleMedium,
                color = fg,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = banner.message,
                style = MaterialTheme.typography.bodyMedium,
                color = CartierColors.Ink,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareProfilerCard(
    profile: HardwareProfile,
    selectedRenderer: RendererBackend,
    onSelectRenderer: (RendererBackend) -> Unit,
) {
    ObsidianCard(
        title = "PROFIL HARDWARE TELEFON",
        badge = profile.gpuFamily.displayName,
        modifier = Modifier.testTag("tag_hw_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatTile(
                label = "GPU / Vulkan",
                value = "${profile.gpuFamily.displayName}\n${profile.vulkanLabel}",
                accent = CartierColors.Cyan,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tag_gpu_value"),
            )
            StatTile(
                label = "RAM & Limita LMK",
                value = "${profile.totalRamMb} MB\n-Xmx${profile.recommendedXmxMb}M",
                accent = CartierColors.GoldBright,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tag_ram_value"),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "SoC: ${profile.socName} (${profile.cpuAbi}, ${profile.cpuCores} nuclee) | GL: ${profile.gpuRenderer}",
            style = MaterialTheme.typography.bodySmall,
            color = CartierColors.Ink3,
        )

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Renderer recomandat automat: ${profile.recommendedRenderer.displayName}",
            style = MaterialTheme.typography.titleSmall,
            color = CartierColors.GoldBright,
            modifier = Modifier.testTag("tag_renderer_badge"),
        )
        Text(
            text = profile.recommendationReasonRo,
            style = MaterialTheme.typography.bodySmall,
            color = CartierColors.Ink2,
        )

        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RendererBackend.entries.forEach { renderer ->
                val isSelected = renderer == selectedRenderer
                val isAuto = renderer == profile.recommendedRenderer
                SelectableChip(
                    label = if (isAuto) "${renderer.displayName} (Auto)" else renderer.displayName,
                    selected = isSelected,
                    onClick = { onSelectRenderer(renderer) },
                    modifier = Modifier.testTag("tag_renderer_${renderer.engineBackend}"),
                )
            }
        }
    }
}

@Composable
private fun LauncherSelectorCard(
    launchers: List<DetectedLauncher>,
    selectedLauncher: LauncherType,
    activeStorageDisplay: String?,
    onSelectLauncher: (LauncherType) -> Unit,
    onPickSafFolder: () -> Unit,
) {
    ObsidianCard(
        title = "INTEGRARE LAUNCHER (SCOPED STORAGE)",
        badge = selectedLauncher.displayName,
    ) {
        val items = if (launchers.isNotEmpty()) {
            launchers
        } else {
            LauncherType.entries.map {
                DetectedLauncher(it, null, null, null, false, false)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                val selected = item.type == selectedLauncher
                val borderCol = if (selected) CartierColors.Gold else CartierColors.Line
                val bgCol = if (selected) CartierColors.Panel3 else CartierColors.Ground2

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bgCol, RoundedCornerShape(4.dp))
                        .border(1.5.dp, borderCol, RoundedCornerShape(4.dp))
                        .clickable { onSelectLauncher(item.type) }
                        .padding(10.dp)
                        .testTag("tag_launcher_${item.type.id}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = item.type.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (selected) CartierColors.GoldBright else CartierColors.Ink,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            if (item.type == LauncherType.MJ_LAUNCHER) {
                                PillTag(
                                    text = "PRINCIPAL",
                                    bg = CartierColors.GoldBg,
                                    border = CartierColors.Gold,
                                    fg = CartierColors.GoldBright,
                                )
                            }
                        }
                        Text(
                            text = when {
                                item.accessMode == LauncherAccessMode.AUTO_SAF_PERSISTED || item.accessMode == LauncherAccessMode.AUTO_DIRECT ->
                                    "AUTO-DETECTAT${item.installedPackage?.let { " ($it)" } ?: ""} | ${item.detectedPathHint ?: item.rootDisplayPath ?: "Acces pregatit"}"
                                item.accessMode == LauncherAccessMode.NEEDS_ONE_TAP_SAF ->
                                    "DETECTAT - 1 TAP SAF${item.installedPackage?.let { " ($it)" } ?: ""} | ${item.detectedPathHint ?: "Folder pre-selectat"}"
                                else ->
                                    "${item.type.priorityLabelRo} | Alege folderul"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = CartierColors.Ink2,
                        )
                    }

                    Text(
                        text = when {
                            item.hasWriteAccess -> "AUTO"
                            item.accessMode == LauncherAccessMode.NEEDS_ONE_TAP_SAF -> "1 TAP"
                            selected -> "ACTIV"
                            else -> "Alege"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = when {
                            item.hasWriteAccess -> CartierColors.Success
                            item.accessMode == LauncherAccessMode.NEEDS_ONE_TAP_SAF -> CartierColors.Cyan
                            selected -> CartierColors.GoldBright
                            else -> CartierColors.Violet2
                        },
                    )
                }
            }
        }

        val selectedDetected = items.firstOrNull { it.type == selectedLauncher }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Folder tinta: ${activeStorageDisplay ?: selectedDetected?.detectedPathHint ?: "Neselectat (foloseste butonul de mai jos)"}",
            style = MaterialTheme.typography.bodySmall,
            color = if (activeStorageDisplay != null) CartierColors.Success else CartierColors.Warning,
        )

        Spacer(modifier = Modifier.height(10.dp))
        val safBtnLabel = when {
            selectedDetected?.hasWriteAccess == true ->
                "Schimba folderul ${selectedLauncher.displayName} (optional)"
            selectedDetected?.suggestedInitialSafUri != null ->
                "Deschide direct folderul detectat (${selectedLauncher.displayName})"
            else ->
                "Selecteaza folderul ${selectedLauncher.displayName} (SAF)"
        }
        OutlinedButton(
            onClick = onPickSafFolder,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tag_saf_picker_btn"),
            border = BorderStroke(1.dp, CartierColors.Violet),
            shape = RoundedCornerShape(4.dp),
        ) {
            Text(
                text = safBtnLabel,
                style = MaterialTheme.typography.labelLarge,
                color = CartierColors.Ink,
            )
        }
    }
}

@Composable
private fun InjectionProfileCard(
    state: OptimizerUiState,
    onInject: () -> Unit,
    onRollback: () -> Unit,
) {
    val hw = state.hardwareProfile
    val xmxText = hw?.recommendedXmxMb?.let { "-Xmx${it}M" } ?: "-Xmx1280M"
    val rdText = hw?.ramTier?.renderDistance?.toString() ?: "4"

    ObsidianCard(
        title = "INJECTIE CRP ENGINE & ROLLBACK",
        badge = "4096x4096 | 1 Worker",
    ) {
        Text(
            text = "Ce se injecteaza in ${state.selectedLauncher.displayName}:",
            style = MaterialTheme.typography.bodyMedium,
            color = CartierColors.Ink,
        )
        Spacer(modifier = Modifier.height(6.dp))
        BulletLine("Modul clean-room ${EngineArtifactProvider.MOD_FILENAME} (0 asset-uri pack Cartier RP incluse)")
        BulletLine("Profil mobil low-RAM: atlas max 4096x4096, 1 worker thread, backend ${state.selectedRenderer.displayName}")
        BulletLine("Setari optimizate options.txt (version:5023, renderDistance:$rdText, mipmapLevels:0)")
        BulletLine("Argumente JVM anti-LMK ($xmxText, G1GC, DirectMemory limitat)")
        BulletLine("Server adaugat in servers.dat: ${ServersDatCodec.CARTIER_SERVER_NAME} (${ServersDatCodec.CARTIER_SERVER_IP})")

        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onInject,
            enabled = !state.isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("tag_inject_btn"),
            colors = ButtonDefaults.buttonColors(
                containerColor = CartierColors.VioletDeep,
                contentColor = Color.White,
            ),
            border = BorderStroke(1.5.dp, CartierColors.Gold),
            shape = RoundedCornerShape(4.dp),
        ) {
            if (state.isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = CartierColors.GoldBright,
                    strokeWidth = 2.dp,
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = "OPTIMIZEAZA SI INJECTEAZA",
                style = MaterialTheme.typography.labelLarge,
                color = CartierColors.GoldBright,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onRollback,
            enabled = !state.isBusy && state.hasActiveBackup,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .testTag("tag_rollback_btn"),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.hasActiveBackup) CartierColors.DangerFill else CartierColors.Panel2,
                contentColor = Color.White,
                disabledContainerColor = CartierColors.Panel2,
                disabledContentColor = CartierColors.Ink3,
            ),
            border = BorderStroke(
                1.dp,
                if (state.hasActiveBackup) CartierColors.Danger else CartierColors.Line,
            ),
            shape = RoundedCornerShape(4.dp),
        ) {
            Text(
                text = if (state.hasActiveBackup) {
                    "RESTAURARE COMPLETA (1-TAP ROLLBACK | ${state.backupEntryCount} FISIERE)"
                } else {
                    "RESTAURARE COMPLETA (NICIUN BACKUP ACTIV)"
                },
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun MjLauncherGuideCard() {
    ObsidianCard(
        title = "GHID RAPID MJ LAUNCHER (3 PASI)",
        badge = "play.cartier-rp.com",
        modifier = Modifier.testTag("tag_mj_guide_card"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MJ_LAUNCHER_GUIDE_STEPS.forEach { step ->
                Text(
                    text = step,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CartierColors.Ink2,
                )
            }
        }
    }
}

@Composable
private fun ObsidianCard(
    title: String,
    badge: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = CartierColors.Panel,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, CartierColors.LineStrong),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = CartierColors.Violet2,
                    modifier = Modifier.weight(1f),
                )
                PillTag(
                    text = badge,
                    bg = CartierColors.Panel2,
                    border = CartierColors.LineStrong,
                    fg = CartierColors.GoldBright,
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = CartierColors.Line,
            )
            content()
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(CartierColors.Ground2, RoundedCornerShape(4.dp))
            .border(1.dp, CartierColors.Line, RoundedCornerShape(4.dp))
            .padding(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = CartierColors.Ink3,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = accent,
        )
    }
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        color = if (selected) CartierColors.VioletDeep else CartierColors.Panel2,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(
            1.dp,
            if (selected) CartierColors.Gold else CartierColors.LineStrong,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) CartierColors.GoldBright else CartierColors.Ink2,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun PillTag(
    text: String,
    bg: Color,
    border: Color,
    fg: Color,
) {
    Box(
        modifier = Modifier
            .background(bg, RoundedCornerShape(3.dp))
            .border(1.dp, border, RoundedCornerShape(3.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
        )
    }
}

@Composable
private fun BulletLine(text: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = "• ",
            style = MaterialTheme.typography.bodyMedium,
            color = CartierColors.Gold,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = CartierColors.Ink2,
        )
    }
}

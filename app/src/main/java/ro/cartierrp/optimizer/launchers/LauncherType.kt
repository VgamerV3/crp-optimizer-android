package ro.cartierrp.optimizer.launchers

import android.net.Uri

enum class LauncherAccessMode {
    AUTO_SAF_PERSISTED,
    AUTO_DIRECT,
    NEEDS_ONE_TAP_SAF,
    NOT_FOUND,
}

enum class LauncherType(
    val id: String,
    val displayName: String,
    val priorityLabelRo: String,
    val packageNames: List<String>,
    val candidateRelativeDirs: List<String>,
) {
    MJ_LAUNCHER(
        id = "mj_launcher",
        displayName = "MJ Launcher",
        priorityLabelRo = "Recomandat (Suport Principal)",
        packageNames = listOf(
            "net.kdt.pojavlaunch.mj",
            "net.kdt.pojavlaunch.mj.debug",
            "com.mj.launcher",
            "com.mjlauncher.app",
            "git.artdeell.mojo",
            "git.artdeell.mojo.debug",
        ),
        candidateRelativeDirs = listOf(
            "MJLauncher",
            "games/MJLauncher",
            "games/MojoLauncher",
            "MojoLauncher",
            "Android/data/net.kdt.pojavlaunch.mj/files",
            "Android/data/net.kdt.pojavlaunch.mj/files/.minecraft",
            "Android/data/net.kdt.pojavlaunch.mj.debug/files",
            "Android/data/com.mj.launcher/files",
            "Android/data/com.mj.launcher/files/.minecraft",
            "Android/data/com.mjlauncher.app/files",
            "Android/data/git.artdeell.mojo/files",
            "Android/data/git.artdeell.mojo/files/.minecraft",
            "Android/data/git.artdeell.mojo.debug/files",
        ),
    ),
    POJAV_LAUNCHER(
        id = "pojav_launcher",
        displayName = "PojavLauncher",
        priorityLabelRo = "Suport Complet",
        packageNames = listOf(
            "net.kdt.pojavlaunch",
            "net.kdt.pojavlaunch.debug",
            "net.kdt.pojavlaunch.firefly",
            "org.angelauramc.amethyst",
            "org.angelauramc.amethyst.debug",
        ),
        candidateRelativeDirs = listOf(
            "PojavLauncher",
            "games/PojavLauncher",
            "games/Amethyst",
            "Amethyst",
            "Android/data/net.kdt.pojavlaunch/files",
            "Android/data/net.kdt.pojavlaunch/files/.minecraft",
            "Android/data/net.kdt.pojavlaunch.debug/files",
            "Android/data/net.kdt.pojavlaunch.firefly/files",
            "Android/data/org.angelauramc.amethyst/files",
            "Android/data/org.angelauramc.amethyst/files/.minecraft",
            "Android/data/org.angelauramc.amethyst.debug/files",
        ),
    ),
    ZALITH_LAUNCHER(
        id = "zalith_launcher",
        displayName = "ZalithLauncher",
        priorityLabelRo = "Suport Complet",
        packageNames = listOf(
            "com.movtery.zalithlauncher",
            "com.movtery.zalithlauncher.v2",
            "com.movtery.zalithlauncher.debug",
            "com.movtery.zalithlauncher.v2.debug",
        ),
        candidateRelativeDirs = listOf(
            "ZalithLauncher",
            "games/ZalithLauncher",
            "Android/data/com.movtery.zalithlauncher/files",
            "Android/data/com.movtery.zalithlauncher/files/.minecraft",
            "Android/data/com.movtery.zalithlauncher.v2/files",
            "Android/data/com.movtery.zalithlauncher.v2/files/.minecraft",
            "Android/data/com.movtery.zalithlauncher.debug/files",
            "Android/data/com.movtery.zalithlauncher.v2.debug/files",
        ),
    ),
}

data class DetectedLauncher(
    val type: LauncherType,
    val installedPackage: String?,
    val rootDisplayPath: String?,
    val resolvedMcSubpath: String?,
    val hasWriteAccess: Boolean,
    val hasActiveBackup: Boolean,
    val accessMode: LauncherAccessMode = LauncherAccessMode.NOT_FOUND,
    val detectedPathHint: String? = null,
    val documentsProviderAuthority: String? = null,
    val suggestedInitialSafUri: Uri? = null,
)

package ro.cartierrp.optimizer.launchers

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
            "com.mj.launcher",
            "com.mjlauncher.app",
        ),
        candidateRelativeDirs = listOf(
            "MJLauncher",
            "games/MJLauncher",
            "Android/data/net.kdt.pojavlaunch.mj/files",
            "Android/data/com.mj.launcher/files",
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
        ),
        candidateRelativeDirs = listOf(
            "PojavLauncher",
            "games/PojavLauncher",
            "Android/data/net.kdt.pojavlaunch/files",
            "Android/data/net.kdt.pojavlaunch.debug/files",
        ),
    ),
    ZALITH_LAUNCHER(
        id = "zalith_launcher",
        displayName = "ZalithLauncher",
        priorityLabelRo = "Suport Complet",
        packageNames = listOf(
            "com.movtery.zalithlauncher",
            "com.movtery.zalithlauncher.v2",
        ),
        candidateRelativeDirs = listOf(
            "ZalithLauncher",
            "games/ZalithLauncher",
            "Android/data/com.movtery.zalithlauncher/files",
            "Android/data/com.movtery.zalithlauncher.v2/files",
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
)

package ro.cartierrp.optimizer.hardware

enum class GpuFamily(val displayName: String) {
    ADRENO("Qualcomm Adreno"),
    MALI("ARM Mali"),
    POWERVR("Imagination PowerVR"),
    XCLIPSE("Samsung Xclipse (RDNA)"),
    EMULATOR("Emulator / Software GL"),
    UNKNOWN("GPU Necunoscut"),
}

enum class RendererBackend(
    val displayName: String,
    val engineBackend: String,
    val pojavKey: String,
    val zalithKey: String,
    val shortSummaryRo: String,
) {
    HOLY_GL4ES(
        displayName = "Holy GL4ES",
        engineBackend = "gl4es",
        pojavKey = "opengles2",
        zalithKey = "opengles2",
        shortSummaryRo = "Compatibilitate maxima pe GPU Mali/PowerVR si telefoane 4 GB RAM",
    ),
    MOBILE_GLUES(
        displayName = "MobileGlues",
        engineBackend = "mobileglues",
        pojavKey = "opengles3_desktopgl",
        zalithKey = "mobileglues",
        shortSummaryRo = "Recomandat pentru Adreno si Mali moderne cu shadere OpenGL 3.3",
    ),
    ZINK(
        displayName = "Zink (Mesa Vulkan)",
        engineBackend = "zink",
        pojavKey = "vulkan_zink",
        zalithKey = "vulkan_zink",
        shortSummaryRo = "Randare OpenGL peste Vulkan pentru Samsung Xclipse si GPU Vulkan 1.3+",
    ),
}

enum class RamTier(
    val label: String,
    val maxXmxCapMb: Int,
    val recommendedXmsMb: Int,
    val renderDistance: Int,
    val simulationDistance: Int,
    val particleMode: Int,
) {
    TIER_4GB(
        label = "4 GB RAM (Profil Ultra-Low)",
        maxXmxCapMb = 1280,
        recommendedXmsMb = 256,
        renderDistance = 4,
        simulationDistance = 4,
        particleMode = 2,
    ),
    TIER_6GB(
        label = "6 GB RAM (Profil Echilibrat)",
        maxXmxCapMb = 1792,
        recommendedXmsMb = 384,
        renderDistance = 6,
        simulationDistance = 5,
        particleMode = 1,
    ),
    TIER_8GB_PLUS(
        label = "8 GB+ RAM (Profil Performanta)",
        maxXmxCapMb = 3584,
        recommendedXmsMb = 512,
        renderDistance = 8,
        simulationDistance = 6,
        particleMode = 1,
    ),
}

data class RendererSelection(
    val renderer: RendererBackend,
    val reasonRo: String,
)

data class HardwareProfile(
    val socName: String,
    val cpuAbi: String,
    val cpuCores: Int,
    val gpuFamily: GpuFamily,
    val gpuRenderer: String,
    val gpuVendor: String,
    val vulkanSupported: Boolean,
    val vulkanMajor: Int,
    val vulkanMinor: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val ramTier: RamTier,
    val recommendedXmxMb: Int,
    val recommendedXmsMb: Int,
    val recommendedRenderer: RendererBackend,
    val recommendationReasonRo: String,
) {
    val vulkanLabel: String
        get() = if (vulkanSupported) {
            "Vulkan $vulkanMajor.$vulkanMinor"
        } else {
            "Fara Vulkan"
        }
}

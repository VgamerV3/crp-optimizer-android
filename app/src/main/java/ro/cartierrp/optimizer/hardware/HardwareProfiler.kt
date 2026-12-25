package ro.cartierrp.optimizer.hardware

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.GLES20
import android.os.Build
import java.io.File
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface

object HardwareProfiler {

    data class GlProbeResult(
        val renderer: String,
        val vendor: String,
        val version: String,
    )

    fun probeDevice(context: Context): HardwareProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(memInfo)
        }

        val totalRamMb = if (memInfo.totalMem > 0L) {
            memInfo.totalMem / (1024L * 1024L)
        } else {
            4096L
        }
        val availableRamMb = if (memInfo.availMem > 0L) {
            memInfo.availMem / (1024L * 1024L)
        } else {
            totalRamMb / 2L
        }

        val gl = probeEglInfo()
        val (vulkanSupported, vulkanMajor, vulkanMinor) = probeVulkanVersion(context.packageManager)

        val socName = detectSocName()
        val cpuAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        return buildProfileFromRaw(
            socName = socName,
            cpuAbi = cpuAbi,
            cpuCores = cpuCores,
            gpuRenderer = gl.renderer,
            gpuVendor = gl.vendor,
            hardwareHint = "${Build.HARDWARE} ${Build.BOARD} $socName",
            vulkanSupported = vulkanSupported,
            vulkanMajor = vulkanMajor,
            vulkanMinor = vulkanMinor,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
        )
    }

    fun buildProfileFromRaw(
        socName: String,
        cpuAbi: String,
        cpuCores: Int,
        gpuRenderer: String,
        gpuVendor: String,
        hardwareHint: String = "",
        vulkanSupported: Boolean,
        vulkanMajor: Int,
        vulkanMinor: Int,
        totalRamMb: Long,
        availableRamMb: Long,
    ): HardwareProfile {
        val gpuFamily = classifyGpuFamily(gpuRenderer, gpuVendor, hardwareHint)
        val ramTier = classifyRamTier(totalRamMb)
        val xmxMb = computeLmkProofXmxMb(totalRamMb, ramTier)
        val xmsMb = ramTier.recommendedXmsMb.coerceAtMost(xmxMb / 2)
        val selection = selectSafeRenderer(
            gpuFamily = gpuFamily,
            gpuRenderer = gpuRenderer,
            vulkanSupported = vulkanSupported,
            vulkanMajor = vulkanMajor,
            vulkanMinor = vulkanMinor,
            ramTier = ramTier,
        )

        return HardwareProfile(
            socName = socName.ifBlank { "Android SoC" },
            cpuAbi = cpuAbi,
            cpuCores = cpuCores.coerceAtLeast(1),
            gpuFamily = gpuFamily,
            gpuRenderer = gpuRenderer.ifBlank { "Unknown GLES Renderer" },
            gpuVendor = gpuVendor.ifBlank { "Unknown Vendor" },
            vulkanSupported = vulkanSupported,
            vulkanMajor = vulkanMajor,
            vulkanMinor = vulkanMinor,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            ramTier = ramTier,
            recommendedXmxMb = xmxMb,
            recommendedXmsMb = xmsMb,
            recommendedRenderer = selection.renderer,
            recommendationReasonRo = selection.reasonRo,
        )
    }

    fun classifyGpuFamily(
        renderer: String,
        vendor: String,
        hardwareHint: String = "",
    ): GpuFamily {
        val combined = "$renderer $vendor $hardwareHint".lowercase()
        return when {
            "xclipse" in combined || "samsung" in vendor.lowercase() && "amd" in combined ->
                GpuFamily.XCLIPSE
            "swiftshader" in combined || "goldfish" in combined || "ranchu" in combined ||
                "virgl" in combined || "llvmpipe" in combined || "android emulator" in combined ->
                GpuFamily.EMULATOR
            "adreno" in combined || "qualcomm" in combined ->
                GpuFamily.ADRENO
            "mali" in combined || "immortalis" in combined || "arm" in vendor.lowercase() ->
                GpuFamily.MALI
            "powervr" in combined || "imagination" in combined || "rogue" in combined ->
                GpuFamily.POWERVR
            else -> GpuFamily.UNKNOWN
        }
    }

    fun classifyRamTier(totalRamMb: Long): RamTier = when {
        totalRamMb <= 4608L -> RamTier.TIER_4GB
        totalRamMb <= 6656L -> RamTier.TIER_6GB
        else -> RamTier.TIER_8GB_PLUS
    }

    /**
     * Computes an Android LMK-proof `-Xmx` cap in MiB so native OpenGL/Vulkan memory,
     * Android SystemUI, and launcher overhead never trigger LowMemoryKiller OOM kills.
     */
    fun computeLmkProofXmxMb(totalRamMb: Long, tier: RamTier): Int {
        val rawRecommended = when (tier) {
            RamTier.TIER_4GB -> if (totalRamMb >= 3800L) 1280 else 1024
            RamTier.TIER_6GB -> 1664
            RamTier.TIER_8GB_PLUS -> when {
                totalRamMb >= 11264L -> 3072
                totalRamMb >= 9216L -> 2816
                else -> 2560
            }
        }
        return rawRecommended.coerceIn(768, tier.maxXmxCapMb)
    }

    fun selectSafeRenderer(
        gpuFamily: GpuFamily,
        gpuRenderer: String,
        vulkanSupported: Boolean,
        vulkanMajor: Int,
        vulkanMinor: Int,
        ramTier: RamTier,
    ): RendererSelection {
        val hasVulkan11 = vulkanSupported && (vulkanMajor > 1 || (vulkanMajor == 1 && vulkanMinor >= 1))
        val hasVulkan13 = vulkanSupported && (vulkanMajor > 1 || (vulkanMajor == 1 && vulkanMinor >= 3))
        val rendererLower = gpuRenderer.lowercase()

        return when (gpuFamily) {
            GpuFamily.POWERVR -> RendererSelection(
                renderer = RendererBackend.HOLY_GL4ES,
                reasonRo = "GPU PowerVR detectat: Holy GL4ES evita erorile de shader Vulkan/GLES3.",
            )

            GpuFamily.EMULATOR -> RendererSelection(
                renderer = RendererBackend.HOLY_GL4ES,
                reasonRo = "Mediu emulator / software GL: Holy GL4ES este profilul cel mai stabil.",
            )

            GpuFamily.XCLIPSE -> if (hasVulkan11) {
                RendererSelection(
                    renderer = RendererBackend.ZINK,
                    reasonRo = "Samsung Xclipse (RDNA) cu Vulkan $vulkanMajor.$vulkanMinor: Zink ofera randare OpenGL completa.",
                )
            } else {
                RendererSelection(
                    renderer = RendererBackend.HOLY_GL4ES,
                    reasonRo = "Samsung Xclipse fara Vulkan 1.1: fallback sigur pe Holy GL4ES.",
                )
            }

            GpuFamily.ADRENO -> {
                val isLegacyAdreno = Regex("""adreno\s*\(?tm\)?\s*[345]\d\d""").containsMatchIn(rendererLower)
                when {
                    isLegacyAdreno || (!hasVulkan11 && ramTier == RamTier.TIER_4GB) -> RendererSelection(
                        renderer = RendererBackend.HOLY_GL4ES,
                        reasonRo = "Adreno mai vechi / RAM limitat: Holy GL4ES mentine consumul redus de memorie.",
                    )
                    hasVulkan11 -> RendererSelection(
                        renderer = RendererBackend.MOBILE_GLUES,
                        reasonRo = "Qualcomm Adreno cu Vulkan $vulkanMajor.$vulkanMinor: MobileGlues optimizeaza shaderele Cartier RP.",
                    )
                    else -> RendererSelection(
                        renderer = RendererBackend.HOLY_GL4ES,
                        reasonRo = "Qualcomm Adreno fara suport Vulkan complet: Holy GL4ES este selectat automat.",
                    )
                }
            }

            GpuFamily.MALI -> {
                val isModernMali = Regex("""mali-g(7[789]|71[05]|720|6[12]0)|immortalis""")
                    .containsMatchIn(rendererLower)
                when {
                    ramTier == RamTier.TIER_4GB -> RendererSelection(
                        renderer = RendererBackend.HOLY_GL4ES,
                        reasonRo = "ARM Mali pe 4 GB RAM: Holy GL4ES previne opririle LMK si artefactele.",
                    )
                    isModernMali && hasVulkan13 -> RendererSelection(
                        renderer = RendererBackend.MOBILE_GLUES,
                        reasonRo = "ARM Mali/Immortalis modern cu Vulkan $vulkanMajor.$vulkanMinor: MobileGlues activat.",
                    )
                    else -> RendererSelection(
                        renderer = RendererBackend.HOLY_GL4ES,
                        reasonRo = "ARM Mali standard: Holy GL4ES ofera stabilitate maxima cu texturile Cartier RP.",
                    )
                }
            }

            GpuFamily.UNKNOWN -> if (hasVulkan13 && ramTier == RamTier.TIER_8GB_PLUS) {
                RendererSelection(
                    renderer = RendererBackend.MOBILE_GLUES,
                    reasonRo = "GPU cu Vulkan $vulkanMajor.$vulkanMinor si 8 GB+ RAM: MobileGlues selectat automat.",
                )
            } else {
                RendererSelection(
                    renderer = RendererBackend.HOLY_GL4ES,
                    reasonRo = "Profil universal sigur: Holy GL4ES.",
                )
            }
        }
    }

    private fun detectSocName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val soc = Build.SOC_MODEL
            if (!soc.isNullOrBlank() && soc != Build.UNKNOWN) {
                return "${Build.SOC_MANUFACTURER.orEmpty()} $soc".trim()
            }
        }
        val cpuInfoHardware = runCatching {
            File("/proc/cpuinfo").readLines()
                .firstOrNull { it.startsWith("Hardware", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
        }.getOrNull()
        return cpuInfoHardware?.takeIf { it.isNotBlank() }
            ?: "${Build.MANUFACTURER} ${Build.HARDWARE}".trim()
    }

    private fun probeVulkanVersion(pm: PackageManager): Triple<Boolean, Int, Int> {
        val hasVulkanFeature = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL) ||
            pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
        if (!hasVulkanFeature) {
            return Triple(false, 0, 0)
        }
        val versionFeature = pm.systemAvailableFeatures
            .firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
            ?.version ?: 0
        if (versionFeature <= 0) {
            return Triple(true, 1, 0)
        }
        val major = (versionFeature ushr 22) and 0x3FF
        val minor = (versionFeature ushr 12) and 0x3FF
        return Triple(true, major.coerceAtLeast(1), minor)
    }

    private fun probeEglInfo(): GlProbeResult {
        val egl = EGLContext.getEGL() as? EGL10
            ?: return GlProbeResult("Unknown", "Unknown", "Unknown")
        var display: EGLDisplay = EGL10.EGL_NO_DISPLAY
        var context: EGLContext = EGL10.EGL_NO_CONTEXT
        var surface: EGLSurface = EGL10.EGL_NO_SURFACE
        return try {
            display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            if (display == EGL10.EGL_NO_DISPLAY) {
                return GlProbeResult("Unknown", "Unknown", "Unknown")
            }
            val version = IntArray(2)
            if (!egl.eglInitialize(display, version)) {
                return GlProbeResult("Unknown", "Unknown", "Unknown")
            }
            val configSpec = intArrayOf(
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
                EGL10.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            if (!egl.eglChooseConfig(display, configSpec, configs, 1, numConfig) || numConfig[0] <= 0) {
                return GlProbeResult("Unknown", "Unknown", "Unknown")
            }
            val config = configs[0] ?: return GlProbeResult("Unknown", "Unknown", "Unknown")
            val ctxAttribs = intArrayOf(0x3098, 2, EGL10.EGL_NONE) // EGL_CONTEXT_CLIENT_VERSION = 2
            context = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, ctxAttribs)
            if (context == EGL10.EGL_NO_CONTEXT) {
                return GlProbeResult("Unknown", "Unknown", "Unknown")
            }
            val surfAttribs = intArrayOf(EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE)
            surface = egl.eglCreatePbufferSurface(display, config, surfAttribs)
            if (surface == EGL10.EGL_NO_SURFACE) {
                return GlProbeResult("Unknown", "Unknown", "Unknown")
            }
            egl.eglMakeCurrent(display, surface, surface, context)
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty()
            val glVersion = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
            GlProbeResult(renderer, vendor, glVersion)
        } catch (_: Throwable) {
            GlProbeResult("Unknown", "Unknown", "Unknown")
        } finally {
            runCatching {
                if (display != EGL10.EGL_NO_DISPLAY) {
                    egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
                    if (surface != EGL10.EGL_NO_SURFACE) egl.eglDestroySurface(display, surface)
                    if (context != EGL10.EGL_NO_CONTEXT) egl.eglDestroyContext(display, context)
                    egl.eglTerminate(display)
                }
            }
        }
    }
}

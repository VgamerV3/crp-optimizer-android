package ro.cartierrp.optimizer.hardware

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareProfilerTest {

    @Test
    fun adrenoModernWithVulkanPicksMobileGlues() {
        val profile = HardwareProfiler.buildProfileFromRaw(
            socName = "Qualcomm Snapdragon 8 Gen 2",
            cpuAbi = "arm64-v8a",
            cpuCores = 8,
            gpuRenderer = "Adreno (TM) 740",
            gpuVendor = "Qualcomm",
            vulkanSupported = true,
            vulkanMajor = 1,
            vulkanMinor = 3,
            totalRamMb = 12288,
            availableRamMb = 7200,
        )
        assertEquals(GpuFamily.ADRENO, profile.gpuFamily)
        assertEquals(RamTier.TIER_8GB_PLUS, profile.ramTier)
        assertEquals(RendererBackend.MOBILE_GLUES, profile.recommendedRenderer)
        assertEquals(3072, profile.recommendedXmxMb)
    }

    @Test
    fun adrenoLegacyFallsBackToHolyGl4es() {
        val profile = HardwareProfiler.buildProfileFromRaw(
            socName = "Snapdragon 625",
            cpuAbi = "arm64-v8a",
            cpuCores = 8,
            gpuRenderer = "Adreno (TM) 506",
            gpuVendor = "Qualcomm",
            vulkanSupported = false,
            vulkanMajor = 0,
            vulkanMinor = 0,
            totalRamMb = 4096,
            availableRamMb = 1600,
        )
        assertEquals(GpuFamily.ADRENO, profile.gpuFamily)
        assertEquals(RamTier.TIER_4GB, profile.ramTier)
        assertEquals(RendererBackend.HOLY_GL4ES, profile.recommendedRenderer)
        assertTrue(profile.recommendedXmxMb <= 1280)
    }

    @Test
    fun samsungXclipseWithVulkanPicksZink() {
        val profile = HardwareProfiler.buildProfileFromRaw(
            socName = "Samsung Exynos 2400",
            cpuAbi = "arm64-v8a",
            cpuCores = 10,
            gpuRenderer = "Samsung Xclipse 940",
            gpuVendor = "Samsung Electronics Co., Ltd.",
            vulkanSupported = true,
            vulkanMajor = 1,
            vulkanMinor = 3,
            totalRamMb = 8192,
            availableRamMb = 4200,
        )
        assertEquals(GpuFamily.XCLIPSE, profile.gpuFamily)
        assertEquals(RendererBackend.ZINK, profile.recommendedRenderer)
        assertEquals(2560, profile.recommendedXmxMb)
    }

    @Test
    fun powerVrAlwaysPicksHolyGl4es() {
        val profile = HardwareProfiler.buildProfileFromRaw(
            socName = "MediaTek Helio G35",
            cpuAbi = "arm64-v8a",
            cpuCores = 8,
            gpuRenderer = "PowerVR Rogue GE8320",
            gpuVendor = "Imagination Technologies",
            vulkanSupported = true,
            vulkanMajor = 1,
            vulkanMinor = 1,
            totalRamMb = 4096,
            availableRamMb = 1800,
        )
        assertEquals(GpuFamily.POWERVR, profile.gpuFamily)
        assertEquals(RendererBackend.HOLY_GL4ES, profile.recommendedRenderer)
    }

    @Test
    fun mali6GbMidrangeAndModernImmortalis() {
        val midMali = HardwareProfiler.buildProfileFromRaw(
            socName = "MediaTek Helio G99",
            cpuAbi = "arm64-v8a",
            cpuCores = 8,
            gpuRenderer = "Mali-G57 MC2",
            gpuVendor = "ARM",
            vulkanSupported = true,
            vulkanMajor = 1,
            vulkanMinor = 1,
            totalRamMb = 6144,
            availableRamMb = 3000,
        )
        assertEquals(GpuFamily.MALI, midMali.gpuFamily)
        assertEquals(RamTier.TIER_6GB, midMali.ramTier)
        assertEquals(RendererBackend.HOLY_GL4ES, midMali.recommendedRenderer)
        assertEquals(1664, midMali.recommendedXmxMb)

        val modernImmortalis = HardwareProfiler.buildProfileFromRaw(
            socName = "Dimensity 9300",
            cpuAbi = "arm64-v8a",
            cpuCores = 8,
            gpuRenderer = "Immortalis-G720 MC12",
            gpuVendor = "ARM",
            vulkanSupported = true,
            vulkanMajor = 1,
            vulkanMinor = 3,
            totalRamMb = 12288,
            availableRamMb = 7000,
        )
        assertEquals(GpuFamily.MALI, modernImmortalis.gpuFamily)
        assertEquals(RendererBackend.MOBILE_GLUES, modernImmortalis.recommendedRenderer)
    }

    @Test
    fun emulatorRendererSelectsSafeHolyGl4es() {
        val emu = HardwareProfiler.buildProfileFromRaw(
            socName = "Android x86_64",
            cpuAbi = "x86_64",
            cpuCores = 4,
            gpuRenderer = "Android Emulator OpenGL ES Translator (SwiftShader)",
            gpuVendor = "Google (Google Inc.)",
            vulkanSupported = true,
            vulkanMajor = 1,
            vulkanMinor = 1,
            totalRamMb = 4096,
            availableRamMb = 2400,
        )
        assertEquals(GpuFamily.EMULATOR, emu.gpuFamily)
        assertEquals(RendererBackend.HOLY_GL4ES, emu.recommendedRenderer)
    }
}

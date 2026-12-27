package com.example.ai

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Inspects the real Android SoC / CPU / RAM / acceleration capabilities without
 * spoofing hardware names. Recognizes MediaTek Dimensity 9500 (MT6993 / "Dimensity 9500")
 * and other flagship ARM64 chips to tune OCR cadence, OpenCV width, and Liquid Glass blur.
 */
object DeviceAiProfiler {

    fun inspect(context: Context): AiHardwareProfile {
        val socManufacturer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MANUFACTURER.orEmpty().trim()
        } else {
            ""
        }
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.orEmpty().trim()
        } else {
            ""
        }
        val hardware = Build.HARDWARE.orEmpty().trim()
        val board = Build.BOARD.orEmpty().trim()
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val totalRamGb = readTotalRamGb(context)
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64-v8a" }
        val hasArm64Neon = Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }

        val hasVulkan = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
            } else {
                false
            }
        }.getOrDefault(false)

        return classify(
            socManufacturer = socManufacturer,
            socModel = socModel,
            hardware = hardware,
            board = board,
            cpuCores = cores,
            totalRamGb = totalRamGb,
            primaryAbi = primaryAbi,
            sdkInt = Build.VERSION.SDK_INT,
            hasArm64Neon = hasArm64Neon,
            hasVulkan = hasVulkan,
        )
    }

    internal fun classify(
        socManufacturer: String,
        socModel: String,
        hardware: String,
        board: String,
        cpuCores: Int,
        totalRamGb: Float,
        primaryAbi: String,
        sdkInt: Int,
        hasArm64Neon: Boolean,
        hasVulkan: Boolean,
    ): AiHardwareProfile {
        val combined = "$socManufacturer $socModel $hardware $board".lowercase()
        val isDimensity9500 = combined.contains("dimensity 9500") ||
            combined.contains("mt6993") ||
            combined.contains("d9500")
        val isDimensity = isDimensity9500 ||
            combined.contains("dimensity") ||
            (combined.contains("mediatek") && Regex("mt6[89]\\d\\d").containsMatchIn(combined)) ||
            Regex("mt6[89]\\d\\d").containsMatchIn(combined)
        val isFlagshipOther = Regex("sm8[678]50|tensor g[45]|exynos 2[45]00").containsMatchIn(combined)

        val tier = when {
            isDimensity9500 || (isFlagshipOther && cpuCores >= 8) || (isDimensity && cpuCores >= 8 && totalRamGb >= 10f) ->
                AiPerformanceTier.FLAGSHIP_NPU
            cpuCores >= 6 && totalRamGb >= 5.5f && hasArm64Neon ->
                AiPerformanceTier.BALANCED
            else ->
                AiPerformanceTier.EFFICIENT
        }

        val displaySoc = when {
            socModel.isNotBlank() && !socModel.equals("unknown", ignoreCase = true) -> socModel
            hardware.isNotBlank() && !hardware.equals("unknown", ignoreCase = true) -> hardware
            else -> "Bilinmiyor"
        }
        val displayMfg = when {
            socManufacturer.isNotBlank() && !socManufacturer.equals("unknown", ignoreCase = true) -> socManufacturer
            isDimensity -> "MediaTek"
            else -> Build.MANUFACTURER.orEmpty().ifBlank { "Bilinmiyor" }
        }

        return AiHardwareProfile(
            socManufacturer = displayMfg,
            socModel = displaySoc,
            deviceHardware = hardware.ifBlank { "Bilinmiyor" },
            cpuCores = cpuCores,
            totalRamGb = totalRamGb,
            primaryAbi = primaryAbi,
            isDimensity9500Class = isDimensity9500,
            isMediaTekDimensity = isDimensity,
            hasNnapiSupport = sdkInt >= Build.VERSION_CODES.O_MR1 && hasArm64Neon,
            hasRenderEffectBlur = sdkInt >= Build.VERSION_CODES.S,
            hasVulkanCompute = hasVulkan,
            hasArm64Neon = hasArm64Neon,
            tier = tier,
        )
    }

    private fun readTotalRamGb(context: Context): Float {
        return runCatching {
            val am = context.getSystemService(ActivityManager::class.java) ?: return 4f
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            (info.totalMem / (1024f * 1024f * 1024f)).coerceAtLeast(1f)
        }.getOrDefault(4f)
    }
}

package com.example.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Immutable
import java.util.Locale

enum class CompatibilityState {
    MATCHED,
    VERSION_MISMATCH,
    NOT_INSTALLED,
}

@Immutable
data class TargetGameStatus(
    val packageName: String = TargetGameProfile.PACKAGE_NAME,
    val isInstalled: Boolean = false,
    val installedVersionName: String? = null,
    val installedVersionCode: Long? = null,
    val compatibilityState: CompatibilityState = CompatibilityState.NOT_INSTALLED,
    val deviceSupportsArm64: Boolean = false,
    val deviceMeetsMinSdk: Boolean = false,
    val devicePrimaryAbi: String = "",
    val canLaunch: Boolean = false,
)

/**
 * Technical compatibility profile extracted from the user-provided Space Aces XAPK manifest.json.
 *
 * NOTE: This contains packaging/runtime metadata only. It contains NO gameplay logic,
 * internal game state hooks, or object coordinates. All detection uses visual screen
 * analysis through MediaProjection.
 */
object TargetGameProfile {
    const val XAPK_VERSION = 2
    const val PACKAGE_NAME = "com.spaceaces.game"
    const val DISPLAY_NAME = "Space Aces"
    const val EXPECTED_VERSION_NAME = "1.3.3"
    const val EXPECTED_VERSION_CODE = 12L
    const val MIN_SDK_VERSION = 29
    const val TARGET_SDK_VERSION = 36
    const val TOTAL_SIZE_BYTES = 93_978_575L
    const val REQUIRED_ABI = "arm64-v8a"

    val SPLIT_CONFIGS: List<String> = listOf(
        "assetPackInstallTime",
        "config.arm64_v8a",
        "config.tr",
        "config.xxhdpi",
    )

    val TOTAL_SIZE_MB_LABEL: String
        get() = String.format(Locale.US, "%.2f MB", TOTAL_SIZE_BYTES / (1024.0 * 1024.0))

    fun evaluateCompatibility(
        isInstalled: Boolean,
        installedVersionName: String?,
        installedVersionCode: Long?,
    ): CompatibilityState = when {
        !isInstalled -> CompatibilityState.NOT_INSTALLED
        installedVersionName == EXPECTED_VERSION_NAME &&
            installedVersionCode == EXPECTED_VERSION_CODE -> CompatibilityState.MATCHED
        else -> CompatibilityState.VERSION_MISMATCH
    }

    fun inspectDeviceAndGame(context: Context): TargetGameStatus {
        val abis = Build.SUPPORTED_ABIS ?: emptyArray()
        val supportsArm64 = abis.any { it.equals(REQUIRED_ABI, ignoreCase = true) }
        val primaryAbi = abis.firstOrNull().orEmpty().ifBlank { "unknown" }
        val meetsMinSdk = Build.VERSION.SDK_INT >= MIN_SDK_VERSION

        val pm = context.packageManager
        val pkgInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(PACKAGE_NAME, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(PACKAGE_NAME, 0)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }

        val installed = pkgInfo != null
        val verName = pkgInfo?.versionName
        val verCode = pkgInfo?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode else {
                @Suppress("DEPRECATION")
                it.versionCode.toLong()
            }
        }
        val canLaunch = installed && pm.getLaunchIntentForPackage(PACKAGE_NAME) != null

        return TargetGameStatus(
            packageName = PACKAGE_NAME,
            isInstalled = installed,
            installedVersionName = verName,
            installedVersionCode = verCode,
            compatibilityState = evaluateCompatibility(installed, verName, verCode),
            deviceSupportsArm64 = supportsArm64,
            deviceMeetsMinSdk = meetsMinSdk,
            devicePrimaryAbi = primaryAbi,
            canLaunch = canLaunch,
        )
    }

    fun createLaunchIntent(context: Context): Intent? =
        context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

    fun launchGame(context: Context): Boolean {
        val intent = createLaunchIntent(context) ?: return false
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}

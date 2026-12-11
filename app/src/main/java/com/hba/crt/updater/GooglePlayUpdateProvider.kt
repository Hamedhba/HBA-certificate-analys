package com.hba.crt.updater

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.core.content.pm.PackageInfoCompat
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.hba.crt.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface PlayStoreUpdateStatus {
    data class UpdateAvailable(
        val availableVersionCode: Long,
        val supportsInAppFlow: Boolean,
        val appUpdateInfo: AppUpdateInfo? = null
    ) : PlayStoreUpdateStatus

    data object UpToDate : PlayStoreUpdateStatus

    data class Unavailable(val reason: String? = null) : PlayStoreUpdateStatus
}

interface PlayStoreUpdateClient {
    suspend fun queryUpdateStatus(context: Context): PlayStoreUpdateStatus
    fun launchInAppUpdate(
        context: Context,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean
}

class PlayCoreInAppUpdateClient : PlayStoreUpdateClient {
    private var cachedUpdateInfo: AppUpdateInfo? = null
    private var cachedManager: AppUpdateManager? = null

    override suspend fun queryUpdateStatus(context: Context): PlayStoreUpdateStatus {
        return withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine { continuation ->
                try {
                    val manager = AppUpdateManagerFactory.create(context.applicationContext)
                    cachedManager = manager
                    manager.appUpdateInfo
                        .addOnSuccessListener { info ->
                            cachedUpdateInfo = info
                            val availability = info.updateAvailability()
                            if (availability == UpdateAvailability.UPDATE_AVAILABLE ||
                                availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                            ) {
                                val canUseInApp = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) ||
                                    info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
                                if (continuation.isActive) {
                                    continuation.resume(
                                        PlayStoreUpdateStatus.UpdateAvailable(
                                            availableVersionCode = info.availableVersionCode().toLong(),
                                            supportsInAppFlow = canUseInApp,
                                            appUpdateInfo = info
                                        )
                                    )
                                }
                            } else {
                                if (continuation.isActive) {
                                    continuation.resume(PlayStoreUpdateStatus.UpToDate)
                                }
                            }
                        }
                        .addOnFailureListener { err ->
                            if (continuation.isActive) {
                                continuation.resume(PlayStoreUpdateStatus.Unavailable(err.message))
                            }
                        }
                } catch (e: Exception) {
                    if (continuation.isActive) {
                        continuation.resume(PlayStoreUpdateStatus.Unavailable(e.message))
                    }
                }
            }
        } ?: PlayStoreUpdateStatus.Unavailable("Timed out contacting Google Play.")
    }

    override fun launchInAppUpdate(
        context: Context,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean {
        val manager = cachedManager ?: return false
        val info = cachedUpdateInfo ?: return false
        val type = when {
            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> AppUpdateType.FLEXIBLE
            info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
            else -> return false
        }
        return try {
            manager.startUpdateFlowForResult(
                info,
                launcher,
                AppUpdateOptions.newBuilder(type).build()
            )
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Isolated update provider exclusively for [DistributionChannel.GOOGLE_PLAY].
 * Never queries GitHub Releases or downloads APK files.
 */
class GooglePlayUpdateProvider(
    private val playClient: PlayStoreUpdateClient = PlayCoreInAppUpdateClient(),
    private val installedVersionNameProvider: () -> String = { BuildConfig.VERSION_NAME },
    private val installedVersionCodeProvider: (Context) -> Long = ::readInstalledVersionCode
) : UpdateProvider {

    override val channel: DistributionChannel = DistributionChannel.GOOGLE_PLAY

    override suspend fun checkForUpdates(
        context: Context,
        isManual: Boolean
    ): ChannelUpdateCheckResult {
        val versionName = installedVersionNameProvider()
        val versionCode = installedVersionCodeProvider(context)

        return when (val status = playClient.queryUpdateStatus(context)) {
            is PlayStoreUpdateStatus.UpdateAvailable -> {
                ChannelUpdateCheckResult.StoreUpdateAvailable(
                    channel = DistributionChannel.GOOGLE_PLAY,
                    installedVersion = versionName,
                    installedVersionCode = versionCode,
                    availableVersionCode = status.availableVersionCode,
                    storeTitle = "Google Play",
                    message = "نسخه جدید برنامه در Google Play آماده دریافت است.",
                    supportsInAppFlow = status.supportsInAppFlow
                )
            }

            is PlayStoreUpdateStatus.UpToDate -> {
                ChannelUpdateCheckResult.UpToDate(
                    channel = DistributionChannel.GOOGLE_PLAY,
                    installedVersion = versionName,
                    latestVersion = versionName,
                    message = "شما از آخرین نسخه منتشرشده در Google Play استفاده می‌کنید."
                )
            }

            is PlayStoreUpdateStatus.Unavailable -> {
                ChannelUpdateCheckResult.StoreManagedInfo(
                    channel = DistributionChannel.GOOGLE_PLAY,
                    message = "به‌روزرسانی‌های این نسخه منحصراً از طریق Google Play انجام می‌شود.",
                    actionLabel = "باز کردن صفحه Google Play"
                )
            }
        }
    }

    fun tryLaunchInAppUpdate(
        context: Context,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ): Boolean {
        return playClient.launchInAppUpdate(context, launcher)
    }

    override fun openUpdateDestination(context: Context): Boolean {
        val packageName = context.packageName
        val marketIntent = buildPlayStoreAppIntent(packageName)
        try {
            if (context !is Activity) {
                marketIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(marketIntent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Fall back to HTTPS Google Play listing
        } catch (_: Exception) {
            // Fall back to HTTPS Google Play listing
        }

        val webIntent = buildPlayStoreWebIntent(packageName).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(webIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        fun buildPlayStoreAppIntent(packageName: String): Intent {
            return Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
                setPackage(DistributionChannelDetector.GOOGLE_PLAY_INSTALLER_PACKAGE)
            }
        }

        fun buildPlayStoreWebIntent(packageName: String): Intent {
            return Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
            )
        }

        private fun readInstalledVersionCode(context: Context): Long {
            return try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0)
                }
                PackageInfoCompat.getLongVersionCode(info)
            } catch (_: Exception) {
                BuildConfig.VERSION_CODE.toLong()
            }
        }
    }
}

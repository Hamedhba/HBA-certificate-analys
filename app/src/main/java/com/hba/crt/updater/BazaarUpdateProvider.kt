package com.hba.crt.updater

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import androidx.core.content.pm.PackageInfoCompat
import com.hba.crt.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface BazaarUpdateCheckStatus {
    data class UpdateAvailable(val availableVersionCode: Long) : BazaarUpdateCheckStatus
    data object UpToDate : BazaarUpdateCheckStatus
    data class Unavailable(val reason: String? = null) : BazaarUpdateCheckStatus
}

fun interface BazaarStoreUpdateClient {
    suspend fun queryUpdateStatus(
        context: Context,
        installedVersionCode: Long
    ): BazaarUpdateCheckStatus
}

/**
 * Queries Cafe Bazaar's official UpdateCheckService IPC (`com.farsitel.bazaar.IUpdateCheckService`)
 * without requiring any extra permissions or external SDK dependencies.
 */
class BazaarServiceUpdateClient : BazaarStoreUpdateClient {

    companion object {
        private const val BAZAAR_SERVICE_ACTION = "com.farsitel.bazaar.service.UpdateCheckService.BIND"
        private const val BAZAAR_AIDL_DESCRIPTOR = "com.farsitel.bazaar.IUpdateCheckService"
        private const val TRANSACTION_GET_VERSION_CODE = IBinder.FIRST_CALL_TRANSACTION
    }

    override suspend fun queryUpdateStatus(
        context: Context,
        installedVersionCode: Long
    ): BazaarUpdateCheckStatus {
        val appContext = context.applicationContext
        if (!isBazaarInstalled(appContext)) {
            return BazaarUpdateCheckStatus.Unavailable("Cafe Bazaar app is not installed.")
        }

        val remoteVersionCode = withTimeoutOrNull(4_000L) {
            bindAndReadRemoteVersionCode(appContext)
        } ?: return BazaarUpdateCheckStatus.Unavailable("Cafe Bazaar update service did not respond.")

        return when {
            remoteVersionCode == -1L -> BazaarUpdateCheckStatus.UpToDate
            remoteVersionCode > installedVersionCode -> {
                BazaarUpdateCheckStatus.UpdateAvailable(remoteVersionCode)
            }
            remoteVersionCode > 0L -> BazaarUpdateCheckStatus.UpToDate
            else -> BazaarUpdateCheckStatus.Unavailable("Unexpected Bazaar version response: $remoteVersionCode")
        }
    }

    private suspend fun bindAndReadRemoteVersionCode(context: Context): Long? {
        return suspendCancellableCoroutine { continuation ->
            var isBound = false
            val serviceIntent = Intent(BAZAAR_SERVICE_ACTION).apply {
                setPackage(DistributionChannelDetector.BAZAAR_INSTALLER_PACKAGE)
            }

            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    val result = try {
                        if (service == null) null else readVersionCodeOverBinder(service, context.packageName)
                    } catch (_: Exception) {
                        null
                    } finally {
                        safeUnbind(context, this)
                    }
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    if (continuation.isActive) {
                        continuation.resume(null)
                    }
                }
            }

            continuation.invokeOnCancellation {
                if (isBound) {
                    safeUnbind(context, connection)
                }
            }

            try {
                isBound = context.bindService(serviceIntent, connection, Context.BIND_AUTO_CREATE)
                if (!isBound) {
                    safeUnbind(context, connection)
                    if (continuation.isActive) {
                        continuation.resume(null)
                    }
                }
            } catch (_: Exception) {
                safeUnbind(context, connection)
                if (continuation.isActive) {
                    continuation.resume(null)
                }
            }
        }
    }

    private fun readVersionCodeOverBinder(service: IBinder, packageName: String): Long? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(BAZAAR_AIDL_DESCRIPTOR)
            data.writeString(packageName)
            val ok = service.transact(TRANSACTION_GET_VERSION_CODE, data, reply, 0)
            if (!ok) return null
            reply.readException()
            reply.readLong()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun safeUnbind(context: Context, connection: ServiceConnection) {
        try {
            context.unbindService(connection)
        } catch (_: Exception) {
            // Already unbound
        }
    }

    private fun isBazaarInstalled(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    DistributionChannelDetector.BAZAAR_INSTALLER_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(
                    DistributionChannelDetector.BAZAAR_INSTALLER_PACKAGE,
                    0
                )
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Isolated update provider exclusively for [DistributionChannel.BAZAAR] (Cafe Bazaar).
 * Never queries GitHub Releases or downloads APK files directly.
 */
class BazaarUpdateProvider(
    private val bazaarClient: BazaarStoreUpdateClient = BazaarServiceUpdateClient(),
    private val installedVersionNameProvider: () -> String = { BuildConfig.VERSION_NAME },
    private val installedVersionCodeProvider: (Context) -> Long = ::readInstalledVersionCode
) : UpdateProvider {

    override val channel: DistributionChannel = DistributionChannel.BAZAAR

    override suspend fun checkForUpdates(
        context: Context,
        isManual: Boolean
    ): ChannelUpdateCheckResult {
        val versionName = installedVersionNameProvider()
        val versionCode = installedVersionCodeProvider(context)

        return when (val status = bazaarClient.queryUpdateStatus(context, versionCode)) {
            is BazaarUpdateCheckStatus.UpdateAvailable -> {
                ChannelUpdateCheckResult.StoreUpdateAvailable(
                    channel = DistributionChannel.BAZAAR,
                    installedVersion = versionName,
                    installedVersionCode = versionCode,
                    availableVersionCode = status.availableVersionCode,
                    storeTitle = "کافه‌بازار",
                    message = "نسخه جدید برنامه در کافه‌بازار منتشر شده است.",
                    supportsInAppFlow = false
                )
            }

            is BazaarUpdateCheckStatus.UpToDate -> {
                ChannelUpdateCheckResult.UpToDate(
                    channel = DistributionChannel.BAZAAR,
                    installedVersion = versionName,
                    latestVersion = versionName,
                    message = "شما از آخرین نسخه منتشرشده در کافه‌بازار استفاده می‌کنید."
                )
            }

            is BazaarUpdateCheckStatus.Unavailable -> {
                ChannelUpdateCheckResult.StoreManagedInfo(
                    channel = DistributionChannel.BAZAAR,
                    message = "به‌روزرسانی‌های این نسخه منحصراً از طریق کافه‌بازار انجام می‌شود.",
                    actionLabel = "باز کردن صفحه کافه‌بازار"
                )
            }
        }
    }

    override fun openUpdateDestination(context: Context): Boolean {
        val packageName = context.packageName
        val bazaarIntent = buildBazaarAppIntent(packageName)
        try {
            if (context !is Activity) {
                bazaarIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(bazaarIntent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Fall back to HTTPS Cafe Bazaar listing
        } catch (_: Exception) {
            // Fall back to HTTPS Cafe Bazaar listing
        }

        val webIntent = buildBazaarWebIntent(packageName).apply {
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
        fun buildBazaarAppIntent(packageName: String): Intent {
            return Intent(Intent.ACTION_VIEW, Uri.parse("bazaar://details?id=$packageName")).apply {
                setPackage(DistributionChannelDetector.BAZAAR_INSTALLER_PACKAGE)
            }
        }

        fun buildBazaarWebIntent(packageName: String): Intent {
            return Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://cafebazaar.ir/app/$packageName")
            )
        }

        private fun readInstalledVersionCode(context: Context): Long {
            return try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(0L)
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

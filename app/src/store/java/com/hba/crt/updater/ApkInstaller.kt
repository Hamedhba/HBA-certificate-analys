package com.hba.crt.updater

import android.content.Context
import android.content.Intent
import java.io.File

/**
 * Compile-time disabled stub for store-managed channels (Google Play and Cafe Bazaar).
 * Contains zero references to REQUEST_INSTALL_PACKAGES, unknown-sources settings,
 * FileProvider, or Android package-archive install intents.
 */
@Suppress("UNUSED_PARAMETER")
object ApkInstaller {

    fun canRequestPackageInstalls(context: Context): Boolean = false

    fun buildManageUnknownSourcesIntent(context: Context): Intent = Intent()

    fun buildInstallIntent(context: Context, apkFile: File): Intent = Intent()

    fun launchOfficialPackageInstaller(context: Context, apkFile: File): Boolean = false
}

package com.hba.crt.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ParsedApkMetadata(
    val packageName: String,
    val versionName: String?,
    val versionCode: Long,
    val signerSha256Set: Set<String>
)

interface ApkMetadataReader {
    fun readArchiveMetadata(context: Context, apkFile: File): ParsedApkMetadata?
    fun readInstalledMetadata(context: Context): ParsedApkMetadata?
}

class AndroidApkMetadataReader : ApkMetadataReader {

    override fun readArchiveMetadata(context: Context, apkFile: File): ParsedApkMetadata? {
        val pm = context.packageManager
        val info = getPackageArchiveInfoCompat(pm, apkFile.absolutePath) ?: return null
        val pkgName = info.packageName ?: return null
        val signers = extractSignerSha256Set(info)
        return ParsedApkMetadata(
            packageName = pkgName,
            versionName = info.versionName,
            versionCode = PackageInfoCompat.getLongVersionCode(info),
            signerSha256Set = signers
        )
    }

    override fun readInstalledMetadata(context: Context): ParsedApkMetadata? {
        val pm = context.packageManager
        val info = getInstalledPackageInfoCompat(pm, context.packageName) ?: return null
        val pkgName = info.packageName ?: context.packageName
        val signers = extractSignerSha256Set(info)
        return ParsedApkMetadata(
            packageName = pkgName,
            versionName = info.versionName,
            versionCode = PackageInfoCompat.getLongVersionCode(info),
            signerSha256Set = signers
        )
    }

    @Suppress("DEPRECATION")
    private fun getPackageArchiveInfoCompat(pm: PackageManager, archivePath: String): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(archivePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(archivePath, flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(packageName, flags)
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSignerSha256Set(info: PackageInfo): Set<String> {
        val signatures = mutableListOf<Signature>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo != null) {
                val array = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners
                }
                if (array != null) {
                    signatures.addAll(array)
                }
            }
        }
        if (signatures.isEmpty()) {
            info.signatures?.let { signatures.addAll(it) }
        }
        return signatures.map { sig -> sha256Hex(sig.toByteArray()) }.toSet()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString(":") { "%02X".format(it) }
    }
}

/**
 * Verifies APK ZIP integrity, package identity, and signing certificate consistency
 * with the currently installed application before prompting for installation.
 */
class ApkVerifier(
    private val metadataReader: ApkMetadataReader = AndroidApkMetadataReader(),
    private val archiveStructureValidator: (File) -> Boolean = ::defaultZipStructureCheck
) {

    fun verify(context: Context, apkFile: File): ApkVerificationOutcome {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 4L) {
            return ApkVerificationOutcome.Rejected("فایل APK دانلودشده معتبر یا کامل نیست.")
        }

        if (!hasZipMagicHeader(apkFile)) {
            return ApkVerificationOutcome.Rejected("ساختار فایل دانلودشده با قالب استاندارد APK مطابقت ندارد.")
        }

        if (!archiveStructureValidator(apkFile)) {
            return ApkVerificationOutcome.Rejected("فایل APK خراب است یا فاقد مانیفست معتبر اندروید است.")
        }

        val archiveMeta = metadataReader.readArchiveMetadata(context, apkFile)
            ?: return ApkVerificationOutcome.Rejected("خواندن مشخصات بسته از فایل APK ناموفق بود.")

        val installedMeta = metadataReader.readInstalledMetadata(context)
            ?: return ApkVerificationOutcome.Rejected("امکان بررسی امضای برنامه نصب‌شده فعلی وجود ندارد.")

        if (archiveMeta.packageName != installedMeta.packageName) {
            return ApkVerificationOutcome.Rejected(
                reason = "شناسه بسته فایل دانلودشده (${archiveMeta.packageName}) با برنامه فعلی (${installedMeta.packageName}) هم‌خوانی ندارد.",
                technicalDetail = "Package mismatch: ${archiveMeta.packageName} != ${installedMeta.packageName}"
            )
        }

        if (archiveMeta.signerSha256Set.isEmpty() || installedMeta.signerSha256Set.isEmpty()) {
            return ApkVerificationOutcome.Rejected(
                reason = "امضای دیجیتال فایل APK یا برنامه فعلی قابل تأیید نیست.",
                technicalDetail = "Missing signing certificates (archive=${archiveMeta.signerSha256Set.size}, installed=${installedMeta.signerSha256Set.size})"
            )
        }

        val matchingSigners = archiveMeta.signerSha256Set.intersect(installedMeta.signerSha256Set)
        if (matchingSigners.isEmpty()) {
            return ApkVerificationOutcome.Rejected(
                reason = "امضای دیجیتال فایل APK با برنامه فعلی مطابقت ندارد و برای حفظ امنیت و داده‌های شما نصب متوقف شد.",
                technicalDetail = "Signing certificate mismatch"
            )
        }

        if (archiveMeta.versionCode > 0L &&
            installedMeta.versionCode > 0L &&
            archiveMeta.versionCode < installedMeta.versionCode
        ) {
            return ApkVerificationOutcome.Rejected(
                reason = "کد نسخه فایل دانلودشده (${archiveMeta.versionCode}) قدیمی‌تر از نسخه نصب‌شده (${installedMeta.versionCode}) است.",
                technicalDetail = "Downgrade blocked"
            )
        }

        return ApkVerificationOutcome.Verified(
            packageName = archiveMeta.packageName,
            versionName = archiveMeta.versionName,
            versionCode = archiveMeta.versionCode,
            signerSha256 = matchingSigners.first()
        )
    }

    private fun hasZipMagicHeader(file: File): Boolean {
        return try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                val read = fis.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        fun defaultZipStructureCheck(file: File): Boolean {
            return try {
                ZipFile(file).use { zip ->
                    zip.getEntry("AndroidManifest.xml") != null
                }
            } catch (_: Exception) {
                false
            }
        }
    }
}

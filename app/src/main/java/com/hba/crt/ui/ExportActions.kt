package com.hba.crt.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.hba.crt.R
import java.io.File
import java.nio.charset.StandardCharsets

object ExportActions {

    const val DEFAULT_REPORT_FILENAME = "CRT-HBA-report.txt"

    fun writeUtf8Report(context: Context, uri: Uri, reportText: String): Result<Unit> {
        return runCatching {
            val outputStream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Cannot open output stream for URI")
            outputStream.use { stream ->
                stream.write(reportText.toByteArray(StandardCharsets.UTF_8))
                stream.flush()
            }
        }
    }

    fun copyFileToUri(context: Context, sourceFile: File, targetUri: Uri): Result<Unit> {
        return runCatching {
            require(sourceFile.exists() && sourceFile.isFile) { "Source file does not exist" }
            val outputStream = context.contentResolver.openOutputStream(targetUri, "w")
                ?: context.contentResolver.openOutputStream(targetUri)
                ?: throw IllegalStateException("Cannot open output stream for target URI")
            sourceFile.inputStream().use { input ->
                outputStream.use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
        }
    }

    fun buildShareIntent(context: Context, reportText: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.share_subject))
            putExtra(Intent.EXTRA_TEXT, reportText)
        }
        return Intent.createChooser(sendIntent, context.getString(R.string.action_share))
    }

    fun launchShareReport(context: Context, reportText: String): Boolean {
        return try {
            val chooser = buildShareIntent(context, reportText)
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun buildEmailIntent(emailAddress: String): Intent {
        return Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$emailAddress")
        }
    }

    fun launchEmail(context: Context, emailAddress: String): Boolean {
        return try {
            val emailIntent = buildEmailIntent(emailAddress)
            context.startActivity(emailIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}

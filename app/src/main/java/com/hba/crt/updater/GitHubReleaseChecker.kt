package com.hba.crt.updater

import android.os.Build
import com.hba.crt.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

data class RawHttpResponse(
    val statusCode: Int,
    val body: String,
    val rateLimitRemaining: String? = null,
    val rateLimitReset: String? = null
)

fun interface ReleaseApiTransport {
    fun fetchLatestReleaseJson(url: String): RawHttpResponse
}

class HttpsReleaseApiTransport(
    private val connectTimeoutMs: Int = 6_000,
    private val readTimeoutMs: Int = 8_000,
    private val userAgent: String = "CRT-HBA/${BuildConfig.VERSION_NAME}"
) : ReleaseApiTransport {

    override fun fetchLatestReleaseJson(url: String): RawHttpResponse {
        var currentUrl = url
        val visited = HashSet<String>()

        for (hop in 0..4) {
            val uri = URI(currentUrl)
            require(uri.scheme.equals("https", ignoreCase = true)) {
                "Only HTTPS release API endpoints are permitted."
            }
            if (!visited.add(currentUrl)) {
                throw IOException("Redirect loop detected while checking GitHub Releases.")
            }

            val conn = (URL(currentUrl).openConnection() as HttpURLConnection)
            try {
                conn.instanceFollowRedirects = false
                conn.useCaches = false
                conn.connectTimeout = connectTimeoutMs
                conn.readTimeout = readTimeoutMs
                conn.requestMethod = "GET"
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                conn.setRequestProperty("User-Agent", userAgent)

                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location")?.trim()
                        ?: throw IOException("GitHub API redirect missing Location header.")
                    val resolved = URL(URL(currentUrl), location).toExternalForm()
                    val resolvedUri = URI(resolved)
                    if (!resolvedUri.scheme.equals("https", ignoreCase = true)) {
                        throw IOException("Insecure non-HTTPS redirect blocked.")
                    }
                    currentUrl = resolved
                    continue
                }

                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val bodyText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                return RawHttpResponse(
                    statusCode = code,
                    body = bodyText,
                    rateLimitRemaining = conn.getHeaderField("X-RateLimit-Remaining"),
                    rateLimitReset = conn.getHeaderField("X-RateLimit-Reset")
                )
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Too many redirects while querying GitHub Releases.")
    }
}

/**
 * Checks GitHub Releases exclusively against the official CRT HBA repository.
 */
class GitHubReleaseChecker(
    private val transport: ReleaseApiTransport = HttpsReleaseApiTransport(),
    private val installedVersionProvider: () -> String = { BuildConfig.VERSION_NAME },
    private val supportedAbisProvider: () -> List<String> = { Build.SUPPORTED_ABIS?.toList().orEmpty() }
) {

    companion object {
        const val REPOSITORY_URL = "https://github.com/Hamedhba/HBA-certificate-analys"
        const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/Hamedhba/HBA-certificate-analys/releases/latest"
    }

    fun checkLatestRelease(): ReleaseCheckOutcome {
        val installedRaw = installedVersionProvider().trim()
        val installedVersion = SemanticVersion.parseOrNull(installedRaw)
            ?: return ReleaseCheckOutcome.Error(
                message = "امکان خواندن نسخه فعلی برنامه وجود ندارد.",
                technicalDetail = "Invalid installed version: $installedRaw"
            )

        val response = try {
            transport.fetchLatestReleaseJson(LATEST_RELEASE_API_URL)
        } catch (e: Exception) {
            return ReleaseCheckOutcome.Error(
                message = "امکان بررسی نسخه جدید از GitHub وجود ندارد. اتصال اینترنت خود را بررسی کنید.",
                technicalDetail = e.message
            )
        }

        if (response.statusCode == 403 || response.statusCode == 429) {
            val isRateLimit = response.rateLimitRemaining == "0" ||
                response.statusCode == 429 ||
                response.body.contains("rate limit", ignoreCase = true)
            return ReleaseCheckOutcome.Error(
                message = if (isRateLimit) {
                    "سقف درخواست‌های API گیت‌هاب موقتاً پر شده است. لطفاً کمی بعد دوباره تلاش کنید."
                } else {
                    "دسترسی به API گیت‌هاب موقتاً محدود شده است (کد ${response.statusCode})."
                },
                technicalDetail = "HTTP ${response.statusCode}",
                isRateLimited = isRateLimit
            )
        }

        if (response.statusCode == 404) {
            return ReleaseCheckOutcome.Error(
                message = "هیچ نسخه پایدار منتشرشده‌ای در مخزن GitHub یافت نشد.",
                technicalDetail = "HTTP 404"
            )
        }

        if (response.statusCode !in 200..299) {
            return ReleaseCheckOutcome.Error(
                message = "خطا در دریافت اطلاعات نسخه از GitHub (کد ${response.statusCode}).",
                technicalDetail = "HTTP ${response.statusCode}"
            )
        }

        return parseReleaseJson(response.body, installedRaw, installedVersion)
    }

    internal fun parseReleaseJson(
        jsonBody: String,
        installedRaw: String,
        installedVersion: SemanticVersion
    ): ReleaseCheckOutcome {
        val obj = try {
            JSONObject(jsonBody)
        } catch (e: Exception) {
            return ReleaseCheckOutcome.Error(
                message = "پاسخ دریافتی از GitHub نامعتبر است.",
                technicalDetail = e.message
            )
        }

        val isDraft = obj.optBoolean("draft", false)
        val isPrerelease = obj.optBoolean("prerelease", false)
        if (isDraft || isPrerelease) {
            return ReleaseCheckOutcome.UpToDate(
                installedVersion = installedRaw,
                latestVersion = installedRaw
            )
        }

        val tagName = obj.optString("tag_name", "").trim()
        val releaseName = obj.optString("name", "").trim().ifEmpty { tagName }
        val parsedVersion = SemanticVersion.parseOrNull(tagName)
            ?: SemanticVersion.parseOrNull(releaseName)
            ?: return ReleaseCheckOutcome.Error(
                message = "قالب شماره نسخه در انتشار GitHub قابل تشخیص نیست.",
                technicalDetail = "Unparseable version tag=$tagName name=$releaseName"
            )

        // Ignore prerelease SemVer identifiers even if release flag wasn't set
        if (parsedVersion.isPrerelease) {
            return ReleaseCheckOutcome.UpToDate(
                installedVersion = installedRaw,
                latestVersion = installedRaw
            )
        }

        if (!parsedVersion.isNewerThan(installedVersion)) {
            return ReleaseCheckOutcome.UpToDate(
                installedVersion = installedRaw,
                latestVersion = parsedVersion.displayString
            )
        }

        val assetsArray = obj.optJSONArray("assets") ?: JSONArray()
        val apkAsset = selectBestApkAsset(assetsArray)
            ?: return ReleaseCheckOutcome.Error(
                message = "نسخه جدید (${parsedVersion.displayString}) یافت شد، اما فایل APK معتبر در ضمائم انتشار موجود نیست.",
                technicalDetail = "No HTTPS .apk asset found in release $tagName"
            )

        val releaseInfo = GitHubReleaseInfo(
            tagName = tagName.ifEmpty { "v${parsedVersion.displayString}" },
            name = releaseName,
            version = parsedVersion,
            isDraft = false,
            isPrerelease = false,
            body = obj.optString("body", "").trim().takeIf { it.isNotEmpty() },
            htmlUrl = obj.optString("html_url", "").trim().takeIf { it.startsWith("https://") },
            apkAsset = apkAsset
        )

        return ReleaseCheckOutcome.UpdateAvailable(
            installedVersion = installedRaw,
            release = releaseInfo
        )
    }

    internal fun selectBestApkAsset(assetsArray: JSONArray): GitHubAsset? {
        val candidates = mutableListOf<GitHubAsset>()
        for (i in 0 until assetsArray.length()) {
            val item = assetsArray.optJSONObject(i) ?: continue
            val name = item.optString("name", "").trim()
            val url = item.optString("browser_download_url", "").trim()
            val size = item.optLong("size", -1L)
            val contentType = item.optString("content_type", "").trim().takeIf { it.isNotEmpty() }

            if (!isValidApkAsset(name, url)) continue
            candidates.add(
                GitHubAsset(
                    name = name,
                    browserDownloadUrl = url,
                    sizeBytes = size,
                    contentType = contentType
                )
            )
        }

        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates.first()

        val abis = supportedAbisProvider().map { it.lowercase(Locale.ROOT) }
        val nonDebug = candidates.filterNot { it.name.contains("debug", ignoreCase = true) }
        val pool = nonDebug.ifEmpty { candidates }

        // Prefer universal APK first, then matching device primary ABI, then first valid APK.
        pool.firstOrNull {
            it.name.contains("universal", ignoreCase = true) ||
                it.name.contains("release", ignoreCase = true) && !hasExplicitAbiTag(it.name)
        }?.let { return it }

        for (abi in abis) {
            pool.firstOrNull { it.name.lowercase(Locale.ROOT).contains(abi) }?.let { return it }
        }

        return pool.first()
    }

    private fun hasExplicitAbiTag(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86").any { lower.contains(it) }
    }

    private fun isValidApkAsset(name: String, url: String): Boolean {
        val lowerName = name.lowercase(Locale.ROOT)
        if (!lowerName.endsWith(".apk")) return false
        if (lowerName.endsWith(".zip") || lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz")) {
            return false
        }
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.host.isNullOrBlank()) return false
        return true
    }
}

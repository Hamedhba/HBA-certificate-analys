<!--
  HBA SSL analys | CRT HBA
  README is intentionally Persian-first, followed by English documentation.
-->

<div align="center">

# HBA SSL analys
### ابزار اندرویدی تحلیل و ارزیابی امنیت گواهی‌های SSL/TLS

**بررسی عمیق گواهی‌های X.509، زنجیره اعتماد، تطابق دامنه و وضعیت ابطال با OCSP و CRL**

<p>
  <a href="https://github.com/Hamedhba/HBA-certificate-analys/releases/latest">
    <img src="https://img.shields.io/github/v/release/Hamedhba/HBA-certificate-analys?style=for-the-badge&label=Latest%20Release" alt="Latest Release">
  </a>
  <a href="https://github.com/Hamedhba/HBA-certificate-analys/releases">
    <img src="https://img.shields.io/github/downloads/Hamedhba/HBA-certificate-analys/total?style=for-the-badge&label=Downloads" alt="Total Downloads">
  </a>
  <a href="https://github.com/Hamedhba/HBA-certificate-analys/stargazers">
    <img src="https://img.shields.io/github/stars/Hamedhba/HBA-certificate-analys?style=for-the-badge&label=Stars" alt="GitHub Stars">
  </a>
  <a href="https://github.com/Hamedhba/HBA-certificate-analys/network/members">
    <img src="https://img.shields.io/github/forks/Hamedhba/HBA-certificate-analys?style=for-the-badge&label=Forks" alt="GitHub Forks">
  </a>
  <a href="https://github.com/Hamedhba/HBA-certificate-analys">
    <img src="https://img.shields.io/github/last-commit/Hamedhba/HBA-certificate-analys?style=for-the-badge&label=Last%20Commit" alt="Last Commit">
  </a>
</p>

<p>
  <a href="https://github.com/Hamedhba/HBA-certificate-analys/releases/latest">
    <img src="https://img.shields.io/badge/دانلود-آخرین%20نسخه-2ea44f?style=for-the-badge" alt="Download Latest Version">
  </a>
  <a href="https://github.com/Hamedhba/HBA-certificate-analys">
    <img src="https://img.shields.io/badge/مشاهده-سورس%20کد-181717?style=for-the-badge&logo=github" alt="Source Code">
  </a>
</p>

**نسخه فعلی: 1.0.2** · **نام بسته: `ir.hba.crt`** · **پلتفرم: Android**

</div>

---

## فارسی

### معرفی

**HBA SSL analys** یک برنامه اندرویدی برای تحلیل فنی و ارزیابی امنیت گواهی‌های دیجیتال وب‌سایت‌ها و سرویس‌های مبتنی بر HTTPS است. برنامه با دریافت دامنه یا آدرس سرور، اتصال TLS برقرار می‌کند و اطلاعات گواهی X.509 و زنجیره گواهی‌های دریافتی را استخراج و بررسی می‌کند. علاوه بر مشخصات گواهی، تطابق نام میزبان، اعتبار زنجیره اعتماد و وضعیت ابطال گواهی نیز ارزیابی می‌شود.

هدف برنامه ارائه گزارشی قابل فهم و در عین حال فنی از وضعیت گواهی SSL/TLS است؛ به‌نحوی که مدیران شبکه، کارشناسان امنیت، توسعه‌دهندگان و کاربران فنی بتوانند مشکلات رایج گواهی و پیکربندی TLS را شناسایی کنند.

### امکانات و قابلیت‌ها

#### ۱. دریافت و اتصال به سرور
- پذیرش نام دامنه، آدرس کامل HTTPS، پورت دلخواه و آدرس‌های IPv4 و IPv6.
- پشتیبانی از دامنه‌های بین‌المللی (IDN).
- ارسال SNI هنگام TLS Handshake برای دامنه‌ها.
- نمایش پروتکل TLS و Cipher Suite مذاکره‌شده.
- دریافت زنجیره گواهی ارائه‌شده توسط سرور.

#### ۲. تحلیل گواهی X.509
- نمایش Subject و Issuer و نقش هر گواهی در زنجیره.
- بررسی تاریخ شروع و پایان اعتبار و تعداد روزهای باقی‌مانده.
- نمایش شماره سریال، نسخه X.509 و الگوریتم امضا.
- نمایش اندازه کلیدهای RSA و EC.
- محاسبه اثر انگشت SHA-256 و SHA-1.
- استخراج SAN، Basic Constraints، Key Usage و Extended Key Usage.
- نمایش اطلاعات AIA و CRL Distribution Points.
- نمایش پسوندهای Critical و Non-Critical به همراه داده DER/Base64.
- امکان مشاهده محتوای گواهی در قالب PEM.

#### ۳. بررسی نام میزبان (Hostname Verification)
- بررسی تطابق دامنه یا IP مقصد با گواهی.
- پشتیبانی از SAN برای نام‌های DNS و IP.
- پشتیبانی از Wildcard مطابق محدودیت‌های استاندارد.
- جلوگیری از تطابق نادرست Wildcard چندسطحی.
- استفاده از CN فقط در صورت نبود SAN.

#### ۴. اعتبارسنجی زنجیره اعتماد (Trust Validation)
- اعتبارسنجی گواهی‌ها با مخزن اعتماد سیستم‌عامل اندروید.
- بررسی ترتیب گواهی‌ها و امضاهای زنجیره.
- شناسایی گواهی ریشه و صادرکننده مفقود.
- استفاده از سازوکارهای اعتبارسنجی اندروید بدون غیرفعال‌کردن سراسری بررسی TLS.

#### ۵. بررسی وضعیت ابطال (OCSP / CRL)
- ساخت و ارسال درخواست OCSP.
- بررسی امضای پاسخ OCSP و مجوز پاسخ‌گو.
- کنترل تطابق Certificate ID و تازگی زمانی پاسخ.
- دریافت و بررسی امضای CRL.
- بررسی مجوز CRL Signing، محدوده توزیع، تاریخ انقضا و شماره سریال گواهی.
- نمایش نتیجه وضعیت ابطال در سه حالت:
  - `GOOD` — گواهی طبق پاسخ معتبر، ابطال‌شده نیست.
  - `REVOKED` — گواهی ابطال‌شده گزارش شده است.
  - `UNKNOWN` — وضعیت ابطال قابل تأیید نیست.

#### ۶. گزارش و رابط کاربری
- رابط کاربری فارسی با چیدمان راست‌چین (RTL).
- نمایش خلاصه وضعیت امنیتی و جزئیات فنی.
- گزارش رنگی و قابل انتخاب.
- ذخیره گزارش متنی با کدگذاری UTF-8 از طریق Storage Access Framework اندروید.
- اشتراک‌گذاری گزارش با سایر برنامه‌ها.
- بخش «درباره برنامه» و نمایش نسخه.

### راهنمای استفاده

1. آخرین فایل APK را از بخش **دانلود آخرین نسخه** دریافت کنید.
2. برنامه را روی دستگاه اندرویدی نصب و اجرا کنید.
3. نام دامنه یا آدرس HTTPS سرور را وارد کنید؛ در صورت نیاز پورت را نیز مشخص کنید.
4. تحلیل را اجرا کنید تا اطلاعات گواهی، زنجیره اعتماد، تطابق نام میزبان و وضعیت ابطال نمایش داده شود.
5. در صورت نیاز گزارش را ذخیره یا با ابزارهای دیگر به اشتراک بگذارید.

> برای دریافت زنجیره TLS و بررسی آنلاین OCSP/CRL، دستگاه باید به سرور مقصد و نشانی‌های پاسخ‌گویی مربوط دسترسی شبکه داشته باشد. نتیجه `UNKNOWN` به‌معنای سالم بودن قطعی گواهی نیست؛ ممکن است اطلاعات لازم برای تأیید وضعیت ابطال در دسترس نباشد.

### دانلود و نسخه‌ها

- **[دریافت آخرین نسخه APK از GitHub Releases](https://github.com/Hamedhba/HBA-certificate-analys/releases/latest)**
- [مشاهده تمام نسخه‌ها و تاریخچه تغییرات](https://github.com/Hamedhba/HBA-certificate-analys/releases)
- [دانلود مستقیم APK نسخه 1.0.2](https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v1.0.2/app-release.apk)
- [مشاهده سورس کد](https://github.com/Hamedhba/HBA-certificate-analys)

تعداد دانلودها در نشانگر بالای صفحه از آمار فایل‌های منتشرشده در GitHub Releases دریافت می‌شود و با انتشار نسخه‌های جدید به‌روزرسانی خواهد شد.

### ساخت پروژه از سورس

**پیش‌نیازها**
- JDK 17 یا بالاتر
- Android SDK با API 36
- تنظیم متغیر محیطی `ANDROID_SDK_ROOT`

**اجرای تست‌ها**
```bash
./gradlew :app:testDebugUnitTest
```

**ساخت نسخه Debug**
```bash
./gradlew :app:assembleDebug
```
مسیر خروجی:
```
app/build/outputs/apk/debug/app-debug.apk
```

**ساخت نسخه Release**
```bash
./gradlew :app:assembleRelease
```
برای ساخت APK ریلیز قابل نصب و انتشار، تنظیمات امضای Release باید در محیط ساخت پیکربندی شده باشد.

### فناوری‌ها و اجزای فنی
- Kotlin و Android
- Java X.509 / TLS APIs
- Android Trust Manager و `X509TrustManagerExtensions`
- BouncyCastle برای پردازش و اعتبارسنجی CRL
- Storage Access Framework برای ذخیره گزارش
- Gradle برای ساخت پروژه

### نکات امنیتی و محدودیت‌ها
- این برنامه ابزار تحلیل و عیب‌یابی است و جایگزین ممیزی کامل امنیتی سرور یا ارزیابی جامع پیکربندی TLS نیست.
- نتیجه بررسی به اطلاعاتی که سرور و سرویس‌های OCSP/CRL ارائه می‌کنند و همچنین دسترسی شبکه دستگاه وابسته است.
- وضعیت `UNKNOWN` نباید به‌عنوان تأیید اعتبار گواهی تفسیر شود.
- اطلاعات گزارش را پیش از انتشار عمومی بررسی کنید؛ گزارش ممکن است شامل نام میزبان و جزئیات زیرساخت مقصد باشد.

### مشارکت و گزارش مشکل
برای گزارش خطا، پیشنهاد قابلیت یا مشارکت در توسعه، از بخش [Issues](https://github.com/Hamedhba/HBA-certificate-analys/issues) استفاده کنید.

---

## English

### Overview

**HBA SSL analys** is an Android application for technical inspection and security assessment of HTTPS/TLS certificates. Enter a hostname or HTTPS endpoint to establish a TLS connection, collect the certificate chain, inspect X.509 attributes, verify hostname matching and evaluate certificate trust and revocation status through OCSP and CRL.

The application is designed for network administrators, security engineers, developers and technically advanced users who need a practical certificate inspection and troubleshooting tool.

### Features

**TLS connection and endpoint parsing**
- Hostnames, HTTPS URLs, custom ports, IPv4 and IPv6.
- Internationalized domain names (IDN).
- SNI support during TLS handshake.
- Negotiated TLS protocol and cipher suite information.
- Collection of the certificate chain presented by the server.

**X.509 certificate inspection**
- Subject, Issuer and certificate role.
- Validity period and remaining days.
- Serial number, X.509 version and signature algorithm.
- RSA/EC public-key size.
- SHA-256 and SHA-1 fingerprints.
- SAN, Basic Constraints, Key Usage and Extended Key Usage.
- AIA and CRL Distribution Points.
- Critical and non-critical extensions with DER/Base64 data.
- PEM certificate representation.

**Hostname verification**
- DNS and IP matching through SAN.
- Standards-based wildcard matching.
- Protection against multi-level wildcard mismatches.
- CN fallback only when SAN is absent.

**Certificate trust validation**
- Validation against the Android system trust store.
- Chain ordering and signature checks.
- Root certificate and missing issuer detection.
- Uses Android trust validation mechanisms without globally disabling TLS verification.

**Revocation checking**
- OCSP request generation and response validation.
- OCSP signature, responder authorization, Certificate ID and response freshness checks.
- CRL retrieval and signature validation.
- CRL signing authorization, distribution scope, expiry and certificate serial checks.
- Clear `GOOD`, `REVOKED` and `UNKNOWN` status reporting.

**Reports and user interface**
- Persian RTL interface.
- Security summary and detailed technical output.
- Selectable, color-formatted report.
- UTF-8 text export through Android Storage Access Framework.
- Report sharing with other applications.
- About dialog and app version information.

### Getting Started

1. Download the latest APK from [GitHub Releases](https://github.com/Hamedhba/HBA-certificate-analys/releases/latest).
2. Install and launch the application on your Android device.
3. Enter a hostname or HTTPS URL and specify a custom port if required.
4. Run the analysis to inspect the certificate, trust chain, hostname match and revocation status.
5. Save or share the generated report when needed.

**Network requirement:** The device needs network access to the target server and, when applicable, the OCSP/CRL endpoints. An `UNKNOWN` revocation result does not mean that the certificate is valid; it means revocation status could not be confirmed.

### Download

- [Download the latest APK](https://github.com/Hamedhba/HBA-certificate-analys/releases/latest)
- [Browse all releases and changelogs](https://github.com/Hamedhba/HBA-certificate-analys/releases)
- [Direct APK download — v1.0.2](https://github.com/Hamedhba/HBA-certificate-analys/releases/download/v1.0.2/app-release.apk)
- [Source code](https://github.com/Hamedhba/HBA-certificate-analys)

The download badge at the top displays the cumulative download count reported by GitHub Release assets.

### Build from Source

**Requirements**
- JDK 17+
- Android SDK (API 36)
- `ANDROID_SDK_ROOT` configured

**Run unit tests**
```bash
./gradlew :app:testDebugUnitTest
```

**Build a debug APK**
```bash
./gradlew :app:assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

**Build a release APK**
```bash
./gradlew :app:assembleRelease
```
Release signing must be configured in the build environment to produce a signed distributable APK.

### Technology Stack
- Kotlin and Android
- Java X.509 and TLS APIs
- Android Trust Manager and `X509TrustManagerExtensions`
- BouncyCastle for CRL processing and validation
- Android Storage Access Framework
- Gradle

### Security Notes and Limitations
- This application is an inspection and troubleshooting tool; it is not a substitute for a complete server security audit or comprehensive TLS configuration assessment.
- Results depend on the certificate chain and revocation information exposed by the server and its OCSP/CRL services, as well as device network connectivity.
- `UNKNOWN` must not be interpreted as a successful certificate validation.
- Review reports before sharing them publicly, as they may contain hostnames and infrastructure details.

### Contributing
Bug reports, feature requests and contributions are welcome through [GitHub Issues](https://github.com/Hamedhba/HBA-certificate-analys/issues).

---

<div align="center">

**HBA SSL analys**  
Developed by **H. Bazargani**

[Repository](https://github.com/Hamedhba/HBA-certificate-analys) · [Latest Release](https://github.com/Hamedhba/HBA-certificate-analys/releases/latest) · [Issues](https://github.com/Hamedhba/HBA-certificate-analys/issues)

</div>

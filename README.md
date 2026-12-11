# CRT HBA — آنالیز سرتیفیکیت (TLS / X.509 Certificate Analyzer)

**CRT HBA** یک ابزار تخصصی اندروید برای تحلیل محلی گواهی‌های HTTPS (TLS / X.509)، بررسی تطابق نام میزبان، اعتبارسنجی زنجیره اعتماد سیستم و ارزیابی وضعیت ابطال گواهی از طریق **OCSP** و **CRL** است.

- **Package Name:** `ir.hba.crt`
- **Version:** `1.0.2`
- **Attribution:** `H. Bazargani / CRT HBA`

## ویژگی‌های پیاده‌سازی‌شده

- **پارس دقیق ورودی (`EndpointParser`):** پشتیبانی از نام دامنه، نشانی `https://`، پورت دلخواه (پیش‌فرض 443)، IPv4، IPv6 و دامنه‌های بین‌المللی (IDN)، رد طرح‌های غیرمجاز (`http://` به صورت خودکار تبدیل نمی‌شود)، رد اطلاعات کاربری در نشانی و پورت‌های نامعتبر.
- **جمع‌آوری ایزوله زنجیره TLS (`TlsChainCollector`):** اتصال مستقیم TCP و انجام TLS Handshake با ارسال SNI برای دامنه‌ها، ثبت پروتکل TLS و Cipher Suite و حفظ زنجیره دریافتی بدون غیرفعال‌سازی سراسری اعتبارسنجی TLS.
- **بررسی تطابق نام میزبان (`HostnameVerifierEngine`):** تطابق استاندارد RFC 6125/2818 با SAN (DNS و IP)، پشتیبانی از Wildcard تک‌برچسبی، جلوگیری از تطابق چندسطحی Wildcard، عدم استفاده از CN در حضور SAN و Fallback به CN تنها در نبود SAN.
- **اعتبارسنجی اعتماد و زنجیره (`TrustValidator`):** بررسی زنجیره در برابر مخزن اعتماد سیستم اندروید (`X509TrustManagerExtensions`)، بررسی ترتیب و امضای زنجیره، شناسایی گواهی ریشه و تشخیص صادرکننده مفقود.
- **استخراج کامل مشخصات X.509 (`CertificateInspector`):** نقش گواهی، Subject، Issuer، بازه اعتبار و روزهای باقی‌مانده، شماره سریال Hex، نسخه X.509، الگوریتم و OID امضا، اندازه کلید RSA/EC، اثر انگشت‌های SHA-256 و SHA-1، SAN، Basic Constraints، Key Usage، EKU، AIA، CRL DP، پسوندهای Critical/Non-Critical با مقدار DER/Base64 و قالب PEM.
- **بررسی ابطال رمزنگاری‌شده (`OcspChecker`, `CrlChecker`, `IssuerDiscovery`):** ساخت و ارسال درخواست OCSP، بررسی امضای پاسخ، مجوز `id-kp-OCSPSigning` پاسخ‌گو، تطابق `CertificateID`، تازگی زمانی و پسوندهای Critical؛ دانلود و بررسی امضا، `cRLSign`، محدوده `IssuingDistributionPoint`، انقضا و شماره سریال در CRL با استفاده از BouncyCastle.
- **بازیابی امن HTTP (`SafeHttpClient`):** محدودیت فقط HTTP/HTTPS، تایم‌اوت ۵ ثانیه، مهلت کلی ۲۰ ثانیه، حداکثر ۴ ریدایرکت کنترل‌شده با جلوگیری از حلقه و محدودیت حجم پاسخ.
- **رابط کاربری RTL فارسی و خروجی گزارش:** تم سرمه‌ای تیره و طلایی، نمایش خلاصه امنیتی سه‌وضعیتی ابطال (`GOOD` / `REVOKED` / `UNKNOWN`)، گزارش رنگی و قابل انتخاب، ذخیره UTF-8 با SAF (`CRT-HBA-report.txt`)، اشتراک‌گذاری و دیالوگ «درباره».

## دستورالعمل ساخت (Build Instructions)

1. اطمینان حاصل کنید JDK 17+ و Android SDK (API 36) در محیط تنظیم شده‌اند (`ANDROID_SDK_ROOT`).
2. اجرای تست‌های واحد و Robolectric:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
3. ساخت APK دیباگ:
   ```bash
   ./gradlew :app:assembleDebug
   ```
   مسیر خروجی: `app/build/outputs/apk/debug/app-debug.apk`
4. ساخت APK ریلیز (در صورت تنظیم متغیرهای امضا):
   ```bash
   ./gradlew :app:assembleRelease
   ```

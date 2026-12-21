# Pooyan TV 0.9.9 Final Optimization (64)

نسخهٔ بهینه‌سازی‌شدهٔ Android TV بر پایهٔ ۰٫۹٫۸ با حفظ کامل سازگاری درجا (`com.pooyan.namakadetv.dev083catalog` برای debug، `com.pooyan.namakadetv.preview098cinema` برای playbackPreview و `com.pooyan.namakadetv.tv` برای release). تمامی قابلیت‌های فعلی، ظاهر سینمایی، کنترل ریموت D-pad، پخش FarsiPlex با انتخاب کیفیت هوشمند، پروفایل‌ها، تاریخچه، تنظیمات و قواعد آنلاین امضاشده (RSA-3072) حفظ شده‌اند.

## مهم‌ترین اصلاحات و بهینه‌سازی‌ها در ۰٫۹٫۹

- **امنیت شبکه و SSRF:** سخت‌گیرانه‌سازی پارس آدرس‌های هگز/علامت‌دار IPv4 و IPv6، همسان‌سازی نرمال‌سازی میزبان در `NetworkGuard`، افزودن گارد میزبان عمومی روی لینک زیرنویس دستی، و جلوگیری از لوپ ریدایرکت در Worker.
- **پایداری و جلوگیری از کرش:** محافظت از تمام `ExecutorService`ها در برابر `RejectedExecutionException` پس از بسته شدن صفحه، بررسی وضعیت چرخهٔ حیات Activity پیش از اجرای callbackهای UI، رفع خطر `NullPointerException` در `getRawPath()` و `DiscoveryPolicy.surprise`، و بستن کامل دیالوگ‌های `PlayerActivity` در `onDestroy()`.
- **مصرف RAM و سرعت روی Android TV:** حذف ایجاد مکرر Storeها داخل حلقه‌های UI و تیک ۵۰۰ میلی‌ثانیه‌ای پلیر، بهینه‌سازی `isFavorite`، لغو به‌موقع تایمرهای `Handler` در `UnifiedRepository`، محدود کردن رشد نقشهٔ `variants`، انتقال محاسبه و پاک‌سازی کش دیسک به پس‌زمینه در `MaintenanceActivity`، و محدودسازی سخت حافظه در `resolver-worker`.
- **پخش، کاتالوگ و تاریخچه:** جلوگیری از صفر شدن ناخواستهٔ پیشرفت ذخیره هنگام بافر اولیه، حفظ حالت کیفیت خودکار پس از Failover/Refresh، پشتیبانی از UTF-8 BOM در مانیفست HLS، رفع شکست پارس پیکربندی JWPlayer در حضور کامنت JS، تطبیق دقیق وضعیت تماشا بر اساس شناسهٔ نرمال‌شده، و تطابق کامل برچسب منابع در `SourceHealth`.
- **آپدیت و قواعد امضاشده:** حفظ کلید عمومی پین‌شدهٔ RSA-3072، ضدبازپخش (anti-replay) و بازگشت تنظیمات (`rollback`)، و مقایسهٔ امضاهای APK بدون وابستگی به ترتیب.

جزئیات کامل تغییرات در `docs/V099_FINAL_OPTIMIZATION_FA.md` ثبت شده است.

## ساخت و تست

به JDK 17، پلتفرم Android 35، ابزار ساخت 35.0.0 و برای تست Worker به Node.js 22 نیاز دارید:

```bash
node --test resolver-worker/resolver.test.mjs
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
```

خروجی پیش‌فرض در `app/build/outputs/apk/debug/app-debug.apk` است. در GitHub Actions، پس از موفقیت ساخت، بستهٔ `Pooyan-TV-debug-apk` شامل فایل نصب و `SHA256SUMS.txt` تولید می‌شود.

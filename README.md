# Pooyan TV 0.9.11 — Mobile Player Fix (66)

نسخهٔ **0.9.11 (Mobile Player Fix)** بر پایهٔ **v0.9.10 Tazhib Gold Verified** با حفظ کامل ظاهر طلایی تذهیب، رفتار ریموت Android TV، موتور پخش Media3، منابع، امنیت، آپدیت خودکار OTA، شناسهٔ بسته‌ها (`com.pooyan.namakadetv.dev083catalog`، `com.pooyan.namakadetv.preview098cinema`، `com.pooyan.namakadetv.tv`)، امضای دیجیتال، تاریخچه و تنظیمات کاربران.

## تغییر اصلی نسخهٔ ۰٫۹٫۱۱

- **رفع مشکل لمسی پلیر روی گوشی‌های اندرویدی (`PlayerOverlayTouchPolicy` + `PlayerActivity`):**
  - پس از محو شدن خودکار کنترل‌های پخش، یک لمس ساده (Single Tap) روی ویدئو تمام کنترل‌ها، تایم‌لاین و اطلاعات فیلم (`topPanel` و `timelinePanel`) را بلافاصله برمی‌گرداند.
  - لمس دوباره روی ناحیهٔ خالی ویدئو هنگام پخش، کنترل‌ها را تمیز مخفی می‌کند و چرخه‌های متوالی نمایش/مخفی‌سازی در پخش‌های طولانی کاملاً پایدارند.
  - کشیدن روان تایم‌لاین (`SeekBar`) روی صفحات لمسی بدون ارسال درخواست‌های تکراری در حین کشیدن، با پیش‌نمایش آنی زمان و ثبت دقیق هنگام رها کردن انگشت.
  - بازنشانی تایمر ۹ ثانیه‌ای مخفی‌سازی خودکار پس از هر تعامل، و جلوگیری قطعی از مخفی شدن کنترل‌ها هنگام کشیدن تایم‌لاین، لمس روی نوار کنترل، توقف پخش یا باز بودن هر دیالوگ (و تنظیم مجدد تایمر پس از بسته شدن دیالوگ).
  - حفظ صددرصدی کنترل ریموت D-pad و فوکوس Android TV بدون هیچ تداخل.

جزئیات کامل در `docs/V0911_MOBILE_PLAYER_FIX_FA.md`.

## ساخت و تست

```bash
node --test resolver-worker/resolver.test.mjs
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug assemblePlaybackPreview assembleRelease assembleDebugAndroidTest
```

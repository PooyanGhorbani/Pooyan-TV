# Pooyan TV 0.9.11 — Mobile Player Fix (versionCode 66)

این نسخه مستقیماً بر پایهٔ `v0.9.10 Tazhib Gold Verified (65)` ساخته شده و مشکل بازنگشتن کنترل‌های پلیر پس از محو شدن خودکار روی گوشی‌های لمسی اندرویدی را به‌طور ریشه‌ای برطرف می‌کند. هیچ تغییر ظاهری، وابستگی جدید یا تغییری در شناسه‌ها، امضا، تاریخچه یا رفتار ریموت Android TV ایجاد نشده است.

## ریشهٔ مشکل در نسخهٔ ۰٫۹٫۱۰
1. `PlayerActivity` با `playerView.setUseController(false)` کنترلر پیش‌فرض Media3 را غیرفعال کرده بود و تنها `dispatchKeyEvent` (ویژهٔ کلیدهای ریموت Android TV) را مدیریت می‌کرد؛ هیچ شنوندهٔ لمسی (`dispatchTouchEvent` یا `OnTouchListener`) روی صفحهٔ ویدئو وجود نداشت، بنابراین پس از اجرای تایمر ۹ ثانیه‌ای `hideControls`، لمس صفحه روی موبایل هیچ واکنشی نداشت.
2. تایمر `hideControls` باز بودن دیالوگ‌ها (`advancedDialog`، `activeDialog`، `nextDialog`، `resumeDialog`) یا لمس جاری کاربر روی نوار کنترل را بررسی نمی‌کرد و در `onIsPlayingChanged(true)` نیز پس از بافرینگ اولیه یا مکث/پخش مجدد، تایمر به‌طور تضمینی بازنشانی نمی‌شد.
3. کشیدن انگشت روی `SeekBar` در هر حرکت `onProgressChanged` مستقیماً `player.seekTo(...)` صدا می‌زد که روی فایل‌های MP4 از راه دور باعث لرزش و درخواست‌های پیاپی می‌شد.

## اصلاحات اعمال‌شده در ۰٫۹٫۱۱
- **`PlayerOverlayTouchPolicy.java` (جدید — جاوای خالص):** ماشین حالت مستقل برای تشخیص لمس تک‌ضربه (single tap) در برابر کشیدن (drag)، فشار طولانی (> ۵۰۰ms) و چندلمسی (multi-touch)، تفکیک لمس داخل/خارج از نوار کنترل، و شرط جامع `canAutoHide(...)`.
- **`PlayerActivity.java`:**
  - پیاده‌سازی `dispatchTouchEvent(MotionEvent)` برای بازگرداندن فوری `topPanel` و `timelinePanel` با یک لمس روی ویدئو هنگام مخفی بودن، مخفی‌سازی تمیز با لمس ناحیهٔ خالی هنگام پخش، و توقف/بازنشانی تایمر هنگام لمس داخل کنترل‌ها.
  - مدیریت روان کشیدن `SeekBar` (نمایش آنی زمان پیش‌نمایش در حین کشیدن، ممانعت از مخفی‌سازی، و اعمال یک `seekTo` + `saveProgress` + بازنشانی تایمر هنگام رها کردن).
  - ردیابی تمام دیالوگ‌ها با `watchDialog(...)` برای توقف تایمر هنگام باز بودن دیالوگ و بازنشانی خودکار پس از بسته شدن آن، و همگام‌سازی تایمر با `onIsPlayingChanged(boolean)`.
  - بازگرداندن `immersive()` در `onWindowFocusChanged(true)`.
  - حفظ کامل رفتار `dispatchKeyEvent` و فوکوس D-pad برای Android TV.
- **ارتقای نسخه:** `versionName '0.9.11'` و `versionCode 66`.
- **تست‌های رگرسیون:** افزودن `MobilePlayerTouchTest.java` (تست واحد ماشین حالت + تست Robolectric روی `PlayerActivity` برای لمس موبایل، چرخه‌های مکرر نمایش/مخفی‌سازی، اسکراب تایم‌لاین، دیالوگ‌ها و کلیدهای ریموت Android TV).

# Pooyan TV 0.9.10 — Tazhib Gold (65)

نسخهٔ **Tazhib Gold** از Pooyan TV برای Android TV با طراحی الهام‌گرفته از **تذهیب و اسلیمی شب‌رنگ ایرانی**، منوهای خلوت و بدون تکرار، حفظ کامل سازگاری درجا (`com.pooyan.namakadetv.dev083catalog` برای debug، `com.pooyan.namakadetv.preview098cinema` برای playbackPreview و `com.pooyan.namakadetv.tv` برای release) و حفظ کامل پروفایل‌ها، تاریخچه، OTA و قواعد آنلاین امضاشده (RSA-3072).

## تازه‌های نسخهٔ ۰٫۹٫۱۰

- **تم اختصاصی «تذهیب و اسلیمی شب‌رنگ»:** پس‌زمینهٔ زغالی گرم (`#0E0B09`)، رنگ تاکیدی طلایی شامپاینی (`#E0B04F`)، شمسهٔ وکتور کنار برند (`ic_brand_shamseh`)، اسلیمی بسیار محو در گوشه‌ها (`bg_eslimi_corner`)، جداکنندهٔ تذهیب کنار تیتر ردیف‌ها (`ic_tazhib_divider`) و قاب فوکوس طلایی دوگانه دور پوستر انتخاب‌شده (`bg_poster_focus_gold`) با فونت فارسی `Noto Sans Arabic UI`.
- **خلوت‌سازی واقعی منوها و دکمه‌ها (بدون حذف هیچ قابلیت):**
  - **صفحهٔ خانه:** حذف دکمهٔ معلق «امشب چی ببینم؟» از وسط ردیف‌ها (انتقال به صفحهٔ جست‌وجو) و مخفی‌سازی خودکار «ادامهٔ تماشا» هنگام خالی بودن.
  - **صفحهٔ جزئیات:** جمع‌کردن ۲ ردیف شلوغ در **یک ردیف ۳ دکمه‌ای تمیز** (`▶ پخش` طلایی، `♡ لیست من` و `⋯ بیشتر` شامل انتخاب منبع، DeepSeek، لینک مجاز، تریلر، دنبال‌کردن، بعداً ببینم و مجموعه‌ها).
  - **تنظیمات:** حذف کامل منوی تکراری ۱۸ گزینه‌ای «تنظیمات قدیمی» و چیدمان در **۴ دستهٔ شفاف** (`پروفایل و ظاهر`، `پخش و تاریخچه`، `آپدیت و پشتیبان`، `ابزارهای پیشرفته`).
- **حفظ کامل بهینه‌سازی‌های ۰٫۹٫۹:** `RecyclerView` + `DiffUtil` + اسکرول بی‌نهایت، کش دیسک و RAM پوسترها (`RGB_565` + `OkHttp`)، کش `LibraryStore` / `CatalogFirstSeen` / جزئیات سریال، `Watch Next`، `SeekDebouncer`، `AudioFocus` + `MediaSession` + Auto Frame Rate، پیش‌بارگذاری قسمت بعد، `CrashRecorder` و خط لولهٔ R8/OTA.

جزئیات کامل در `docs/V0910_TAZHIB_GOLD_FA.md`.

## ساخت و تست

```bash
node --test resolver-worker/resolver.test.mjs
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug assemblePlaybackPreview assembleRelease assembleDebugAndroidTest
```

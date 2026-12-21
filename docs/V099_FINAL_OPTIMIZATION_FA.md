# Pooyan TV 0.9.9 Final Optimization (versionCode 64)

این نسخه روی پایهٔ `0.9.8 (63)` با تمرکز بر **امنیت، پایداری، سرعت، مصرف RAM و رفع باگ‌های پنهان** آماده شده است. هیچ قابلیتی حذف نشده و شناسهٔ بسته‌ها (`com.pooyan.namakadetv.dev083catalog`، `com.pooyan.namakadetv.preview098cinema`، `com.pooyan.namakadetv.tv`)، قالب داده‌های کاربران و امضای RSA-3072 قواعد آنلاین بدون تغییر حفظ شده‌اند.

## خلاصهٔ تغییرات کلیدی

### ۱. امنیت و شبکه
- **`NetworkAddressPolicy`**: مسدودسازی اعداد منفی یا دارای کاراکتر غیرهگز در فرم‌های هگز IPv4 (`0x-1`) و گروه‌های IPv6 (`[-1::1]`).
- **`NetworkGuard`**: همسان‌سازی نرمال‌سازی میزبان (حذف فاصله، نقطهٔ پایانی و براکت) با `NetworkAddressPolicy`.
- **`PlayerActivity`**: اعتبارسنجی میزبان عمومی (`NetworkAddressPolicy.isPublicHost`) هنگام افزودن لینک زیرنویس دستی HTTPS.
- **`UpdaterActivity`**: مسدودسازی هدر `Location` خالی در ریدایرکت‌ها و مقایسهٔ مجموعه‌ای (مستقل از ترتیب) گواهی‌های امضای APK.
- **`AiResolverClient`**: جلوگیری از حذف فیلد `title` هنگام مقدار `null`.

### ۲. پایداری، چرخهٔ حیات و جلوگیری از کرش
- افزودن گارد `closed` / `isShutdown()` و بررسی `!isFinishing() && !isDestroyed()` در `FarsiPlexRepository`، `NamakadeRepository`، `StremioAddonRepository`، `ArchiveMoviesRepository`، `MovielandRepository`، `CatalogImages`، `MainActivity`، `PlayerActivity`، `UpdaterActivity`، `BackupActivity` و `MaintenanceActivity`.
- رفع خطر `NullPointerException` در `FarsiPlexPlayback.allowedLink`، `FarsiPlexQuality.read`، `MediaProbe.providerMp4`، `FarsiPlexSources.add` و `DiscoveryPolicy.surprise`.
- ردیابی و بستن تمام دیالوگ‌های فعال در `PlayerActivity.onDestroy()` برای جلوگیری از `WindowLeaked`.
- مقاوم‌سازی بازگردانی (rollback) در `FamilyBackup.importAll()` در برابر خطای I/O.

### ۳. کارایی، مصرف RAM و UI ریموت
- **`UnifiedRepository`**: لغو فوری تایمرهای ۲۰ و ۳۵ ثانیه‌ای پس از اتمام درخواست، سقف ۲۰۰ تایی برای `variants`، اصلاح شرط eviction در `cache`/`detailIndex` و ثبت خطای `e5` برای منبع پنجم.
- **`MainActivity`**: حذف ساخت مکرر `UltimateKidMode` و `UltimateWatchlist` در حلقه‌ها، بهینه‌سازی `isFavorite` بدون پارس کل مدل، ریست و بازیابی تمیز فوکوس در `backToList()`، خواندن نسخه از `BuildConfig.VERSION_NAME`.
- **`PlayerActivity`**: استفادهٔ مجدد از یک نمونهٔ `UltimateSkipStore` به‌جای ساخت و پارس مکرر در تیک ۵۰۰ میلی‌ثانیه‌ای.
- **`MaintenanceActivity` و `BackupActivity`**: انتقال پیمایش و پاک‌سازی کش دیسک به ترد پس‌زمینه و تنظیم فوکوس اولیهٔ ریموت.
- **`UpdaterActivity`**: استفاده از یک `Handler` اشتراکی به‌جای ساخت مکرر در `notifyWhenForeground`.
- **`CatalogImages`**: اعمال فوری تصویر روی `ImageView` متصل (با بررسی `Binding` و `WeakReference`)، رد تصاویر خراب (`outWidth <= 0`) و پاک‌سازی `inFlight` در خطای submit.

### ۴. پخش، کاتالوگ و تاریخچه
- **`PlayerActivity`**: جلوگیری از صفر شدن پیشرفت ذخیره‌شده در `UltimateProgressStore` هنگام `position <= 0` در حالت بافر، حفظ `automaticQuality` پس از بازیابی/تغییر خودکار منبع، افزودن fallback برای `Referer` و anchor کیفیت خودکار.
- **`MediaProbe`**: حذف UTF-8 BOM پیش از تشخیص `#EXTM3U`.
- **`FarsiPlexSources`**: رد کردن کامنت‌های جاوااسکریپت (`//` و `/* ... */`) در `objectEnd`.
- **`FarsiPlexRepository`**: پشتیبانی از ریدایرکت هم‌دامنهٔ HTTPS و بررسی `text/html` در `search()`.
- **`CatalogMetadata` / `MovielandCatalog` / `StremioAddonRepository` / `ImageUrlPolicy`**: جلوگیری از پاک شدن متادیتای موجود با مقادیر خالی/صفر/`null`، اصلاح `"director": []`، و مقایسهٔ بدون حساسیت به حروف بزرگ/کوچک برای پوسترهای Movieland.
- **`LibraryStore` / `SourceHealth` / `CinemaDiagnostics`**: اعتبارسنجی URL در `complete()`، اصلاح برچسب میزبان‌های Namakade و `www.farsiplex.com`، و چاپ نام میزبان پیش از DNS lookup در گزارش سلامت.

### ۵. Cloudflare Resolver Worker (`resolver-worker/`)
- ارتقای نسخه به `0.9.9`.
- جلوگیری از حلقهٔ ریدایرکت روی هدر `Location` خالی در `fetchPublicHtml` و `checkMedia`.
- اعمال سقف سخت حافظه (`maxKeys`) در `createLimiter` و جلوگیری از حذف نابجای کلید دیگر هنگام آپدیت کلید موجود در `createTtlCache`.
- پشتیبانی دقیق از `MEDIA_ALLOWED_HOSTS=""` با عملگر `??`.

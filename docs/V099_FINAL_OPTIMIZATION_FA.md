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

### ۶. اصلاحات و پایدارسازی جریان OTA (`UpdaterActivity` / `SourceRules` / CI)
- **`UpdaterActivity`**: حذف race condition و احتمال قفل شدن `busy = true` در مسیر `auto_download_update` با اجرای اتمی دانلود در همان صف `io` و تضمین بازنشانی در `finally`.
- **`UpdaterActivity`**: کش کردن امنِ درون‌حافظه‌ایِ آخرین نسخهٔ تأییدشدهٔ `maybeNotify` (حداکثر ۱۲۰ ثانیه، بدون خواندن از Intent) برای حذف درخواست تکراری به `api.github.com` هنگام کلیک روی «دانلود و آپدیت».
- **`UpdaterActivity`**: افزودن هدرهای استاندارد GitHub API (`Accept` و `X-GitHub-Api-Version`)، افزایش مهلت خواندن دانلود APK به ۳۰ ثانیه، پشتیبانی از لغو فوری هنگام `onDestroy()`، نمایش درصد پیشرفت دانلود، رفع نمایش رشتهٔ `"null"` در توضیحات انتشار، افزودن `ClipData` برای سازگاری FileProvider روی Android TV، ذخیره و بازیابی `pendingInstall` همراه با اعتبارسنجی مجدد پس از بازگشت از تنظیمات مجوز نصب، و بستن تمام دیالوگ‌ها در `onDestroy()`.
- **`SourceRules`**: ثبت `last_checked` فقط پس از دریافت موفق (HTTP 200) تا قطع موقت اینترنت هنگام بوت تلویزیون باعث تعویق ۲۴ ساعته نشود، و افزودن هدر `User-Agent`.
- **`app/build.gradle` و `.github/workflows/ci.yml`**: استفاده از `signingConfigs.preview` برای `playbackPreview` در صورت وجود کلید ثابت در CI تا بستهٔ `-cinema.apk` قابلیت ارتقای درجا با OTA را حفظ کند.
- **`BackupActivity` و `MaintenanceActivity`**: ردیابی و بستن دیالوگ فعال در `onDestroy()` برای جلوگیری از `WindowLeaked`.
- **`StremioAddonRepository`، `ArchiveMoviesRepository` و `PublicTitleMetadata`**: جلوگیری از تبدیل مقادیر JSON `null` به رشتهٔ `"null"` در اندروید.

### ۷. بهینه‌سازی سرعت و مصرف RAM (کش دیسک پوستر + Seek Debounce + RecyclerView)
- **کش دیسک پوستر و نصف‌کردن حافظهٔ JPEG (`PosterDiskCache` / `CatalogImages` / `MaintenanceActivity`):**
  - افزودن کش دیسک خصوصی با نام فایل SHA-256، نوشتن اتمی (`.tmp` + `renameTo`)، سقف ۳۶ مگابایت / ۴۰۰ فایل و انقضای ۷ روزه با حذف LRU در `cache/posters/`.
  - دیکود تصاویر JPEG بدون شفافیت با `Bitmap.Config.RGB_565` (نصف شدن مصرف RAM پوسترها از ۴ بایت به ۲ بایت بر پیکسل) و اعمال فوری کش RAM در `CatalogImages.load()` برای حذف پرش تصویر هنگام اسکرول.
  - پاک‌سازی کامل کش دیسک و RAM پوسترها از طریق «پاک‌سازی حافظهٔ موقت» در `MaintenanceActivity`.
- **بافرکردن کلیدهای جلو/عقب زدن (`SeekDebouncer` / `PlayerActivity`):**
  - تجمیع فشارهای پیاپی ریموت (`DPAD_LEFT`/`RIGHT`، `FF`/`REW`، دکمه‌های `− ۱۰` و `+ ۳۰`) با تأخیر ۳۵۰ میلی‌ثانیه و نمایش پیش‌نمایش آنی زمان و میزان پرش (`+30 ثانیه` / `+01:00`) روی نوار پخش؛ اجرای تنها یک `player.seekTo` و یک `saveProgress` پس از توقف فشار کلید.
  - اعمال فوری پرش معلق پیش از `togglePlayback`، `onStop`، تغییر کیفیت و بازسازی پلیر، و حفظ رفتار فوری `seekBy` برای سازگاری با تست‌های خودکار.
- **بازیافت ViewHolder با `RecyclerView` (`PosterRecyclerAdapter` / `PosterGridPolicy` / `MainActivity` / `app/build.gradle`):**
  - افزودن صریح `androidx.recyclerview:recyclerview:1.3.2`.
  - تبدیل گریدهای بزرگ (مرور فیلم/سریال، نتایج جست‌وجو، فهرست من، مجموعه‌ها) به `RecyclerView` با `GridLayoutManager` و ارتفاع محدودشده به viewport برای بازیافت واقعی کارت‌ها.
  - تبدیل ریل‌های افقی صفحهٔ خانه به `RecyclerView` افقی با `RecycledViewPool` اشتراکی و به‌روزرسانی درجا بدون بازسازی ویوها، و استفاده از `RecyclerView` برای فصل‌های پرقسمت (`> 20` قسمت) در صفحهٔ جزئیات.
  - آزادسازی فوری تصویر در `onViewRecycled` با `CatalogImages.clear(view)` و حفظ کامل چیدمان و حرکت D-pad ریموت.

### ۸. جهش سرعت درک‌شده و آماده‌سازی انتشار ۱.۰ (بدون تغییر در `PlayerActivity`)
- **تحویل تدریجی سریع در `UnifiedRepository` (`ProgressiveDeliveryPolicy`):**
  - حذف قفل انتظار `finalOnly = true` در `list()` و `search()`؛ به محض رسیدن پاسخ اولین منبع غیرخالی، پس از پنجرهٔ کوتاه ۳۵۰ میلی‌ثانیه‌ای (`COALESCE_MS`) نتایج فوراً به UI تحویل داده می‌شوند و منابع کندتر در ادامه به‌صورت بدون تکرار (`ProgressiveDeliveryPolicy.signature`) ادغام می‌شوند.
  - کش نتایج فقط پس از اتمام کامل همهٔ منابع ثبت می‌شود تا کش ناقص ذخیره نشود.
- **جست‌وجوی فوری محلی در پس‌زمینه (`LocalCatalogSearch` / `MainActivity`):**
  - اجرای جست‌وجوی محلی روی کاتالوگ حافظه و `UltimateCatalogCache` به‌صورت فوری روی ترد `localIo` و نمایش آنی نتایج کش‌شده پیش از پاسخ شبکه؛ سپس ادغام بدون تکرار با نتایج آنلاین.
- **`DiffUtil` در `PosterRecyclerAdapter` و بازاستفادهٔ درجا از گریدها:**
  - جایگزینی `notifyDataSetChanged()` با `DiffUtil.calculateDiff(new PosterDiffCallback(...))` و بازاستفادهٔ درجا از `RecyclerView` گرید در `showGrid()`، `renderBrowsePages()` و `renderFilteredSearch()` برای حذف پرش تصویر و حفظ فوکوس ریموت.
- **مسیر دائمی قواعد امضاشده در `SourceRules`:**
  - تنظیم شاخهٔ دائمی `main` به‌عنوان آدرس اصلی (`PRIMARY_CONFIG`) همراه با fallback امن به شاخهٔ `fix/pooyan-tv-0.9.8-cinema` در صورت HTTP 404؛ هر دو با همان کلید عمومی پین‌شدهٔ RSA-3072 و ضدبازپخش بررسی می‌شوند.
- **فعال‌سازی R8 برای بیلد `release` (`app/build.gradle` + `app/proguard-rules.pro`):**
  - فعال کردن `minifyEnabled true` و `shrinkResources true` فقط برای `release` (با حفظ `debug` و `playbackPreview` بدون minify برای سازگاری با تست‌ها).
- **ماژولارسازی و پاک‌سازی مخزن:**
  - استخراج `TitleKindResolver`، `FavoritesStore`، `SearchHistoryStore` و `LocalCatalogSearch` از `MainActivity`.
  - حذف دو فایل ZIP متروکه در ریشه (`Pooyan-TV-v0.1-public-ready.zip` و `Pooyan-TV-v0_2-Native-Cinema-source-fixed.zip`) و ۴ فایل تست متروکه در `tests/`.
  - افزودن تست‌های `V100ReadinessTest` و `UpdaterOtaRobolectricTest`.

### ۹. بستهٔ سرعت و پایداری Android TV و آماده‌سازی کامل انتشار ۱.۰
- **کش حافظه‌ای `LibraryStore`**: کش فهرست‌های پارس‌شده کلیدخورده به رشتهٔ JSON خام (`WeakHashMap<SharedPreferences, Map<String, CachedList>>`) با بازگرداندن کپی ایمن و همگام‌سازی خودکار بین نمونه‌های مختلف؛ حذف پارس تکراری JSON روی Main Thread.
- **کش کوتاه‌مدت جزئیات سریال (`DetailCache` / `UnifiedRepository`)**: کش LRU محدود به ۴۸ سریال با اعتبار ۳ دقیقه، صرفاً برای متادیتا و فهرست قسمت‌ها (بدون کش کردن لینک‌های کوتاه‌عمر پخش) برای بازگشت آنی از قسمت‌ها به صفحهٔ سریال.
- **اسکرول بی‌نهایت (`InfiniteScrollPolicy` / `MainActivity`)**: بارگذاری خودکار صفحهٔ بعدی در مرور فیلم و سریال به محض رسیدن اسکرول یا فوکوس D-pad به ردیف پایانی، با حفظ دکمهٔ دستی به‌عنوان fallback.
- **مدیریت حافظه و بازیابی شبکه (`onTrimMemory` / `onLowMemory` / `NetworkCallback`)**: آزادسازی کش RAM پوسترها، `sharedPosterPool` و کش‌های موقت در فشار حافظه؛ بازبارگذاری خودکار صفحهٔ خانه/مرور پس از وصل شدن مجدد Wi-Fi روی Android TV به همراه دکمهٔ «تلاش مجدد» روی ریل‌های ناموفق.
- **تفکیک دیالوگ‌ها و حذف نشت پنجره (`DialogTracker` / `SettingsDialogs` / `ProfileDialogController`)**: جداسازی کامل دیالوگ‌های تنظیمات، PIN، پروفایل، شخصی‌سازی خانه، Stremio، AI و سلامت شبکه از `MainActivity` و بستن تضمینی تمام دیالوگ‌های باز در `onDestroy()`.
- **CI و انتشار رسمی OTA (`.github/workflows/ci.yml` و `.github/workflows/release.yml`)**: افزودن بررسی خودکار `assembleRelease` (تست R8/ProGuard) به `ci.yml` و ایجاد workflow دستی انتشار امضاشدهٔ OTA برای کانال‌های `preview`، `cinema` و `stable` با بررسی گواهی، `aapt`، `apksigner` و تولید `SHA256SUMS.txt`.

### ۱۰. تکمیل تجربهٔ بومی Android TV، شبکهٔ HTTP/2، پلیر هوشمند و عیب‌یابی میدانی
- **فونت فارسی خوانا برای تلویزیون (`res/font/pooyan_persian_*` + `TvUi`)**: افزودن دو وزن Regular و Bold از فونت `Noto Sans Arabic UI` (مجوز آزاد SIL OFL) و بارگذاری کش‌شده در `TvUi.text(...)` با fallback ایمن به `Typeface.DEFAULT`.
- **ردیف «ادامهٔ تماشا» روی هوم اصلی تلویزیون (`WatchNextPublisher` + `AndroidManifest` + `MainActivity.onNewIntent`)**: انتشار خودکار آثار نیمه‌تمام روی Watch Next (با `androidx.tvprovider:tvprovider:1.0.0`)، فقط با شناسهٔ صفحهٔ عمومی (`pooyantv://open`) و بدون ذخیرهٔ لینک پخش موقت؛ حذف خودکار پس از اتمام یا پاک‌سازی تاریخچه و احترام کامل به حالت خانوادگی.
- **پیشنهادهای آنی هنگام تایپ در جست‌وجو (`MainActivity.attachLiveSuggestions`)**: نمایش تا ۵ پیشنهاد فوری از کاتالوگ حافظه (با debounce 150ms و بدون درخواست شبکه) زیر کادر جست‌وجو.
- **کلاینت مشترک `OkHttp` (HTTP/2 + Connection Pooling) در `CatalogImages`**: جایگزینی `HttpURLConnection` پوسترها با یک `OkHttpClient` اشتراکی (`okhttp:4.12.0`) با حفظ کامل کنترل دستی ریدایرکت‌ها، allowlist میزبان و سقف حجم ۲٫۲ مگابایت.
- **حذف ساخت مکرر Storeها در `MainActivity` و کش `CatalogFirstSeen`**: تبدیل `libraryStore`، `kidMode`، `watchlistStore` و `progressStore` به فیلدهای profile-scoped (به‌روزشده در `switchProfile`) و افزودن کش حافظه‌ای ایمن به `CatalogFirstSeen`.
- **ارتقای پلیر بدون تغییر زیرنویس (`PlayerActivity` + `NextEpisodePrefetchPolicy`)**:
  - فعال‌سازی `AudioFocus` (`setAudioAttributes(..., true)`) و اتصال `MediaSession` (`media3-session:1.6.1`) با آزادسازی کامل در `onStop()` و بازسازی پلیر.
  - فعال‌سازی تطبیق نرخ فریم بدون پرش (`VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS`).
  - پیش‌بارگذاری پس‌زمینهٔ لینک قسمت بعدی در ۲ دقیقهٔ پایانی هر قسمت برای شروع آنی قسمت بعد.
- **ثبت محلی آخرین کرش (`CrashRecorder` + `MaintenanceActivity`)**: ثبت ایمن و بدون اطلاعات محرمانهٔ آخرین کرش غیرمنتظره (حذف کامل پیام استثنا/URL/توکن) و امکان مشاهده و پاک‌سازی آن در مرکز تنظیمات.

package com.pooyan.namakadetv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** GitHub stable-release updates and user-selected APKs; install requires Android consent. */
public final class UpdaterActivity extends Activity {
    private static final int API_LIMIT = 400000;
    private static final int PICK_APK = 8841;
    private static final long NOTIFIED_CACHE_TTL_MS = 120_000L;
    private static final String STATE_PENDING_INSTALL = "pending_install_verified_apk";
    private static final java.util.Set<String> prompted =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private static final Object NOTIFIED_LOCK = new Object();
    private static Release cachedNotifiedRelease;
    private static String cachedNotifiedPackage = "";
    private static long cachedNotifiedAtMs;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    /** One shared daemon thread for the start-up update check (no thread per MainActivity.onCreate). */
    private static final ExecutorService STARTUP = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pooyan-update-startup");
        t.setDaemon(true);
        return t;
    });
    private TextView status;
    private Button check, choose;
    private AlertDialog activeDialog;
    private volatile boolean busy;
    private File pendingInstall;

    static final class Release {
        String tag, url, sha, name, notes;
        boolean ready;
    }

    private AlertDialog trackDialog(AlertDialog dialog) {
        if (activeDialog != null && activeDialog != dialog) {
            try { activeDialog.dismiss(); } catch (Exception ignored) { }
        }
        activeDialog = dialog;
        return dialog;
    }

    private static String optText(JSONObject o, String key) {
        return o == null || o.isNull(key) ? "" : o.optString(key, "");
    }

    private static boolean stablePackage(String name) {
        return "com.pooyan.namakadetv.tv".equals(name);
    }
    /** The v0.8.3+ preview retains its own package and signing lineage. */
    private static boolean previewPackage(String name) {
        return "com.pooyan.namakadetv.dev083catalog".equals(name);
    }
    private static boolean cinemaPackage(String name){return "com.pooyan.namakadetv.preview098cinema".equals(name);}
    private static boolean supportedChannel(String name) {
        return stablePackage(name) || previewPackage(name) || cinemaPackage(name);
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 28, 32, 28);
        layout.setBackgroundColor(TvUi.BG);
        scroll.addView(layout);
        setContentView(scroll);

        TextView heading = new TextView(this);
        heading.setText("POOYAN TV  ·  مدیریت آپدیت");
        heading.setTextColor(-1);
        heading.setTextSize(24);
        layout.addView(heading);

        TextView version = new TextView(this);
        version.setText("نسخهٔ نصب‌شده: " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n"
                + "شناسه: " + getPackageName() + "\n"
                + (stablePackage(getPackageName()) ? "کانال: پایدار (GitHub Releases)"
                        : (previewPackage(getPackageName())||cinemaPackage(getPackageName())) ? "کانال: پیش‌نمایش (GitHub Pre-releases)"
                        : "کانال: پیش‌نمایش قدیمی؛ فقط APK سازگار با شناسه و امضای یکسان"));
        version.setTextColor(0xffdddddd);
        version.setTextSize(15);
        version.setPadding(0, 14, 0, 15);
        layout.addView(version);

        status = new TextView(this);
        status.setTextColor(-1);
        status.setTextSize(17);
        status.setPadding(0, 12, 0, 22);
        status.setText("هنگام هر اجرای تازهٔ برنامه، انتشارهای GitHub یک بار در پس‌زمینه بررسی می‌شوند. "
                + "در این صفحه هر زمان خواستی می‌توانی دوباره بررسی کنی. نصب با تأیید تو و Android انجام می‌شود.");
        layout.addView(status);

        check = new Button(this);
        check.setText("بررسی نسخهٔ جدید در GitHub");
        check.setOnClickListener(v -> checkNow());
        layout.addView(check);

        choose = new Button(this);
        choose.setText("نصب نسخهٔ جدید از فایل APK (حافظه / USB)");
        choose.setOnClickListener(v -> pickLocalApk());
        layout.addView(choose);

        Button close = new Button(this);
        close.setText("بازگشت");
        close.setOnClickListener(v -> finish());
        layout.addView(close);
        check.requestFocus();
        if (saved != null && saved.getBoolean(STATE_PENDING_INSTALL, false)) {
            String name = saved.getString("pending_name", "pooyan-verified.apk");
            if (name == null || !name.matches("auto-[0-9a-f]{64}[.]apk")) name = "pooyan-verified.apk";
            File restored = new File(new File(getCacheDir(), "updates"), name);
            if (restored.isFile()) pendingInstall = restored;
        }
        if (pendingInstall == null) cleanupStaleApk();
        if (saved == null && getIntent().hasExtra("verified_sha")) {
            Release cached = new Release();
            cached.sha = getIntent().getStringExtra("verified_sha");
            cached.tag = getIntent().getStringExtra("verified_tag");
            setBusy(true);
            show("بررسی نهایی فایل به‌روزرسانی…");
            io.execute(() -> {
                try {
                    File file = cachedFile(this, cached);
                    verifyCached(this, file, cached);
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed() && hasWindowFocus()) install(file);
                        else showReady(file, cached.tag, cached.sha);
                    });
                } catch (Exception e) {
                    show("فایل آماده نیست. بررسی آپدیت را دوباره بزنید.");
                } finally { setBusy(false); }
            });
        } else if (saved == null && getIntent().getBooleanExtra("auto_download_update", false)) {
            Release cached = consumeNotifiedRelease(getPackageName());
            if (cached != null) download(cached);
            else checkNow(true);
        }
    }

    static void cacheNotifiedRelease(String packageName, Release release) {
        synchronized (NOTIFIED_LOCK) {
            cachedNotifiedPackage = packageName == null ? "" : packageName;
            cachedNotifiedRelease = release;
            cachedNotifiedAtMs = android.os.SystemClock.elapsedRealtime();
        }
    }

    static Release consumeNotifiedRelease(String packageName) {
        synchronized (NOTIFIED_LOCK) {
            Release r = cachedNotifiedRelease;
            long age = android.os.SystemClock.elapsedRealtime() - cachedNotifiedAtMs;
            if (r == null || !cachedNotifiedPackage.equals(packageName) || age < 0 || age > NOTIFIED_CACHE_TTL_MS) {
                return null;
            }
            cachedNotifiedRelease = null;
            cachedNotifiedPackage = "";
            return r;
        }
    }

    /** Remove expired cached installer; never erase application settings or watch history. */
    private void cleanupStaleApk() {
        if (io.isShutdown()) return;
        try { io.execute(() -> {
            try {
                if (pendingInstall != null) return;
                File apk = new File(new File(getCacheDir(), "updates"), "pooyan-verified.apk");
                if (apk.isFile() && System.currentTimeMillis() - apk.lastModified() > 3600000L) apk.delete();
            } catch (Exception ignored) { }
        }); } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    private void show(String message) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed() && status != null) status.setText(message);
        });
    }
    private void setBusy(boolean value) {
        busy = value;
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (check != null) check.setEnabled(!value);
            if (choose != null) choose.setEnabled(!value);
        });
    }

    private static String readLimited(InputStream in, int limit) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) {
            if (bytes.size() + n > limit) throw new IllegalStateException("پاسخ GitHub بیش از حد بزرگ است");
            bytes.write(buffer, 0, n);
        }
        return bytes.toString("UTF-8");
    }

    private static HttpURLConnection connection(String url, int readTimeoutMs) throws Exception {
        String current = url;
        for (int hop = 0; hop < 5; hop++) {
            boolean isApi = UpdatePolicy.RELEASES_API.equals(current);
            if (!isApi && !UpdatePolicy.allowedDownloadHop(current))
                throw new SecurityException("هدایت به سرور ناشناس مسدود شد");
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(12000);
            c.setReadTimeout(readTimeoutMs);
            c.setRequestProperty("User-Agent", "PooyanTV-Updater/" + BuildConfig.VERSION_NAME);
            if (isApi) {
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            }
            int response = c.getResponseCode();
            if (response == 301 || response == 302 || response == 303 || response == 307 || response == 308) {
                String location = c.getHeaderField("Location");
                if (location == null || location.trim().isEmpty()) { c.disconnect(); throw new IllegalStateException("هدایت ناقص GitHub"); }
                current = new URL(new URL(current), location).toString();
                c.disconnect();
                continue;
            }
            if (response == 403 || response == 429) {
                c.disconnect();
                throw new IllegalStateException("محدودیت موقت GitHub (HTTP " + response + ")؛ چند دقیقه بعد دوباره امتحان کن");
            }
            if (response != 200) { c.disconnect(); throw new IllegalStateException("GitHub HTTP " + response); }
            return c;
        }
        throw new IllegalStateException("هدایت‌های بیش از حد");
    }

    private static JSONArray fetchReleases() throws Exception {
        HttpURLConnection c = connection(UpdatePolicy.RELEASES_API, 16000);
        try (InputStream in = c.getInputStream()) {
            return new JSONArray(readLimited(in, API_LIMIT));
        } finally {
            c.disconnect();
        }
    }

    /** Separate signed channels; stable naming remains compatible with old clients. */
    static Release select(JSONArray releases, String installedVersion, boolean previewChannel) { return select(releases,installedVersion,previewChannel,false); }
    static Release select(JSONArray releases,String installedVersion,boolean previewChannel,boolean cinema) {
        if (releases == null) return null;
        Release best = null;
        for (int i = 0; i < Math.min(40, releases.length()); i++) {
            JSONObject r = releases.optJSONObject(i);
            if (r == null || r.optBoolean("draft") || r.optBoolean("prerelease") != previewChannel) continue;
            String tag = optText(r, "tag_name");
            if (!UpdatePolicy.newer(tag, installedVersion)) continue;
            JSONArray assets = r.optJSONArray("assets");
            if (assets == null) continue;
            for (int j = 0; j < assets.length(); j++) {
                JSONObject a = assets.optJSONObject(j);
                if (a == null) continue;
                String name = optText(a, "name");
                String url = optText(a, "browser_download_url");
                String expectedSuffix = cinema ? "-cinema.apk" : previewChannel ? "-preview.apk" : "-premium-stable.apk";
                if (!name.endsWith(expectedSuffix) || !UpdatePolicy.validAsset(url, tag, name)) continue;
                String digest = UpdatePolicy.sha256(optText(a, "digest"));
                if (digest.isEmpty()) continue;
                if (best == null || UpdatePolicy.compareVersions(tag, best.tag) > 0) {
                    best = new Release();
                    best.tag = tag;
                    best.name = name;
                    best.url = url;
                    best.sha = digest;
                    best.notes = optText(r, "body");
                }
            }
        }
        return best;
    }

    /** One background check for each MainActivity.onCreate; never retain an old Activity. */
    public static void maybeNotify(Activity activity) {
        final java.lang.ref.WeakReference<Activity> ref = new java.lang.ref.WeakReference<>(activity);
        final android.content.Context app = activity.getApplicationContext();
        final String packageName = activity.getPackageName();
        if (!supportedChannel(packageName)) return;
        STARTUP.execute(() -> {
            try {
                JSONArray releases = fetchReleases();
                app.getSharedPreferences("pooyan_updates", android.content.Context.MODE_PRIVATE).edit()
                        .putLong("last_successful_check", System.currentTimeMillis()).apply();
                Release latest = select(releases, BuildConfig.VERSION_NAME, previewPackage(packageName)||cinemaPackage(packageName),cinemaPackage(packageName));
                if (latest != null && stablePackage(packageName)) {
                    try {
                        prepare(app, latest);
                        latest.ready = true;
                    } catch (Exception ignored) {
                        // Leave the manual retry path available on network or validation failure.
                    }
                }
                Activity current = ref.get();
                if (latest != null && current != null) current.runOnUiThread(() -> notifyWhenForeground(ref, latest, 0));
            } catch (Exception e) {
                android.util.Log.d("PooyanUpdater", "Start-up update check skipped: " + e.getClass().getSimpleName());
                // GitHub availability must never delay startup. A manual check reports errors.
            }
        });
    }

    private static void notifyWhenForeground(java.lang.ref.WeakReference<Activity> ref,
                                              Release release, int attempt) {
        Activity activity = ref.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (!activity.hasWindowFocus()) {
            if (attempt < 180) MAIN.postDelayed(
                    () -> notifyWhenForeground(ref, release, attempt + 1), 2000);
            return;
        }
        if (!release.ready && !prompted.add(release.tag)) return;
        new AlertDialog.Builder(activity)
                .setTitle("آپدیت جدید Pooyan TV")
                .setMessage(release.ready ? "نسخهٔ " + release.tag + " دانلود و تأیید شد. نصب شود؟" : "نسخهٔ " + release.tag + " برای همین کانال منتشر شده. نصب فقط با امضا و شناسهٔ سازگار انجام می‌شود.")
                .setNegativeButton("بعداً", null)
                .setPositiveButton(release.ready ? "نصب" : "دانلود و آپدیت", (d, which) -> {
                    if (release.ready) {
                        activity.startActivity(new Intent(activity, UpdaterActivity.class)
                                .putExtra("verified_sha", release.sha).putExtra("verified_tag", release.tag));
                        return;
                    }
                    cacheNotifiedRelease(activity.getPackageName(), release);
                    activity.startActivity(new Intent(activity, UpdaterActivity.class).putExtra("auto_download_update", true));
                })
                .show();
    }

    private void checkNow() { checkNow(false); }

    private void checkNow(boolean autoDownload) {
        if (busy || io.isShutdown()) return;
        setBusy(true);
        show("در حال بررسی انتشارهای رسمی GitHub…");
        try { io.execute(() -> {
            try {
                if (!supportedChannel(getPackageName())) {
                    show("این APK آزمایشی قدیمی کانال انتشار خودکار ندارد. "
                            + "از گزینهٔ انتخاب APK سازگار از حافظه استفاده کن.");
                    return;
                }
                Release release = select(fetchReleases(), BuildConfig.VERSION_NAME,
                        previewPackage(getPackageName())||cinemaPackage(getPackageName()),cinemaPackage(getPackageName()));
                getSharedPreferences("pooyan_updates", MODE_PRIVATE).edit()
                        .putLong("last_successful_check", System.currentTimeMillis()).apply();
                if (release == null) {
                    show("نسخهٔ جدیدتری در کانال فعلی با APK و SHA-256 معتبر پیدا نشد. "
                            + "برای نصب APK سازگار از حافظه یا USB، دکمهٔ انتخاب فایل را بزن.");
                    return;
                }
                if (autoDownload) {
                    performDownload(release);
                    return;
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    String notes = release.notes == null || release.notes.trim().isEmpty() ? "توضیحی ثبت نشده است." : release.notes;
                    trackDialog(new AlertDialog.Builder(this)
                            .setTitle("نسخهٔ " + release.tag + " در GitHub")
                            .setMessage("تغییرات:\n" + notes.substring(0, Math.min(650, notes.length()))
                                    + "\n\nاگر امضا و شناسهٔ بسته یکسان باشند، Android آپدیت را بدون حذف داده‌ها نصب می‌کند.")
                            .setNegativeButton("بعداً", null)
                            .setPositiveButton("دانلود و آپدیت", (dialog, which) -> download(release))
                            .show());
                });
            } catch (Exception e) {
                show("خطای بررسی آپدیت: " + e.getMessage()
                        + "\nاتصال GitHub را بررسی کن یا از فایل APK سازگار استفاده کن.");
            } finally {
                setBusy(false);
            }
        }); } catch (java.util.concurrent.RejectedExecutionException e) { setBusy(false); }
    }

    private File updateFile() throws Exception {
        File folder = new File(getCacheDir(), "updates");
        if (!folder.exists() && !folder.mkdirs()) throw new IllegalStateException("ساخت پوشهٔ آپدیت ممکن نیست");
        File apk = new File(folder, "pooyan-verified.apk");
        if (apk.exists() && !apk.delete()) throw new IllegalStateException("پاک‌کردن فایل موقت ممکن نیست");
        return apk;
    }

    private static String hex(byte[] data) {
        StringBuilder result = new StringBuilder();
        for (byte b : data) result.append(String.format(Locale.ROOT, "%02x", b & 255));
        return result.toString();
    }

    private void showReady(File apk, String source, String digest) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            trackDialog(new AlertDialog.Builder(this)
                    .setTitle("APK جدید آمادهٔ نصب است")
                    .setMessage(source + "\nSHA-256: " + digest + "\n\n"
                            + "شناسهٔ برنامه، شمارهٔ نسخه و امضای دیجیتال با نسخهٔ نصب‌شده بررسی شدند. "
                            + "داده‌ها حذف نمی‌شوند؛ نصب باید در Android تأیید شود.")
                    .setNegativeButton("بعداً", null)
                    .setPositiveButton("نصب نسخهٔ جدید", (d, w) -> install(apk))
                    .show());
            status.setText("فایل جدید بررسی شد؛ برای نصب باید تأیید کنی.");
        });
    }

    private static File cachedFile(android.content.Context context, Release release) {
        if (UpdatePolicy.sha256(release.sha).isEmpty() || !UpdatePolicy.newer(release.tag, BuildConfig.VERSION_NAME))
            throw new SecurityException("Invalid update");
        return new File(new File(context.getCacheDir(), "updates"), "auto-" + release.sha + ".apk");
    }

    static void verifyCached(android.content.Context context, File apk, Release release) throws Exception {
        if (!apk.isFile() || apk.length() <= 0 || apk.length() > UpdatePolicy.MAX_APK_BYTES)
            throw new SecurityException("Invalid size");
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(apk)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) != -1) sha.update(buf, 0, n);
        }
        if (!release.sha.equals(hex(sha.digest()))) throw new SecurityException("Invalid digest");
        validatePackage(context, apk, release.tag);
    }

    // Only the single-threaded startup executor writes auto-* files.
    private static void prepare(android.content.Context context, Release release) throws Exception {
        File target = cachedFile(context, release);
        File dir = target.getParentFile();
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) throw new java.io.IOException();
        File[] entries = dir.listFiles();
        if (entries != null) for (File old : entries)
            if (old.getName().startsWith("auto-") && !old.equals(target)) old.delete();
        if (target.exists()) {
            try { verifyCached(context, target, release); return; }
            catch (Exception invalid) { if (!target.delete()) throw invalid; }
        }
        File tmp = File.createTempFile("auto-", ".apk", dir);
        try {
            transfer(context, release, tmp, null);
            if (!tmp.renameTo(target)) throw new java.io.IOException();
        } finally { tmp.delete(); }
    }

    private static void transfer(android.content.Context context, Release release, File apk,
                                 UpdaterActivity progress) throws Exception {
        HttpURLConnection c = connection(release.url, 30000);
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        long size = 0;
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) {
            long contentLength = Build.VERSION.SDK_INT >= 24
                    ? c.getContentLengthLong() : c.getContentLength();
            if (contentLength > UpdatePolicy.MAX_APK_BYTES)
                throw new IllegalStateException("حجم APK بیش از حد مجاز است");
            byte[] bytes = new byte[32768];
            int n;
            long reported = 0;
            while ((n = in.read(bytes)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("دانلود لغو شد");
                size += n;
                if (size > UpdatePolicy.MAX_APK_BYTES) throw new IllegalStateException("APK بیش از حد بزرگ است");
                out.write(bytes, 0, n);
                sha.update(bytes, 0, n);
                if (progress != null && size - reported >= 1024L * 1024L) {
                    reported = size;
                    if (contentLength > 0) {
                        long pct = Math.min(100L, size * 100L / contentLength);
                        progress.show("دانلود: " + (size / (1024 * 1024)) + " / " + Math.max(1L, contentLength / (1024 * 1024)) + " مگابایت (" + pct + "٪)");
                    } else {
                        progress.show("دانلود: " + (size / (1024 * 1024)) + " مگابایت");
                    }
                }
            }
        } finally { c.disconnect(); }
        if (size == 0) throw new IllegalStateException("فایل APK خالی بود");
        String digest = hex(sha.digest());
        if (!digest.equals(release.sha)) throw new SecurityException("SHA-256 فایل با GitHub مطابقت ندارد");
        validatePackage(context, apk, release.tag);
    }

    private void download(Release release) {
        if (release == null || busy || io.isShutdown()) return;
        setBusy(true);
        try { io.execute(() -> {
            try {
                performDownload(release);
            } finally {
                setBusy(false);
            }
        }); } catch (java.util.concurrent.RejectedExecutionException e) { setBusy(false); }
    }

    private void performDownload(Release release) {
        show("در حال دانلود " + release.tag + "…");
        File apk = null;
        try {
            apk = updateFile();
            transfer(this, release, apk, this);
            String digest = release.sha;
            showReady(apk, "نسخهٔ " + release.tag + " از GitHub", digest);
        } catch (Exception e) {
            if (apk != null) apk.delete();
            show("آپدیت انجام نشد: " + e.getMessage());
        }
    }

    private void pickLocalApk() {
        if (busy) return;
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("*/*"); // Broad for Android TV file managers that mislabel APK MIME types.
        try {
            startActivityForResult(picker, PICK_APK);
        } catch (Exception e) {
            show("انتخاب‌گر فایل در این تلویزیون موجود نیست؛ می‌توانی APK سازگار را با ADB نصب کنی.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_APK || result != RESULT_OK || data == null || data.getData() == null || busy || io.isShutdown()) return;
        Uri uri = data.getData();
        setBusy(true);
        show("در حال بررسی فایل APK انتخابی…");
        try { io.execute(() -> {
            File apk = null;
            try {
                apk = updateFile();
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                long size = 0;
                try (InputStream in = getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(apk)) {
                    if (in == null) throw new IllegalStateException("بازکردن فایل ممکن نیست");
                    byte[] bytes = new byte[32768];
                    int n;
                    while ((n = in.read(bytes)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("لغو شد");
                        size += n;
                        if (size > UpdatePolicy.MAX_APK_BYTES) throw new IllegalStateException("فایل انتخابی بیش از حد بزرگ است");
                        out.write(bytes, 0, n);
                        sha.update(bytes, 0, n);
                    }
                }
                if (size == 0) throw new IllegalStateException("فایل APK خالی است");
                validatePackage(apk);
                showReady(apk, "APK انتخاب‌شده از حافظه یا USB", hex(sha.digest()));
            } catch (Exception e) {
                if (apk != null) apk.delete();
                show("APK انتخابی قابل آپدیت نیست: " + e.getMessage());
            } finally { setBusy(false); }
        }); } catch (java.util.concurrent.RejectedExecutionException e) { setBusy(false); }
    }

    /** Fail closed: no downgrade, cross-package overwrite or mismatched certificate. */
    private void validatePackage(File apk) throws Exception {
        validatePackage(this, apk, null);
    }

    private static void validatePackage(android.content.Context context, File apk, String tag) throws Exception {
        PackageManager pm = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo next = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        PackageInfo current = pm.getPackageInfo(context.getPackageName(), flags);
        if (next == null || !context.getPackageName().equals(next.packageName))
            throw new SecurityException("شناسهٔ APK با نسخهٔ نصب‌شده یکسان نیست");
        if (tag != null && !tag.equals("v" + next.versionName)) throw new SecurityException("نسخه با برچسب انتشار مطابقت ندارد");
        long newCode = Build.VERSION.SDK_INT >= 28 ? next.getLongVersionCode() : next.versionCode;
        long oldCode = Build.VERSION.SDK_INT >= 28 ? current.getLongVersionCode() : current.versionCode;
        if (newCode <= oldCode) throw new SecurityException("نسخهٔ انتخابی جدیدتر از نسخهٔ نصب‌شده نیست");
        if (Build.VERSION.SDK_INT >= 28 && (current.signingInfo == null || next.signingInfo == null))
            throw new SecurityException("اطلاعات امضای APK پیدا نشد");
        Signature[] a = Build.VERSION.SDK_INT >= 28 ? current.signingInfo.getApkContentsSigners() : current.signatures;
        Signature[] b = Build.VERSION.SDK_INT >= 28 ? next.signingInfo.getApkContentsSigners() : next.signatures;
        if (a == null || b == null || a.length == 0 || a.length != b.length)
            throw new SecurityException("امضای APK قابل تطبیق نیست");
        java.util.Set<String> expected = new java.util.HashSet<>();
        java.util.Set<String> actual = new java.util.HashSet<>();
        MessageDigest certDigest = MessageDigest.getInstance("SHA-256");
        for (Signature s : a) expected.add(hex(certDigest.digest(s.toByteArray())));
        for (Signature s : b) actual.add(hex(certDigest.digest(s.toByteArray())));
        if (expected.size() != a.length || !expected.equals(actual))
            throw new SecurityException("کلید امضای APK با برنامهٔ نصب‌شده متفاوت است");
    }

    private void install(File apk) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            pendingInstall = apk;
            trackDialog(new AlertDialog.Builder(this)
                    .setTitle("اجازهٔ نصب APK")
                    .setMessage("Android باید اجازهٔ نصب برنامه از Pooyan TV را بدهد. پس از بازگشت، نصب ادامه پیدا می‌کند.")
                    .setPositiveButton("تنظیمات نصب", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            pendingInstall = null;
                            show("تنظیمات نصب این دستگاه در دسترس نیست");
                        }
                    })
                    .setNegativeButton("لغو", (d, w) -> pendingInstall = null)
                    .show());
            return;
        }
        pendingInstall = null;
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".updates", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri,
                    "application/vnd.android.package-archive");
            intent.setClipData(android.content.ClipData.newRawUri("", uri));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            show("برنامهٔ نصب Android در دسترس نیست: " + e.getMessage());
        }
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingInstall != null) outState.putString("pending_name", pendingInstall.getName());
        outState.putBoolean(STATE_PENDING_INSTALL, pendingInstall != null && pendingInstall.isFile());
    }

    @Override protected void onResume() {
        super.onResume();
        if (pendingInstall != null && (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls())) {
            File apk = pendingInstall;
            pendingInstall = null;
            if (apk.isFile() && !busy && !io.isShutdown()) {
                setBusy(true);
                show("در حال تأیید مجدد APK برای نصب…");
                try { io.execute(() -> {
                    try {
                        validatePackage(apk);
                        runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) install(apk); });
                    } catch (Exception e) {
                        apk.delete();
                        show("APK قابل نصب نیست: " + e.getMessage());
                    } finally { setBusy(false); }
                }); } catch (java.util.concurrent.RejectedExecutionException e) { setBusy(false); }
            }
        }
    }

    @Override protected void onDestroy() {
        if (activeDialog != null) {
            try { activeDialog.dismiss(); } catch (Exception ignored) { }
            activeDialog = null;
        }
        io.shutdownNow();
        super.onDestroy();
    }
}

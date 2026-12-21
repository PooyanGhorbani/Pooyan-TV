package com.pooyan.namakadetv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;

/** Clean 4-category settings controller without duplicate legacy menus; all features remain accessible. */
final class SettingsDialogs {
    interface Host {
        SharedPreferences preferences();
        UnifiedRepository repository();
        ExecutorService localIo();
        boolean isHomeScreen();
        boolean isDestroyedState();
        void showInfo(String message);
        void openProfiles(boolean manage);
        void openHistory();
        void openCollections();
        void scanFollowed(boolean manually);
        void startTransfer(boolean importing);
        void resetCatalogAndGoHome();
        void refreshHomeIfActive();
    }

    private final Activity activity;
    private final DialogTracker dialogs;
    private final ProfileDialogController profileDialogs;
    private final Host host;

    SettingsDialogs(Activity activity, DialogTracker dialogs, ProfileDialogController profileDialogs, Host host) {
        this.activity = activity;
        this.dialogs = dialogs;
        this.profileDialogs = profileDialogs;
        this.host = host;
    }

    static String[] categoryLabels() {
        return new String[]{
                "پروفایل و ظاهر",
                "پخش و تاریخچه",
                "آپدیت و پشتیبان",
                "ابزارهای پیشرفته"
        };
    }

    void openSettings() {
        profileDialogs.openSettingsWithPin(this::showCategories);
    }

    void showCategories() {
        dialogs.show(new AlertDialog.Builder(activity)
                .setTitle("تنظیمات Pooyan TV")
                .setItems(categoryLabels(), (d, n) -> showGroup(n))
                .setNegativeButton("بستن", null));
    }

    private void showGroup(int group) {
        SharedPreferences playerPrefs = ProfileStore.data(activity, "player_preferences");
        ProfileStore profiles = new ProfileStore(activity);

        if (group == 0) {
            String[] options = {
                    "مدیریت پروفایل‌ها",
                    "انتخاب پروفایل هنگام شروع: " + (profiles.picker() ? "روشن" : "خاموش"),
                    "شخصی‌سازی ردیف‌های خانه",
                    "مجموعه‌های فیلم و سریال",
                    "قفل PIN تنظیمات",
                    "نمایش خانوادگی آزمایشی"
            };
            dialogs.show(new AlertDialog.Builder(activity).setTitle("پروفایل و ظاهر").setItems(options, (d, n) -> {
                switch (n) {
                    case 0: host.openProfiles(true); break;
                    case 1: profiles.picker(!profiles.picker()); showGroup(0); break;
                    case 2: customizeHome(); break;
                    case 3: host.openCollections(); break;
                    case 4: profileDialogs.pinSettings(); break;
                    case 5: profileDialogs.showKidSettings(); break;
                }
            }).setNegativeButton("بازگشت", (d, n) -> showCategories()));
            return;
        }

        if (group == 1) {
            String[] options = {
                    "پخش خودکار قسمت بعد: " + (playerPrefs.getBoolean("autoplay", true) ? "روشن" : "خاموش"),
                    "شمارش قسمت بعد",
                    "آستانهٔ پایان تماشا",
                    "زبان جست‌وجوی صوتی",
                    "تاریخچه و موارد تماشاشده"
            };
            dialogs.show(new AlertDialog.Builder(activity).setTitle("پخش و تاریخچه").setItems(options, (d, n) -> {
                switch (n) {
                    case 0:
                        playerPrefs.edit().putBoolean("autoplay", !playerPrefs.getBoolean("autoplay", true)).apply();
                        showGroup(1);
                        break;
                    case 1:
                        dialogs.show(new AlertDialog.Builder(activity).setTitle("زمان شمارش")
                                .setItems(new String[]{"۵ ثانیه", "۱۰ ثانیه", "۲۰ ثانیه"},
                                        (a, i) -> playerPrefs.edit().putInt("countdown", new int[]{5, 10, 20}[i]).apply()));
                        break;
                    case 2:
                        dialogs.show(new AlertDialog.Builder(activity).setTitle("درصد تماشا برای پایان")
                                .setItems(new String[]{"۹۰٪", "۹۵٪", "۹۷٪", "۹۹٪"},
                                        (a, i) -> new LibraryStore(activity).completion(new int[]{90, 95, 97, 99}[i])));
                        break;
                    case 3:
                        dialogs.show(new AlertDialog.Builder(activity).setTitle("زبان سرویس گفتار")
                                .setItems(new String[]{"فارسی", "English"},
                                        (a, i) -> playerPrefs.edit().putString("voice", i == 0 ? "fa-IR" : "en-US").apply()));
                        break;
                    case 4:
                        host.openHistory();
                        break;
                }
            }).setNegativeButton("بازگشت", (d, n) -> showCategories()));
            return;
        }

        if (group == 2) {
            String[] options = {
                    "بررسی و نصب آپدیت (GitHub / USB)",
                    "پشتیبان‌گیری / بازیابی خانواده",
                    "خروجی دادهٔ همین پروفایل",
                    "ورود داده با تأیید",
                    "حافظهٔ موقت و نگهداری"
            };
            dialogs.show(new AlertDialog.Builder(activity).setTitle("آپدیت و پشتیبان").setItems(options, (d, n) -> {
                switch (n) {
                    case 0: activity.startActivity(new Intent(activity, UpdaterActivity.class)); break;
                    case 1: activity.startActivity(new Intent(activity, BackupActivity.class)); break;
                    case 2: host.startTransfer(false); break;
                    case 3: host.startTransfer(true); break;
                    case 4: activity.startActivity(new Intent(activity, MaintenanceActivity.class)); break;
                }
            }).setNegativeButton("بازگشت", (d, n) -> showCategories()));
            return;
        }

        List<String> adv = new ArrayList<>();
        adv.add("افزونه‌های منابع بین‌المللی (Stremio)");
        adv.add("اتصال موتور DeepSeek (Worker)");
        adv.add("به‌روزرسانی قواعد آنلاین منابع");
        adv.add("بازگشت به قواعد سالم قبلی");
        adv.add("مرکز سلامت پخش و شبکه");
        adv.add("بررسی دستی قسمت‌های جدید");
        adv.add("گزارش آخرین کرش");
        if (BuildConfig.DEBUG) {
            adv.add("کاتالوگ آزمایشی: " + (host.repository().experimentalCatalogEnabled() ? "روشن" : "خاموش"));
        }
        dialogs.show(new AlertDialog.Builder(activity).setTitle("ابزارهای پیشرفته")
                .setItems(adv.toArray(new String[0]), (d, n) -> {
                    switch (n) {
                        case 0: configureStremioAddon(); break;
                        case 1: configureAI(null); break;
                        case 2:
                            SourceRules.refresh(activity, msg -> activity.runOnUiThread(() -> {
                                if (!host.isDestroyedState() && !activity.isFinishing() && !activity.isDestroyed()) host.showInfo(msg);
                            }));
                            break;
                        case 3:
                            dialogs.show(new AlertDialog.Builder(activity).setTitle("بازگشت تنظیمات منابع؟")
                                    .setPositiveButton("بازگشت", (a, b) -> {
                                        SourceRules.rollback(activity);
                                        host.showInfo(SourceRules.summary(activity));
                                    })
                                    .setNegativeButton("لغو", null));
                            break;
                        case 4: showDiagnostics(); break;
                        case 5: host.scanFollowed(true); break;
                        case 6: showLastCrash(); break;
                        case 7:
                            if (BuildConfig.DEBUG) {
                                host.repository().setExperimentalCatalogEnabled(!host.repository().experimentalCatalogEnabled());
                                host.resetCatalogAndGoHome();
                            }
                            break;
                    }
                }).setNegativeButton("بازگشت", (d, n) -> showCategories()));
    }

    private void showLastCrash() {
        String report = CrashRecorder.read(activity);
        AlertDialog.Builder dlg = new AlertDialog.Builder(activity)
                .setTitle("گزارش محلی آخرین کرش")
                .setMessage(report.isEmpty()
                        ? "هیچ کرش بحرانی روی این دستگاه ثبت نشده است."
                        : report + "\n\nهیچ لینک، توکن یا اطلاعات خصوصی در این گزارش ذخیره نمی‌شود.")
                .setPositiveButton("بستن", null);
        if (!report.isEmpty()) {
            dlg.setNeutralButton("پاک‌کردن گزارش", (d, w) -> {
                CrashRecorder.clear(activity);
                host.showInfo("گزارش کرش پاک شد.");
            });
        }
        dialogs.show(dlg);
    }

    private static boolean cleanHomeRowDefault(String key) {
        return !"home_movies".equals(key) && !"home_recent_added".equals(key) && !"home_favorites".equals(key);
    }

    void customizeHome() {
        SharedPreferences prefs = host.preferences();
        final String[] keys = {"home_continue", "home_movies", "home_recent_added", "home_favorites", "home_recommendations"};
        final String[] labels = {"ادامهٔ تماشا", "برترین آثار", "تازه شناسایی‌شده‌ها", "فهرست من", "پیشنهاد برای شما"};
        String[] options = new String[keys.length + 1];
        for (int i = 0; i < keys.length; i++) {
            options[i] = labels[i] + ": " + (prefs.getBoolean(keys[i], cleanHomeRowDefault(keys[i])) ? "نمایش" : "مخفی");
        }
        options[keys.length] = "ترتیب ردیف‌های پیشنهادی";
        dialogs.show(new AlertDialog.Builder(activity).setTitle("شخصی‌سازی صفحهٔ خانه")
                .setItems(options, (d, n) -> {
                    if (n == keys.length) {
                        reorderHomeRows();
                        return;
                    }
                    prefs.edit().putBoolean(keys[n], !prefs.getBoolean(keys[n], cleanHomeRowDefault(keys[n]))).apply();
                    host.refreshHomeIfActive();
                    customizeHome();
                }).setNegativeButton("بازگشت", null));
    }

    private void reorderHomeRows() {
        SharedPreferences prefs = host.preferences();
        List<String> rows = HomeRowsPolicy.order(prefs.getString("home_row_order", ""));
        String[] labels = new String[rows.size()];
        for (int i = 0; i < rows.size(); i++) labels[i] = (i + 1) + ". " + HomeRowsPolicy.title(rows.get(i));
        dialogs.show(new AlertDialog.Builder(activity).setTitle("انتقال ردیف‌های صفحهٔ اصلی")
                .setItems(labels, (dialog, index) -> dialogs.show(new AlertDialog.Builder(activity)
                        .setTitle(HomeRowsPolicy.title(rows.get(index)))
                        .setItems(new String[]{"↑ انتقال بالاتر", "↓ انتقال پایین‌تر"}, (d, move) -> {
                            String order = HomeRowsPolicy.move(prefs.getString("home_row_order", ""), index, move == 0 ? -1 : 1);
                            prefs.edit().putString("home_row_order", order).apply();
                            host.refreshHomeIfActive();
                            reorderHomeRows();
                        }).setNegativeButton("بازگشت", null)))
                .setNegativeButton("بازگشت", null));
    }

    void configureStremioAddon() {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setText(StremioAddonRepository.configuredManifest(activity));
        input.setHint("https://example.org/manifest.json");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        dialogs.show(new AlertDialog.Builder(activity).setTitle("افزونهٔ منابع فیلم و سریال")
                .setMessage("آدرس HTTPS فایل manifest.json یک افزونهٔ Stremio مجاز را وارد کن. "
                        + "جست‌وجوهای تو به همان افزونه ارسال می‌شوند. برای غیرفعال‌کردن، کادر را خالی بگذار. "
                        + "فقط لینک‌های مستقیم سازگار و بدون DRM استفاده می‌شوند.")
                .setView(input).setNegativeButton("لغو", null)
                .setPositiveButton("ذخیره", (dialog, which) -> {
                    if (!StremioAddonRepository.configure(activity, input.getText().toString())) {
                        Toast.makeText(activity, "آدرس معتبر HTTPS با مسیر /manifest.json وارد کن.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    host.repository().invalidate();
                    host.resetCatalogAndGoHome();
                }));
    }

    void configureAI(Runnable afterSave) {
        SharedPreferences prefs = host.preferences();
        LinearLayout fields = new LinearLayout(activity);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(TvUi.dp(activity, 17), TvUi.dp(activity, 8), TvUi.dp(activity, 17), TvUi.dp(activity, 8));
        TextView explanation = TvUi.text(activity,
                "آدرس Worker خصوصی خودت را وارد کن. کلید DeepSeek فقط در Cloudflare ذخیره می‌شود، نه در APK.",
                14, TvUi.MUTED, false);
        fields.addView(explanation, new LinearLayout.LayoutParams(-1, -2));
        EditText endpoint = new EditText(activity);
        endpoint.setSingleLine(true);
        endpoint.setTextColor(TvUi.TEXT);
        endpoint.setHintTextColor(TvUi.MUTED);
        endpoint.setHint("https://your-worker.workers.dev");
        endpoint.setText(prefs.getString("ai_worker_origin", AiResolverUrlPolicy.DEFAULT_ORIGIN));
        fields.addView(endpoint, new LinearLayout.LayoutParams(-1, TvUi.dp(activity, 58)));
        EditText code = new EditText(activity);
        code.setSingleLine(true);
        code.setTextColor(TvUi.TEXT);
        code.setHintTextColor(TvUi.MUTED);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        code.setHint("کد اتصال Worker (۲۴ تا ۲۵۶ کاراکتر)");
        code.setText(new ResolverSecretStore(prefs).get());
        fields.addView(code, new LinearLayout.LayoutParams(-1, TvUi.dp(activity, 58)));
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("اتصال موتور DeepSeek")
                .setMessage("برای حفظ امنیت، فقط URL سرویس Cloudflare Worker و کد دسترسی اختصاصی خودت را وارد کن.")
                .setView(fields).setNegativeButton("لغو", null).setPositiveButton("ذخیره", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
            String origin = AiResolverUrlPolicy.normalize(endpoint.getText().toString());
            String token = code.getText().toString().trim();
            if (origin.isEmpty() || token.length() < 24 || token.length() > 256) {
                Toast.makeText(activity, "URL HTTPS معتبر و کد ۲۴ تا ۲۵۶ کاراکتری لازم است", Toast.LENGTH_LONG).show();
                return;
            }
            if (!new ResolverSecretStore(prefs).save(token)) {
                Toast.makeText(activity, "ذخیرهٔ امن کد انجام نشد", Toast.LENGTH_LONG).show();
                return;
            }
            prefs.edit().putString("ai_worker_origin", origin).apply();
            dialog.dismiss();
            if (afterSave != null) afterSave.run();
            else Toast.makeText(activity, "اتصال ذخیره شد؛ برای آزمون، یک فیلم را انتخاب کن.", Toast.LENGTH_LONG).show();
        }));
        dialogs.show(dialog);
    }

    void showDiagnostics() {
        dialogs.show(new AlertDialog.Builder(activity).setTitle("مرکز سلامت پخش")
                .setMessage(new UltimateDiagnostics(activity).summary() + "\n\n" + SourceRules.summary(activity)
                        + "\n" + SourceHealth.summary() + "\n\nآدرس خصوصی و توکن ذخیره نمی‌شود.")
                .setNegativeButton("آزمایش شبکه", (d, n) -> {
                    ExecutorService io = host.localIo();
                    if (host.isDestroyedState() || io.isShutdown()) return;
                    host.showInfo("در حال آزمایش شبکه…");
                    try {
                        io.execute(() -> {
                            String result = CinemaDiagnostics.check(activity.getApplicationContext());
                            activity.runOnUiThread(() -> {
                                if (!host.isDestroyedState() && !activity.isFinishing() && !activity.isDestroyed()) {
                                    dialogs.show(new AlertDialog.Builder(activity)
                                            .setTitle("نتیجهٔ آزمایش اتصال")
                                            .setMessage(result)
                                            .setPositiveButton("بستن", null));
                                }
                            });
                        });
                    } catch (java.util.concurrent.RejectedExecutionException ignored) { }
                })
                .setPositiveButton("بستن", null)
                .setNeutralButton("پاک‌کردن آمار", (d, n) -> new UltimateDiagnostics(activity).reset()));
    }
}

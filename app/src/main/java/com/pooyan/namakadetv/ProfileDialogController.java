package com.pooyan.namakadetv;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;

/** Modular PIN, profile editing, and family display mode dialogs extracted from MainActivity. */
final class ProfileDialogController {
    interface Host {
        void onProfileSwitched(String id);
        void onProfilesChanged(boolean manage);
        void onHomeRefreshNeeded();
    }

    private final Activity activity;
    private final DialogTracker dialogs;
    private final Host host;

    ProfileDialogController(Activity activity, DialogTracker dialogs, Host host) {
        this.activity = activity;
        this.dialogs = dialogs;
        this.host = host;
    }

    String pinFailureMessage() {
        long wait = ParentalPin.lockRemainingMs(activity);
        return wait > 0 ? "تلاش‌های ناموفق زیاد بود؛ " + PinThrottle.describe(wait) + " دیگر دوباره امتحان کن" : "PIN نادرست است";
    }

    EditText pinInput() {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("۴ تا ۸ رقم");
        return input;
    }

    void requireSettingsPin(Runnable action) {
        if (!ParentalPin.active(activity)) {
            action.run();
            return;
        }
        EditText input = pinInput();
        dialogs.show(new AlertDialog.Builder(activity)
                .setTitle("PIN تنظیمات")
                .setView(input)
                .setNegativeButton("لغو", null)
                .setPositiveButton("تأیید", (d, n) -> {
                    if (ParentalPin.verify(activity, input.getText().toString())) action.run();
                    else Toast.makeText(activity, pinFailureMessage(), Toast.LENGTH_LONG).show();
                }));
    }

    void openSettingsWithPin(Runnable onUnlocked) {
        if (ParentalPin.active(activity)) {
            EditText input = pinInput();
            dialogs.show(new AlertDialog.Builder(activity)
                    .setTitle("PIN تنظیمات")
                    .setMessage("برای تغییر تنظیمات کد ۴ تا ۸ رقمی وارد کن.")
                    .setView(input)
                    .setNegativeButton("لغو", null)
                    .setPositiveButton("ورود", (d, w) -> {
                        if (ParentalPin.verify(activity, input.getText().toString())) onUnlocked.run();
                        else Toast.makeText(activity, pinFailureMessage(), Toast.LENGTH_LONG).show();
                    }));
            return;
        }
        onUnlocked.run();
    }

    void editProfile(String id) {
        requireSettingsPin(() -> editProfileUnlocked(id));
    }

    private void editProfileUnlocked(String id) {
        ProfileStore store = new ProfileStore(activity);
        EditText name = new EditText(activity);
        name.setSingleLine(true);
        name.setHint("نام پروفایل، حداکثر ۳۰ حرف");
        final int[] avatar = {0};
        JSONArray list = store.list();
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && o.optString("id").equals(id)) {
                name.setText(o.optString("name"));
                avatar[0] = o.optInt("avatar");
            }
        }
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(id == null ? "پروفایل جدید" : "نام و نشان پروفایل")
                .setView(name)
                .setPositiveButton("ذخیره", null)
                .setNeutralButton("نشان", null)
                .setNegativeButton(id == null ? "لغو" : "حذف پروفایل", (d, w) -> {
                    if (id != null) {
                        dialogs.show(new AlertDialog.Builder(activity)
                                .setTitle("حذف پروفایل و همهٔ داده‌هایش؟")
                                .setMessage("لیست من، تاریخچه و تنظیمات این پروفایل حذف می‌شوند. آخرین پروفایل قابل حذف نیست.")
                                .setNegativeButton("لغو", null)
                                .setPositiveButton("حذف", (a, b) -> {
                                    if (store.delete(id)) host.onProfileSwitched(store.active());
                                    else Toast.makeText(activity, "آخرین پروفایل حذف نمی‌شود", Toast.LENGTH_LONG).show();
                                }));
                    }
                })
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(-1).setOnClickListener(v -> {
                if (store.edit(id, name.getText().toString(), avatar[0])) {
                    dialog.dismiss();
                    host.onProfilesChanged(true);
                } else {
                    Toast.makeText(activity, "نام معتبر یا ظرفیت حداکثر ۸ پروفایل را بررسی کنید", Toast.LENGTH_LONG).show();
                }
            });
            dialog.getButton(-3).setOnClickListener(v -> dialogs.show(new AlertDialog.Builder(activity)
                    .setTitle("نشان")
                    .setItems(new String[]{"●", "★", "◆", "▲", "♥", "☀"}, (a, n) -> avatar[0] = n)));
        });
        dialogs.show(dialog);
    }

    void pinSettings() {
        if (ParentalPin.active(activity)) {
            EditText input = pinInput();
            dialogs.show(new AlertDialog.Builder(activity)
                    .setTitle("برداشتن قفل تنظیمات")
                    .setMessage("PIN فعلی را وارد کن. این قفل، رده‌بندی سنی محتوا نیست.")
                    .setView(input)
                    .setNegativeButton("لغو", null)
                    .setPositiveButton("حذف قفل", (d, w) -> Toast.makeText(activity,
                            ParentalPin.clear(activity, input.getText().toString()) ? "قفل برداشته شد" : pinFailureMessage(),
                            Toast.LENGTH_LONG).show()));
            return;
        }
        EditText first = pinInput();
        dialogs.show(new AlertDialog.Builder(activity)
                .setTitle("تنظیم PIN برای قفل تنظیمات")
                .setMessage("این قفل فقط جلوی تغییر تنظیمات را می‌گیرد؛ محتوای مناسب کودک را تضمین نمی‌کند.")
                .setView(first)
                .setNegativeButton("لغو", null)
                .setPositiveButton("ادامه", (d, w) -> {
                    String pin = first.getText().toString();
                    if (!ParentalPin.valid(pin)) {
                        Toast.makeText(activity, "PIN باید ۴ تا ۸ رقم باشد", Toast.LENGTH_LONG).show();
                        return;
                    }
                    EditText confirm = pinInput();
                    dialogs.show(new AlertDialog.Builder(activity)
                            .setTitle("تکرار PIN")
                            .setView(confirm)
                            .setNegativeButton("لغو", null)
                            .setPositiveButton("ثبت", (d2, w2) -> Toast.makeText(activity,
                                    pin.equals(confirm.getText().toString()) && ParentalPin.set(activity, pin)
                                            ? "PIN فعال شد؛ آن را در جای امن نگه دار"
                                            : "ثبت انجام نشد یا PINها یکسان نبود",
                                    Toast.LENGTH_LONG).show()));
                }));
    }

    void showKidSettings() {
        UltimateKidMode kids = new UltimateKidMode(activity);
        dialogs.show(new AlertDialog.Builder(activity)
                .setTitle("نمایش خانوادگی آزمایشی")
                .setMessage("این فقط فیلتر محافظه‌کارانهٔ ژانر روی کاتالوگ است، نه تضمین رده‌بندی سنی. آثار بدون برچسب خانوادگی مخفی می‌شوند.")
                .setNegativeButton("لغو", null)
                .setPositiveButton(kids.enabled() ? "خاموش کردن" : "روشن کردن", (d, n) -> {
                    kids.enabled(!kids.enabled());
                    host.onHomeRefreshNeeded();
                }));
    }
}

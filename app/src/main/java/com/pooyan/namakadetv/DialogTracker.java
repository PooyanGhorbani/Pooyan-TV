package com.pooyan.namakadetv;

import android.app.Activity;
import android.app.AlertDialog;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Tracks active AlertDialogs owned by an Activity and dismisses them safely on destroy. */
final class DialogTracker {
    private final Activity activity;
    private final List<AlertDialog> open = new ArrayList<>();

    DialogTracker(Activity activity) {
        this.activity = activity;
    }

    AlertDialog show(AlertDialog.Builder builder) {
        if (builder == null || activity.isFinishing() || activity.isDestroyed()) return null;
        AlertDialog dialog = builder.create();
        return show(dialog);
    }

    AlertDialog show(AlertDialog dialog) {
        if (dialog == null || activity.isFinishing() || activity.isDestroyed()) return null;
        track(dialog);
        dialog.show();
        return dialog;
    }

    AlertDialog track(AlertDialog dialog) {
        if (dialog == null) return null;
        prune();
        if (!open.contains(dialog)) open.add(dialog);
        return dialog;
    }

    void dismissAll() {
        List<AlertDialog> copy = new ArrayList<>(open);
        open.clear();
        for (AlertDialog d : copy) {
            try {
                if (d != null && d.isShowing()) d.dismiss();
            } catch (Exception ignored) { }
        }
    }

    int trackedCount() {
        prune();
        return open.size();
    }

    private void prune() {
        Iterator<AlertDialog> it = open.iterator();
        while (it.hasNext()) {
            AlertDialog d = it.next();
            if (d == null) it.remove();
        }
    }
}

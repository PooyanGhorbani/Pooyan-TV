package com.pooyan.namakadetv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

/** Visual-only Tazhib Gold design tokens and remote-first controls shared across the app. */
public final class TvUi {
    public static final int BG = 0xFF0E0B09;
    public static final int BLUE = 0xFFE0B04F;
    public static final int TEXT = 0xFFF7F3EC;
    public static final int MUTED = 0xFFAEA495;
    public static final int SURFACE = 0xFF171310;
    public static final int SURFACE_RAISED = 0xFF231D17;
    public static final int ACCENT = 0xFFE0B04F;
    public static final int ACCENT_SOFT = 0xFF2D2315;
    public static final int ACCENT_LIGHT = 0xFFF5D58E;
    public static final int FOCUS_RING = 0xFFF5D58E;
    public static final int SCRIM = 0xCC0E0B09;
    public static final int BORDER = 0xFF33291F;
    public static final int BORDER_GOLD = 0x55E0B04F;
    public static final int CRIMSON = 0xFF8C2F39;
    public static final int AMBER = 0xFFE0B04F;
    public static final int SUCCESS = 0xFF7AD9A3;
    public static final int DANGER = 0xFFE86A6A;
    public static final int RADIUS_PILL = 100;
    public static final int RADIUS_CARD = 16;
    private TvUi() {}
    private static final java.util.Map<View,RemoteInputPolicy> selectStates=new java.util.WeakHashMap<>();
    private static volatile Typeface fontRegular, fontBold;
    private static volatile boolean fontsLoaded;

    private static void ensureFonts(Context c) {
        if (fontsLoaded || c == null) return;
        fontsLoaded = true;
        try {
            Context app = c.getApplicationContext();
            fontRegular = androidx.core.content.res.ResourcesCompat.getFont(app, R.font.pooyan_persian_regular);
            fontBold = androidx.core.content.res.ResourcesCompat.getFont(app, R.font.pooyan_persian_bold);
        } catch (Throwable ignored) {
            fontRegular = null;
            fontBold = null;
        }
    }

    /** Reduced-motion: honour the system "remove animations" switch (animator scale 0). */
    public static boolean reducedMotion(Context c) {
        try {
            return android.provider.Settings.Global.getFloat(c.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) { return false; }
    }

    /** Scale used for focused items; 1 when reduced motion is on. */
    public static float focusScale(Context c, float scale) { return reducedMotion(c) ? 1f : scale; }

    /** Focus ring colour that stays visible on the given fill: champagne gold on dark, warm white on gold/light. */
    public static int ringColorFor(int fill) {
        int r = Color.red(fill), g = Color.green(fill), b = Color.blue(fill);
        double luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255d;
        return luminance > 0.6 ? Color.WHITE : FOCUS_RING;
    }

    /** Rounded surface with an optional high-visibility focus ring (not colour change alone). */
    public static GradientDrawable ring(int fill, int radius, boolean focused, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill); d.setCornerRadius(dp(c, radius));
        if (focused) d.setStroke(dp(c, 3), ringColorFor(fill));
        else if (fill != ACCENT && fill != 0x00000000) d.setStroke(dp(c, 1), BORDER);
        return d;
    }

    public static int dp(Context c, float n) { return Math.round(n * c.getResources().getDisplayMetrics().density); }

    public static GradientDrawable bg(int color, int radius, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(c, radius));
        return d;
    }

    public static TextView text(Context c, String t, int size, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(t); v.setTextSize(size); v.setTextColor(color);
        ensureFonts(c);
        Typeface tf = bold ? fontBold : fontRegular;
        if (tf != null) v.setTypeface(tf);
        else if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    /** Consume paired OK events once, including gamepad Select, without key-repeat clicks. */
    public static boolean activate(View view,int key,android.view.KeyEvent event){
        if(key!=android.view.KeyEvent.KEYCODE_DPAD_CENTER&&key!=android.view.KeyEvent.KEYCODE_ENTER
            &&key!=android.view.KeyEvent.KEYCODE_NUMPAD_ENTER&&key!=android.view.KeyEvent.KEYCODE_BUTTON_A)return false;
        RemoteInputPolicy state=selectStates.get(view);
        if(state==null){state=new RemoteInputPolicy();selectStates.put(view,state);}
        if(state.select(event.getAction()==android.view.KeyEvent.ACTION_DOWN,event.getAction()==android.view.KeyEvent.ACTION_UP,event.isCanceled(),event.getRepeatCount()))view.performClick();
        return true;
    }
    public static void remoteClick(View view){view.setOnKeyListener((v,k,e)->activate(v,k,e));}
    public static TextView focusButton(Context c, String label, boolean primary, Runnable onClick) {
        TextView v = text(c, label, 16, primary ? BG : TEXT, true);
        v.setGravity(Gravity.CENTER);
        int hp = dp(c, 20), vp = dp(c, 10);
        v.setPadding(hp, vp, hp, vp);
        int normal = primary ? ACCENT : 0xCC1B1612;
        v.setBackground(ring(normal, RADIUS_PILL, false, c));
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnClickListener(view -> onClick.run());
        remoteClick(v);
        v.setOnFocusChangeListener((view, focus) -> {
            int activeFill = primary ? ACCENT_LIGHT : TEXT;
            v.setBackground(ring(focus ? activeFill : normal, RADIUS_PILL, focus, c));
            v.setTextColor(focus || primary ? BG : TEXT);
            float scale = focusScale(c, focus ? 1.06f : 1f);
            v.setScaleX(scale);
            v.setScaleY(scale);
        });
        return v;
    }
}

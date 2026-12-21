package com.pooyan.namakadetv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Recycled ViewHolder adapters for catalog grids, horizontal poster rails, and large episode lists.
 * Preserves the exact visual styling and deterministic Android TV D-pad focus rules.
 */
final class PosterRecyclerAdapter extends RecyclerView.Adapter<PosterRecyclerAdapter.Holder> {
    interface Callbacks {
        void onSelect(FarsiPlexTitle item);
        boolean onGridRightEdge(View view);
        boolean onGridVerticalBoundary(View view, boolean down);
        boolean onRailVerticalMove(View view, boolean down);
    }

    static final int MODE_GRID = 0;
    static final int MODE_RAIL = 1;
    static final int MODE_EPISODE = 2;

    private final Context context;
    private final CatalogImages images;
    private final LocalStreams streams;
    private final int mode;
    private final int spanCount;
    private final Callbacks callbacks;
    private final List<FarsiPlexTitle> items = new ArrayList<>();
    private List<LibraryStore.Entry> completedEntries, watchedEntries, resumeEntries;

    PosterRecyclerAdapter(Context context, CatalogImages images, LocalStreams streams,
                          int mode, int spanCount, Callbacks callbacks) {
        this.context = context;
        this.images = images;
        this.streams = streams;
        this.mode = mode;
        this.spanCount = Math.max(1, spanCount);
        this.callbacks = callbacks;
    }

    void setEpisodeStates(List<LibraryStore.Entry> completed, List<LibraryStore.Entry> watched,
                          List<LibraryStore.Entry> resume) {
        this.completedEntries = completed;
        this.watchedEntries = watched;
        this.resumeEntries = resume;
    }

    static final class PosterDiffCallback extends DiffUtil.Callback {
        private final List<FarsiPlexTitle> oldList;
        private final List<FarsiPlexTitle> newList;
        PosterDiffCallback(List<FarsiPlexTitle> oldList, List<FarsiPlexTitle> newList) {
            this.oldList = oldList;
            this.newList = newList;
        }
        @Override public int getOldListSize() { return oldList.size(); }
        @Override public int getNewListSize() { return newList.size(); }
        @Override public boolean areItemsTheSame(int oldPos, int newPos) {
            FarsiPlexTitle a = oldList.get(oldPos);
            FarsiPlexTitle b = newList.get(newPos);
            return a != null && b != null && Objects.equals(a.url, b.url);
        }
        @Override public boolean areContentsTheSame(int oldPos, int newPos) {
            FarsiPlexTitle a = oldList.get(oldPos);
            FarsiPlexTitle b = newList.get(newPos);
            if (a == null || b == null) return a == b;
            return Objects.equals(a.name, b.name)
                    && Objects.equals(a.poster, b.poster)
                    && Objects.equals(a.year, b.year)
                    && Objects.equals(a.kind, b.kind)
                    && a.season == b.season
                    && a.episode == b.episode;
        }
    }

    int spanCount() { return spanCount; }

    void submit(List<FarsiPlexTitle> next) {
        List<FarsiPlexTitle> oldList = new ArrayList<>(items);
        List<FarsiPlexTitle> newList = next == null ? new ArrayList<>() : new ArrayList<>(next);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new PosterDiffCallback(oldList, newList), false);
        items.clear();
        items.addAll(newList);
        diff.dispatchUpdatesTo(this);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final LinearLayout cell;
        final ImageView poster;
        final TextView title;
        final TextView badge;
        Holder(LinearLayout cell, ImageView poster, TextView title, TextView badge) {
            super(cell);
            this.cell = cell;
            this.poster = poster;
            this.title = title;
            this.badge = badge;
        }
    }

    private int dp(float v) { return TvUi.dp(context, v); }

    private GradientDrawable cardShape(int color, int radius, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(focused ? 3 : 0), focused ? TvUi.ringColorFor(color) : color);
        return d;
    }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setFocusable(true);
        cell.setClickable(true);
        if (mode == MODE_EPISODE) {
            cell.setPadding(dp(7), dp(7), dp(7), dp(7));
            cell.setBackground(cardShape(TvUi.SURFACE, 12, false));
            ImageView cover = new ImageView(context);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setBackground(cardShape(TvUi.SURFACE_RAISED, 7, false));
            cell.addView(cover, new LinearLayout.LayoutParams(dp(218), dp(107)));
            TextView epName = TvUi.text(context, "", 14, TvUi.TEXT, true);
            epName.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            epName.setMaxLines(1);
            epName.setEllipsize(TextUtils.TruncateAt.END);
            cell.addView(epName, new LinearLayout.LayoutParams(dp(218), dp(28)));
            TextView state = TvUi.text(context, "", 12, TvUi.MUTED, false);
            state.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            state.setMaxLines(1);
            cell.addView(state, new LinearLayout.LayoutParams(dp(218), dp(20)));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(dp(236), dp(170));
            lp.rightMargin = dp(11);
            cell.setLayoutParams(lp);
            cell.setOnFocusChangeListener((v, focused) -> {
                cell.setBackground(focused ? context.getDrawable(R.drawable.bg_poster_focus_gold) : cardShape(TvUi.SURFACE, 12, false));
                float scale = TvUi.focusScale(context, focused ? 1.035f : 1f);
                cell.setScaleX(scale);
                cell.setScaleY(scale);
            });
            return new Holder(cell, cover, epName, state);
        }

        cell.setPadding(dp(7), dp(7), dp(7), dp(7));
        cell.setBackgroundResource(R.drawable.bg_poster_idle_gold);
        ImageView poster = new ImageView(context);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundColor(Color.TRANSPARENT);
        FrameLayout art = new FrameLayout(context);
        art.setBackground(cardShape(TvUi.SURFACE_RAISED, 10, false));
        art.setClipToOutline(true);
        art.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
            }
        });
        TextView fallback = TvUi.text(context, "پوستر در دسترس نیست", 13, TvUi.MUTED, false);
        fallback.setGravity(Gravity.CENTER);
        fallback.setPadding(dp(10), dp(10), dp(10), dp(10));
        art.addView(fallback, new FrameLayout.LayoutParams(-1, -1));
        art.addView(poster, new FrameLayout.LayoutParams(-1, -1));
        cell.addView(art, new LinearLayout.LayoutParams(dp(160), dp(217)));
        TextView name = TvUi.text(context, "", 14, TvUi.TEXT, true);
        name.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(name, new LinearLayout.LayoutParams(-1, dp(27)));
        TextView badge = TvUi.text(context, "", 12, TvUi.MUTED, false);
        badge.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(badge, new LinearLayout.LayoutParams(-1, dp(24)));
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(dp(186), dp(302));
        lp.rightMargin = dp(13);
        if (mode == MODE_GRID) lp.bottomMargin = dp(16);
        cell.setLayoutParams(lp);
        cell.setOnFocusChangeListener((v, focused) -> {
            cell.setBackgroundResource(focused ? R.drawable.bg_poster_focus_gold : R.drawable.bg_poster_idle_gold);
            float sc = TvUi.focusScale(context, focused ? 1.055f : 1f);
            cell.animate().scaleX(sc).scaleY(sc).setDuration(TvUi.reducedMotion(context) ? 0 : 110).start();
            cell.setElevation(focused ? dp(14) : 0);
        });
        return new Holder(cell, poster, name, badge);
    }

    @Override public void onBindViewHolder(Holder holder, int position) {
        final FarsiPlexTitle item = items.get(position);
        holder.cell.setTag(item.url);
        holder.poster.setContentDescription(item.name);
        if (item.poster != null && !item.poster.isEmpty()) images.load(holder.poster, item.poster);
        else images.clear(holder.poster);
        holder.title.setText(item.name);
        if (mode == MODE_EPISODE) {
            String stream = streams.get("farsiplex:" + item.url);
            String state = SeriesTracker.state(item.url, completedEntries, watchedEntries, resumeEntries);
            holder.badge.setText(!state.isEmpty() ? state : stream == null ? "مشاهدهٔ جزئیات" : "▶  آمادهٔ پخش");
        } else {
            boolean playable = streams.get("farsiplex:" + item.url) != null;
            String kindLabel = "movie".equals(item.kind) ? "فیلم" : "episode".equals(item.kind) ? "قسمت" : "سریال";
            String label = kindLabel + (item.year.isEmpty() ? "" : " · " + item.year);
            holder.badge.setText(playable ? "لینک شخصی ذخیره شده · " + label : label);
        }
        holder.cell.setOnClickListener(v -> callbacks.onSelect(item));
        holder.cell.setOnKeyListener((v, key, event) -> handleKey(holder, v, key, event));
    }

    @Override public void onViewRecycled(Holder holder) {
        images.clear(holder.poster);
        super.onViewRecycled(holder);
    }

    @Override public int getItemCount() {
        return items.size();
    }

    private boolean handleKey(Holder holder, View view, int key, KeyEvent event) {
        if (TvUi.activate(view, key, event)) return true;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        int pos = holder.getBindingAdapterPosition();
        if (pos == RecyclerView.NO_POSITION) return false;
        int count = items.size();
        RecyclerView rv = view.getParent() instanceof RecyclerView ? (RecyclerView) view.getParent() : null;

        if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
            boolean right = key == KeyEvent.KEYCODE_DPAD_RIGHT;
            int effectiveSpan = mode == MODE_GRID ? spanCount : Math.max(1, count);
            int next = PosterGridPolicy.nextHorizontal(pos, count, effectiveSpan, right);
            if (next >= 0) {
                focusPosition(rv, next);
                return true;
            }
            if (mode != MODE_EPISODE && PosterGridPolicy.opensMenuAtRightEdge(pos, count, effectiveSpan, right)) {
                return callbacks.onGridRightEdge(view);
            }
            return true;
        }
        if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
            boolean down = key == KeyEvent.KEYCODE_DPAD_DOWN;
            if (mode == MODE_GRID) {
                int next = PosterGridPolicy.nextVertical(pos, count, spanCount, down);
                if (next >= 0) {
                    focusPosition(rv, next);
                    return true;
                }
                return callbacks.onGridVerticalBoundary(view, down);
            }
            return callbacks.onRailVerticalMove(view, down);
        }
        return false;
    }

    static void focusPosition(RecyclerView rv, int position) {
        if (rv == null || position < 0) return;
        RecyclerView.ViewHolder existing = rv.findViewHolderForAdapterPosition(position);
        if (existing != null) {
            existing.itemView.requestFocus();
            rv.smoothScrollToPosition(position);
            return;
        }
        rv.scrollToPosition(position);
        rv.post(() -> {
            RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(position);
            if (vh != null) vh.itemView.requestFocus();
        });
    }
}

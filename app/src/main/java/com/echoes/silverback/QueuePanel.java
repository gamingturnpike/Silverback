package com.echoes.silverback;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/** Queue panel that slides over the right side of the stage (viewers see it instead of black). */
public class QueuePanel extends LinearLayout implements Player.Listener {

    private static final int RED = Color.parseColor("#FF2430");
    private static final int BG = Color.parseColor("#0E0E10");
    private static final int CARD = Color.parseColor("#1A1A1E");

    private final android.content.Context ctx;
    private final Runnable onClose;

    private Player player;
    private ImageView cover;
    private TextView nowTitle, nowArtist, playBtn, count;
    private RecyclerView list;
    private TextView empty;
    private QueueAdapter adapter;
    private ItemTouchHelper touch;

    public QueuePanel(android.content.Context context, Runnable onClose) {
        super(context);
        this.ctx = context;
        this.onClose = onClose;
        player = Player.get(ctx);

        LinearLayout root = this;
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(238, 10, 6, 8));
        bg.setStroke(dp(2), RED);
        bg.setCornerRadii(new float[]{dp(14), dp(14), 0, 0, 0, 0, dp(14), dp(14)});
        root.setBackground(bg);
        root.setPadding(dp(14), dp(12), dp(14), dp(10));
        root.setClickable(true); // taps on the panel don't reach the stage

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));
        TextView header = text("SILVERBACK QUEUE", 13, RED, true);
        header.setLetterSpacing(0.2f);
        head.addView(header, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = text("✕", 20, Color.WHITE, true);
        close.setPadding(dp(10), dp(2), dp(4), dp(2));
        close.setOnClickListener(v -> onClose.run());
        head.addView(close);

        // The list is the only scroller: the top section is its first item and CLEAR is its last,
        // so dragging a song to the edge auto-scrolls the whole panel
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        topSection = body;

        // Now playing card
        LinearLayout now = new LinearLayout(ctx);
        now.setOrientation(LinearLayout.HORIZONTAL);
        now.setGravity(Gravity.CENTER_VERTICAL);
        now.setPadding(dp(12), dp(12), dp(12), dp(12));
        now.setBackground(rounded(CARD, RED));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
        nlp.topMargin = dp(10);
        body.addView(now, nlp);

        cover = new ImageView(ctx);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackgroundColor(Color.parseColor("#2A0A0C"));
        now.addView(cover, new LinearLayout.LayoutParams(dp(64), dp(64)));

        LinearLayout nowText = new LinearLayout(ctx);
        nowText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ntp = new LinearLayout.LayoutParams(0, -2, 1);
        ntp.leftMargin = dp(12);
        now.addView(nowText, ntp);
        TextView label = text("NOW PLAYING", 11, RED, true);
        label.setLetterSpacing(0.15f);
        nowText.addView(label);
        nowTitle = text("", 17, Color.WHITE, true);
        nowTitle.setSingleLine(true);
        nowTitle.setEllipsize(TextUtils.TruncateAt.END);
        nowText.addView(nowTitle);
        nowArtist = text("", 14, Color.parseColor("#B5B5B5"), false);
        nowArtist.setSingleLine(true);
        nowText.addView(nowArtist);

        // Controls
        LinearLayout controls = new LinearLayout(ctx);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = dp(10);
        body.addView(controls, clp);
        playBtn = button("PLAY", v -> player.togglePause());
        controls.addView(playBtn, weight());
        controls.addView(button("SKIP", v -> player.skip()), weight());
        controls.addView(button("PASTE LINK", v -> paste()), weight());
        controls.addView(button("CLOSE", v -> onClose.run()), weight());

        // Music volume (what your stream hears)
        LinearLayout volRow = new LinearLayout(ctx);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        volRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(-1, -2);
        vlp.topMargin = dp(12);
        body.addView(volRow, vlp);
        TextView volLabel = text("VOLUME " + player.volumePercent() + "%", 12, Color.parseColor("#B5B5B5"), true);
        volRow.addView(volLabel, new LinearLayout.LayoutParams(dp(110), -2));
        SeekBar vol = new SeekBar(ctx);
        vol.setMax(Player.MAX_VOLUME_PCT);
        vol.setProgress(player.volumePercent());
        vol.setProgressTintList(android.content.res.ColorStateList.valueOf(RED));
        vol.setThumbTintList(android.content.res.ColorStateList.valueOf(RED));
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (!fromUser) return;
                player.setVolumePercent(p);
                volLabel.setText("VOLUME " + p + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        volRow.addView(vol, new LinearLayout.LayoutParams(0, -2, 1));

        count = text("", 12, Color.parseColor("#9A9A9A"), true);
        count.setLetterSpacing(0.15f);
        LinearLayout.LayoutParams cnt = new LinearLayout.LayoutParams(-2, -2);
        cnt.topMargin = dp(16);
        cnt.bottomMargin = dp(6);
        body.addView(count, cnt);

        empty = text("Queue is empty. Links from Discord, Share, or Paste Link show up here.",
                14, Color.parseColor("#777777"), false);
        empty.setPadding(0, dp(12), 0, 0);
        body.addView(empty);

        list = new RecyclerView(ctx);
        list.setLayoutManager(new LinearLayoutManager(ctx));
        adapter = new QueueAdapter();
        list.setAdapter(adapter);
        touch = new ItemTouchHelper(new DragCallback());
        touch.attachToRecyclerView(list);
        body.setPadding(0, 0, 0, dp(6));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        // Bottom row: clear (last item of the list)
        LinearLayout bottom = new LinearLayout(ctx);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setPadding(0, dp(8), 0, dp(4));
        bottom.addView(button("CLEAR UP NEXT", v -> player.clearUpNext()), weight());
        footerSection = bottom;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        player.addListener(this);
        lastRendered = "";
        lastNow = null;
        onPlayerChanged();
    }

    @Override
    protected void onDetachedFromWindow() {
        player.removeListener(this);
        super.onDetachedFromWindow();
    }

    private LinearLayout topSection, footerSection;
    private static final int TYPE_TOP = 0, TYPE_SONG = 1, TYPE_FOOTER = 2;

    /** Holder for the single top / footer section views. */
    private static final class Section extends RecyclerView.ViewHolder {
        Section(View v) { super(v); }
    }

    private String lastRendered = "";
    private boolean dragging;
    private String lastNow = null;

    @Override
    public void onPlayerChanged() {
        // Only touch views when something actually changed (keeps dragging smooth)
        Song s = player.current;
        String nowKey = s == null ? "" : s.id + (s.cover != null ? "+" : "-");
        if (!nowKey.equals(lastNow)) {
            lastNow = nowKey;
            nowTitle.setText(s != null ? s.title : "Nothing playing");
            nowArtist.setText(s != null ? s.artist : "Share or paste a Suno link");
            cover.setImageBitmap(s != null ? s.cover : null);
        }
        String label = player.isPlaying() ? "PAUSE" : "PLAY";
        if (!label.contentEquals(playBtn.getText())) playBtn.setText(label);

        // Rebuild the list only when the queue itself changed (never mid-drag)
        if (dragging) return;
        StringBuilder key = new StringBuilder();
        for (Song q : player.queue) key.append(q.id).append(q.cover != null ? '+' : '-');
        if (key.toString().equals(lastRendered)) return;
        lastRendered = key.toString();

        int n = player.queue.size();
        count.setText("UP NEXT  ·  " + n + (n == 1 ? " SONG" : " SONGS") + "   —   hold ≡ and drag to reorder");
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    // ---- drag-and-drop list ----

    private final class Row extends RecyclerView.ViewHolder {
        final TextView num, title, artist, handle;
        TextView who;
        final ImageView art;
        final View play, remove;

        Row(LinearLayout r, TextView num, ImageView art, TextView title, TextView artist,
            View play, View remove, TextView handle) {
            super(r);
            this.num = num;
            this.art = art;
            this.title = title;
            this.artist = artist;
            this.play = play;
            this.remove = remove;
            this.handle = handle;
        }
    }

    private final class QueueAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemCount() {
            return player.queue.size() + 2;   // top section + songs + clear
        }

        @Override
        public int getItemViewType(int pos) {
            return pos == 0 ? TYPE_TOP : pos == getItemCount() - 1 ? TYPE_FOOTER : TYPE_SONG;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull android.view.ViewGroup parent, int type) {
            if (type != TYPE_SONG) {
                View v = type == TYPE_TOP ? topSection : footerSection;
                if (v.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) v.getParent()).removeView(v);
                v.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
                return new Section(v);
            }
            LinearLayout r = new LinearLayout(ctx);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(4), dp(10), dp(10), dp(10));
            r.setBackground(rounded(CARD, RED));
            RecyclerView.LayoutParams rlp = new RecyclerView.LayoutParams(-1, -2);
            rlp.bottomMargin = dp(8);
            r.setLayoutParams(rlp);

            TextView handle = text("≡", 24, Color.parseColor("#B5B5B5"), true);
            handle.setGravity(Gravity.CENTER);
            r.addView(handle, new LinearLayout.LayoutParams(dp(36), dp(64)));

            TextView num = text("", 14, RED, true);
            num.setGravity(Gravity.CENTER);
            r.addView(num, new LinearLayout.LayoutParams(dp(22), -2));

            // same look as the Now Playing card: art + big title + artist
            ImageView art = new ImageView(ctx);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.setBackgroundColor(Color.parseColor("#2A0A0C"));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(64), dp(64));
            alp.leftMargin = dp(4);
            r.addView(art, alp);

            LinearLayout t = new LinearLayout(ctx);
            t.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1);
            tlp.leftMargin = dp(12);
            r.addView(t, tlp);
            TextView title = text("", 17, Color.WHITE, true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(title);
            TextView artist = text("", 14, Color.parseColor("#B5B5B5"), false);
            artist.setSingleLine(true);
            artist.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(artist);
            TextView who = text("", 12, Color.parseColor("#8A8A8A"), false);
            who.setSingleLine(true);
            who.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(who);

            // controls on their own line under the text so the names get the full width
            LinearLayout btns = new LinearLayout(ctx);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            t.addView(btns);
            TextView top = icon("⤒", null, true);
            TextView up = icon("▲", null, true);
            TextView down = icon("▼", null, true);
            TextView play = icon("▶", null, true);
            TextView remove = icon("✕", null, true);
            for (TextView b : new TextView[]{top, up, down, play, remove}) {
                b.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(38)));
                btns.addView(b);
            }

            Row h = new Row(r, num, art, title, artist, play, remove, handle);
            h.who = who;
            top.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition() - 1;
                if (p > 0) player.move(p, 0);
            });
            up.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition() - 1;
                if (p > 0) player.move(p, p - 1);
            });
            down.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition() - 1;
                if (p >= 0 && p < player.queue.size() - 1) player.move(p, p + 1);
            });
            handle.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) touch.startDrag(h);
                return false;
            });
            play.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition() - 1;
                if (p >= 0 && p < player.queue.size()) player.playNow(p);
            });
            remove.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition() - 1;
                if (p >= 0 && p < player.queue.size()) player.remove(p);
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int pos) {
            if (!(holder instanceof Row)) return;
            Row h = (Row) holder;
            Song q = player.queue.get(pos - 1);
            h.num.setText(String.valueOf(pos));
            h.title.setText(q.title);
            String who = q.requesterName == null || q.requesterName.isEmpty() ? "" : "requested by " + q.requesterName;
            h.artist.setText(q.artist.isEmpty() ? "Unknown artist" : q.artist);
            h.who.setText(who);
            h.who.setVisibility(who.isEmpty() ? View.GONE : View.VISIBLE);
            h.art.setImageBitmap(q.cover);
        }
    }

    private final class DragCallback extends ItemTouchHelper.SimpleCallback {
        DragCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return true; // hold anywhere on a song, or grab the ≡ handle
        }

        @Override
        public int getMovementFlags(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            return vh instanceof Row ? super.getMovementFlags(rv, vh) : 0;   // top / clear can't be dragged
        }

        @Override
        public int interpolateOutOfBoundsScroll(@NonNull RecyclerView rv, int viewSize, int viewSizeOutOfBounds,
                                                int totalSize, long msSinceStartScroll) {
            // scroll the list when a dragged song is held near the top/bottom edge (a bit quicker than stock)
            int v = super.interpolateOutOfBoundsScroll(rv, viewSize, viewSizeOutOfBounds, totalSize, msSinceStartScroll);
            int min = viewSizeOutOfBounds > 0 ? dp(4) : -dp(4);
            return v == 0 ? min : (int) (v * 1.6f);
        }

        @Override
        public boolean canDropOver(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder cur,
                                   @NonNull RecyclerView.ViewHolder target) {
            return target instanceof Row;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from,
                              @NonNull RecyclerView.ViewHolder to) {
            if (!(from instanceof Row) || !(to instanceof Row)) return false;
            int fa = from.getBindingAdapterPosition(), ta = to.getBindingAdapterPosition();
            if (fa == RecyclerView.NO_POSITION || ta == RecyclerView.NO_POSITION) return false;
            int f = fa - 1, t = ta - 1;
            if (f == RecyclerView.NO_POSITION || t == RecyclerView.NO_POSITION) return false;
            if (t < 0 || t >= player.queue.size()) return false;
            if (f < 0) return false;
            player.moveSilently(f, t);
            adapter.notifyItemMoved(fa, ta);
            return true;
        }

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder vh, int state) {
            super.onSelectedChanged(vh, state);
            if (state == ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                dragging = true;
                player.log("Queue: drag started on #" + vh.getBindingAdapterPosition());
                vh.itemView.setBackground(rounded(Color.parseColor("#2A0A0C"), RED));
                vh.itemView.setScaleX(1.03f);
                vh.itemView.setScaleY(1.03f);
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            super.clearView(rv, vh);
            if (!(vh instanceof Row)) return;
            vh.itemView.setBackground(rounded(CARD, RED));
            vh.itemView.setScaleX(1f);
            vh.itemView.setScaleY(1f);
            dragging = false;
            lastRendered = "";
            player.log("Queue: dropped at #" + vh.getBindingAdapterPosition());
            player.commitOrder();
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int dir) {
        }
    }

    private void paste() {
        ClipboardManager cm = ctx.getSystemService(ClipboardManager.class);
        ClipData clip = cm.getPrimaryClip();
        String text = (clip != null && clip.getItemCount() > 0)
                ? String.valueOf(clip.getItemAt(0).coerceToText(ctx)) : "";
        int found = player.addFromText(text);
        Toast.makeText(ctx, found == 0 ? "No Suno link on clipboard" : "Added to SilverBack",
                Toast.LENGTH_SHORT).show();
    }

    // ---- small UI helpers ----

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView button(String label, View.OnClickListener l) {
        TextView b = text(label, 13, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(6), dp(12), dp(6), dp(12));
        b.setBackground(rounded(Color.parseColor("#2A0A0C"), RED));
        b.setOnClickListener(l);
        return b;
    }

    private TextView icon(String glyph, View.OnClickListener l, boolean enabled) {
        TextView b = text(glyph, 19, enabled ? Color.WHITE : Color.parseColor("#444444"), true);
        b.setGravity(Gravity.CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(52)));
        if (enabled) b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = dp(3);
        p.rightMargin = dp(3);
        return p;
    }

    private GradientDrawable rounded(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(10));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}

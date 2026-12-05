package com.echoes.silverback;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.app.PictureInPictureParams;
import android.content.res.Configuration;
import android.util.Rational;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Surface;
import android.view.TextureView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class MainActivity extends Activity implements Player.Listener {

    static final String ACTION_EXIT = "com.echoes.silverback.EXIT";

    private Player player;
    private View nowGroup, controls;
    private ImageView cover;
    private TextView title, artist, elapsed, total, upNext, empty, btnPlay;
    private ProgressBar progress;
    private ScrollView debugPanel;
    private TextView debugText;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            handler.postDelayed(this, 500);
        }
    };
    private final Runnable hideControls = () -> controls.setVisibility(View.GONE);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);

        player = Player.get(this);
        nowGroup = findViewById(R.id.now_group);
        controls = findViewById(R.id.controls);
        cover = findViewById(R.id.cover);
        title = findViewById(R.id.title);
        artist = findViewById(R.id.artist);
        elapsed = findViewById(R.id.elapsed);
        total = findViewById(R.id.total);
        upNext = findViewById(R.id.up_next);
        empty = findViewById(R.id.empty);
        progress = findViewById(R.id.progress);
        btnPlay = findViewById(R.id.btn_play);
        debugPanel = findViewById(R.id.debug_panel);
        debugText = findViewById(R.id.debug_text);
        debugText.setOnClickListener(v -> debugPanel.setVisibility(View.GONE));
        findViewById(R.id.btn_debug).setOnClickListener(v -> {
            boolean show = debugPanel.getVisibility() != View.VISIBLE;
            debugPanel.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) refreshDebug();
            bumpControls();
        });

        findViewById(R.id.stage).setOnClickListener(v -> toggleControls());
        btnPlay.setOnClickListener(v -> { player.togglePause(); bumpControls(); });
        findViewById(R.id.btn_skip).setOnClickListener(v -> { player.skip(); bumpControls(); });
        findViewById(R.id.btn_mini).setOnClickListener(v -> goMini());
        findViewById(R.id.btn_queue).setOnClickListener(v -> {
            toggleQueue(true);
            controls.setVisibility(View.GONE);
        });
        findViewById(R.id.btn_discord).setOnClickListener(v -> discordSettings());
        findViewById(R.id.btn_paste).setOnClickListener(v -> { pasteLink(); bumpControls(); });
        findViewById(R.id.btn_clear).setOnClickListener(v -> { player.clearUpNext(); bumpControls(); });
        findViewById(R.id.btn_outro).setOnClickListener(v -> { player.playOutro(); bumpControls(); });
        findViewById(R.id.btn_requests).setOnClickListener(v -> {
            player.setRequestsOpen(!player.requestsOpen());
            Toast.makeText(this, "Requests " + (player.requestsOpen() ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
            bumpControls();
        });
        findViewById(R.id.btn_vol_down).setOnClickListener(v -> { changeVolume(-10); bumpControls(); });
        findViewById(R.id.btn_vol_up).setOnClickListener(v -> { changeVolume(10); bumpControls(); });

        attachEngine();
        setupStageVideo();
        applyStage();
        hideSystemBars();
        setPictureInPictureParams(pipParams());
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        DiscordWatcher.get(this).startIfEnabled();
        if (state == null) handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShare(intent);
    }

    private void handleShare(Intent i) {
        if (i != null && ACTION_EXIT.equals(i.getAction())) {
            PlayerService.shutdown(this);
            finishAndRemoveTask();
            return;
        }
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        String text = i.getStringExtra(Intent.EXTRA_TEXT);
        i.setAction(null);
        int found = player.addFromText(text);
        Toast.makeText(this, found == 0 ? "No Suno link found"
                : found == 1 ? "Added to SilverBack" : "Added " + found + " songs to SilverBack",
                Toast.LENGTH_SHORT).show();
    }

    private void pasteLink() {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        ClipData clip = cm.getPrimaryClip();
        String text = (clip != null && clip.getItemCount() > 0)
                ? String.valueOf(clip.getItemAt(0).coerceToText(this)) : "";
        int found = player.addFromText(text);
        Toast.makeText(this, found == 0 ? "No Suno link on clipboard" : "Added to SilverBack",
                Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        player.addListener(this);
        player.addAddListener(bananas);
        onPlayerChanged();
        resumeStageVideo();
        handler.post(tick);
    }

    @Override
    protected void onStop() {
        player.removeListener(this);
        player.removeAddListener(bananas);
        handler.removeCallbacks(tick);
        try {
            // keep animating in the mini window; only pause when SilverBack is really closed
            if (stageVideo != null && stageVideo.isPlaying() && !isInPictureInPictureMode()) stageVideo.pause();
        } catch (IllegalStateException ignored) {
        }
        super.onStop();
    }

    // 🍌 banana shower whenever a song is added
    private final Player.AddListener bananas = s ->
            ((BananaRainView) findViewById(R.id.banana_rain)).drop();

    // ---- animated (video) cover art ----
    private MediaPlayer coverPlayer;
    private String coverVideoUrl;
    private Surface coverSurface;

    private void updateCoverVideo(String url) {
        if (url == null ? coverVideoUrl == null : url.equals(coverVideoUrl)) return;
        coverVideoUrl = url;
        TextureView tv = findViewById(R.id.cover_video);
        if (coverPlayer != null) {
            coverPlayer.release();
            coverPlayer = null;
        }
        if (url == null) {
            tv.setAlpha(0.01f);
            return;
        }
        if (tv.getSurfaceTextureListener() == null) {
            tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                    coverSurface = new Surface(st);
                    startCoverVideo();
                }

                @Override
                public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
                }

                @Override
                public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                    if (coverPlayer != null) {
                        coverPlayer.release();
                        coverPlayer = null;
                    }
                    coverSurface = null;
                    return true;
                }

                @Override
                public void onSurfaceTextureUpdated(SurfaceTexture st) {
                }
            });
        }
        if (tv.isAvailable() && coverSurface == null) coverSurface = new Surface(tv.getSurfaceTexture());
        startCoverVideo();
    }

    private void startCoverVideo() {
        TextureView tv = findViewById(R.id.cover_video);
        if (coverVideoUrl == null || coverSurface == null || coverPlayer != null) return;
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(coverVideoUrl);
            mp.setSurface(coverSurface);
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setOnVideoSizeChangedListener((m, vw, vh) -> cropToSquare(tv, vw, vh));
            mp.setOnPreparedListener(m -> {
                m.start();
                tv.setAlpha(1f);
            });
            mp.setOnErrorListener((m, a, b) -> {
                tv.setAlpha(0.01f);
                return true;
            });
            mp.prepareAsync();
            coverPlayer = mp;
        } catch (Exception e) {
            tv.setAlpha(0.01f);
        }
    }

    /** Fill the square cover box without stretching the video (center crop). */
    private void cropToSquare(TextureView tv, int vw, int vh) {
        if (vw <= 0 || vh <= 0) return;
        float vwR = tv.getWidth(), vhR = tv.getHeight();
        if (vwR <= 0 || vhR <= 0) return;
        float scale = Math.max(vwR / vw, vhR / vh);
        float sx = vw * scale / vwR, sy = vh * scale / vhR;
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(sx, sy, vwR / 2f, vhR / 2f);
        tv.setTransform(m);
    }

    // ---- animated stage loop ----
    private MediaPlayer stageVideo;
    private boolean stageVideoReady;

    private void resumeStageVideo() {
        try {
            if (stageVideo != null && stageVideoReady && !stageVideo.isPlaying()) stageVideo.start();
        } catch (IllegalStateException ignored) {
        }
    }

    // ---- Stage 1 / Stage 2 + snow (switches live in the DISCORD box) ----
    private android.content.SharedPreferences stagePrefs() {
        return getSharedPreferences("silverback", MODE_PRIVATE);
    }

    private int stageNumber() { return stagePrefs().getInt("stage", 1) == 2 ? 2 : 1; }

    private boolean snowOn() { return stagePrefs().getBoolean("snow", true); }

    private android.graphics.Bitmap hornSprite;

    private void applyStage() {
        int st = stageNumber();
        ((android.widget.ImageView) findViewById(R.id.overlay)).setImageResource(
                st == 2 ? R.drawable.stage2_overlay : R.drawable.silverback_overlay);
        ((StageLayout) findViewById(R.id.stage)).setStage(st);
        ((EffectsView) findViewById(R.id.effects)).setStage(st);
        if (st == 2 && hornSprite == null) {
            hornSprite = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.gorilla_horn);
        }
        ((BananaRainView) findViewById(R.id.banana_rain)).setSprite(st == 2 ? hornSprite : null);
        ((SnowView) findViewById(R.id.snow)).setSnowing(snowOn());
    }

    private void setStage(int st) {
        if (st == stageNumber()) return;
        stagePrefs().edit().putInt("stage", st).apply();
        applyStage();
        if (stageSurface != null) startStageVideo(stageSurface);
    }

    private SurfaceTexture stageSurface;

    private void startStageVideo(SurfaceTexture st) {
        if (stageVideo != null) {
            stageVideo.release();
            stageVideo = null;
        }
        stageVideoReady = false;
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(MainActivity.this, Uri.parse("android.resource://" + getPackageName() + "/"
                    + (stageNumber() == 2 ? R.raw.stage2_loop : R.raw.stage_loop)));
            if (stageVideoSurface != null) stageVideoSurface.release();
            stageVideoSurface = new Surface(st);
            mp.setSurface(stageVideoSurface);
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setOnPreparedListener(m -> {
                stageVideoReady = true;
                m.start();
            });
            mp.setOnErrorListener((m, what, extra) -> {
                player.log("Stage video error " + what + "/" + extra);
                return true;
            });
            mp.prepareAsync();
            stageVideo = mp;
        } catch (Exception e) {
            player.log("Stage video failed: " + e.getMessage());
        }
    }

    private Surface stageVideoSurface;

    private void setupStageVideo() {
        TextureView tv = findViewById(R.id.stage_video);
        tv.setOpaque(false);
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                stageSurface = st;
                startStageVideo(st);
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                stageSurface = null;
                if (stageVideo != null) {
                    stageVideo.release();
                    stageVideo = null;
                    stageVideoReady = false;
                }
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {
            }
        });
    }

    /** Suno's player must sit in a real on-screen window to play reliably; it hides behind the stage. */
    private void attachEngine() {
        WebView w = player.engineView();
        if (w.getParent() instanceof ViewGroup) ((ViewGroup) w.getParent()).removeView(w);
        ((FrameLayout) findViewById(R.id.engine_host)).addView(w,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onDestroy() {
        WebView w = player.engineView();
        if (w.getParent() instanceof ViewGroup) ((ViewGroup) w.getParent()).removeView(w);
        super.onDestroy();
    }

    private void discordSettings() {
        DiscordWatcher dw = DiscordWatcher.get(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        // Status + recent activity at the top, everything scrolls together
        TextView statusView = new TextView(this);
        statusView.setTextSize(14);
        box.addView(statusView);

        EditText token = new EditText(this);
        token.setHint("Bot token");
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setText(dw.token());
        EditText channel = new EditText(this);
        channel.setHint("Channel ID");
        channel.setInputType(InputType.TYPE_CLASS_NUMBER);
        channel.setText(dw.channel());
        box.addView(token);
        box.addView(channel);

        // Songs per person: −  N  +
        LinearLayout lim = new LinearLayout(this);
        lim.setOrientation(LinearLayout.HORIZONTAL);
        lim.setGravity(android.view.Gravity.CENTER_VERTICAL);
        lim.setPadding(0, pad / 2, 0, 0);
        TextView limLabel = new TextView(this);
        limLabel.setText("Songs per person at a time");
        limLabel.setTextSize(15);
        lim.addView(limLabel, new LinearLayout.LayoutParams(0, -2, 1));
        TextView minus = new TextView(this), plus = new TextView(this), num = new TextView(this);
        minus.setText("  −  ");
        plus.setText("  +  ");
        for (TextView b : new TextView[]{minus, plus, num}) {
            b.setTextSize(22);
            b.setGravity(android.view.Gravity.CENTER);
        }
        num.setText(String.valueOf(player.perPersonLimit()));
        num.setMinWidth(pad * 2);
        minus.setOnClickListener(v -> {
            player.setPerPersonLimit(player.perPersonLimit() - 1);
            num.setText(String.valueOf(player.perPersonLimit()));
        });
        plus.setOnClickListener(v -> {
            player.setPerPersonLimit(player.perPersonLimit() + 1);
            num.setText(String.valueOf(player.perPersonLimit()));
        });
        lim.addView(minus);
        lim.addView(num);
        lim.addView(plus);
        box.addView(lim);

        // People with no limit (the bot's owner is always unlimited)
        EditText vip = new EditText(this);
        vip.setHint("No-limit users: Discord usernames, comma separated");
        vip.setText(dw.unlimitedNames());
        vip.setTextSize(14);
        box.addView(vip);

        // Requests on/off
        android.widget.Switch req = new android.widget.Switch(this);
        req.setText("Accept song requests from Discord");
        req.setTextSize(15);
        req.setChecked(player.requestsOpen());
        req.setPadding(0, pad / 2, 0, 0);
        req.setOnCheckedChangeListener((b, on) -> player.setRequestsOpen(on));
        box.addView(req);

        // Stage + snow (kept here so they stay off the main bar)
        android.widget.Switch stage2 = new android.widget.Switch(this);
        stage2.setText("Stage 2 — Silverback Uncaged");
        stage2.setTextSize(15);
        stage2.setChecked(stageNumber() == 2);
        stage2.setPadding(0, pad / 2, 0, 0);
        stage2.setOnCheckedChangeListener((b, on) -> setStage(on ? 2 : 1));
        box.addView(stage2);

        android.widget.Switch snow = new android.widget.Switch(this);
        snow.setText("Snow");
        snow.setTextSize(15);
        snow.setChecked(snowOn());
        snow.setPadding(0, pad / 2, 0, 0);
        snow.setOnCheckedChangeListener((b, on) -> {
            stagePrefs().edit().putBoolean("snow", on).apply();
            ((SnowView) findViewById(R.id.snow)).setSnowing(on);
        });
        box.addView(snow);

        // Outro moved off the main bar
        android.widget.Button outro = new android.widget.Button(this);
        outro.setText("Play Outro");
        outro.setOnClickListener(v -> player.playOutro());
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-2, -2);
        olp.topMargin = pad / 2;
        olp.bottomMargin = pad / 2;
        box.addView(outro, olp);
        String status = !dw.isRunning() ? "Off" : dw.isConnected() ? "On — connected" : "On — connecting";
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Discord link watcher  (v" + BuildConfig.VERSION_NAME + ")")
                .setView(wrapScroll(box, statusView,
                        "Status: " + status + "\nRecent:\n" + player.discordLog()))
                .setPositiveButton("Save & connect", (d, w) -> {
                    String tk = token.getText().toString().replaceAll("\\s", "").replaceFirst("^(?i)bot", "");
                    dw.save(tk, channel.getText().toString().replaceAll("\\D", ""));
                    dw.saveUnlimitedNames(vip.getText().toString());
                    Toast.makeText(this, "Discord: connecting…", Toast.LENGTH_SHORT).show();
                    dw.start();
                })
                .setNeutralButton("Turn off", (d, w) -> dw.turnOff())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private final Runnable hideVol = () -> findViewById(R.id.vol_label).setVisibility(View.GONE);

    private void changeVolume(int delta) {
        player.setVolumePercent(player.volumePercent() + delta);
        TextView l = findViewById(R.id.vol_label);
        l.setText("VOLUME " + player.volumePercent() + "%");
        l.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideVol);
        handler.postDelayed(hideVol, 1500);
    }

    // ---- queue panel over the right side of the stage ----
    private QueuePanel queuePanel;

    private void toggleQueue(boolean show) {
        if (queuePanel == null) {
            queuePanel = new QueuePanel(this, () -> toggleQueue(false));
            int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.55f);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    Math.max(w, (int) (420 * getResources().getDisplayMetrics().density)),
                    FrameLayout.LayoutParams.MATCH_PARENT, android.view.Gravity.END);
            ((FrameLayout) findViewById(R.id.root)).addView(queuePanel, lp);
            queuePanel.setVisibility(View.GONE);
        }
        queuePanel.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private View wrapScroll(LinearLayout box, TextView statusView, String status) {
        statusView.setText(status);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        return sv;
    }

    private void goMini() {
        try {
            enterPictureInPictureMode(pipParams());
        } catch (Exception e) {
            Toast.makeText(this, "Turn on Picture-in-picture for SilverBack in Settings", Toast.LENGTH_LONG).show();
            return;
        }

    }

    /** Mini window keeps the whole stage at the overlay's shape. */
    private PictureInPictureParams pipParams() {
        PictureInPictureParams.Builder b = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(1672, 941));
        if (Build.VERSION.SDK_INT >= 31) {
            b.setAutoEnterEnabled(true);
            b.setSeamlessResizeEnabled(false);
        }
        return b.build();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT < 31) {
            try {
                enterPictureInPictureMode(pipParams());
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, Configuration newConfig) {
        super.onPictureInPictureModeChanged(inPip, newConfig);
        resumeStageVideo();
        if (inPip) {
            if (queuePanel != null) queuePanel.setVisibility(View.GONE);
            handler.removeCallbacks(hideControls);
            controls.setVisibility(View.GONE);
        } else {
            hideSystemBars();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    private android.graphics.Bitmap lastFireflyArt;

    @Override
    public void onPlayerChanged() {
        Song s = player.current;
        boolean has = s != null;
        nowGroup.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
        if (!has) updateCoverVideo(null);
        empty.setVisibility(has ? View.GONE : View.VISIBLE);
        btnPlay.setText(player.isPlaying() ? "PAUSE" : "PLAY");
        if (has) {
            title.setText(s.title);
            artist.setText(s.artist);
            artist.setVisibility(s.artist.isEmpty() ? View.GONE : View.VISIBLE);
            cover.setImageBitmap(s.cover);
            if (s.cover != lastFireflyArt) {
                lastFireflyArt = s.cover;
                ((FireflyView) findViewById(R.id.fireflies)).setArt(s.cover);
            }
            updateCoverVideo(s.isVideoCover() ? s.imageUrl : null);
        }
        StringBuilder sb = new StringBuilder();
        int n = player.queue.size();
        for (int i = 0; i < Math.min(2, n); i++) {
            Song q = player.queue.get(i);
            if (sb.length() > 0) sb.append('\n');
            sb.append(i + 1).append("   ").append(q.title);
            if (!q.artist.isEmpty()) sb.append("  —  ").append(q.artist);
        }
        if (n > 2) sb.append("\n+").append(n - 2).append(" more");
        upNext.setText(n == 0 ? "—" : sb.toString());
        ((TextView) findViewById(R.id.btn_requests)).setText(player.requestsOpen() ? "REQUESTS ON" : "REQUESTS OFF");
        updateProgress();
        if (debugPanel.getVisibility() == View.VISIBLE) refreshDebug();
    }

    private void refreshDebug() {
        debugText.setText(player.debugText());
        debugPanel.post(() -> debugPanel.fullScroll(View.FOCUS_DOWN));
    }

    private void updateProgress() {
        int dur = player.durationMs(), pos = player.positionMs();
        progress.setMax(Math.max(1, dur));
        progress.setProgress(pos);
        elapsed.setText(fmt(pos));
        total.setText(dur > 0 ? fmt(dur) : "--:--");
        btnPlay.setText(player.isPlaying() ? "PAUSE" : "PLAY");
    }

    private static String fmt(int ms) {
        int s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void toggleControls() {
        if (isInPictureInPictureMode()) return;
        if (controls.getVisibility() == View.VISIBLE) {
            handler.removeCallbacks(hideControls);
            controls.setVisibility(View.GONE);
        } else {
            controls.setVisibility(View.VISIBLE);
            bumpControls();
        }
    }

    private void bumpControls() {
        handler.removeCallbacks(hideControls);
        handler.postDelayed(hideControls, 4000);
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }
}

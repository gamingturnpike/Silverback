package com.echoes.silverback;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/**
 * Subtle fireflies behind the song info, tinted with the album art's colours.
 * They pulse to a steady beat while music plays and dim when paused.
 */
public class FireflyView extends View {

    private static final int COUNT = 26;
    private static final long FRAME_MS = 33;

    private final Random rnd = new Random();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] x = new float[COUNT], y = new float[COUNT], vx = new float[COUNT], vy = new float[COUNT],
            size = new float[COUNT], phase = new float[COUNT], band = new float[COUNT];
    private final int[] colorIdx = new int[COUNT];
    private int[] colors = {Color.rgb(255, 200, 90), Color.rgb(255, 140, 60), Color.rgb(255, 230, 150)};
    private final RadialGradient[] shaders = new RadialGradient[3];
    private float level;   // smoothed "EQ" energy 0..1
    private long last;
    private boolean seeded;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            postDelayed(this, FRAME_MS);
        }
    };

    public FireflyView(Context c) { super(c); init(); }

    public FireflyView(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        setClickable(false);
        setFocusable(false);
        p.setBlendMode(BlendMode.PLUS);
        buildShaders();
    }

    private void buildShaders() {
        for (int i = 0; i < 3; i++) {
            int c = colors[i % colors.length];
            shaders[i] = new RadialGradient(0, 0, 1, new int[]{
                    Color.argb(255, Math.min(255, Color.red(c) + 60), Math.min(255, Color.green(c) + 60), Math.min(255, Color.blue(c) + 60)),
                    Color.argb(130, Color.red(c), Color.green(c), Color.blue(c)),
                    Color.argb(0, Color.red(c), Color.green(c), Color.blue(c))},
                    new float[]{0, 0.25f, 1}, Shader.TileMode.CLAMP);
        }
    }

    /** Pick three bright, colourful tones from the cover. */
    public void setArt(Bitmap art) {
        if (art == null) return;
        try {
            Bitmap s = Bitmap.createScaledBitmap(art, 24, 24, true);
            int[] px = new int[24 * 24];
            s.getPixels(px, 0, 24, 0, 0, 24, 24);
            // 12 hue buckets, weighted by saturation * brightness
            float[] weight = new float[12];
            float[][] sum = new float[12][3];
            float[] hsv = new float[3];
            for (int c : px) {
                Color.colorToHSV(c, hsv);
                if (hsv[1] < 0.25f || hsv[2] < 0.3f) continue;
                int b = (int) (hsv[0] / 30f) % 12;
                float w = hsv[1] * hsv[2];
                weight[b] += w;
                sum[b][0] += Color.red(c) * w;
                sum[b][1] += Color.green(c) * w;
                sum[b][2] += Color.blue(c) * w;
            }
            int[] out = new int[3];
            int found = 0;
            for (int k = 0; k < 3; k++) {
                int best = -1;
                for (int b = 0; b < 12; b++) if (weight[b] > 0 && (best < 0 || weight[b] > weight[best])) best = b;
                if (best < 0) break;
                float w = weight[best];
                int c = Color.rgb((int) (sum[best][0] / w), (int) (sum[best][1] / w), (int) (sum[best][2] / w));
                Color.colorToHSV(c, hsv);
                hsv[1] = Math.max(hsv[1], 0.6f);
                hsv[2] = 1f;
                out[found++] = Color.HSVToColor(hsv);
                weight[best] = 0;
            }
            if (found == 0) return;
            for (int k = found; k < 3; k++) out[k] = out[k % found];
            colors = out;
            buildShaders();
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        last = SystemClock.uptimeMillis();
        removeCallbacks(tick);
        post(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void spawn(int i) {
        float w = getWidth(), h = getHeight();
        x[i] = rnd.nextFloat() * w;
        y[i] = rnd.nextFloat() * h;
        float a = rnd.nextFloat() * 6.28f, sp = 8 + rnd.nextFloat() * 18;
        vx[i] = (float) Math.cos(a) * sp;
        vy[i] = (float) Math.sin(a) * sp;
        size[i] = 5 + rnd.nextFloat() * 7;
        phase[i] = rnd.nextFloat() * 6.28f;
        band[i] = rnd.nextFloat();
        colorIdx[i] = rnd.nextInt(3);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w == 0) return;
        if (!seeded) {
            for (int i = 0; i < COUNT; i++) spawn(i);
            seeded = true;
        }
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        float t = now / 1000f;
        boolean playing = Player.get(getContext()).isPlaying();

        // simulated EQ: kick on the beat (~120 BPM) plus a little shimmer
        float beat = (float) Math.pow(Math.max(0, Math.sin(t * Math.PI * 2 * 2.0)), 4);
        float target = playing ? 0.45f + 0.55f * beat : 0.12f;
        level += (target - level) * Math.min(1, dt * (target > level ? 14 : 4));

        for (int i = 0; i < COUNT; i++) {
            // slow wandering drift
            vx[i] += (rnd.nextFloat() - 0.5f) * 30 * dt;
            vy[i] += (rnd.nextFloat() - 0.5f) * 30 * dt;
            float sp = (float) Math.hypot(vx[i], vy[i]);
            if (sp > 26) { vx[i] *= 26 / sp; vy[i] *= 26 / sp; }
            float boost = playing ? 1 + level * 0.8f : 0.6f;
            x[i] += vx[i] * dt * boost;
            y[i] += vy[i] * dt * boost;
            if (x[i] < -20) x[i] = w + 20;
            if (x[i] > w + 20) x[i] = -20;
            if (y[i] < -20) y[i] = h + 20;
            if (y[i] > h + 20) y[i] = -20;

            // each fly reacts to a different "band" so they don't all flash together
            float own = 0.5f + 0.5f * (float) Math.sin(t * (1.5f + band[i] * 3) + phase[i]);
            float glow = 0.18f + 0.5f * level * (0.4f + 0.6f * own);
            p.setShader(shaders[colorIdx[i]]);
            p.setAlpha((int) (255 * Math.min(0.7f, glow)));
            float r = size[i] * (1.6f + level * 1.4f * own);
            c.save();
            c.translate(x[i], y[i]);
            c.scale(r, r);
            c.drawCircle(0, 0, 1, p);
            c.restore();
        }
    }
}

package com.echoes.silverback;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/** ❄ Snow over the stage. Density drifts randomly between flurries and heavy snow. */
public class SnowView extends View {

    private static final int MAX = 320;
    private static final long FRAME_MS = 33;

    private final Random rnd = new Random();
    private final Paint flake = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] x = new float[MAX], y = new float[MAX], depth = new float[MAX],
            phase = new float[MAX], swayAmt = new float[MAX];
    private final boolean[] alive = new boolean[MAX];
    private float density = 0.4f, target = 0.4f, wind = 0f, windTarget = 0f;
    private long nextChange, last;
    private boolean on;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            if (on) postDelayed(this, FRAME_MS);
        }
    };

    public SnowView(Context c) { super(c); init(); }

    public SnowView(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        setClickable(false);
        setFocusable(false);
        flake.setShader(new RadialGradient(0, 0, 1, new int[]{Color.argb(255, 255, 255, 255),
                Color.argb(150, 235, 245, 255), Color.argb(0, 220, 235, 255)},
                new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
    }

    public void setSnowing(boolean snow) {
        if (on == snow) return;
        on = snow;
        removeCallbacks(tick);
        if (on) {
            last = SystemClock.uptimeMillis();
            for (int i = 0; i < MAX; i++) alive[i] = false;
            post(tick);
        } else {
            invalidate();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (on) { removeCallbacks(tick); post(tick); }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void spawn(int i, boolean top) {
        float w = getWidth(), h = getHeight();
        depth[i] = 0.25f + rnd.nextFloat() * 0.75f;       // 1 = close, big and fast
        x[i] = rnd.nextFloat() * (w * 1.2f) - w * 0.1f;
        y[i] = top ? -10 - rnd.nextFloat() * h * 0.1f : rnd.nextFloat() * h;
        phase[i] = rnd.nextFloat() * 6.28f;
        swayAmt[i] = 6 + rnd.nextFloat() * 18;
        alive[i] = true;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!on || getWidth() == 0) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        float t = now / 1000f, w = getWidth(), h = getHeight(), unit = h / 941f;

        // pick a new random density (and wind) every 5–20 s, then ease toward it
        if (now > nextChange) {
            float r = rnd.nextFloat();
            target = r < 0.15f ? 0.05f + rnd.nextFloat() * 0.1f      // light flurry
                    : r < 0.75f ? 0.2f + rnd.nextFloat() * 0.4f       // steady snow
                    : 0.6f + rnd.nextFloat() * 0.4f;                  // heavy snow
            windTarget = (rnd.nextFloat() - 0.5f) * 60f;
            nextChange = now + 5000 + rnd.nextInt(15000);
        }
        density += (target - density) * Math.min(1, dt * 0.4f);
        wind += (windTarget - wind) * Math.min(1, dt * 0.3f);
        int want = (int) (MAX * density);

        for (int i = 0; i < MAX; i++) {
            if (!alive[i]) {
                if (i < want && rnd.nextFloat() < 0.08f) spawn(i, true);
                continue;
            }
            float d = depth[i];
            y[i] += (40 + 110 * d) * unit * dt;
            x[i] += (wind * d + swayAmt[i] * (float) Math.cos(t * (0.8f + d) + phase[i])) * unit * dt;
            if (y[i] > h + 10 || x[i] < -40 || x[i] > w + 40) {
                alive[i] = false;   // only respawns while under the current density
                continue;
            }
            float r = (1.6f + 4.2f * d) * unit;
            flake.setAlpha((int) (110 + 145 * d));
            c.save();
            c.translate(x[i], y[i]);
            c.scale(r, r);
            c.drawCircle(0, 0, 1, flake);
            c.restore();
        }
    }
}

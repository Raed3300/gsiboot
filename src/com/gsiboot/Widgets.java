package com.gsiboot;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Hand-drawn Material 3 Expressive components (the framework ships none). */
final class Widgets {
    private Widgets() {}

    static final int FILLED = 0, TONAL = 1, OUTLINE = 2, TEXT = 3, DANGER = 4, DANGER_TONAL = 5;

    // ================================================================== icons

    static final class Icon extends Drawable {
        static final int POWER = 0, LAYERS = 1, TUNE = 2, CHEVRON = 3, HOME = 4, SEARCH = 5, PLUS = 6, CHECK = 7,
                CATALOG = 8, SETTINGS = 9;
        private final int type;
        private int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Icon(int type, int color) {
            this.type = type;
            this.color = color;
        }

        void setColor(int c) { color = c; invalidateSelf(); }

        @Override public void draw(Canvas cv) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height()) / 24f;
            cv.save();
            cv.translate(b.left + (b.width() - 24 * s) / 2f, b.top + (b.height() - 24 * s) / 2f);
            cv.scale(s, s);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.1f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            path.reset();
            switch (type) {
                case POWER:
                    cv.drawArc(new RectF(5.2f, 5.6f, 18.8f, 19.2f), -50, 280, false, p);
                    cv.drawLine(12, 3, 12, 11.5f, p);
                    break;
                case LAYERS:
                    path.moveTo(12, 3.2f); path.lineTo(21, 8); path.lineTo(12, 12.8f); path.lineTo(3, 8); path.close();
                    cv.drawPath(path, p);
                    path.reset();
                    path.moveTo(3, 12.2f); path.lineTo(12, 17); path.lineTo(21, 12.2f);
                    path.moveTo(3, 16.2f); path.lineTo(12, 21); path.lineTo(21, 16.2f);
                    cv.drawPath(path, p);
                    break;
                case TUNE:
                    cv.drawLine(4, 7, 20, 7, p);
                    cv.drawLine(4, 12, 20, 12, p);
                    cv.drawLine(4, 17, 20, 17, p);
                    p.setStyle(Paint.Style.FILL);
                    cv.drawCircle(9, 7, 2.7f, p);
                    cv.drawCircle(15, 12, 2.7f, p);
                    cv.drawCircle(8, 17, 2.7f, p);
                    break;
                case CHEVRON:
                    path.moveTo(6, 9.5f); path.lineTo(12, 15.5f); path.lineTo(18, 9.5f);
                    cv.drawPath(path, p);
                    break;
                case HOME:
                    path.moveTo(3.8f, 11); path.lineTo(12, 4); path.lineTo(20.2f, 11);
                    path.moveTo(6, 9.6f); path.lineTo(6, 20); path.lineTo(18, 20); path.lineTo(18, 9.6f);
                    cv.drawPath(path, p);
                    break;
                case SEARCH:
                    cv.drawCircle(10.5f, 10.5f, 5.8f, p);
                    cv.drawLine(14.8f, 14.8f, 20, 20, p);
                    break;
                case PLUS:
                    cv.drawLine(12, 5, 12, 19, p);
                    cv.drawLine(5, 12, 19, 12, p);
                    break;
                case CHECK:
                    path.moveTo(5, 12.8f); path.lineTo(10, 17.5f); path.lineTo(19, 7.5f);
                    cv.drawPath(path, p);
                    break;
                case CATALOG:
                    for (int gy = 0; gy < 2; gy++) {
                        for (int gx = 0; gx < 2; gx++) {
                            cv.drawRoundRect(new RectF(4 + gx * 8, 4 + gy * 8, 10 + gx * 8, 10 + gy * 8), 1.6f, 1.6f, p);
                        }
                    }
                    break;
                case SETTINGS:
                    cv.drawCircle(12, 12, 3.2f, p);
                    cv.drawCircle(12, 12, 7.3f, p);
                    for (int d = 0; d < 8; d++) {
                        double a = Math.toRadians(d * 45);
                        cv.drawLine(12 + 7.3f * (float) Math.cos(a), 12 + 7.3f * (float) Math.sin(a),
                                12 + 9.5f * (float) Math.cos(a), 12 + 9.5f * (float) Math.sin(a), p);
                    }
                    break;
                default:
                    break;
            }
            cv.restore();
        }

        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static ImageView iconView(M3 m, int type, int color, float sizeDp) {
        ImageView v = new ImageView(m.ctx);
        Icon i = new Icon(type, color);
        v.setImageDrawable(i);
        v.setLayoutParams(new LinearLayout.LayoutParams(m.dp(sizeDp), m.dp(sizeDp)));
        return v;
    }

    // ================================================================== buttons

    /** Pill button whose corners relax into a rounded square while it is pressed (M3 Expressive shape morph). */
    static final class MorphButton extends TextView {
        private final GradientDrawable fill = new GradientDrawable();
        private final GradientDrawable mask = new GradientDrawable();
        private final float pressedPx;
        private final boolean miuix;
        private float rest, cur;
        private ValueAnimator anim;

        MorphButton(M3 m, CharSequence label, int style, Icon icon) {
            super(m.ctx);
            miuix = m.miuix;
            int bg, fg, stroke = 0;
            switch (style) {
                case FILLED: bg = m.primary; fg = m.onPrimary; break;
                case TONAL: bg = m.secondaryContainer; fg = m.onSecondaryContainer; break;
                case OUTLINE: bg = 0; fg = m.primary; stroke = m.outline; break;
                case DANGER: bg = 0; fg = m.error; break;
                case DANGER_TONAL: bg = m.errorContainer; fg = m.onErrorContainer; break;
                default: bg = 0; fg = m.primary; break;
            }
            fill.setColor(bg);
            if (stroke != 0) fill.setStroke(m.dp(1), stroke);
            mask.setColor(0xFF000000);
            setBackground(new RippleDrawable(ColorStateList.valueOf(M3.alpha(fg, 0.16f)), fill, mask));
            setText(L.t(label));
            if (L.rtl()) setTextDirection(android.view.View.TEXT_DIRECTION_RTL);
            setTextColor(fg);
            setTypeface(m.tf(style == FILLED ? 700 : 600));
            setTextSize(style == FILLED ? (miuix ? 15 : 16) : 14);
            setAllCaps(false);
            setGravity(Gravity.CENTER);
            setSingleLine(true);
            setLetterSpacing(miuix ? 0f : 0.01f);
            setPadding(m.dp(miuix ? 18 : 22), 0, m.dp(miuix ? 18 : 22), 0);
            if (icon != null) {
                icon.setColor(fg);
                icon.setBounds(0, 0, m.dp(20), m.dp(20));
                setCompoundDrawablesRelative(icon, null, null, null);
                setCompoundDrawablePadding(m.dp(8));
            }
            setClickable(true);
            setFocusable(true);
            pressedPx = m.dp(14);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            rest = h / 2f;
            if (anim == null || !anim.isRunning()) {
                if (miuix) apply(Math.min(mDensity(), rest));
                else apply(isPressed() ? pressedPx : rest);
            }
        }

        private float mDensity() { return getResources().getDisplayMetrics().density * 12f; }

        private void apply(float r) {
            cur = r;
            fill.setCornerRadius(r);
            mask.setCornerRadius(r);
            invalidate();
        }

        @Override public void setPressed(boolean pressed) {
            boolean was = isPressed();
            super.setPressed(pressed);
            if (miuix || rest == 0 || was == pressed) return;
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(cur, pressed ? Math.min(pressedPx, rest) : rest);
            anim.setDuration(pressed ? 120 : 260);
            anim.setInterpolator(pressed ? new DecelerateInterpolator() : new OvershootInterpolator(1.6f));
            anim.addUpdateListener(a -> apply((float) a.getAnimatedValue()));
            anim.start();
        }
    }

    static MorphButton button(M3 m, CharSequence label, int style, Icon icon, View.OnClickListener l) {
        MorphButton b = new MorphButton(m, label, style, icon);
        b.setOnClickListener(l);
        return b;
    }

    // ================================================================== switch

    static final class M3Switch extends View {
        interface Listener { void onChange(M3Switch s, boolean on); }

        private final M3 m;
        private boolean checked;
        private float prog, press;
        private Listener listener;
        private ValueAnimator anim, pressAnim;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Icon check;

        M3Switch(M3 m) {
            super(m.ctx);
            this.m = m;
            check = new Icon(Icon.CHECK, m.primary);
            setClickable(true);
            setFocusable(true);
            setOnClickListener(v -> toggleByUser());
        }

        boolean isChecked() { return checked; }
        void setListener(Listener l) { listener = l; }

        /** Programmatic change: no listener call. */
        void setChecked(boolean on) {
            if (checked == on) return;
            checked = on;
            animateTo(on ? 1f : 0f);
        }

        private void toggleByUser() {
            checked = !checked;
            animateTo(checked ? 1f : 0f);
            if (listener != null) listener.onChange(this, checked);
        }

        private void animateTo(float to) {
            if (anim != null) anim.cancel();
            if (!isAttachedToWindow()) { prog = to; invalidate(); return; }
            anim = ValueAnimator.ofFloat(prog, to);
            anim.setDuration(280);
            anim.setInterpolator(new OvershootInterpolator(1.2f));
            anim.addUpdateListener(a -> { prog = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }

        @Override public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            if (pressAnim != null) pressAnim.cancel();
            pressAnim = ValueAnimator.ofFloat(press, pressed ? 1f : 0f);
            pressAnim.setDuration(120);
            pressAnim.addUpdateListener(a -> { press = (float) a.getAnimatedValue(); invalidate(); });
            pressAnim.start();
        }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(m.dp(52), m.dp(32)); }

        @Override protected void onDraw(Canvas cv) {
            float t = Math.max(0f, Math.min(1f, prog));
            if (m.miuix) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(M3.blend(m.containerHighest, m.primary, t));
                cv.drawRoundRect(new RectF(m.dp(1), m.dp(3), m.dp(51), m.dp(29)), m.dp(13), m.dp(13), p);
                float cx = m.dp(15) + (m.dp(37) - m.dp(15)) * t;
                p.setColor(0xFFFFFFFF);
                cv.drawCircle(cx, m.dp(16), m.dp(11 + press), p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(m.dp(1));
                p.setColor(M3.alpha(0xFF000000, 0.12f));
                cv.drawCircle(cx, m.dp(16), m.dp(11 + press), p);
                return;
            }
            RectF track = new RectF(m.dp(1), m.dp(1), m.dp(51), m.dp(31));
            p.setStyle(Paint.Style.FILL);
            p.setColor(M3.blend(m.containerHighest, m.primary, t));
            cv.drawRoundRect(track, m.dp(15), m.dp(15), p);
            if (t < 1f) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(m.dp(2));
                p.setColor(M3.alpha(m.outline, 1f - t));
                cv.drawRoundRect(track, m.dp(15), m.dp(15), p);
            }
            float r = m.dp(8 + 4 * t + 2 * press);
            float cx = m.dp(16) + (m.dp(36) - m.dp(16)) * t;
            p.setStyle(Paint.Style.FILL);
            p.setColor(M3.blend(m.outline, m.onPrimary, t));
            cv.drawCircle(cx, m.dp(16), r, p);
            if (t > 0.4f) {
                int s = m.dp(14);
                check.setColor(M3.alpha(m.primary, Math.min(1f, (t - 0.4f) / 0.6f)));
                check.setBounds((int) cx - s / 2, m.dp(16) - s / 2, (int) cx + s / 2, m.dp(16) + s / 2);
                check.draw(cv);
            }
        }
    }

    // ================================================================== decorative / progress

    /** A scalloped "cookie" shape (an M3 Expressive shape), optionally rotating. */
    static final class Cookie extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int lobes;
        private final float amp;
        private float rot;
        private ValueAnimator spin;
        private boolean spinning;

        Cookie(Context c, int color, int lobes, float amp) {
            super(c);
            this.lobes = lobes;
            this.amp = amp;
            p.setColor(color);
        }

        void setColor(int c) { p.setColor(c); invalidate(); }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            float cx = w / 2f, cy = h / 2f, base = Math.min(w, h) / 2f / (1f + amp);
            path.reset();
            for (int d = 0; d <= 360; d += 2) {
                double a = Math.toRadians(d);
                float r = (float) (base * (1 + amp * Math.cos(lobes * a)));
                float x = cx + r * (float) Math.cos(a), y = cy + r * (float) Math.sin(a);
                if (d == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
        }

        void setSpinning(boolean on) {
            spinning = on;
            update();
        }

        private void update() {
            if (spinning && isAttachedToWindow()) {
                if (spin == null) {
                    spin = ValueAnimator.ofFloat(0, 360);
                    spin.setDuration(9000);
                    spin.setInterpolator(new LinearInterpolator());
                    spin.setRepeatCount(ValueAnimator.INFINITE);
                    spin.addUpdateListener(a -> { rot = (float) a.getAnimatedValue(); invalidate(); });
                }
                if (!spin.isRunning()) spin.start();
            } else if (spin != null) {
                spin.cancel();
            }
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); update(); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (spin != null) spin.cancel(); }

        @Override protected void onDraw(Canvas cv) {
            cv.save();
            cv.rotate(rot, getWidth() / 2f, getHeight() / 2f);
            cv.drawPath(path, p);
            cv.restore();
        }
    }

    /** Indeterminate wavy progress line (the M3 Expressive progress indicator). */
    static final class Wavy extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final M3 m;
        private ValueAnimator anim;
        private float phase;

        Wavy(M3 m) {
            super(m.ctx);
            this.m = m;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(m.dp(4));
            p.setColor(m.primary);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeCap(Paint.Cap.ROUND);
            track.setStrokeWidth(m.dp(4));
            track.setColor(M3.alpha(m.primary, 0.18f));
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(resolveSize(m.dp(100), w), m.dp(16));
        }

        @Override protected void onVisibilityChanged(View v, int vis) { super.onVisibilityChanged(v, vis); update(); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); update(); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (anim != null) anim.cancel(); }

        private void update() {
            if (getVisibility() == VISIBLE && isAttachedToWindow()) {
                if (anim == null) {
                    anim = ValueAnimator.ofFloat(0, (float) (2 * Math.PI));
                    anim.setDuration(1100);
                    anim.setInterpolator(new LinearInterpolator());
                    anim.setRepeatCount(ValueAnimator.INFINITE);
                    anim.addUpdateListener(a -> { phase = (float) a.getAnimatedValue(); invalidate(); });
                }
                if (!anim.isRunning()) anim.start();
            } else if (anim != null) {
                anim.cancel();
            }
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), mid = getHeight() / 2f, amp = m.dp(3.2f), len = m.dp(30);
            float pad = m.dp(3);
            cv.drawLine(pad, mid, w - pad, mid, track);
            path.reset();
            for (float x = pad; x <= w - pad; x += 3) {
                float y = mid + amp * (float) Math.sin(x / len * 2 * Math.PI - phase);
                if (x == pad) path.moveTo(x, y); else path.lineTo(x, y);
            }
            cv.drawPath(path, p);
        }
    }

    // ================================================================== navigation bar

    static final class NavBar extends LinearLayout {
        interface Listener { void onSelect(int index); }

        private final M3 m;
        private final View[] indicator;
        private final Icon[] icons;
        private final TextView[] labels;
        private int selected = -1;

        NavBar(M3 m, String[] names, int[] iconTypes, Listener l) {
            super(m.ctx);
            this.m = m;
            setOrientation(HORIZONTAL);
            setBackgroundColor(m.miuix ? m.surface : m.container);
            setPadding(m.dp(8), m.dp(12), m.dp(8), m.dp(16));
            int n = names.length;
            indicator = new View[n];
            icons = new Icon[n];
            labels = new TextView[n];
            for (int i = 0; i < n; i++) {
                final int idx = i;
                LinearLayout item = new LinearLayout(m.ctx);
                item.setOrientation(VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                item.setClickable(true);
                item.setOnClickListener(v -> { select(idx, true); l.onSelect(idx); });

                FrameLayout holder = new FrameLayout(m.ctx);
                indicator[i] = new View(m.ctx);
                indicator[i].setBackground(m.shape(m.miuix ? m.primaryContainer : m.secondaryContainer,
                        m.miuix ? 12 : 16));
                indicator[i].setScaleX(0f);
                holder.addView(indicator[i], new FrameLayout.LayoutParams(m.dp(64), m.dp(32)));
                icons[i] = new Icon(iconTypes[i], m.onSurfaceVariant);
                ImageView iv = new ImageView(m.ctx);
                iv.setImageDrawable(icons[i]);
                FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(m.dp(24), m.dp(24), Gravity.CENTER);
                holder.addView(iv, ip);
                item.addView(holder, new LinearLayout.LayoutParams(m.dp(64), m.dp(32)));

                labels[i] = m.text(names[i], 12, m.onSurfaceVariant, 600);
                labels[i].setLetterSpacing(0.04f);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.topMargin = m.dp(6);
                item.addView(labels[i], lp);
                addView(item, new LinearLayout.LayoutParams(0, -2, 1));
            }
            select(0, false);
        }

        void select(int i, boolean animate) {
            if (i == selected) return;
            selected = i;
            for (int k = 0; k < indicator.length; k++) {
                boolean on = k == i;
                float to = on ? 1f : 0f;
                if (animate) {
                    indicator[k].animate().cancel();
                    indicator[k].animate().scaleX(to).setDuration(on ? 320 : 140)
                        .setInterpolator(on ? new OvershootInterpolator(1.5f) : new DecelerateInterpolator()).start();
                } else {
                    indicator[k].setScaleX(to);
                }
                icons[k].setColor(on ? (m.miuix ? m.onPrimaryContainer : m.onSecondaryContainer) : m.onSurfaceVariant);
                labels[k].setTextColor(on ? m.onSurface : m.onSurfaceVariant);
                labels[k].setTypeface(m.tf(on ? (m.miuix ? 700 : 800) : 600));
            }
        }
    }

    // ================================================================== layout

    /** Wraps children onto new lines, with a gap between them. */
    static final class Flow extends ViewGroup {
        private final int gap;

        Flow(Context c, int gapPx) {
            super(c);
            gap = gapPx;
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int maxW = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                ViewGroup.LayoutParams cl = c.getLayoutParams();
                int hs = cl != null && cl.height > 0 ? MeasureSpec.makeMeasureSpec(cl.height, MeasureSpec.EXACTLY)
                    : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                c.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), hs);
                int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
                if (x > 0 && x + cw > maxW) { x = 0; y += lineH + gap; lineH = 0; }
                x += cw + gap;
                lineH = Math.max(lineH, ch);
            }
            setMeasuredDimension(MeasureSpec.getSize(wSpec), y + lineH + getPaddingTop() + getPaddingBottom());
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxW = r - l - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
                if (x > 0 && x + cw > maxW) { x = 0; y += lineH + gap; lineH = 0; }
                c.layout(getPaddingLeft() + x, getPaddingTop() + y, getPaddingLeft() + x + cw, getPaddingTop() + y + ch);
                x += cw + gap;
                lineH = Math.max(lineH, ch);
            }
        }
    }
}

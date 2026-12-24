/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.Log;
import android.view.View;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TboiDroid Duo: how the touch controls look. What is on a button is the thing itself, drawn with the game's own art, read
 * from the player's files (GameArchive) in the background; until it is there, or if it is not, the button is plain.
 */
final class TouchSkin {
    /** What the buttons show. */
    static final class Held {
        int active, charge, active2, pocket, pocketKind, pocketCharge, bombs;
        boolean golden;
    }

    private static final int GLASS = 0x231829, CREAM = 0xF6EDE4, READY = 0x7BD65A, OVER = 0xFFD75A, WAIT = 0xC3AFC1;
    private static final String[] PILLS = { "", "Blue-Blue", "White-Blue", "Orange-Orange", "White-White", "Dots-Red", "Pink-Red", "Blue-Cadetblue",
            "Yellow-Orange", "Dots-White", "White-Azure", "Black-Yellow", "White-Black", "White-Yellow", "Gold-Gold" };
    private static final String[] GLYPH_MAP = { "....XXXX....", "....XXXX....", "....XXXX....", "............", "XXXX.XXXX.XX", "XXXX.XXXX.XX", "XXXX.XXXX.XX", "............", "....XXXX....", "....XXXX....", "....XXXX...." };
    private static final String[] GLYPH_PAUSE = { "XXX..XXX", "XXX..XXX", "XXX..XXX", "XXX..XXX", "XXX..XXX", "XXX..XXX", "XXX..XXX", "XXX..XXX", "XXX..XXX" };
    private static final String[] GLYPH_AGAIN = { "...XXXX..X.", "..XX..XXXX.", ".XX....XXX.", ".X....XXXX.", ".X.........", ".X.......X.", ".XX.....XX.", "..XX...XX..", "...XXXXX..." };
    private static final String[] GLYPH_CHAT = { ".XXXXXXXXX.", "XXXXXXXXXXX", "XX.XX.XX.XX", "XX.XX.XX.XX", "XXXXXXXXXXX", ".XXXXXXXXX.", "..XXX......", "..XX.......", "..X........" };
    private static final String[] GLYPH_DROP = { "....XX....", "....XX....", "....XX....", ".XXXXXXXX.", "..XXXXXX..", "...XXXX...", "....XX....", "..........", "XXXXXXXXXX", "XXXXXXXXXX" };

    private final View host;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), pix = new Paint(), num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final HashMap<String, Bitmap> art = new HashMap<>();        // null while it is read, and if there is none
    private final java.io.File packed;
    // only on the reader's thread
    private GameArchive.Set files;
    private String items, cards;
    /** How many bars each active item takes, or how long it needs to fill; from the game's own list. */
    private final HashMap<Integer, Integer> full = new HashMap<>();
    private int full(int item) { Integer n = full.get(item); return n == null ? 0 : n; }

    TouchSkin(View host) {
        this.host = host;
        packed = DuoPanel.packedDir(host.getContext());
        num.setTextAlign(Paint.Align.CENTER);
        Typeface f = Typeface.DEFAULT_BOLD;
        try { f = Typeface.createFromAsset(host.getContext().getAssets(), "fonts/NationalPark-Bold.ttf"); } catch (RuntimeException ignored) { }
        num.setTypeface(f);
    }

    void close() { reader.shutdownNow(); }

    // ---- the game's art ---------------------------------------------------------------------------------------------

    private Bitmap get(String key) {
        if (art.containsKey(key)) return art.get(key);
        art.put(key, null);
        try {
            reader.execute(() -> {
                Bitmap b = null;
                try { b = read(key); } catch (RuntimeException e) { Log.w("IsaacDuo", "touch art " + key + ": " + e); }
                final Bitmap got = b;
                if (got != null) host.post(() -> { art.put(key, got); host.invalidate(); });
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) { /* on the way out */ }
        return null;
    }

    private String words(String path) { byte[] b = files.read(path); return b == null ? "" : new String(b, StandardCharsets.UTF_8); }
    private Bitmap image(String path) { byte[] b = files.read(path); return b == null ? null : BitmapFactory.decodeByteArray(b, 0, b.length); }
    private static Bitmap cut(Bitmap b, int x, int y, int w, int h) { return b == null || w <= 0 || h <= 0 || x < 0 || y < 0 || x + w > b.getWidth() || y + h > b.getHeight() ? null : tight(Bitmap.createBitmap(b, x, y, w, h)); }

    /** Without the empty edges, so that every drawing is centred and fills its button alike. */
    private static Bitmap tight(Bitmap b) {
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight(), x0 = w, y0 = h, x1 = -1, y1 = -1;
        int[] c = new int[w * h];
        b.getPixels(c, 0, w, 0, 0, w, h);
        for (int i = 0; i < c.length; i++) if (c[i] >>> 24 > 40) { int x = i % w, y = i / w; x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
        return x1 < 0 ? null : Bitmap.createBitmap(b, x0, y0, x1 - x0 + 1, y1 - y0 + 1);
    }

    private static int number(String tag, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"(-?\\d+)").matcher(tag);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private Bitmap read(String key) {
        if (files == null) files = new GameArchive.Set(packed, "en");
        if (!files.ok()) return null;
        int id = Integer.parseInt(key.substring(1));
        switch (key.charAt(0)) {
            case 't': return cut(image("gfx/tears.png"), id * 32, 32, 32, 32);
            case 'b': return cut(image("gfx/ui/hudpickups.png"), id == 1 ? 48 : 0, 16, 16, 16);
            case 'c': {
                if (items == null) items = words("items.xml");
                Matcher m = Pattern.compile("<(?:active|passive|familiar)\\b[^>]*\\bid=\"" + id + "\"[^>]*>").matcher(items);
                Bitmap b = null;
                if (m.find()) {
                    final int bars = number(m.group(), "maxcharges");
                    host.post(() -> full.put(id, Math.max(0, bars)));
                    Matcher g = Pattern.compile("\\bgfx=\"([^\"]+)\"").matcher(m.group());
                    if (g.find()) b = image("gfx/items/collectibles/" + g.group(1).toLowerCase(Locale.ROOT));
                }
                return tight(b != null ? b : image("gfx/items/collectibles/questionmark.png"));       // a mod's own item
            }
            case 'k': {
                if (cards == null) cards = words("gfx/ui/ui_cardspills.anm2");
                int a = cards.indexOf("Name=\"CardFronts\" FrameNum"), l = cards.indexOf("LayerId=\"0\"", a), e = cards.indexOf("</LayerAnimation>", l);
                if (a < 0 || l < 0 || e < 0) return null;
                Matcher m = Pattern.compile("<Frame [^>]*>").matcher(cards).region(l, e);
                for (int i = 0; m.find(); i++) if (i == id)
                    return cut(image("gfx/ui/ui_cardfronts.png"), number(m.group(), "XCrop"), number(m.group(), "YCrop"), number(m.group(), "Width"), number(m.group(), "Height"));
                return null;
            }
            case 'p': {
                int colour = id & 2047;
                if (colour < 1 || colour >= PILLS.length) return null;
                String s = words(String.format(Locale.ROOT, "gfx/005.%03d_%s %s.anm2", 70 + colour, (id & 2048) != 0 ? "Horse Pill" : "Pill", PILLS[colour]));
                int a = s.indexOf("Name=\"HUD\""), l = s.indexOf("LayerId=\"1\"", a);
                if (a < 0 || l < 0) return null;
                Matcher m = Pattern.compile("<Frame [^>]*>").matcher(s).region(l, s.length());
                return m.find() ? cut(image("gfx/ui/ui_cardspills.png"), number(m.group(), "XCrop"), number(m.group(), "YCrop"), number(m.group(), "Width"), number(m.group(), "Height")) : null;
            }
            default: return null;
        }
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    private static int tint(int rgb, float a) { return Math.round(Math.max(0, Math.min(1, a)) * 255) << 24 | rgb; }

    /** A drawing of the game, at a whole number of pixels per pixel when it can, inside a circle of radius r. */
    private boolean sprite(Canvas c, String key, float x, float y, float r, float a) {
        Bitmap b = get(key);
        if (b == null) return false;
        float k = 2 * r / (float) Math.hypot(b.getWidth(), b.getHeight());
        k = k >= 3 ? (float) Math.floor(k) : k;
        float w = b.getWidth() * k / 2, h = b.getHeight() * k / 2;
        src.set(0, 0, b.getWidth(), b.getHeight());
        dst.set(Math.round(x - w), Math.round(y - h), Math.round(x + w), Math.round(y + h));
        pix.setAlpha(Math.round(a * 255));
        c.drawBitmap(b, src, dst, pix);
        return true;
    }

    private void glyph(Canvas c, String[] rows, float x, float y, float r, float a) {
        int n = rows[0].length();
        float k = Math.max(1, Math.round(1.25f * r / Math.max(n, rows.length))), x0 = Math.round(x - n * k / 2), y0 = Math.round(y - rows.length * k / 2);
        for (int pass = 0; pass < 2; pass++) {                 // its shadow, and it
            pix.setColor(pass == 0 ? tint(0, a * 0.6f) : tint(CREAM, a));
            float d = pass == 0 ? Math.max(1, k / 2) : 0;
            for (int j = 0; j < rows.length; j++) for (int i = 0; i < n; i++) if (rows[j].charAt(i) == 'X')
                c.drawRect(x0 + i * k + d, y0 + j * k + d, x0 + (i + 1) * k + d, y0 + (j + 1) * k + d, pix);
        }
    }

    private void disc(Canvas c, float x, float y, float r, float line, float a, boolean down) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(down ? tint(CREAM, a * 0.42f) : tint(GLASS, a * 0.52f));
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(line);
        p.setColor(tint(CREAM, a * (down ? 0.95f : 0.5f)));
        c.drawCircle(x, y, r - line / 2, p);
    }

    /** How charged it is, round the button: a piece for each bar, or all of it for those that fill with time. */
    private void charge(Canvas c, float x, float y, float r, int now, int max, float dp, float a) {
        if (max <= 0) return;
        float line = 4.5f * dp, gap = max <= 12 && max > 1 ? 7 : 0, each = 360f / (max <= 12 ? max : 1);
        dst.set(x - r + line / 2, y - r + line / 2, x + r - line / 2, y + r - line / 2);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(line); p.setStrokeCap(Paint.Cap.BUTT);
        int full = now >= max ? READY : WAIT;
        if (max <= 12) for (int i = 0; i < max; i++) {
            p.setColor(i < now - max ? tint(OVER, a) : i < now ? tint(full, a) : tint(0, a * 0.55f));
            c.drawArc(dst, -90 + i * each + gap / 2, each - gap, false, p);
        } else {
            p.setColor(tint(0, a * 0.55f)); c.drawArc(dst, 0, 360, false, p);
            p.setColor(tint(full, a)); c.drawArc(dst, -90, 360f * Math.min(now, max) / max, false, p);
            if (now > max) { p.setColor(tint(OVER, a)); c.drawArc(dst, -90, 360f * Math.min(now - max, max) / max, false, p); }
        }
    }

    private void count(Canvas c, String s, float x, float y, float size, float a) {
        num.setTextSize(size);
        num.setStyle(Paint.Style.STROKE); num.setStrokeWidth(size * 0.28f); num.setStrokeJoin(Paint.Join.ROUND); num.setColor(tint(GLASS, a));
        c.drawText(s, x, y, num);
        num.setStyle(Paint.Style.FILL); num.setColor(tint(CREAM, a));
        c.drawText(s, x, y, num);
    }

    /** The stick to walk with; centred where the thumb landed while there is one (kx, ky: how far it leans, y up). */
    void walk(Canvas c, TouchLayout t, float x, float y, boolean on, float kx, float ky) {
        float r = t.r[TouchLayout.MOVE], a = t.alpha * (on ? 1 : 0.55f);
        disc(c, x, y, r, 2 * t.dp, a, false);
        float k = r * 0.42f, go = r - k * 0.8f;
        disc(c, x + kx * go, y - ky * go, k, 2 * t.dp, a, on);
    }

    /** The pad to shoot with: a tear on each side, and the one being shot lit. */
    void shoot(Canvas c, TouchLayout t, float x, float y, boolean on, int dir) {
        float r = t.r[TouchLayout.FIRE], a = t.alpha * (on ? 1 : 0.7f);
        disc(c, x, y, r, 2 * t.dp, a, false);
        for (int d = 0; d < 4; d++) {
            float sx = d == ThumbStick.RIGHT ? 1 : d == ThumbStick.LEFT ? -1 : 0, sy = d == ThumbStick.DOWN ? 1 : d == ThumbStick.UP ? -1 : 0;
            boolean lit = on && d == dir;
            float far = r * (lit ? 0.72f : 0.62f), size = r * (lit ? 0.34f : 0.22f), b = a * (lit ? 1 : on ? 0.55f : 0.85f);
            if (!sprite(c, lit ? "t4" : "t1", x + sx * far, y + sy * far, size, b)) {
                p.setStyle(Paint.Style.FILL); p.setColor(tint(0xB8D0FF, b)); c.drawCircle(x + sx * far, y + sy * far, size * 0.75f, p);
            }
        }
    }

    /** Whether there is a button to show: no item, no button. */
    static boolean there(int i, Held s) {
        return i == TouchLayout.ACTIVE ? s.active > 0 : i != TouchLayout.POCKET || s.pocket > 0 || s.pocketKind == 2;
    }

    void button(Canvas c, TouchLayout t, int i, boolean down, Held s) {
        float x = t.x[i], y = t.y[i], r = t.r[i] * (down ? 0.94f : 1), a = t.alpha, dp = t.dp * t.scale[i];
        disc(c, x, y, r, 2 * dp, i >= TouchLayout.DROP ? a * 0.8f : a, down);
        switch (i) {
            case TouchLayout.ACTIVE: {
                int max = full(s.active);
                boolean ready = max <= 0 || s.charge >= max;
                sprite(c, "c" + s.active, x, y, r * 0.80f, ready ? a : a * 0.5f);
                charge(c, x, y, r, s.charge, max, dp, a);
                if (s.active2 > 0) sprite(c, "c" + s.active2, x - r * 0.72f, y - r * 0.72f, r * 0.36f, a * 0.9f);
                break;
            }
            case TouchLayout.BOMB:
                sprite(c, s.golden ? "b1" : "b0", x, y, r * 0.66f, s.bombs > 0 || s.golden ? a : a * 0.35f);
                if (!s.golden) count(c, String.valueOf(Math.min(99, s.bombs)), x + r * 0.55f, y + r * 0.78f, r * 0.62f, s.bombs > 0 ? a : a * 0.5f);
                break;
            case TouchLayout.POCKET:
                if (s.pocketKind == 2) {
                    int max = full(s.pocket);
                    sprite(c, "c" + s.pocket, x, y, r * 0.80f, max <= 0 || s.pocketCharge >= max ? a : a * 0.5f);
                    charge(c, x, y, r, s.pocketCharge, max, dp, a);
                } else sprite(c, (s.pocketKind == 1 ? "k" : "p") + s.pocket, x, y, r * 0.72f, a);
                break;
            case TouchLayout.DROP: glyph(c, GLYPH_DROP, x, y, r, a * 0.9f); break;
            case TouchLayout.MAP: glyph(c, GLYPH_MAP, x, y, r, a * 0.9f); break;
            case TouchLayout.PAUSE: glyph(c, GLYPH_PAUSE, x, y, r * 0.86f, a * 0.9f); break;
            case TouchLayout.RESTART: glyph(c, GLYPH_AGAIN, x, y, r, a * 0.9f); break;
            default: break;
        }
    }

    /** The chat, beside the map: only in a run with others (TypeBox). */
    void chat(Canvas c, TouchLayout t, float x, float y) {
        float r = t.r[TouchLayout.MAP];
        disc(c, x, y, r, 2 * t.dp * t.scale[TouchLayout.MAP], t.alpha * 0.8f, false);
        glyph(c, GLYPH_CHAT, x, y, r, t.alpha * 0.9f);
    }
    /** A button of a controller, for the few menus that want one. */
    void letter(Canvas c, TouchLayout t, String s, float x, float y, float r, boolean down) {
        disc(c, x, y, r, 2 * t.dp, t.alpha, down);
        count(c, s, x, y + r * 0.3f, r * 0.85f, t.alpha);
    }
    /** An arrow to go back, in the corner of the game's picture. */
    void back(Canvas c, TouchLayout t, float x, float y, float r) {
        disc(c, x, y, r, 2 * t.dp, Math.max(0.7f, t.alpha), false);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * 0.2f); p.setStrokeCap(Paint.Cap.SQUARE); p.setStrokeJoin(Paint.Join.MITER); p.setColor(tint(CREAM, 0.95f));
        android.graphics.Path a = new android.graphics.Path();
        a.moveTo(x + r * 0.12f, y - r * 0.38f); a.lineTo(x - r * 0.26f, y); a.lineTo(x + r * 0.12f, y + r * 0.38f);
        c.drawPath(a, p);
    }
}

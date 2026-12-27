/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Writing without a keyboard. On the PC, seeds, passwords and the chat are typed; here, when the game waits for something to be
 * typed, a line comes up with Android's keyboard, and what is written (or pasted) in it is typed into the game.
 * Whoever does have a keyboard, and got there with it, types straight into the game as on the PC.
 */
final class TypeBox {
    static final int SEED = 1, PASSWORD = 2, ROOM_SEED = 3, CHAT = 4, TALK = 8;
    private static final int BACK = 0xF2231829, LINE = 0xFF4E3B53, FIELD = 0xFF150D1A, WORDS = 0xFFF7EFE6, SOFT = 0xFFB9A9B8, CALL = 0xFFE8705A, ON_CALL = 0xFF1D1220;
    private static final long EVERY = 100;

    private final Activity activity;
    private final ControlsView controls;
    private final Context words;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinearLayout box;
    private final TextView label;
    private final EditText field;
    private final Button done;
    private final Bubble bubble;
    private final PointF spot = new PointF();
    private final float dp;
    private final Typeface plain;
    private int now, kept;                                    /* what is being written, and what the text left in the line was for */
    private long quiet;                                       /* until when what the game says is not looked at: it is still being typed */
    private boolean running;
    private int asked;                                        /* times the keyboard was asked for; -1, it came */

    TypeBox(Activity a, FrameLayout root, ControlsView c) {
        activity = a; controls = c; dp = a.getResources().getDisplayMetrics().density;
        Configuration k = new Configuration(a.getResources().getConfiguration());
        k.setLocale(GameLanguage.menu(a));
        words = a.createConfigurationContext(k);
        plain = Typeface.createFromAsset(a.getAssets(), "fonts/NationalPark-Regular.ttf"); Typeface bold = Typeface.createFromAsset(a.getAssets(), "fonts/NationalPark-Bold.ttf");

        box = new LinearLayout(a);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(px(4), px(8), px(8), px(8));
        box.setBackground(plate(BACK, 14, LINE));
        label = new TextView(a); label.setTypeface(bold); label.setTextColor(SOFT); label.setTextSize(15);
        field = new EditText(a);
        field.setTypeface(plain); field.setTextColor(WORDS); field.setHintTextColor(SOFT); field.setTextSize(18); field.setSingleLine(true);
        field.setPadding(px(12), 0, px(12), 0); field.setMinHeight(px(48)); field.setBackground(plate(FIELD, 10, LINE));
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setOnEditorActionListener((v, id, e) -> { if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) send(); return true; });
        done = new Button(a);
        done.setText(words.getString(R.string.type_done)); done.setTypeface(bold); done.setAllCaps(false); done.setTextSize(15); done.setTextColor(ON_CALL);
        done.setBackground(plate(CALL, 10, 0)); done.setMinHeight(px(48)); done.setMinWidth(px(72)); done.setStateListAnimator(null);
        done.setOnClickListener(v -> send());
        LinearLayout.LayoutParams f = new LinearLayout.LayoutParams(0, px(48), 1), d = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(48));
        f.setMargins(px(12), 0, px(8), 0);
        Cross no = new Cross(a);
        no.setContentDescription(words.getString(android.R.string.cancel));
        no.setOnClickListener(v -> cancel());
        box.addView(no, new LinearLayout.LayoutParams(px(44), px(48)));
        box.addView(label); box.addView(field, f); box.addView(done, d);
        box.setVisibility(View.GONE);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Math.min(px(560), a.getResources().getDisplayMetrics().widthPixels - px(32)), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        at.topMargin = px(10);

        bubble = new Bubble(a);
        bubble.setContentDescription(words.getString(R.string.type_open));
        bubble.setVisibility(View.INVISIBLE);                 /* it has its size before it is wanted */
        bubble.setOnClickListener(v -> { NativeBridge.type("\n"); field.setText(""); });      /* Enter opens the chat, as on the PC; this sees it open */
        FrameLayout.LayoutParams on = new FrameLayout.LayoutParams(px(48), px(48));
        root.addView(bubble, on);
        c.setOnTouchListener((v, e) -> {                      /* with the line up, a touch on the game is not for the game: it brings the keyboard back */
            if (now == 0) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { asked = 0; keyboard(); }
            return true;
        });
        root.addView(box, at);
    }

    private int px(float v) { return Math.round(v * dp); }
    private GradientDrawable plate(int color, float round, int ring) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(round * dp);
        if (ring != 0) g.setStroke(Math.max(1, px(1)), ring);
        return g;
    }

    void resume() { if (!running) { running = true; handler.post(look); } }
    void pause() { running = false; handler.removeCallbacks(look); }
    boolean open() { return now != 0; }

    private final Runnable look = new Runnable() {
        @Override public void run() {
            if (!running) return;
            handler.postDelayed(this, EVERY);
            if (SystemClock.uptimeMillis() < quiet) return;
            int t = NativeBridge.typing(), want = t & 7;
            boolean talk = (t & TALK) != 0 && want == 0 && now == 0 && controls.fingers();
            if (talk != (bubble.getVisibility() == View.VISIBLE)) bubble.setVisibility(talk ? View.VISIBLE : View.INVISIBLE);
            if (talk) {
                controls.chatPlace(spot);
                bubble.invalidate();
                bubble.setX(spot.x - bubble.getWidth() / 2f); bubble.setY(spot.y - bubble.getHeight() / 2f);
            }
            if (want == now) { if (now != 0) keyboard(); return; }
            if (want == 0) hide();
            else if (!controls.byKeyboard()) show(want);
        }
    };

    private void show(int what) {
        boolean chat = what == CHAT;
        now = what;
        if (kept != what) field.setText("");
        controls.releaseAll();
        label.setText(words.getString(chat ? R.string.type_chat : what == PASSWORD ? R.string.type_password : R.string.type_seed));
        field.setContentDescription(label.getText());
        field.setInputType(chat ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        field.setTypeface(plain);                             /* that kind of line brings its own */
        field.setFilters(new InputFilter[] { chat ? new InputFilter.LengthFilter(Typed.CHAT_LENGTH) : (s, a, b, d, x, y) -> Typed.code(s.subSequence(a, b), Typed.CODE_LENGTH - d.length() + y - x) });
        field.selectAll();
        bubble.setVisibility(View.INVISIBLE);
        box.setVisibility(View.VISIBLE);
        field.requestFocus();
        asked = 0;
        keyboard();
    }

    /**
     * Android only brings the keyboard to a line that has the focus, which takes a moment; and, with two screens, only to the one
     * touched last, which someone with a pad may not have touched: then the line says to touch it, and it is asked for until it comes.
     */
    private void keyboard() {
        InputMethodManager m = activity.getSystemService(InputMethodManager.class);
        if (asked < 0 || m == null) return;
        if (m.showSoftInput(field, 0)) asked = -1; else asked++;
        field.setHint(asked > 6 ? words.getString(R.string.type_touch) : null);
    }

    private void hide() {
        now = 0;
        InputMethodManager m = activity.getSystemService(InputMethodManager.class);
        if (m != null) m.hideSoftInputFromWindow(field.getWindowToken(), 0);
        box.setVisibility(View.GONE);
        field.setText(""); field.clearFocus();
        controls.requestFocus();
        activity.onWindowFocusChanged(true);                  /* the system's bars, which came with the keyboard */
    }

    private void send() {
        if (now == 0) return;
        String line = now == CHAT ? Typed.chat(field.getText()) : field.getText().toString();
        if (line.isEmpty()) { if (field.length() == 0) cancel(); return; }      /* nothing in it that the game has keys for: it stays, not to lose it */
        int was = now;
        String keep = field.getText().toString();
        NativeBridge.type(line + "\n");
        hide();
        quiet = SystemClock.uptimeMillis() + 500 + 50L * line.length();      /* two frames each key, and some more for a slow moment */
        kept = was;
        if (was != CHAT) field.setText(keep);                 /* if the game says no, it comes back with it, to put right */
    }

    /** Out of it, in the game too. */
    void cancel() {
        if (now == 0) return;
        hide();
        quiet = SystemClock.uptimeMillis() + 500;
        NativeBridge.keyEvent(KeyEvent.KEYCODE_ESCAPE, 1);
        handler.postDelayed(() -> NativeBridge.keyEvent(KeyEvent.KEYCODE_ESCAPE, 0), 60);
    }

    /** With the line up, the keys are for it: true if this one is done with. A pad's button that accepts is "done" and the one that goes back is "back". */
    boolean key(KeyEvent e) {
        if (now == 0) return false;
        int c = e.getKeyCode();
        int pad = MenuPad.says(e);
        boolean yes = pad > 0, no = pad < 0 || c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_ESCAPE;
        if (!yes && !no) return KeyEvent.isGamepadButton(c);
        if (e.getAction() == KeyEvent.ACTION_UP) { if (yes) send(); else cancel(); }
        return true;
    }

    private static final class Cross extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        Cross(Context c) { super(c); line.setColor(SOFT); line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND); line.setStrokeWidth(2.2f * c.getResources().getDisplayMetrics().density); }
        @Override protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f, r = getHeight() * 0.13f;
            c.drawLine(x - r, y - r, x + r, y + r, line); c.drawLine(x - r, y + r, x + r, y - r, line);
        }
    }

    /** A speech bubble, as faint as the rest of what is drawn over the game. */
    private final class Bubble extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), dots = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shape = new Path();
        Bubble(Context c) { super(c); fill.setColor(0xD9584660); dots.setColor(0xFFF7EFE6); setFocusable(false); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            float u = w / 48f;
            shape.reset();
            shape.addRoundRect(11 * u, 13 * u, 37 * u, 31 * u, 7 * u, 7 * u, Path.Direction.CW);
            Path tail = new Path(); tail.moveTo(17 * u, 29 * u); tail.lineTo(16 * u, 37 * u); tail.lineTo(25 * u, 30 * u); tail.close();
            shape.op(tail, Path.Op.UNION);
        }
        @Override protected void onDraw(Canvas c) {
            if (controls.drawChat(c, getWidth() / 2f, getHeight() / 2f)) return;
            float u = getWidth() / 48f;
            c.drawPath(shape, fill);
            for (int i = 0; i < 3; i++) c.drawCircle((18 + 6 * i) * u, 22 * u, 1.8f * u, dots);
        }
    }
}

package org.tboi.recomp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.util.Arrays;

/**
 * On-screen touch controls + physical gamepad/keyboard routing.
 *
 * In a run: one half of the screen walks and the other shoots, wherever the thumb lands (ThumbStick), and round the pad there
 * is a button for what Isaac carries, with its own drawing (TouchSkin), where the player wants it (TouchLayout, TouchEditor).
 * The game's own HUD is tappable too: the minimap and the active item. Menus go by direct taps and swipes.
 *
 * Touch (source 0) and a physical gamepad (source 1) are packed into the same XInput state the recompiled game reads in
 * isaac_native_pad_state. What is a keyboard key goes through NativeBridge.keyEvent.
 */
public class ControlsView extends View {
    private static final int BTN_A = 0x1000, BTN_B = 0x2000, BTN_X = 0x4000, BTN_Y = 0x8000;
    private static final int BTN_L1 = 0x0100, BTN_R1 = 0x0200;
    private static final int BTN_START = 0x0010, BTN_SELECT = 0x0020;
    private static final int DP_UP = 0x0001, DP_DOWN = 0x0002, DP_LEFT = 0x0004, DP_RIGHT = 0x0008;

    /* The menus that cannot be done with taps alone keep a controller's buttons. */
    private static final String[] LETTERS = {"A", "B", "X", "Y", "L", "R"};
    private static final int[] LETTER_BIT = {BTN_A, BTN_B, BTN_X, BTN_Y, BTN_L1, BTN_R1};
    private final float[] lxAt = new float[6], lyAt = new float[6];
    private float letterR;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TouchSkin skin;
    private TouchLayout places;
    private int insetL, insetR;

    /* Isaac Duo: the touch overlay shows at start and hides on the first
     * gamepad input (button, d-pad or either stick); touching the screen
     * brings it back, as most recomps do. */
    private boolean padMode;
    private boolean keyboard;                    /* the last key came from a real one, with letters */
    private int touchMode;                        // Launcher.TOUCH_AUTO, _ALWAYS or _NEVER

    void setTouchMode(int m) {
        touchMode = m;
        padMode = m == Launcher.TOUCH_NEVER;
        invalidate();
    }

    private void usePad() {
        if (padMode || touchMode == Launcher.TOUCH_ALWAYS) return;
        padMode = true;
        clearTouch();
        pushTouch();
        invalidate();
    }

    /* Read-only run state from NativeBridge.readGameState. */
    private final int[] stateBuf = new int[23], stateWas = new int[23];
    private boolean snapPaused, snapDead;   /* from the game's own Lua state via snapshot.lua */
    private int stInRun, stScreen = -1, stPause;
    private static final int OVER = 100;          /* for stPause: the page Isaac leaves behind, with Exit and Restart */
    private final TouchSkin.Held has = new TouchSkin.Held();

    private final Runnable statePoll = new Runnable() {
        @Override
        public void run() {
            pollState();
            handler.postDelayed(this, 120);
        }
    };

    /* game viewport inside the drawable (the FBO is 960x540 letterboxed) */
    private float viewX, viewY, viewW, viewH;

    /* touch state (source 0) */
    private static final int MAXP = 12;
    private static final int ROLE_FREE = 0, ROLE_WALK = 1, ROLE_SHOOT = 2, ROLE_BUTTON = 3, ROLE_LETTER = 4, ROLE_MENU = 5;
    private final int[] pId = new int[MAXP];
    private final int[] pRole = new int[MAXP];
    private final int[] pBtn = new int[MAXP];    /* which button (TouchLayout's, or LETTERS') */
    private final int[] pSwiped = new int[MAXP];
    private final float[] pStartX = new float[MAXP], pStartY = new float[MAXP];
    private final float[] pAnchorX = new float[MAXP], pAnchorY = new float[MAXP];
    private final boolean[] pMoved = new boolean[MAXP];
    private final ThumbStick walk = new ThumbStick(false), shoot = new ThumbStick(true);
    private float padX, padY;                     /* where the shooting pad is drawn while a thumb is on it */
    private final int[] btnFingers = new int[TouchLayout.N];
    private final boolean[] btnDown = new boolean[TouchLayout.N];
    private final long[] btnSince = new long[TouchLayout.N];
    private static final long SEEN_MS = 70L;      /* the game looks 30 times a second: a quick tap lasts at least this */
    private int letterBits;
    private boolean quitSent;

    /* gamepad state (source 1) */
    private final java.util.HashMap<Integer, Integer> held = new java.util.HashMap<Integer, Integer>();
    private int padLx, padLy, padRx, padRy, padButtons, padHat, padLt, padRt;

    /* menu key sequence queue (direct tap -> key steps) */
    private final java.util.ArrayDeque<Integer> keyQueue = new java.util.ArrayDeque<Integer>();
    private boolean queueRunning;
    private final Runnable queueStep = new Runnable() {
        @Override
        public void run() {
            Integer k = keyQueue.poll();
            if (k == null) {
                queueRunning = false;
                return;
            }
            pulseKey(k.intValue());
            handler.postDelayed(this, 95L);
        }
    };

    public ControlsView(Context c) {
        super(c);
        setFocusable(true);
        setFocusableInTouchMode(true);
        skin = new TouchSkin(this);
        for (int i = 0; i < MAXP; i++) pId[i] = -1;
    }

    /* The camera and the round corners: the controls keep out of them. */
    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets in) {
        android.view.DisplayCutout cut = in.getDisplayCutout();
        int l = cut == null ? 0 : cut.getSafeInsetLeft(), r = cut == null ? 0 : cut.getSafeInsetRight();
        if (l != insetL || r != insetR) { insetL = l; insetR = r; layout(getWidth(), getHeight()); }
        return super.onApplyWindowInsets(in);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) { layout(w, h); }

    private void layout(int w, int h) {
        if (w <= 0 || h <= 0) return;
        clearTouch();
        pushTouch();
        places = TouchLayout.load(getContext(), w, h, insetL, insetR);
        float dp = places.dp, kw = places.scale[TouchLayout.MOVE], ks = places.scale[TouchLayout.FIRE];
        if (places.fixed) { walk.size(places.r[TouchLayout.MOVE] * 0.95f, 8 * dp, true); shoot.size(places.r[TouchLayout.FIRE], places.r[TouchLayout.FIRE] * 0.2f, true); }
        else { walk.size(38 * dp * kw, 6 * dp, false); shoot.size(30 * dp * ks, 9 * dp, false); }

        letterR = 25 * dp;
        float cx = w - insetR - 92 * dp, cy = h - 88 * dp, off = 44 * dp;
        float[][] at = { { cx, cy + off }, { cx + off, cy }, { cx - off, cy }, { cx, cy - off }, { insetL + 44 * dp, h - 40 * dp }, { insetL + 104 * dp, h - 40 * dp } };
        for (int i = 0; i < 6; i++) { lxAt[i] = at[i][0]; lyAt[i] = at[i][1]; }

        /* 960x540 frame aspect-scaled into the drawable with bars. Touch HUD
         * geometry is authored in the game's 480x270 logical coordinates and
         * mapped through this viewport (not the raw display). */
        float aspect = 480f / 270f;
        if ((float) w / (float) h > aspect) {
            viewH = h;
            viewW = h * aspect;
            viewX = (w - viewW) * 0.5f;
            viewY = 0f;
        } else {
            viewW = w;
            viewH = w / aspect;
            viewX = 0f;
            viewY = (h - viewH) * 0.5f;
        }
        /* a thumb that starts at the very edge is playing, not asking Android to go back */
        int edge = Math.round(48 * dp);
        setSystemGestureExclusionRects(Arrays.asList(new Rect(0, 0, edge, h), new Rect(w - edge, 0, w, h)));
        invalidate();
    }

    /* ---------------- state polling ---------------- */

    /** Read g:IsPaused() / p:IsDead() from the game's own Lua snapshot (cached in native, null when unchanged). */
    private void readLuaModal(boolean inRun) {
        if (!inRun) {
            snapPaused = false;
            snapDead = false;
            return;
        }
        String snap = NativeBridge.panelState();
        if (snap == null) return;
        snapPaused = false;
        snapDead = false;
        for (String line : snap.split("\n")) {
            if (line.startsWith("G\u0001")) {
                String[] f = line.split("\u0001");
                snapPaused = f.length > 3 && "1".equals(f[3]);
            } else if (line.startsWith("K\u0001")) {
                String[] f = line.split("\u0001");
                snapDead = f.length > 3 && "1".equals(f[3]);
            }
        }
    }

    private void pollState() {
        int inRun = NativeBridge.readGameState(stateBuf);
        int[] v = stateBuf;
        v[0] = inRun;
        if (inRun != 0 && v[22] != 0) v[18] = OVER;
        /* The game's own Lua state is authoritative for pause and death too, and snapshot.lua is installed
         * unconditionally by IsaacActivity, so this works even with the second screen turned off. */
        readLuaModal(inRun != 0);
        boolean nowInGame = inRun != 0 && v[18] == 0 && !snapPaused && !snapDead;
        boolean modalChanged = nowInGame != inGame;
        if (Arrays.equals(v, stateWas) && !modalChanged) return;
        System.arraycopy(v, 0, stateWas, 0, v.length);
        boolean run = inRun != stInRun, screen = v[1] != stScreen, pause = v[18] != stPause;
        inGame = nowInGame;
        stInRun = inRun;
        stScreen = v[1];
        stPause = v[18];
        has.active = v[2]; has.charge = v[3]; has.active2 = v[5];
        has.pocketKind = v[7]; has.pocket = v[7] == 2 ? v[19] : v[6]; has.pocketCharge = v[20];
        has.bombs = v[12]; has.golden = v[13] != 0;
        if (run || screen) Log.i("IsaacRecomp", "[touch] run=" + stInRun + " screen=" + stScreen);
        if (run || pause) { clearTouch(); pushTouch(); }
        invalidate();
    }

    /* ---------------- geometry helpers ---------------- */

    private float toGameX(float x) { return viewW > 0f ? (x - viewX) / viewW * 480f : 0f; }
    private float toGameY(float y) { return viewH > 0f ? (y - viewY) / viewH * 270f : 0f; }
    private float gamePx(float gx) { return viewX + gx / 480f * viewW; }
    private float gamePy(float gy) { return viewY + gy / 270f * viewH; }
    private float gamePh(float gh) { return gh / 270f * viewH; }

    /* ---------------- touch ---------------- */

    private boolean playing() { return stInRun != 0 && stPause == 0; }

    private int slotOf(int id) {
        for (int i = 0; i < MAXP; i++) if (pId[i] == id) return i;
        return -1;
    }

    private int letterAt(float x, float y) {
        if (tapMenu()) return -1;
        for (int i = 0; i < 6; i++) if (Math.hypot(x - lxAt[i], y - lyAt[i]) <= letterR * 1.2f) return i;
        return -1;
    }

    /** What the game itself shows and can be tapped. */
    private int hudAt(float x, float y) {
        float gx = toGameX(x), gy = toGameY(y);
        if (in(gx, gy, 400f, 0f, 480f, 50f)) return TouchLayout.MAP;
        if (has.active > 0 && in(gx, gy, 0f, 0f, 44f, 40f)) return TouchLayout.ACTIVE;
        return -1;
    }

    private void pointerDown(int id, float x, float y) {
        int i = slotOf(id);
        if (i < 0) i = slotOf(-1);
        if (i < 0 || places == null) return;
        pId[i] = id; pRole[i] = ROLE_FREE; pBtn[i] = 0; pSwiped[i] = 0; pMoved[i] = false;
        pStartX[i] = x; pStartY[i] = y; pAnchorX[i] = x; pAnchorY[i] = y;
        if (playing()) {
            int b = places.hit(x, y);
            if (b >= 0 && !TouchSkin.there(b, has)) b = -1;
            if (b < 0) b = hudAt(x, y);
            if (b >= 0) { pRole[i] = ROLE_BUTTON; pBtn[i] = b; press(b); }
            else takeStick(i, x, y, true);
            return;
        }
        if (stInRun == 0 || stPause != 0) {
            int b = letterAt(x, y);
            if (b >= 0) { pRole[i] = ROLE_LETTER; pBtn[i] = b; letterBits |= LETTER_BIT[b]; buzz(HapticFeedbackConstants.KEYBOARD_TAP); return; }
        }
        /* menus: a tap or swipe, no sticks */
        pRole[i] = ROLE_MENU;
    }

    /** Gives finger i the stick of its half of the screen. A new thumb takes it from the one that was there. */
    private void takeStick(int i, float x, float y, boolean anew) {
        if (y < getHeight() * 0.16f) return;                                   /* up there is the game's own HUD */
        boolean walks = x < getWidth() * 0.5f != places.leftHanded();
        ThumbStick s = walks ? walk : shoot;
        if (s.on && !anew) return;
        int role = walks ? ROLE_WALK : ROLE_SHOOT;
        for (int k = 0; k < MAXP; k++) if (k != i && pRole[k] == role) pRole[k] = ROLE_FREE;
        pRole[i] = role;
        int e = walks ? TouchLayout.MOVE : TouchLayout.FIRE;
        /* on the pad itself, the side it lands on is shot at once; a walk starts from where the thumb is */
        boolean here = places.fixed || !walks && Math.hypot(x - places.x[e], y - places.y[e]) <= places.r[e] * 1.25f;
        float ox = here ? places.x[e] : x, oy = here ? places.y[e] : y;
        if (!walks) { padX = ox; padY = oy; }
        s.down(ox, oy, x, y);
        if (s.dir != ThumbStick.NONE) buzz(HapticFeedbackConstants.CLOCK_TICK);
    }

    private void pointerMove(int id, float x, float y) {
        int i = slotOf(id);
        if (i < 0) {
            /* a finger from before a pause or a new room: it goes on without having to be lifted */
            if (!playing() || (i = slotOf(-1)) < 0) return;
            pId[i] = id; pRole[i] = ROLE_FREE; pSwiped[i] = 0; pMoved[i] = false; pStartX[i] = pAnchorX[i] = x; pStartY[i] = pAnchorY[i] = y;
        }
        switch (pRole[i]) {
            case ROLE_FREE:
                if (playing()) takeStick(i, x, y, false);
                return;
            case ROLE_WALK:
                walk.move(x, y);
                return;
            case ROLE_SHOOT: {
                int was = shoot.dir;
                shoot.move(x, y);
                if (shoot.dir != was) buzz(HapticFeedbackConstants.CLOCK_TICK);
                if (!places.fixed) {                                          /* the pad goes along when the thumb leaves it */
                    float dx = x - padX, dy = y - padY, d = (float) Math.hypot(dx, dy), far = places.r[TouchLayout.FIRE] * 1.1f;
                    if (d > far) { padX = x - dx / d * far; padY = y - dy / d * far; }
                }
                return; }
            case ROLE_LETTER: {                                               /* from one to another without lifting */
                int b = letterAt(x, y);
                if (b >= 0 && b != pBtn[i]) { letterBits = letterBits & ~LETTER_BIT[pBtn[i]] | LETTER_BIT[b]; pBtn[i] = b; buzz(HapticFeedbackConstants.KEYBOARD_TAP); }
                return; }
            case ROLE_MENU: {
                if (NativeBridge.menuAsks()) return;
                float slop = Math.max(14f, viewW * 0.020f);
                if (Math.hypot(x - pStartX[i], y - pStartY[i]) > slop) pMoved[i] = true;
                /* the list goes with the finger, a row at a time */
                float dx = x - pAnchorX[i], dy = y - pAnchorY[i];
                boolean across = Math.abs(dx) > Math.abs(dy);
                float step = across ? Math.max(28f, viewW * 0.065f) : Math.max(24f, gamePh(20f));
                if (Math.max(Math.abs(dx), Math.abs(dy)) >= step && keyQueue.size() < 3) {
                    pSwiped[i] = 1;
                    queueKey(across ? (dx < 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT)
                            : (dy < 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP));
                    if (across) { pAnchorX[i] += Math.signum(dx) * step; pAnchorY[i] = y; }
                    else { pAnchorY[i] += Math.signum(dy) * step; pAnchorX[i] = x; }
                }
                return; }
            default:
        }
    }

    private void pointerUp(int id) {
        int i = slotOf(id);
        if (i < 0 || id < 0) return;
        int role = pRole[i];
        pId[i] = -1; pRole[i] = ROLE_FREE;
        if (role == ROLE_WALK) walk.up();
        else if (role == ROLE_SHOOT) shoot.up();
        else if (role == ROLE_BUTTON) release(pBtn[i]);
        else if (role == ROLE_LETTER) { final int bit = LETTER_BIT[pBtn[i]]; letterBits &= ~bit; pulse(bit, 0, 0); }
        else if (role == ROLE_MENU && pSwiped[i] == 0 && !pMoved[i]) menuTap(pStartX[i], pStartY[i]);
    }

    /* A button is down from the moment it is touched, and for as long as the finger stays: holding does what holding does in the
     * game (dropping, starting again, the big map). */
    private void press(int b) {
        btnFingers[b]++;
        btnSince[b] = SystemClock.uptimeMillis();
        if (!btnDown[b]) { btnDown[b] = true; if (b == TouchLayout.RESTART) NativeBridge.keyEvent(KeyEvent.KEYCODE_R, 1); }
        buzz(HapticFeedbackConstants.KEYBOARD_TAP);
    }
    private void release(final int b) {
        if (--btnFingers[b] > 0) return;
        btnFingers[b] = 0;
        long left = btnSince[b] + SEEN_MS - SystemClock.uptimeMillis();
        if (left > 0) handler.postDelayed(() -> { if (btnFingers[b] == 0) { letGo(b); pushTouch(); invalidate(); } }, left);
        else letGo(b);
    }
    private void letGo(int b) {
        if (!btnDown[b]) return;
        btnDown[b] = false;
        if (b == TouchLayout.RESTART) NativeBridge.keyEvent(KeyEvent.KEYCODE_R, 0);
    }

    private void buzz(int how) { if (places != null && places.buzz) performHapticFeedback(how); }

    private static float clamp(float v) {
        return v > 1f ? 1f : (v < -1f ? -1f : v);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (touchMode == Launcher.TOUCH_NEVER) return true;
        if (padMode && action == MotionEvent.ACTION_DOWN) padMode = false;
        if (action == MotionEvent.ACTION_DOWN) keyboard = false;
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (action == MotionEvent.ACTION_DOWN) requestUnbufferedDispatch(ev);          /* as they come, not once a frame */
            int idx = ev.getActionIndex();
            pointerDown(ev.getPointerId(idx), ev.getX(idx), ev.getY(idx));
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < ev.getPointerCount(); i++) {
                pointerMove(ev.getPointerId(i), ev.getX(i), ev.getY(i));
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            int idx = ev.getActionIndex();
            pointerUp(ev.getPointerId(idx));
            if (action == MotionEvent.ACTION_UP) {
                /* last finger up: release anything left */
                for (int i = 0; i < MAXP; i++) if (pId[i] >= 0) pointerUp(pId[i]);
            }
        } else if (action == MotionEvent.ACTION_CANCEL) {
            clearTouch();
        }
        pushTouch();
        invalidate();
        return true;
    }

    private void pushTouch() {
        int mask = letterBits | tapBits, lt = tapLt, rt = tapRt;
        if (btnDown[TouchLayout.ACTIVE]) lt = 255;                 /* the game's own layout: LT the item, RB the pocket, */
        if (btnDown[TouchLayout.DROP]) rt = 255;                   /* LB a bomb, RT to drop, Select the map */
        if (btnDown[TouchLayout.POCKET]) mask |= BTN_R1;
        if (btnDown[TouchLayout.BOMB]) mask |= BTN_L1;
        if (btnDown[TouchLayout.MAP]) mask |= BTN_SELECT;
        if (btnDown[TouchLayout.PAUSE]) mask |= BTN_START;
        NativeBridge.setTouch(axis(walk.x), axis(walk.y), axis(shoot.x), axis(shoot.y), mask, lt, rt);
    }

    /* The game takes the first fifth off each axis for itself and stretches the rest (measured: 0.94, 0.34 comes out as 0.92,
     * 0.18), which bends gentle angles towards the straight ones. It is given back here, so what the thumb says is what it gets. */
    private static int axis(float v) { return v == 0 ? 0 : Math.round(Math.signum(v) * (0.2f + 0.8f * Math.abs(v)) * 32767); }

    /* Start and Select together, on a controller; two fingers landing on the map and the pause are not that. */
    private void checkQuit(int mask) {
        boolean combo = (mask & (BTN_START | BTN_SELECT)) == (BTN_START | BTN_SELECT);
        if (combo && !quitSent) {
            quitSent = true;
            NativeBridge.requestQuit();
        } else if (!combo) {
            quitSent = false;
        }
    }

    private void clearTouch() {
        for (int i = 0; i < MAXP; i++) { pId[i] = -1; pRole[i] = ROLE_FREE; }
        for (int b = 0; b < TouchLayout.N; b++) { btnFingers[b] = 0; letGo(b); }
        walk.up();
        shoot.up();
        letterBits = 0;
    }

    /* ---------------- menu key injection ---------------- */

    /* Everything a finger does is done as a controller: the game only listens to the device a run was started with, so with
     * keys here and sticks there, one of the two would do nothing. */
    private int tapBits, tapLt, tapRt;
    private void hold(int bits, int lt, int rt, boolean down) {
        if (down) { tapBits |= bits; tapLt |= lt; tapRt |= rt; } else { tapBits &= ~bits; tapLt &= ~lt; tapRt &= ~rt; }
        pushTouch();
    }
    private void pulse(final int bits, final int lt, final int rt) {
        hold(bits, lt, rt, true);
        handler.postDelayed(new Runnable() {
            @Override public void run() { hold(bits, lt, rt, false); }
        }, 60L);
    }
    /** What the game's menus call Enter, Tab... , on a controller. */
    private void pulseKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_ENTER: pulse(BTN_A, 0, 0); break;
            case KeyEvent.KEYCODE_ESCAPE: pulse(BTN_B, 0, 0); break;
            case KeyEvent.KEYCODE_TAB: pulse(BTN_Y, 0, 0); break;
            case KeyEvent.KEYCODE_CTRL_LEFT: pulse(BTN_X, 0, 0); break;
            case KeyEvent.KEYCODE_Q: pulse(BTN_L1, 0, 0); break;
            case KeyEvent.KEYCODE_E: pulse(BTN_R1, 0, 0); break;
            case KeyEvent.KEYCODE_DPAD_UP: pulse(DP_UP, 0, 0); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: pulse(DP_DOWN, 0, 0); break;
            case KeyEvent.KEYCODE_DPAD_LEFT: pulse(DP_LEFT, 0, 0); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: pulse(DP_RIGHT, 0, 0); break;
            default: break;
        }
    }

    private void queueKey(int code) {
        keyQueue.add(Integer.valueOf(code));
        if (!queueRunning) {
            queueRunning = true;
            handler.postDelayed(queueStep, 15L);
        }
    }

    /** The online menus have a Back of their own, where ours would cover them. */
    private boolean backShown() { return stPause == OVER ? false : stPause != 0 || stScreen >= 2 && stScreen != 17 && stScreen != 18 && stScreen != 19 && stScreen != 21; }
    private boolean menuBackHit(float gx, float gy) {
        return backShown() && gx >= 0f && gx < 62f && gy >= 0f && gy < 42f
                && !(stScreen == 5 && stPause == 0 && gy >= 28f && Math.hypot(gx - 25f, gy - 22f) > 20f);      /* RB's paper (menuTap) begins there */
    }

    /* Going to an entry: the game says where its cursor is (NativeBridge.menuCursor), and it is moved until it is where the
     * finger was. Lists go round and skip what cannot be chosen, so counting key presses does not do. */
    private static final int CYCLE = -1;                      /* "change" and "that one": what a paper with little arrows wants */
    private int seekTo = -1, seekKey, seekLeft, seekTurns, seekSide, seekScreen;
    private boolean seekGrid;
    private final Runnable seekStep = new Runnable() {
        @Override public void run() {
            int at = NativeBridge.menuCursor();
            if (seekTo < 0) return;
            if (at < 0 || stScreen != seekScreen || seekLeft-- <= 0) { seekTo = -1; return; }
            if (at == seekTo) {
                seekTo = -1;
                if (seekKey == CYCLE) { queueKey(KeyEvent.KEYCODE_ENTER); queueKey(KeyEvent.KEYCODE_DPAD_RIGHT); queueKey(KeyEvent.KEYCODE_ENTER); }
                else if (seekKey != 0) queueKey(seekKey);
                return;
            }
            int side, key;
            if (seekGrid && at >= 32) {                       /* a room for friends: two and two, and Create at the end of the second row */
                int a = at - 32, t = seekTo - 32;
                side = 0;
                key = t < 2 && a >= 2 ? a == 5 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_UP : t >= 2 && a < 2 ? KeyEvent.KEYCODE_DPAD_DOWN
                        : t > a ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
            }
            else if (seekGrid && at / 3 != seekTo / 3) { side = 0; key = seekTo > at ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP; }
            else {
                side = seekTo > at ? 1 : -1;
                key = seekGrid ? (side > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT)
                        : seekScreen == 2 ? (side > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT)
                        : (side > 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP);
            }
            if (side != 0 && seekSide != 0 && side != seekSide && ++seekTurns > 1) { seekTo = -1; return; }   /* it jumps over it: not to be chosen */
            if (side != 0) seekSide = side;
            pulseKey(key);
            handler.postDelayed(this, 110L);
        }
    };
    /** The cursor to entry n, and then a key (0: none). */
    private void seek(int n, int then, boolean grid) {
        handler.removeCallbacks(seekStep);
        seekTo = n; seekKey = then; seekGrid = grid; seekLeft = 24; seekTurns = 0; seekSide = 0; seekScreen = stScreen;
        handler.post(seekStep);
    }
    /* A question: some open on Yes and some on No, and where its cursor is could not be found in the game's memory, so it is
     * read where the player reads it, in the picture: the two rows of letters, and beside which of them the arrow is. */
    private android.view.SurfaceView picture;
    void setPicture(android.view.SurfaceView v) { picture = v; }
    private void answer(final float gy, final int left) {
        if (left == 0 || picture == null || !NativeBridge.menuAsks() || !picture.getHolder().getSurface().isValid()) return;
        final int x0 = 203, y0 = 134, w = 56, h = 60, arrow = 18;                /* the arrow is in the first 18 columns, the words after */
        android.graphics.Rect f = picture.getHolder().getSurfaceFrame();
        float k = Math.min(f.width() / 480f, f.height() / 270f), ox = (f.width() - 480f * k) / 2f, oy = (f.height() - 270f * k) / 2f;
        final android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.view.PixelCopy.request(picture, new android.graphics.Rect(Math.round(ox + x0 * k), Math.round(oy + y0 * k), Math.round(ox + (x0 + w) * k), Math.round(oy + (y0 + h) * k)), b, r -> {
            if (r != android.view.PixelCopy.SUCCESS) return;
            float[] rows = new float[2];
            int n = 0, from = -1, ys = 0, dots = 0;
            for (int y = 0; y <= h; y++) {
                int ink = 0;
                for (int x = 0; x < w && y < h; x++) {
                    int c = b.getPixel(x, y);
                    if (Color.red(c) + Color.green(c) + Color.blue(c) >= 330) continue;
                    if (x < arrow) { ys += y; dots++; } else ink++;
                }
                if (ink > 0 && from < 0) from = y;
                else if (ink == 0 && from >= 0) { if (y - from >= 4 && n < 2) rows[n++] = (from + y - 1) / 2f; from = -1; }
            }
            if (n < 2 || dots == 0) { Log.i("IsaacRecomp", "[touch] question: " + n + " rows, " + dots + " of the arrow"); return; }
            float at = (float) ys / dots, want = gy - y0;
            boolean onYes = Math.abs(at - rows[0]) < Math.abs(at - rows[1]), yes = Math.abs(want - rows[0]) < Math.abs(want - rows[1]);
            if (onYes == yes) { pulseKey(KeyEvent.KEYCODE_ENTER); return; }
            pulseKey(KeyEvent.KEYCODE_DPAD_UP);
            handler.postDelayed(() -> answer(gy, left - 1), 160L);
        }, handler);
    }
    /** The row nearest to y, or -1. */
    private static int row(float gy, float reach, float... rows) {
        int best = -1;
        for (int i = 0; i < rows.length; i++) if (Math.abs(gy - rows[i]) <= reach && (best < 0 || Math.abs(gy - rows[i]) < Math.abs(gy - rows[best]))) best = i;
        return best;
    }
    private static boolean in(float gx, float gy, float x0, float y0, float x1, float y1) { return gx >= x0 && gx < x1 && gy >= y0 && gy < y1; }

    /** Menus where everything can be reached with a tap: the round buttons would only be in the way. */
    private boolean tapMenu() {
        if (stPause != 0) return true;
        switch (stInRun != 0 ? 0 : Math.max(1, stScreen)) { case 1: case 2: case 3: case 5: case 7: case 9: case 10: case 17: case 18: case 19: case 21: return true; default: return false; }
    }

    /* Places are in the game's 480x270, measured on its screens. */
    private void menuTap(float x, float y) {
        float gx = toGameX(x), gy = toGameY(y);
        final int enter = KeyEvent.KEYCODE_ENTER, tab = KeyEvent.KEYCODE_TAB, esc = KeyEvent.KEYCODE_ESCAPE;
        if (stPause == OVER) {                                                /* exit on the left, start again on the right */
            if (gy >= 185f && gx < 120f) queueKey(esc);
            else if (gy >= 185f && gx > 360f) queueKey(enter);
            return;
        }
        if (stPause != 0) {
            if (menuBackHit(gx, gy)) queueKey(esc);
            else if (stPause != 1) queueKey(gx < 240f ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);     /* options, my stuff */
            else { int n = row(gy, 10f, 191f, 210f, 228f, 246f); if (n >= 0 && gx >= 170f && gx < 335f) seek(n, enter, false); }
            return;
        }
        if (stScreen == -1 || stScreen == 0 || stScreen == 1) { queueKey(enter); return; }
        if (NativeBridge.menuAsks()) {                                        /* yes or no */
            if (in(gx, gy, 190f, 134f, 290f, 194f)) answer(gy, 4);
            return;
        }
        if (menuBackHit(gx, gy)) { queueKey(esc); return; }
        if (gx < 0f || gx >= 480f || gy < 0f || gy >= 270f) return;           /* the black sides: only a thumb resting */
        int i;
        switch (stScreen) {
            case 2:                                                           /* the three files */
                if (NativeBridge.menuCursor() >= 16) {                        /* delete this file? Yes on the left, No on the right */
                    if (in(gx, gy, 150f, 144f, 220f, 186f)) seek(16, enter, false);
                    else if (in(gx, gy, 228f, 144f, 306f, 186f)) queueKey(esc);
                } else if (gy >= 222f && gx >= 105f && gx < 365f) { queueKey(KeyEvent.KEYCODE_DPAD_DOWN); queueKey(enter); }       /* the strip under them */
                else if (gy >= 20f && gy < 220f) seek(gx < 160f ? 0 : gx < 320f ? 1 : 2, enter, false);
                return;
            case 3:                                                           /* the main menu, and the paper of the mods */
                if (in(gx, gy, 338f, 136f, 474f, 214f)) { queueKey(tab); return; }
                i = row(gy, 16f, 57f, 85f, 113f, 142f, 173f, 202f);
                if (i >= 0 && gx >= 140f && gx < 338f) seek(i, enter, false);
                return;
            case 5:                                                           /* who am I: the seed, how hard, the arrows, and go */
                if (in(gx, gy, 340f, 28f, 475f, 108f)) queueKey(tab);
                else if (in(gx, gy, 26f, 28f, 125f, 114f) || in(gx, gy, 268f, 208f, 360f, 264f)) queueKey(KeyEvent.KEYCODE_E);     /* RB's paper, the marks and the bloody corner: the tainted ones */
                else if (in(gx, gy, 345f, 108f, 460f, 202f)) { i = Math.max(0, Math.round((gy - 137f) / 20f)); if (i < 4) seek(i, 0, false); }
                else if (in(gx, gy, 200f, 60f, 280f, 200f)) queueKey(enter);
                else if (in(gx, gy, 125f, 40f, 200f, 200f)) queueKey(KeyEvent.KEYCODE_DPAD_LEFT);
                else if (in(gx, gy, 280f, 40f, 345f, 200f)) queueKey(KeyEvent.KEYCODE_DPAD_RIGHT);
                return;
            case 7:                                                           /* the challenges, and those of the mods */
                i = NativeBridge.menuCursor();
                if (i >= 0 && i < 3 && in(gx, gy, 0f, 42f, 138f, 86f)) queueKey(tab);
                else if (gx >= 130f && gx < 385f) {
                    int to = i < 0 || i >= 18 ? i : Math.max(0, i + Math.round((gy - Math.min(73f + 20f * i, 96f)) / 20f));
                    if (to == i) queueKey(enter); else seek(to, 0, false);     /* the rows are not even: see where it lands before going in */
                }
                return;
            case 9:                                                           /* stats */
                i = row(gy, 16f, 76f, 105f, 135f, 162f, 189f);
                if (i >= 0 && gx >= 260f && gx < 440f) seek(i, enter, false);
                return;
            case 10: {                                                        /* options: a tap goes to one, or changes the one it is on; the first opens */
                int at = NativeBridge.menuCursor();
                if (at < 0 || gx < 130f || gx >= 360f) return;
                float here = at < 19 ? Math.min(71f + 20f * at, 131f) : 136f + 20f * (at - 19);        /* the paper stops at its end */
                i = Math.max(0, at + Math.round((gy - here) / 20f));
                int key = i == 0 ? enter : gx < 250f ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
                seek(i, i == at || i == 0 ? key : 0, false);
                return; }
            case 17:                                                          /* the room: who to be, and ready */
                if (in(gx, gy, 398f, 212f, 472f, 270f)) queueKey(esc);
                else if (in(gx, gy, 20f, 158f, 190f, 198f)) queueKey(tab);
                else if (in(gx, gy, 20f, 22f, 64f, 72f)) queueKey(KeyEvent.KEYCODE_E);     /* RB, on their paper: the tainted ones */
                else if (in(gx, gy, 20f, 40f, 82f, 158f)) queueKey(KeyEvent.KEYCODE_DPAD_LEFT);
                else if (in(gx, gy, 126f, 40f, 190f, 158f)) queueKey(KeyEvent.KEYCODE_DPAD_RIGHT);
                else if (in(gx, gy, 196f, 128f, 462f, 210f)) NativeBridge.type("\n");      /* the chat: Enter opens it, and TypeBox sees it open */
                return;
            case 18:                                                          /* the rooms there are */
                if (in(gx, gy, 374f, 198f, 444f, 256f)) queueKey(esc);
                else if (in(gx, gy, 14f, 48f, 128f, 77f)) queueKey(KeyEvent.KEYCODE_Q);
                else if (in(gx, gy, 14f, 77f, 128f, 103f)) queueKey(tab);
                else if (in(gx, gy, 14f, 103f, 128f, 138f)) queueKey(KeyEvent.KEYCODE_E);
                else if (in(gx, gy, 14f, 146f, 128f, 224f)) queueKey(KeyEvent.KEYCODE_CTRL_LEFT);
                else if (in(gx, gy, 150f, 60f, 336f, 250f)) seek(Math.max(0, Math.round((gy - 71f) / 20f)), enter, false);
                return;
            case 19:                                                          /* online */
                if (in(gx, gy, 408f, 206f, 472f, 268f)) { queueKey(esc); return; }
                i = row(gy, 18f, 75f, 107f, 138f, 174f, 205f);
                if (i >= 0 && gx >= 40f && gx < 230f) seek(i, enter, false);
                return;
            case 21:                                                          /* a new room: six papers */
                if (in(gx, gy, 30f, 176f, 96f, 238f)) { queueKey(esc); return; }
                i = gy >= 40f && gy < 148f ? (gx >= 30f && gx < 156f ? 0 : gx >= 158f && gx < 284f ? 1 : gx >= 288f && gx < 414f ? 2 : -1)
                        : gy >= 152f && gy < 264f ? (gx >= 100f && gx < 226f ? 3 : gx >= 232f && gx < 358f ? 4 : gx >= 360f && gx < 472f ? 5 : -1) : -1;
                if (NativeBridge.menuCursor() >= 32) {                        /* for friends, five: no password */
                    i = in(gx, gy, 100f, 40f, 226f, 148f) ? 0 : in(gx, gy, 232f, 40f, 358f, 148f) ? 1 : in(gx, gy, 100f, 152f, 226f, 264f) ? 2 : in(gx, gy, 232f, 152f, 358f, 264f) ? 3 : in(gx, gy, 360f, 152f, 472f, 264f) ? 5 : -1;
                    if (i >= 0) seek(32 + i, i < 2 ? CYCLE : enter, true);
                    return;
                }
                if (i == 0 || i == 1) seek(i, CYCLE, true);
                else if (i >= 0) seek(i, enter, true);
                return;
            default:                                                          /* the other papers: a tap accepts */
                queueKey(enter);
        }
    }

    /** Where the chat's button goes: the corner of its paper in the room; in a run, beside the map. */
    void chatPlace(android.graphics.PointF p) {
        if (stInRun == 0 || places == null) p.set(viewX + 446f / 480f * viewW, gamePy(142f));
        else p.set(places.x[TouchLayout.MAP] - 2.7f * places.r[TouchLayout.MAP], places.y[TouchLayout.MAP]);
    }
    /** Draws it like the rest of the buttons, if there are any: in a run. */
    boolean drawChat(Canvas c, float x, float y) {
        if (stInRun == 0 || places == null) return false;
        skin.chat(c, places, x, y);
        return true;
    }

    /** Whether the player is on the screen, and whether they are on a keyboard (TypeBox). */
    boolean fingers() { return !padMode || stInRun == 0; }
    boolean byKeyboard() { return keyboard; }

    /* ---------------- physical gamepad + keyboard ---------------- */

    /* Isaac Duo: what a face button does is decided by the GAME'S OWN binding
     * table, not by the host. On handhelds whose buttons are laid out like a
     * Nintendo pad (Retroid Pocket Duo Lite; AYN Thor/Odin in
     * temp_abxy_layout_mode=1) the system reports the printed label: A from
     * the right button, B from the bottom, X from the top, Y from the left.
     * The player rebinds ShootRight -> A, ShootDown -> B, ShootUp -> X and
     * ShootLeft -> Y in the in-game KEY CONFIG page, so the host sends every
     * button by its label. A stays confirm and B stays cancel in every menu,
     * and shooting follows the physical position while playing: no state
     * switching between gameplay and menus is needed at all. */
    /* true while actually playing (not the title page, pause menu or an in-game popup). */
    private static volatile boolean inGame;

    /** GammaOS Next Lite on the Retroid Pocket Duo Lite. */
    private static boolean isDuoLite(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo("com.gammaos.rpduolite.frameworkres.overlay", 0);
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static void readPadLayout(Context ctx) {
        String v = null;
        try {
            v = android.provider.Settings.System.getString(ctx.getContentResolver(), "temp_abxy_layout_mode");
        } catch (RuntimeException ignored) { }
        Log.i("IsaacRecomp", "[pad] temp_abxy_layout_mode=" + v + " duoLite=" + isDuoLite(ctx)
                + " (face buttons go by label; shoot bindings come from the game's KEY CONFIG)");
    }

    /** Duo Lite: face buttons are always passed by label, and the game's KEY CONFIG carries the
     *  Nintendo shot positions, so the app's own menus must not swap A/B either (A stays confirm). */
    static boolean byPosition() { return false; }

    /** 1 for the pad's button that says yes in the game, -1 for the one that goes back, 0 for the rest. */
    static int padSays(int code) { int b = padKeyBitByLabel(code); return b == BTN_A || b == BTN_START ? 1 : b == BTN_B ? -1 : 0; }

    private static int padKeyBitByLabel(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A: return BTN_A;
            case KeyEvent.KEYCODE_BUTTON_B: return BTN_B;
            case KeyEvent.KEYCODE_BUTTON_X: return BTN_X;
            case KeyEvent.KEYCODE_BUTTON_Y: return BTN_Y;
            case KeyEvent.KEYCODE_BUTTON_L1: return BTN_L1;
            case KeyEvent.KEYCODE_BUTTON_R1: return BTN_R1;
            case KeyEvent.KEYCODE_BUTTON_START: return BTN_START;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return BTN_SELECT;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return 0x0040;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return 0x0080;
            case KeyEvent.KEYCODE_BUTTON_L2: return -1;
            case KeyEvent.KEYCODE_BUTTON_R2: return -2;
            case KeyEvent.KEYCODE_DPAD_UP: return DP_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return DP_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return DP_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return DP_RIGHT;
            default: return 0;
        }
    }

    private void refreshPadButtons() {
        int bits = 0, lt = 0, rt = 0;
        for (Integer v : held.values()) {
            int b = v;
            if (b > 0) bits |= b;
            else if (b == -1) lt = 255;
            else if (b == -2) rt = 255;
        }
        padButtons = bits | padHat;
        padLt = lt;
        padRt = rt;
    }

    private void pushPad() {
        NativeBridge.setPad(padLx, padLy, padRx, padRy, padButtons, padLt, padRt);
        checkQuit(padButtons);
    }

    public boolean handleKey(KeyEvent e) {
        int code = e.getKeyCode();
        int action = e.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)
            return false;
        boolean down = action == KeyEvent.ACTION_DOWN;
        int b = padKeyBitByLabel(code);
        if (down && (e.getSource() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) usePad();
        if (down) keyboard = b == 0 && e.getDevice() != null && !e.getDevice().isVirtual() && e.getDevice().getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC;
        if (b != 0) {
            if (down) {
                if (e.getRepeatCount() == 0) held.put(code, b);
            } else {
                held.remove(code);
            }
            refreshPadButtons();
            pushPad();
            return true;
        }
        NativeBridge.keyEvent(code, down ? 1 : 0);
        return true;
    }

    public boolean handleMotion(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK)
            return false;
        float x = e.getAxisValue(MotionEvent.AXIS_X);
        float y = e.getAxisValue(MotionEvent.AXIS_Y);
        float ax = e.getAxisValue(MotionEvent.AXIS_Z);
        float ay = e.getAxisValue(MotionEvent.AXIS_RZ);
        if (ax == 0f && ay == 0f) {
            ax = e.getAxisValue(MotionEvent.AXIS_RX);
            ay = e.getAxisValue(MotionEvent.AXIS_RY);
        }
        if (Math.abs(x) > 0.5f || Math.abs(y) > 0.5f || Math.abs(ax) > 0.5f || Math.abs(ay) > 0.5f
                || Math.abs(e.getAxisValue(MotionEvent.AXIS_HAT_X)) > 0.5f
                || Math.abs(e.getAxisValue(MotionEvent.AXIS_HAT_Y)) > 0.5f) usePad();
        padLx = (int) (clamp(x) * 32767f);
        padLy = (int) (-clamp(y) * 32767f);
        padRx = (int) (clamp(ax) * 32767f);
        padRy = (int) (-clamp(ay) * 32767f);
        float lt = e.getAxisValue(MotionEvent.AXIS_LTRIGGER);
        float rt = e.getAxisValue(MotionEvent.AXIS_RTRIGGER);
        if (lt > 0f) padLt = (int) (clamp(lt) * 255f);
        if (rt > 0f) padRt = (int) (clamp(rt) * 255f);
        float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        int hat = 0;
        if (hy < -0.5f) hat |= DP_UP;
        if (hy > 0.5f) hat |= DP_DOWN;
        if (hx < -0.5f) hat |= DP_LEFT;
        if (hx > 0.5f) hat |= DP_RIGHT;
        padHat = hat;
        int bits = 0;
        for (Integer v : held.values()) if (v > 0) bits |= v;
        padButtons = bits | padHat;
        pushPad();
        return true;
    }

    /** Called from onPause: drop all touch/gamepad state. */
    public void releaseAll() {
        keyQueue.clear();
        queueRunning = false;
        seekTo = -1;
        handler.removeCallbacks(queueStep);
        clearTouch();
        tapBits = tapLt = tapRt = 0;
        held.clear();
        padLx = padLy = padRx = padRy = 0;
        padButtons = 0; padHat = 0; padLt = padRt = 0;
        NativeBridge.setTouch(0, 0, 0, 0, 0, 0, 0);
        NativeBridge.setPad(0, 0, 0, 0, 0, 0, 0);
        invalidate();
    }

    /* ---------------- drawing ---------------- */

    @Override
    protected void onDraw(Canvas c) {
        if (padMode || places == null) return;
        if (playing()) {
            int m = TouchLayout.MOVE, f = TouchLayout.FIRE;
            if (walk.on) skin.walk(c, places, walk.cx, walk.cy, true, walk.x, walk.y);
            else skin.walk(c, places, places.x[m], places.y[m], false, 0, 0);
            skin.shoot(c, places, shoot.on ? padX : places.x[f], shoot.on ? padY : places.y[f], shoot.on, shoot.dir);
            for (int i = TouchLayout.ACTIVE; i < TouchLayout.N; i++) if (!places.off[i] && TouchSkin.there(i, has)) skin.button(c, places, i, btnDown[i], has);
            return;
        }
        if (!tapMenu()) for (int i = 0; i < 6; i++) skin.letter(c, places, LETTERS[i], lxAt[i], lyAt[i], letterR, (letterBits & LETTER_BIT[i]) != 0);
        if (backShown()) skin.back(c, places, gamePx(25f), gamePy(22f), gamePh(15f));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        handler.removeCallbacks(statePoll);
        handler.post(statePoll);
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(statePoll);
        handler.removeCallbacks(queueStep);
        keyQueue.clear();
        queueRunning = false;
        skin.close();
        super.onDetachedFromWindow();
    }
}

package org.tboi.recomp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/**
 * On-screen touch controls + physical gamepad/keyboard routing.
 *
 * Browsing-of-isaac-style touch model on Android:
 *  - left/right floating sticks appear where the thumb lands in the lower
 *    halves and disappear on release (no permanent idle circles);
 *  - the game's own HUD is tappable: minimap, pause mark, active item,
 *    trinket and pocket item;
 *  - a bottom-centre item bar shows active item + charge, pocket/card/pill,
 *    trinket and bombs, and is tappable (tap use, hold drop/swap);
 *  - menus are driven by direct taps and swipes rather than sticks;
 *  - the compact face/bumper/STR/SEL/R/CTL buttons remain available for
 *    anyone who prefers them.
 *
 * Touch (source 0) and a physical gamepad (source 1) are packed into the same
 * XInput state the recompiled game reads in isaac_native_pad_state. Menu/HUD
 * actions that are keyboard keys are delivered through NativeBridge.keyEvent.
 */
public class ControlsView extends View {
    private static final int BTN_A = 0x1000, BTN_B = 0x2000, BTN_X = 0x4000, BTN_Y = 0x8000;
    private static final int BTN_L1 = 0x0100, BTN_R1 = 0x0200;
    private static final int BTN_START = 0x0010, BTN_SELECT = 0x0020;
    private static final int DP_UP = 0x0001, DP_DOWN = 0x0002, DP_LEFT = 0x0004, DP_RIGHT = 0x0008;

    private static final int NB = 10;
    private final String[] labels = {"A", "B", "X", "Y", "L1", "R1", "STR", "SEL", "R", "CTL"};
    private final int[] bit = {BTN_A, BTN_B, BTN_X, BTN_Y, BTN_L1, BTN_R1, BTN_START, BTN_SELECT, 0, 0};
    /* Key-buttons (index >= 8) forward a keyboard event instead of a pad bit. */
    private final int[] keyCode = {0, 0, 0, 0, 0, 0, 0, 0,
                                   KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_CTRL_LEFT};
    private boolean ctl;                          /* the CTL button: RT, to drop */
    private final float[] bx = new float[NB], by = new float[NB], br = new float[NB];

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint panelFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint panelStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint panelText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barText = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Handler handler = new Handler(Looper.getMainLooper());

    /* Isaac Duo: the touch overlay shows at start and hides on the first
     * gamepad input (button, d-pad or either stick); touching the screen
     * brings it back, as most recomps do. */
    private boolean padMode;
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
    private final int[] stateBuf = new int[20];
    private boolean snapPaused, snapDead;   /* from the game's own Lua state via snapshot.lua */
    private int stInRun, stScreen = -1;
    private int stActiveId, stActiveCharge, stActiveMax, stActive2Id, stActive2Charge, stActive2Max;
    private int stPocketId, stPocketKind, stPocket2Id, stPocket2Kind;
    private int stTrinket0, stTrinket1, stBombs, stGolden, stPause;
    private long stateFingerprint = Long.MIN_VALUE;

    private final Runnable statePoll = new Runnable() {
        @Override
        public void run() {
            pollState();
            handler.postDelayed(this, 120);
        }
    };

    private float stickR;
    private float stickDrawR;
    /* game viewport inside the drawable (the FBO is 960x540 letterboxed) */
    private float viewX, viewY, viewW, viewH;

    /* touch state (source 0) */
    private static final int MAXP = 12;
    private static final int ROLE_FREE = 0, ROLE_LEFT = 1, ROLE_RIGHT = 2, ROLE_BUTTON = 3,
                             ROLE_HOT = 4, ROLE_MENU = 5;
    private static final int HOT_NONE = 0, HOT_ACTIVE = 1, HOT_POCKET = 2, HOT_TRINKET = 3,
                             HOT_BOMB = 4, HOT_MAP = 5, HOT_PAUSE = 6, HOT_SWAP_A = 7,
                             HOT_SWAP_P = 8, HOT_BACK = 9, HOT_TRINKET2 = 10;
    private static final long HOLD_MS = 450L;
    private final int[] pId = new int[MAXP];
    private final int[] pRole = new int[MAXP];   /* 0 free, 1 left stick, 2 right stick, 3 button, 4 hot, 5 menu */
    private final int[] pBtn = new int[MAXP];
    private final int[] pHot = new int[MAXP];
    private final int[] pHeld = new int[MAXP];
    private final int[] pSwiped = new int[MAXP];
    private final float[] pStartX = new float[MAXP], pStartY = new float[MAXP];
    private final float[] pAnchorX = new float[MAXP], pAnchorY = new float[MAXP];
    private final boolean[] pMoved = new boolean[MAXP];
    private int lx, ly, rx, ry;                   /* XInput orientation: Y up positive */
    private boolean leftActive, rightActive;
    private float anchorLX, anchorLY, anchorRX, anchorRY;
    private int pressedBits;
    private boolean quitSent;
    private int holdPid = -1;

    private final Runnable holdRun = new Runnable() {
        @Override
        public void run() {
            int i = slotForPointer(holdPid);
            holdPid = -1;
            if (i < 0 || pRole[i] != ROLE_HOT || pMoved[i]) return;
            int kind = pHot[i];
            if (kind == HOT_POCKET || kind == HOT_TRINKET || kind == HOT_TRINKET2) {
                pHeld[i] = 1;
                hold(0, 0, 255, true);
            } else if (kind == HOT_MAP) {
                pHeld[i] = 1;
                hold(BTN_SELECT, 0, 0, true);
            }
            invalidate();
        }
    };

    /* gamepad state (source 1) */
    private final java.util.HashMap<Integer, Integer> held = new java.util.HashMap<Integer, Integer>();
    private int padLx, padLy, padRx, padRy, padButtons, padHat, padLt, padRt;

    /* item bar slots, laid out in display pixels for drawing + hit testing */
    private static final int SLOT_ACTIVE = 0, SLOT_POCKET = 1, SLOT_TRINKET = 2, SLOT_BOMB = 3,
                             SLOT_SWAP_A = 4, SLOT_SWAP_P = 5, SLOT_TRINKET2 = 6;
    private static final int MAX_SLOTS = 8;
    private static final class Slot {
        int kind, id, charge, max, pkind, count;
        boolean golden;
        float x, y, w, h;
    }
    private final Slot[] barSlots = new Slot[MAX_SLOTS];
    private int barCount;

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
        fill.setColor(0x66FFFFFF);
        ring.setColor(0xAAFFFFFF);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(3f);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        panelFill.setColor(0x55000000);
        panelStroke.setColor(0x99FFFFFF);
        panelStroke.setStyle(Paint.Style.STROKE);
        panelStroke.setStrokeWidth(2f);
        panelText.setColor(0xFFFFFFFF);
        panelText.setTextAlign(Paint.Align.CENTER);
        panelText.setTypeface(Typeface.DEFAULT_BOLD);
        barFill.setColor(0x77000000);
        barStroke.setColor(0xCCFFFFFF);
        barStroke.setStyle(Paint.Style.STROKE);
        barStroke.setStrokeWidth(2f);
        barText.setColor(Color.WHITE);
        barText.setTextAlign(Paint.Align.CENTER);
        barText.setTypeface(Typeface.DEFAULT_BOLD);
        for (int i = 0; i < MAXP; i++) pId[i] = -1;
        for (int i = 0; i < MAX_SLOTS; i++) barSlots[i] = new Slot();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (w <= 0 || h <= 0) return;
        float r = h * 0.058f;
        float off = h * 0.105f;
        float cx = Math.max(w * 0.855f, w - off - r * 1.25f), cy = h * 0.60f;
        setBtn(0, cx, cy + off, r);      /* A (bottom, Xbox position) */
        setBtn(1, cx + off, cy, r);      /* B (right) */
        setBtn(2, cx - off, cy, r);      /* X (left) */
        setBtn(3, cx, cy - off, r);      /* Y (top) */
        setBtn(4, w * 0.65f, h * 0.17f, r * 0.80f);   /* L1 */
        setBtn(5, Math.max(w * 0.93f, w - r), h * 0.17f, r * 0.80f);   /* R1 */
        setBtn(6, w * 0.535f, h * 0.085f, r * 0.72f); /* START */
        setBtn(7, w * 0.45f, h * 0.085f, r * 0.72f);  /* SELECT */
        setBtn(8, w * 0.365f, h * 0.085f, r * 0.72f); /* R (restart) */
        setBtn(9, w * 0.28f, h * 0.085f, r * 0.72f);  /* CTL */
        stickR = h * 0.11f;
        stickDrawR = h * 0.095f;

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

        layoutBar();
    }

    private void setBtn(int i, float x, float y, float r) {
        bx[i] = x; by[i] = y; br[i] = r;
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
                String[] f = line.split("\u0001", 4);
                snapPaused = f.length > 3 && "1".equals(f[3]);
            } else if (line.startsWith("K\u0001")) {
                String[] f = line.split("\u0001", 4);
                snapDead = f.length > 3 && "1".equals(f[3]);
            }
        }
    }

    private void pollState() {
        int inRun = NativeBridge.readGameState(stateBuf);
        readLuaModal(inRun != 0);
        /* stateBuf[18] is ANDROID_GAME_PAUSE (pause menu / in-game popup), while the death screen keeps it at 0.
         * The game's own Lua state is authoritative for both pause and death, and snapshot.lua is installed
         * unconditionally by IsaacActivity, so this works even with the second screen turned off. */
        int pauseSignal = stateBuf[18] != 0 ? 1 : (snapPaused ? 2 : (snapDead ? 3 : 0));
        inGame = inRun != 0 && pauseSignal == 0;
        int screen = stateBuf[1];
        int aId = stateBuf[2], aCh = stateBuf[3], aMax = stateBuf[4], a2Id = stateBuf[5];
        int a2Ch = stateBuf[16], a2Max = stateBuf[17];
        int pId0 = stateBuf[6], pKind0 = stateBuf[7], pId1 = stateBuf[8], pKind1 = stateBuf[9];
        int t0 = stateBuf[10], t1 = stateBuf[11], bombs = stateBuf[12], golden = stateBuf[13];
        long fp = inRun;
        fp = fp * 31 + screen;
        fp = fp * 31 + aId;
        fp = fp * 31 + aCh;
        fp = fp * 31 + aMax;
        fp = fp * 31 + a2Id;
        fp = fp * 31 + pId0;
        fp = fp * 31 + pKind0;
        fp = fp * 31 + pId1;
        fp = fp * 31 + pKind1;
        fp = fp * 31 + t0;
        fp = fp * 31 + t1;
        fp = fp * 31 + bombs;
        fp = fp * 31 + golden;
        fp = fp * 31 + pauseSignal;
        int prevRun = stInRun, prevScreen = stScreen;
        if (pauseSignal != stPause) { stPause = pauseSignal; clearTouch(); }
        stInRun = inRun;
        stScreen = screen;
        stActiveId = aId; stActiveCharge = aCh; stActiveMax = aMax;
        stActive2Id = a2Id; stActive2Charge = a2Ch; stActive2Max = a2Max;
        stPocketId = pId0; stPocketKind = pKind0;
        stPocket2Id = pId1; stPocket2Kind = pKind1;
        stTrinket0 = t0; stTrinket1 = t1; stBombs = bombs; stGolden = golden;
        if (inRun != prevRun || screen != prevScreen) {
            Log.i("IsaacRecomp", "[touch] run=" + inRun + " screen=" + screen);
            if (prevRun != inRun) clearTouch();
        }
        if (fp != stateFingerprint) {
            stateFingerprint = fp;
            layoutBar();
            invalidate();
        }
    }

    /* ---------------- geometry helpers ---------------- */

    private float toGameX(float x) { return viewW > 0f ? (x - viewX) / viewW * 480f : 0f; }
    private float toGameY(float y) { return viewH > 0f ? (y - viewY) / viewH * 270f : 0f; }
    private float gamePx(float gx) { return viewX + gx / 480f * viewW; }
    private float gamePy(float gy) { return viewY + gy / 270f * viewH; }
    private float gamePw(float gw) { return gw / 480f * viewW; }
    private float gamePh(float gh) { return gh / 270f * viewH; }
    private boolean inGameBox(float gx, float gy, float x, float y, float w, float h) {
        return gx >= x && gx < x + w && gy >= y && gy < y + h;
    }

    private void layoutBar() {
        barCount = 0;
        if (stInRun == 0 || stPause != 0) return;
        if (stActiveId > 0) addSlot(SLOT_ACTIVE, stActiveId, stActiveCharge, stActiveMax, 0, 0, false);
        if (stActive2Id > 0) addSlot(SLOT_SWAP_A, stActive2Id, stActive2Charge, stActive2Max, 0, 0, false);
        if (stPocketId > 0 || stPocketKind == 2) addSlot(SLOT_POCKET, stPocketId, 0, 0, stPocketKind, 0, false);
        if (stPocket2Id > 0 || stPocket2Kind == 2) addSlot(SLOT_SWAP_P, stPocket2Id, 0, 0, stPocket2Kind, 0, false);
        if (stTrinket0 > 0) addSlot(SLOT_TRINKET, stTrinket0, 0, 0, 0, 0, false);
        if (stTrinket1 > 0) addSlot(SLOT_TRINKET2, stTrinket1, 0, 0, 0, 0, false);
        if (stBombs > 0 || stGolden != 0) addSlot(SLOT_BOMB, 0, 0, 0, 0, stBombs, stGolden != 0);
        if (barCount == 0 || viewW <= 0f) return;
        float sw = Math.max(54f, viewH * 0.125f);
        float sh = sw * 0.78f;
        float gap = Math.max(4f, sw * 0.07f);
        float total = barCount * sw + (barCount - 1) * gap;
        float x = viewX + (viewW - total) * 0.5f;
        float y = viewY + viewH - sh - viewH * 0.012f;
        for (int i = 0; i < barCount; i++) {
            Slot s = barSlots[i];
            s.x = x; s.y = y; s.w = sw; s.h = sh;
            x += sw + gap;
        }
    }

    private void addSlot(int kind, int id, int charge, int max, int pkind, int count, boolean golden) {
        if (barCount >= MAX_SLOTS) return;
        Slot s = barSlots[barCount++];
        s.kind = kind; s.id = id; s.charge = charge; s.max = max;
        s.pkind = pkind; s.count = count; s.golden = golden;
    }

    /* ---------------- touch ---------------- */

    private int slotFor(int id) {
        for (int i = 0; i < MAXP; i++) if (pId[i] == id) return i;
        for (int i = 0; i < MAXP; i++) if (pId[i] < 0) {
            pId[i] = id; pRole[i] = ROLE_FREE; pBtn[i] = 0; pHot[i] = HOT_NONE;
            pHeld[i] = 0; pSwiped[i] = 0; pMoved[i] = false;
            return i;
        }
        return -1;
    }

    private int slotForPointer(int id) {
        if (id < 0) return -1;
        for (int i = 0; i < MAXP; i++) if (pId[i] == id) return i;
        return -1;
    }

    private int hitButton(float x, float y) {
        if (tapMenu()) return -1;
        for (int i = 0; i < NB; i++) {
            float dx = x - bx[i], dy = y - by[i];
            if (dx * dx + dy * dy <= (br[i] * 1.25f) * (br[i] * 1.25f)) return i;
        }
        return -1;
    }

    private int barHit(float x, float y) {
        for (int i = 0; i < barCount; i++) {
            Slot s = barSlots[i];
            if (x >= s.x - 4f && x <= s.x + s.w + 4f && y >= s.y - 4f && y <= s.y + s.h + 4f)
                return i;
        }
        return -1;
    }

    private int hudHit(float gx, float gy) {
        if (stInRun == 0) return HOT_NONE;
        if (inGameBox(gx, gy, 362f, 4f, 36f, 40f)) return HOT_PAUSE;
        if (inGameBox(gx, gy, 400f, 4f, 76f, 48f)) return HOT_MAP;
        if (stActiveId > 0 && inGameBox(gx, gy, 4f, 4f, 62f, 44f)) return HOT_ACTIVE;
        if ((stTrinket0 > 0 || stTrinket1 > 0) && inGameBox(gx, gy, 4f, 224f, 62f, 42f))
            return HOT_TRINKET;
        if ((stPocketId > 0 || stPocketKind == 2) && inGameBox(gx, gy, 414f, 224f, 62f, 42f))
            return HOT_POCKET;
        return HOT_NONE;
    }

    private int hotForSlot(int idx) {
        Slot s = barSlots[idx];
        switch (s.kind) {
            case SLOT_ACTIVE: return HOT_ACTIVE;
            case SLOT_SWAP_A: return HOT_SWAP_A;
            case SLOT_POCKET: return HOT_POCKET;
            case SLOT_SWAP_P: return HOT_SWAP_P;
            case SLOT_TRINKET: return HOT_TRINKET;
            case SLOT_TRINKET2: return HOT_TRINKET2;
            case SLOT_BOMB: return HOT_BOMB;
            default: return HOT_NONE;
        }
    }

    private void pointerDown(int id, float x, float y) {
        int i = slotFor(id);
        if (i < 0) return;
        pStartX[i] = x; pStartY[i] = y; pAnchorX[i] = x; pAnchorY[i] = y;
        pMoved[i] = false; pSwiped[i] = 0; pHeld[i] = 0; pHot[i] = HOT_NONE;
        int b = hitButton(x, y);
        if (b >= 0) {
            pRole[i] = ROLE_BUTTON;
            pBtn[i] = b;
            if (keyCode[b] == KeyEvent.KEYCODE_CTRL_LEFT) ctl = true;
            else if (keyCode[b] != 0) NativeBridge.keyEvent(keyCode[b], 1);
            else pressedBits |= bit[b];
            return;
        }
        layoutBar();
        if (stInRun != 0 && stPause == 0) {
            int slot = barHit(x, y);
            int hot = slot >= 0 ? hotForSlot(slot) : hudHit(toGameX(x), toGameY(y));
            if (hot != HOT_NONE) {
                pRole[i] = ROLE_HOT;
                pHot[i] = hot;
                if (hot == HOT_POCKET || hot == HOT_TRINKET || hot == HOT_TRINKET2 || hot == HOT_MAP) {
                    holdPid = id;
                    handler.removeCallbacks(holdRun);
                    handler.postDelayed(holdRun, HOLD_MS);
                }
                return;
            }
            if (x < getWidth() * 0.42f && y > getHeight() * 0.30f) {
                pRole[i] = ROLE_LEFT;
                leftActive = true;
                anchorLX = x; anchorLY = y;
                lx = 0; ly = 0;
                return;
            }
            if (x > getWidth() * 0.45f && y > getHeight() * 0.35f) {
                pRole[i] = ROLE_RIGHT;
                rightActive = true;
                anchorRX = x; anchorRY = y;
                rx = 0; ry = 0;
                return;
            }
            pRole[i] = ROLE_FREE;
            return;
        }
        /* menus: a tap or swipe, no sticks */
        pRole[i] = ROLE_MENU;
    }

    private void pointerMove(int id, float x, float y) {
        int i = slotFor(id);
        if (i < 0) return;
        if (pRole[i] == ROLE_LEFT) {
            float dx = clamp((x - anchorLX) / stickR), dy = clamp((y - anchorLY) / stickR);
            lx = (int) (dx * 32767); ly = (int) (-dy * 32767);
            return;
        }
        if (pRole[i] == ROLE_RIGHT) {
            float dx = clamp((x - anchorRX) / stickR), dy = clamp((y - anchorRY) / stickR);
            rx = (int) (dx * 32767); ry = (int) (-dy * 32767);
            return;
        }
        if (pRole[i] == ROLE_HOT) {
            float slop = Math.max(12f, viewW * 0.015f);
            if (Math.hypot(x - pStartX[i], y - pStartY[i]) > slop) pMoved[i] = true;
            return;
        }
        if (pRole[i] == ROLE_MENU) {
            if (NativeBridge.menuAsks()) return;
            float slop = Math.max(14f, viewW * 0.020f);
            if (Math.hypot(x - pStartX[i], y - pStartY[i]) > slop) pMoved[i] = true;
            {                                                  /* the list goes with the finger, a row at a time */
                float dx = x - pAnchorX[i], dy = y - pAnchorY[i];
                boolean across = Math.abs(dx) > Math.abs(dy);
                float step = across ? Math.max(28f, viewW * 0.065f) : Math.max(24f, gamePh(20f));
                if (Math.max(Math.abs(dx), Math.abs(dy)) >= step && keyQueue.size() < 3) {
                    pSwiped[i] = 1;
                    int key = Math.abs(dx) > Math.abs(dy)
                            ? (dx < 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT)
                            : (dy < 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP);
                    queueKey(key);
                    if (across) { pAnchorX[i] += Math.signum(dx) * step; pAnchorY[i] = y; }
                    else { pAnchorY[i] += Math.signum(dy) * step; pAnchorX[i] = x; }
                }
            }
            return;
        }
    }

    private void pointerUp(int id) {
        for (int i = 0; i < MAXP; i++) {
            if (pId[i] != id) continue;
            int role = pRole[i];
            if (holdPid == id) {
                handler.removeCallbacks(holdRun);
                holdPid = -1;
            }
            if (role == ROLE_LEFT) {
                lx = 0; ly = 0; leftActive = false;
            } else if (role == ROLE_RIGHT) {
                rx = 0; ry = 0; rightActive = false;
            } else if (role == ROLE_BUTTON) {
                int b = pBtn[i];
                if (keyCode[b] == KeyEvent.KEYCODE_CTRL_LEFT) ctl = false;
                else if (keyCode[b] != 0) NativeBridge.keyEvent(keyCode[b], 0);
                else pressedBits &= ~bit[b];
            } else if (role == ROLE_HOT) {
                int kind = pHot[i];
                if (pHeld[i] != 0) {
                    if (kind == HOT_POCKET || kind == HOT_TRINKET || kind == HOT_TRINKET2)
                        hold(0, 0, 255, false);
                    else if (kind == HOT_MAP)
                        hold(BTN_SELECT, 0, 0, false);
                } else if (!pMoved[i]) {
                    hotTap(kind);
                }
            } else if (role == ROLE_MENU) {
                if (pSwiped[i] == 0 && !pMoved[i]) menuTap(pStartX[i], pStartY[i]);
            }
            pId[i] = -1; pRole[i] = ROLE_FREE; pBtn[i] = 0; pHot[i] = HOT_NONE;
            pHeld[i] = 0; pSwiped[i] = 0; pMoved[i] = false;
            return;
        }
    }

    private void hotTap(int kind) {
        switch (kind) {
            case HOT_ACTIVE: pulse(0, 255, 0); break;                 /* the game's own layout: LT the item, RB the pocket, */
            case HOT_POCKET: pulse(BTN_R1, 0, 0); break;              /* LB a bomb, RT to drop, Select the map */
            case HOT_TRINKET:
            case HOT_TRINKET2:
            case HOT_SWAP_A:
            case HOT_SWAP_P: pulse(0, 0, 255); break;
            case HOT_BOMB: pulse(BTN_L1, 0, 0); break;
            case HOT_MAP: pulse(BTN_SELECT, 0, 0); break;
            case HOT_PAUSE: pulse(BTN_START, 0, 0); break;
            case HOT_BACK: pulse(BTN_B, 0, 0); break;
            default: break;
        }
    }

    private static float clamp(float v) {
        return v > 1f ? 1f : (v < -1f ? -1f : v);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (touchMode == Launcher.TOUCH_NEVER) return true;
        if (padMode && action == MotionEvent.ACTION_DOWN) padMode = false;
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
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
        int mask = pressedBits | tapBits;
        if (ly > 10922) mask |= DP_UP;
        if (ly < -10922) mask |= DP_DOWN;
        if (lx < -10922) mask |= DP_LEFT;
        if (lx > 10922) mask |= DP_RIGHT;
        NativeBridge.setTouch(lx, ly, rx, ry, mask, tapLt, tapRt | (ctl ? 255 : 0));
        checkQuit(mask | padButtons);
    }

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
        handler.removeCallbacks(holdRun);
        holdPid = -1;
        for (int i = 0; i < MAXP; i++) {
            if (pId[i] >= 0 && pRole[i] == ROLE_BUTTON) {
                int b = pBtn[i];
                if (keyCode[b] == KeyEvent.KEYCODE_CTRL_LEFT) ctl = false;
                else if (keyCode[b] != 0) NativeBridge.keyEvent(keyCode[b], 0);
            } else if (pId[i] >= 0 && pRole[i] == ROLE_HOT && pHeld[i] != 0) {
                int kind = pHot[i];
                if (kind == HOT_POCKET || kind == HOT_TRINKET || kind == HOT_TRINKET2)
                    hold(0, 0, 255, false);
                else if (kind == HOT_MAP)
                    hold(BTN_SELECT, 0, 0, false);
            }
            pId[i] = -1; pRole[i] = ROLE_FREE; pBtn[i] = 0; pHot[i] = HOT_NONE;
            pHeld[i] = 0; pSwiped[i] = 0; pMoved[i] = false;
        }
        lx = ly = rx = ry = 0;
        leftActive = rightActive = false;
        pressedBits = 0;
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
    private boolean backShown() { return stPause != 0 || stScreen >= 2 && stScreen != 17 && stScreen != 18 && stScreen != 19 && stScreen != 21; }
    private boolean menuBackHit(float gx, float gy) {
        return backShown() && gx >= 0f && gx < 62f && gy >= 0f && gy < 42f;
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
            if (seekGrid && at / 3 != seekTo / 3) { side = 0; key = seekTo > at ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP; }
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
        switch (stInRun != 0 ? 0 : stScreen) { case 1: case 2: case 3: case 5: case 7: case 9: case 10: case 17: case 18: case 19: case 21: return true; default: return false; }
    }

    /* Places are in the game's 480x270, measured on its screens. */
    private void menuTap(float x, float y) {
        float gx = toGameX(x), gy = toGameY(y);
        final int enter = KeyEvent.KEYCODE_ENTER, tab = KeyEvent.KEYCODE_TAB, esc = KeyEvent.KEYCODE_ESCAPE;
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
                else if (in(gx, gy, 20f, 40f, 82f, 158f)) queueKey(KeyEvent.KEYCODE_DPAD_LEFT);
                else if (in(gx, gy, 126f, 40f, 190f, 158f)) queueKey(KeyEvent.KEYCODE_DPAD_RIGHT);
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
                if (i == 0 || i == 1) seek(i, CYCLE, true);
                else if (i >= 0) seek(i, enter, true);
                return;
            default:                                                          /* the other papers: a tap accepts */
                queueKey(enter);
        }
    }

    /* ---------------- physical gamepad + keyboard ---------------- */

    /* Isaac Duo: AYN handhelds (Thor, Odin) in their Nintendo-style ABXY mode
     * (system setting temp_abxy_layout_mode = 1) send A from the right button,
     * B from the bottom, X from the top and Y from the left. Isaac fires by
     * button position (XInput Y up, A down, X left, B right), so read them by
     * position. Measured on an AYN Thor: before this, top fired left, right
     * fired down, bottom fired right and left fired up. */
    private static boolean abxyByPosition;
    /* RP Duo Lite: true only while actually playing (not in the title page, pause menu or an in-game popup). */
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
        if ("1".equals(v)) abxyByPosition = true;
        else if ("0".equals(v)) abxyByPosition = false;
        else abxyByPosition = isDuoLite(ctx);
        Log.i("IsaacRecomp", "[pad] temp_abxy_layout_mode=" + v + " abxyByPosition=" + abxyByPosition
                + " duoLite=" + isDuoLite(ctx));
    }

    private static int padKeyBit(int code) {
        if (abxyByPosition && inGame) {
            switch (code) {
                case KeyEvent.KEYCODE_BUTTON_A: return BTN_B;   /* right  -> fire right */
                case KeyEvent.KEYCODE_BUTTON_B: return BTN_A;   /* bottom -> fire down, confirm */
                case KeyEvent.KEYCODE_BUTTON_X: return BTN_Y;   /* top    -> fire up */
                case KeyEvent.KEYCODE_BUTTON_Y: return BTN_X;   /* left   -> fire left */
            }
        }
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
        checkQuit(pressedBits | padButtons);
    }

    public boolean handleKey(KeyEvent e) {
        int code = e.getKeyCode();
        int action = e.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)
            return false;
        boolean down = action == KeyEvent.ACTION_DOWN;
        int b = padKeyBit(code);
        if (down && (e.getSource() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) usePad();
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
        float r = getHeight() * 0.058f;
        ring.setStrokeWidth(Math.max(2f, r * 0.06f));
        text.setTextSize(r * 0.85f);
        layoutBar();

        if (!padMode) drawTouch(c, r);
    }

    private void drawTouch(Canvas c, float r) {
        /* Floating sticks: drawn only while a thumb is down (no idle circles). */
        if (leftActive) drawStick(c, anchorLX, anchorLY, lx, ly);
        if (rightActive) drawStick(c, anchorRX, anchorRY, rx, ry);

        for (int i = 0; i < NB && !tapMenu(); i++) {
            boolean pressed = false;
            for (int k = 0; k < MAXP; k++)
                if (pRole[k] == ROLE_BUTTON && pBtn[k] == i) pressed = true;
            paintedCircle(c, bx[i], by[i], br[i], pressed, labels[i], r * 0.85f);
        }

        if (stInRun != 0 && stPause == 0) {
            drawHud(c);
            drawBar(c);
        } else if (backShown()) {
            drawBack(c);
        }
    }

    private void drawStick(Canvas c, float ax, float ay, int nx, int ny) {
        c.drawCircle(ax, ay, stickDrawR, ring);
        float kx = ax + (nx / 32767f) * stickDrawR;
        float ky = ay - (ny / 32767f) * stickDrawR;
        c.drawCircle(kx, ky, stickDrawR * 0.42f, fill);
    }

    private void drawPanel(Canvas c, float gx, float gy, float gw, float gh, String label) {
        float x = gamePx(gx), y = gamePy(gy), w = gamePw(gw), h = gamePh(gh);
        c.drawRoundRect(x, y, x + w, y + h, h * 0.28f, h * 0.28f, panelFill);
        c.drawRoundRect(x, y, x + w, y + h, h * 0.28f, h * 0.28f, panelStroke);
        panelText.setTextSize(h * 0.42f);
        Paint.FontMetrics fm = panelText.getFontMetrics();
        c.drawText(label, x + w * 0.5f, y + h * 0.5f - (fm.ascent + fm.descent) * 0.5f, panelText);
    }

    private void drawHud(Canvas c) {
        drawPanel(c, 404f, 8f, 68f, 36f, "MAP");
        drawPanel(c, 366f, 8f, 32f, 32f, "II");
        if (stActiveId > 0) drawPanel(c, 6f, 8f, 56f, 36f, "ACT");
        if (stTrinket0 > 0 || stTrinket1 > 0) drawPanel(c, 6f, 230f, 56f, 32f, "TRK");
        if (stPocketId > 0 || stPocketKind == 2) {
            String label = stPocketKind == 2 ? "ACT" : (stPocketKind == 1 ? "CARD" : "PILL");
            drawPanel(c, 418f, 230f, 56f, 32f, label);
        }
    }

    private void drawBack(Canvas c) {
        float x = gamePx(4f), y = gamePy(6f), w = gamePw(56f), h = gamePh(32f);
        c.drawRoundRect(x, y, x + w, y + h, h * 0.28f, h * 0.28f, panelFill);
        c.drawRoundRect(x, y, x + w, y + h, h * 0.28f, h * 0.28f, panelStroke);
        panelText.setTextSize(h * 0.46f);
        Paint.FontMetrics fm = panelText.getFontMetrics();
        c.drawText("< BACK", x + w * 0.5f, y + h * 0.5f - (fm.ascent + fm.descent) * 0.5f, panelText);
    }

    private void drawBar(Canvas c) {
        if (barCount == 0) return;
        for (int i = 0; i < barCount; i++) {
            Slot s = barSlots[i];
            c.drawRoundRect(s.x, s.y, s.x + s.w, s.y + s.h, s.h * 0.22f, s.h * 0.22f, barFill);
            c.drawRoundRect(s.x, s.y, s.x + s.w, s.y + s.h, s.h * 0.22f, s.h * 0.22f, barStroke);
            String top, bottom;
            switch (s.kind) {
                case SLOT_ACTIVE:
                    top = "ITEM";
                    bottom = "#" + s.id + (s.max > 0 ? "  " + s.charge + "/" + s.max : "  " + s.charge);
                    break;
                case SLOT_SWAP_A:
                    top = "ITEM2";
                    bottom = "#" + s.id;
                    break;
                case SLOT_POCKET:
                case SLOT_SWAP_P:
                    top = s.pkind == 2 ? "ACT" : (s.pkind == 1 ? "CARD" : "PILL");
                    if (s.kind == SLOT_SWAP_P) top = "2 " + top;
                    bottom = "#" + s.id;
                    break;
                case SLOT_TRINKET:
                    top = "TRK";
                    bottom = "#" + s.id;
                    break;
                case SLOT_TRINKET2:
                    top = "TRK2";
                    bottom = "#" + s.id;
                    break;
                case SLOT_BOMB:
                    top = s.golden ? "GOLD" : "BOMB";
                    bottom = "x" + Math.min(99, s.count);
                    break;
                default:
                    top = ""; bottom = "";
            }
            barText.setTextSize(s.h * 0.22f);
            Paint.FontMetrics fm = barText.getFontMetrics();
            float baseline = s.y + s.h * 0.30f - (fm.ascent + fm.descent) * 0.5f;
            c.drawText(top, s.x + s.w * 0.5f, baseline, barText);
            barText.setTextSize(s.h * 0.28f);
            fm = barText.getFontMetrics();
            baseline = s.y + s.h * 0.62f - (fm.ascent + fm.descent) * 0.5f;
            c.drawText(bottom, s.x + s.w * 0.5f, baseline, barText);
            if (s.kind == SLOT_ACTIVE && s.max > 0) {
                float frac = Math.max(0f, Math.min(1f, (float) s.charge / (float) s.max));
                float bx0 = s.x + s.w * 0.12f, bx1 = s.x + s.w * 0.88f;
                float by0 = s.y + s.h * 0.84f, by1 = s.y + s.h * 0.93f;
                c.drawRect(bx0, by0, bx1, by1, panelStroke);
                if (frac > 0f) c.drawRect(bx0, by0, bx0 + (bx1 - bx0) * frac, by1, panelText);
            }
        }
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
        handler.removeCallbacks(holdRun);
        handler.removeCallbacks(queueStep);
        keyQueue.clear();
        queueRunning = false;
        super.onDetachedFromWindow();
    }

    private void paintedCircle(Canvas c, float x, float y, float r, boolean pressed,
                               String label, float textSize) {
        c.drawCircle(x, y, r, pressed ? fill : ring);
        text.setTextSize(textSize * 0.9f);
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(label, x, y - (fm.ascent + fm.descent) / 2f, text);
    }
}

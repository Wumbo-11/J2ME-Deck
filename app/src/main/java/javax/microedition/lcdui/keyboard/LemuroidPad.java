/*
 * Copyright 2026 J2ME-Deck Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package javax.microedition.lcdui.keyboard;

import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseIntArray;
import android.widget.Toast;

import androidx.preference.PreferenceManager;

import javax.microedition.lcdui.graphics.CanvasWrapper;
import javax.microedition.shell.MicroActivity;
import javax.microedition.util.ContextHolder;

import ru.playsoftware.j2meloader.util.Constants;

/**
 * J2ME-Deck multi-mode virtual controller:
 * <ul>
 *   <li>Mode 0 (Console Deck): Rounded D-Pad + A/B + Select/Start + V2 utility pill bar.</li>
 *   <li>Mode 1 (Center Pad): Single center D-Pad with center Fire button (hold 1s for secondary/*) + left/right Select/Start.</li>
 *   <li>Mode 2 (Pure Fullscreen): Zero buttons for native touchscreen J2ME games; edge swipe switches modes or opens menu.</li>
 * </ul>
 */
final class LemuroidPad {
	private static final String PREF_PAD_PREFIX = "deck_pad_";

	static final int MODE_CONSOLE_DECK = 0;
	static final int MODE_CENTER_PAD = 1;
	static final int MODE_PURE_FULLSCREEN = 2;

	private static final int BTN_NONE = -1;
	private static final int BTN_DPAD = 100;
	private static final int BTN_A = 101;
	private static final int BTN_B = 102;
	private static final int BTN_SELECT = 103;
	private static final int BTN_START = 104;
	private static final int BTN_PILL_BASE = 105; // 105..109 (Menu, Shot, #, Theme, Wide)
	private static final int BTN_HANDLE = 120;
	private static final int BTN_CENTER_ACT = 121;
	private static final int BTN_EDGE_SWIPE = 122;
	private static final int BTN_NUM_BASE = 200; // 200..211

	private static final int DRAG_NONE = 0;
	private static final int DRAG_HANDLE = 1;
	private static final int DRAG_DPAD = 2;
	private static final int DRAG_AB = 3;
	private static final int DRAG_SS = 4;

	private static final long CENTER_HOLD_MS = 950L;

	private static final int[] NUMPAD_KEY_INDICES = {
			VirtualKeyboard.KEY_NUM1, VirtualKeyboard.KEY_NUM2, VirtualKeyboard.KEY_NUM3,
			VirtualKeyboard.KEY_NUM4, VirtualKeyboard.KEY_NUM5, VirtualKeyboard.KEY_NUM6,
			VirtualKeyboard.KEY_NUM7, VirtualKeyboard.KEY_NUM8, VirtualKeyboard.KEY_NUM9,
			VirtualKeyboard.KEY_STAR, VirtualKeyboard.KEY_NUM0, VirtualKeyboard.KEY_POUND
	};
	private static final String[] NUMPAD_LABELS = {
			"1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#"
	};

	private final VirtualKeyboard vk;
	private final Handler holdHandler = new Handler(Looper.getMainLooper());

	private int padMode = MODE_CONSOLE_DECK;
	private boolean topBarHidden = false;
	private float screenW;
	private float screenH;
	private float deckH;
	private boolean portrait;
	private final RectF deckRect = new RectF();
	private final RectF handleRect = new RectF();
	private float dpadCx, dpadCy, dpadRadius;
	private float centerBtnRadius;
	private float btnACx, btnACy, btnBCx, btnBCy, actionRadius;
	private final RectF selectRect = new RectF();
	private final RectF startRect = new RectF();
	private final RectF[] pillRects = new RectF[5]; // Menu, Shot, #, Theme, Wide
	private final RectF editDoneRect = new RectF();
	private final RectF editResetRect = new RectF();
	private final RectF numpadPopupRect = new RectF();
	private final RectF[] numCellRects = new RectF[12];

	// Saved position offsets
	private boolean prefsLoaded = false;
	private float portControlsBiasY = -0.05f;
	private float portDpadDx = 0f, portDpadDy = 0f;
	private float portAbDx = 0f, portAbDy = 0f;
	private float portSsDx = 0f, portSsDy = 0f;
	private float landDpadDx = 0f, landDpadDy = 0f;
	private float landAbDx = 0f, landAbDy = 0f;
	private float landSsDx = 0f, landSsDy = 0f;

	// Active touch & gesture state
	private final SparseIntArray pointerToBtn = new SparseIntArray(8);
	private int dpadMask = 0;
	private int dpadPointer = -1;
	private boolean aPressed, bPressed, selectPressed, startPressed;
	private boolean centerPressed, centerSecondaryTriggered;
	private int activePill = -1;
	private int activeNumIndex = -1;
	private boolean numpadOpen = false;
	private boolean editMode = false;
	private int dragTarget = DRAG_NONE;
	private int dragPointer = -1;
	private float dragStartX, dragStartY, dragLastX, dragLastY;
	private boolean handleSwiped = false;
	private float edgeStartX, edgeStartY;
	private boolean edgeTriggered = false;
	private Boolean darkOverride = null;

	private final Runnable centerHoldRunnable;

	// Pre-allocated drawing objects
	private final Paint deckPaint = new Paint();
	private final Paint borderPaint = new Paint();
	private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint dpadFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint dpadStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint dpadHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint btnPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint btnStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint editDashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint smallTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path dpadPath = new Path();

	LemuroidPad(VirtualKeyboard vk) {
		this.vk = vk;
		this.centerHoldRunnable = () -> {
			if (centerPressed && !centerSecondaryTriggered) {
				centerSecondaryTriggered = true;
				this.vk.vibrateKey();
				this.vk.dispatchKeyUp(VirtualKeyboard.KEY_FIRE);
				this.vk.dispatchKeyDown(VirtualKeyboard.KEY_STAR);
				this.vk.invalidateOverlay();
			}
		};
		for (int i = 0; i < pillRects.length; i++) pillRects[i] = new RectF();
		for (int i = 0; i < numCellRects.length; i++) numCellRects[i] = new RectF();

		deckPaint.setStyle(Paint.Style.FILL);
		borderPaint.setStyle(Paint.Style.STROKE);
		borderPaint.setStrokeWidth(2f);
		handlePaint.setStyle(Paint.Style.FILL);
		dpadFillPaint.setStyle(Paint.Style.FILL);
		dpadStrokePaint.setStyle(Paint.Style.STROKE);
		dpadHighlightPaint.setStyle(Paint.Style.FILL);
		btnPaint.setStyle(Paint.Style.FILL);
		btnStrokePaint.setStyle(Paint.Style.STROKE);
		editDashPaint.setStyle(Paint.Style.STROKE);
		editDashPaint.setStrokeWidth(3f);

		textPaint.setTextAlign(Paint.Align.CENTER);
		textPaint.setFakeBoldText(true);
		smallTextPaint.setTextAlign(Paint.Align.CENTER);
		smallTextPaint.setFakeBoldText(true);
		arrowPaint.setTextAlign(Paint.Align.CENTER);
	}

	boolean isPureFullscreen() {
		return padMode == MODE_PURE_FULLSCREEN;
	}

	void setPureFullscreenMode() {
		if (padMode != MODE_PURE_FULLSCREEN) {
			padMode = MODE_PURE_FULLSCREEN;
			resetAllInputs();
		}
	}

	void cycleMode() {
		padMode = (padMode + 1) % 3;
		numpadOpen = false;
		editMode = false;
		resetAllInputs();
		MicroActivity act = ContextHolder.getActivity();
		if (act != null) {
			String name = switch (padMode) {
				case MODE_CONSOLE_DECK -> "Mode 1: Console Deck";
				case MODE_CENTER_PAD -> "Mode 2: Center Pad";
				default -> "Mode 3: Pure Fullscreen (Swipe top/bottom edge)";
			};
			act.runOnUiThread(() -> {
				Toast.makeText(act, name, Toast.LENGTH_SHORT).show();
				act.onDeckModeChanged();
			});
		}
		vk.invalidateOverlay();
	}

	boolean isEditMode() {
		return editMode;
	}

	boolean isTopBarHidden() {
		return topBarHidden;
	}

	void toggleTopBar() {
		topBarHidden = !topBarHidden;
		recomputeGeometry();
		vk.invalidateOverlay();
	}

	void openNumpadFromMenu() {
		if (padMode == MODE_PURE_FULLSCREEN) {
			padMode = MODE_CONSOLE_DECK;
			MicroActivity act = ContextHolder.getActivity();
			if (act != null) act.runOnUiThread(act::onDeckModeChanged);
		}
		numpadOpen = true;
		recomputeGeometry();
		vk.invalidateOverlay();
	}

	void setEditMode(boolean edit) {
		this.editMode = edit;
		if (edit) {
			if (padMode == MODE_PURE_FULLSCREEN) padMode = MODE_CONSOLE_DECK;
			numpadOpen = false;
			resetAllInputs();
		} else {
			saveOffsets();
		}
	}

	private void loadOffsetsIfNeeded() {
		if (prefsLoaded) return;
		MicroActivity act = ContextHolder.getActivity();
		if (act == null) return;
		prefsLoaded = true;
		SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(act.getApplicationContext());
		portControlsBiasY = sp.getFloat(PREF_PAD_PREFIX + "bias_y", -0.05f);
		portDpadDx = sp.getFloat(PREF_PAD_PREFIX + "p_dp_x", 0f);
		portDpadDy = sp.getFloat(PREF_PAD_PREFIX + "p_dp_y", 0f);
		portAbDx = sp.getFloat(PREF_PAD_PREFIX + "p_ab_x", 0f);
		portAbDy = sp.getFloat(PREF_PAD_PREFIX + "p_ab_y", 0f);
		portSsDx = sp.getFloat(PREF_PAD_PREFIX + "p_ss_x", 0f);
		portSsDy = sp.getFloat(PREF_PAD_PREFIX + "p_ss_y", 0f);
		landDpadDx = sp.getFloat(PREF_PAD_PREFIX + "l_dp_x", 0f);
		landDpadDy = sp.getFloat(PREF_PAD_PREFIX + "l_dp_y", 0f);
		landAbDx = sp.getFloat(PREF_PAD_PREFIX + "l_ab_x", 0f);
		landAbDy = sp.getFloat(PREF_PAD_PREFIX + "l_ab_y", 0f);
		landSsDx = sp.getFloat(PREF_PAD_PREFIX + "l_ss_x", 0f);
		landSsDy = sp.getFloat(PREF_PAD_PREFIX + "l_ss_y", 0f);
	}

	private void saveOffsets() {
		MicroActivity act = ContextHolder.getActivity();
		if (act == null) return;
		SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(act.getApplicationContext());
		sp.edit()
				.putFloat(PREF_PAD_PREFIX + "bias_y", portControlsBiasY)
				.putFloat(PREF_PAD_PREFIX + "p_dp_x", portDpadDx)
				.putFloat(PREF_PAD_PREFIX + "p_dp_y", portDpadDy)
				.putFloat(PREF_PAD_PREFIX + "p_ab_x", portAbDx)
				.putFloat(PREF_PAD_PREFIX + "p_ab_y", portAbDy)
				.putFloat(PREF_PAD_PREFIX + "p_ss_x", portSsDx)
				.putFloat(PREF_PAD_PREFIX + "p_ss_y", portSsDy)
				.putFloat(PREF_PAD_PREFIX + "l_dp_x", landDpadDx)
				.putFloat(PREF_PAD_PREFIX + "l_dp_y", landDpadDy)
				.putFloat(PREF_PAD_PREFIX + "l_ab_x", landAbDx)
				.putFloat(PREF_PAD_PREFIX + "l_ab_y", landAbDy)
				.putFloat(PREF_PAD_PREFIX + "l_ss_x", landSsDx)
				.putFloat(PREF_PAD_PREFIX + "l_ss_y", landSsDy)
				.apply();
	}

	private boolean isDarkTheme() {
		if (darkOverride != null) return darkOverride;
		MicroActivity act = ContextHolder.getActivity();
		if (act == null) return true;
		int night = act.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
		return night != Configuration.UI_MODE_NIGHT_NO;
	}

	void resize(float w, float h, float deckHeight) {
		this.screenW = w;
		this.screenH = h;
		this.deckH = deckHeight;
		this.portrait = w <= h;
		loadOffsetsIfNeeded();
		recomputeGeometry();
	}

	private void recomputeGeometry() {
		float w = screenW;
		float h = screenH;
		if (w <= 0 || h <= 0 || padMode == MODE_PURE_FULLSCREEN) return;

		if (portrait) {
			float top = h - deckH;
			deckRect.set(0, top, w, h);

			float handleW = Math.min(w * 0.24f, 170f);
			float handleH = Math.max(28f, deckH * 0.065f);
			handleRect.set((w - handleW) * 0.5f, top + 2f, (w + handleW) * 0.5f, top + 2f + handleH);

			// Restored V2 5-pill bar: [☰] [📷] [#] [☀/🌙] [⛶]
			float pillW = Math.min(w * 0.145f, 118f);
			float pillH = Math.min(deckH * 0.105f, 48f);
			float pillGap = Math.min(w * 0.024f, 18f);
			float rowW = pillW * 5 + pillGap * 4;
			float rowStartX = (w - rowW) * 0.5f;
			float rowY = handleRect.bottom + 4f;
			for (int i = 0; i < 5; i++) {
				if (topBarHidden) {
					pillRects[i].setEmpty();
				} else {
					float l = rowStartX + i * (pillW + pillGap);
					pillRects[i].set(l, rowY, l + pillW, rowY + pillH);
				}
			}

			// Top-reachable SOFT L & BACK buttons right below the pill bar
			float ssW = Math.min(w * 0.185f, 152f);
			float ssH = Math.min(deckH * 0.105f, 46f);
			float ssY = (topBarHidden ? handleRect.bottom + 6f : rowY + pillH + 6f) + portSsDy * (deckH * 0.4f);
			selectRect.set(18f + portSsDx * w, ssY, 18f + ssW + portSsDx * w, ssY + ssH);
			startRect.set(w - ssW - 18f + portSsDx * w, ssY, w - 18f + portSsDx * w, ssY + ssH);

			float controlsTop = ssY + ssH + 6f;
			float controlsH = h - controlsTop;
			float shiftY = portControlsBiasY * controlsH;

			if (padMode == MODE_CENTER_PAD) {
				dpadRadius = Math.min(w * 0.23f, controlsH * 0.44f);
				dpadCx = w * 0.5f + portDpadDx * w;
				dpadCy = controlsTop + controlsH * 0.50f + shiftY + portDpadDy * controlsH;
				centerBtnRadius = dpadRadius * 0.30f;
			} else {
				dpadRadius = Math.min(w * 0.19f, controlsH * 0.40f);
				dpadCx = w * 0.24f + portDpadDx * w;
				dpadCy = controlsTop + controlsH * 0.48f + shiftY + portDpadDy * controlsH;

				actionRadius = Math.min(w * 0.10f, controlsH * 0.21f);
				btnBCx = w * 0.66f + portAbDx * w;
				btnBCy = controlsTop + controlsH * 0.56f + shiftY + portAbDy * controlsH;
				btnACx = w * 0.85f + portAbDx * w;
				btnACy = controlsTop + controlsH * 0.38f + shiftY + portAbDy * controlsH;
			}

			float popW = Math.min(w * 0.72f, 640f);
			float popH = Math.min(deckH * 0.70f, 540f);
			layoutNumpadPopup((w - popW) * 0.5f, controlsTop + 4f, popW, popH);
		} else {
			deckRect.setEmpty();
			handleRect.setEmpty();
			float minDim = Math.min(w, h);
			if (padMode == MODE_CENTER_PAD) {
				dpadRadius = minDim * 0.24f;
				dpadCx = w * 0.5f + landDpadDx * w;
				dpadCy = h - dpadRadius - 24f + landDpadDy * h;
				centerBtnRadius = dpadRadius * 0.30f;
				float ssW = Math.min(w * 0.10f, 132f);
				float ssH = Math.min(h * 0.085f, 44f);
				selectRect.set(20f + landSsDx * w, h - ssH - 20f + landSsDy * h,
						20f + ssW + landSsDx * w, h - 20f + landSsDy * h);
				startRect.set(w - ssW - 20f + landSsDx * w, h - ssH - 20f + landSsDy * h,
						w - 20f + landSsDx * w, h - 20f + landSsDy * h);
			} else {
				dpadRadius = minDim * 0.21f;
				dpadCx = Math.max(dpadRadius + 24f, w * 0.12f) + landDpadDx * w;
				dpadCy = h * 0.50f + landDpadDy * h;

				actionRadius = minDim * 0.105f;
				btnACx = w - Math.max(actionRadius + 24f, w * 0.085f) + landAbDx * w;
				btnACy = h * 0.43f + landAbDy * h;
				btnBCx = btnACx - actionRadius * 2.05f;
				btnBCy = h * 0.60f + landAbDy * h;

				float ssW = Math.min(w * 0.10f, 132f);
				float ssH = Math.min(h * 0.085f, 44f);
				float ssY = h - ssH - 18f + landSsDy * h;
				selectRect.set(dpadCx - ssW * 0.5f + landSsDx * w, ssY, dpadCx + ssW * 0.5f + landSsDx * w, ssY + ssH);
				startRect.set((btnACx + btnBCx) * 0.5f - ssW * 0.5f + landSsDx * w, ssY,
						(btnACx + btnBCx) * 0.5f + ssW * 0.5f + landSsDx * w, ssY + ssH);
			}

			float pillW = Math.min(w * 0.055f, 82f);
			float pillH = Math.min(h * 0.085f, 44f);
			float pillGap = 10f;
			float rowStartX = w - (pillW * 5 + pillGap * 4) - 16f;
			float rowY = 14f;
			for (int i = 0; i < 5; i++) {
				if (topBarHidden) {
					pillRects[i].setEmpty();
				} else {
					float l = rowStartX + i * (pillW + pillGap);
					pillRects[i].set(l, rowY, l + pillW, rowY + pillH);
				}
			}

			float popW = Math.min(w * 0.36f, 420f);
			float popH = Math.min(h * 0.64f, 420f);
			layoutNumpadPopup((w - popW) * 0.5f, (h - popH) * 0.5f, popW, popH);
		}

		float ebW = Math.min(w * 0.22f, 150f);
		float ebH = 48f;
		float ebY = portrait ? (deckRect.top - ebH - 12f) : 16f;
		editResetRect.set(w * 0.5f - ebW - 10f, ebY, w * 0.5f - 10f, ebY + ebH);
		editDoneRect.set(w * 0.5f + 10f, ebY, w * 0.5f + ebW + 10f, ebY + ebH);

		buildDpadPath();
		CornerPathEffect cornerEffect = new CornerPathEffect(Math.max(12f, dpadRadius * 0.14f));
		dpadFillPaint.setPathEffect(cornerEffect);
		dpadStrokePaint.setPathEffect(cornerEffect);

		textPaint.setTextSize(actionRadius * 0.78f);
		smallTextPaint.setTextSize(Math.max(20f, selectRect.height() * 0.42f));
		arrowPaint.setTextSize(Math.max(18f, dpadRadius * 0.22f));
		dpadStrokePaint.setStrokeWidth(Math.max(2f, dpadRadius * 0.025f));
		btnStrokePaint.setStrokeWidth(Math.max(2f, actionRadius * 0.05f));
	}

	private void layoutNumpadPopup(float left, float top, float width, float height) {
		numpadPopupRect.set(left, top, left + width, top + height);
		float pad = 10f;
		float cellW = (width - pad * 4) / 3f;
		float cellH = (height - pad * 5) / 4f;
		for (int i = 0; i < 12; i++) {
			int row = i / 3;
			int col = i % 3;
			float l = left + pad + col * (cellW + pad);
			float t = top + pad + row * (cellH + pad);
			numCellRects[i].set(l, t, l + cellW, t + cellH);
		}
	}

	private void buildDpadPath() {
		float arm = dpadRadius * 0.36f;
		float r = dpadRadius;
		dpadPath.reset();
		dpadPath.moveTo(dpadCx - arm, dpadCy - r);
		dpadPath.lineTo(dpadCx + arm, dpadCy - r);
		dpadPath.lineTo(dpadCx + arm, dpadCy - arm);
		dpadPath.lineTo(dpadCx + r, dpadCy - arm);
		dpadPath.lineTo(dpadCx + r, dpadCy + arm);
		dpadPath.lineTo(dpadCx + arm, dpadCy + arm);
		dpadPath.lineTo(dpadCx + arm, dpadCy + r);
		dpadPath.lineTo(dpadCx - arm, dpadCy + r);
		dpadPath.lineTo(dpadCx - arm, dpadCy + arm);
		dpadPath.lineTo(dpadCx - r, dpadCy + arm);
		dpadPath.lineTo(dpadCx - r, dpadCy - arm);
		dpadPath.lineTo(dpadCx - arm, dpadCy - arm);
		dpadPath.close();
	}

	void paint(CanvasWrapper g, int userAlpha) {
		if (padMode == MODE_PURE_FULLSCREEN) return; // Zero buttons!
		Canvas canvas = g.getCanvas();
		if (canvas == null) return;

		boolean dark = isDarkTheme();
		int alpha = portrait ? 255 : Math.max(115, userAlpha);

		int deckBg = dark ? 0xFF141418 : 0xFFECEEF4;
		int borderRgb = dark ? 0x2B2B36 : 0xD0D5E2;
		int padRgb = dark ? 0x24242E : 0xFFFFFF;
		int padStrokeRgb = dark ? 0x454556 : 0xC8CEE0;
		int textRgb = dark ? 0xF2F3F8 : 0x1A1C24;
		int mutedTextRgb = dark ? 0xD2D5E2 : 0x2C3040;
		int accentRgb = 0x5C8AFF;

		if (portrait) {
			deckPaint.setColor(deckBg);
			borderPaint.setColor(0xFF000000 | borderRgb);
			canvas.drawRect(deckRect, deckPaint);
			canvas.drawLine(0, deckRect.top, screenW, deckRect.top, borderPaint);

			handlePaint.setColor((dragTarget == DRAG_HANDLE) ? (0xFF000000 | accentRgb) : (0xFF000000 | (dark ? 0x4A4C5E : 0xB4B9C8)));
			float lineW = Math.min(screenW * 0.11f, 76f);
			float cx = handleRect.centerX();
			float cy = handleRect.centerY();
			canvas.drawRoundRect(cx - lineW * 0.5f, cy - 5f, cx + lineW * 0.5f, cy - 1f, 2f, 2f, handlePaint);
			canvas.drawRoundRect(cx - lineW * 0.5f, cy + 2f, cx + lineW * 0.5f, cy + 6f, 2f, 2f, handlePaint);
		}

		// Rounded D-Pad
		dpadFillPaint.setColor((alpha << 24) | padRgb);
		dpadStrokePaint.setColor((alpha << 24) | padStrokeRgb);
		canvas.drawPath(dpadPath, dpadFillPaint);
		canvas.drawPath(dpadPath, dpadStrokePaint);
		drawDpadHighlightsAndArrows(canvas, alpha, accentRgb, mutedTextRgb);

		if (padMode == MODE_CENTER_PAD) {
			int centerActiveColor = centerSecondaryTriggered ? 0xFFFF9800 : 0xFF4CAF50;
			String centerLabel = centerSecondaryTriggered ? "★" : "●";
			drawCircleButton(canvas, dpadCx, dpadCy, centerBtnRadius, centerLabel,
					centerPressed, alpha, dark ? 0x323442 : 0xE6E9F2, padStrokeRgb, centerActiveColor, textRgb);
		} else {
			drawCircleButton(canvas, btnBCx, btnBCy, actionRadius, "B", bPressed, alpha, padRgb, padStrokeRgb, 0xFFE55353, textRgb);
			drawCircleButton(canvas, btnACx, btnACy, actionRadius, "A", aPressed, alpha, padRgb, padStrokeRgb, 0xFF4CAF50, textRgb);
		}

		drawPill(canvas, selectRect, "SOFT L", selectPressed, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
		drawPill(canvas, startRect, "BACK", startPressed, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);

		if (!topBarHidden) {
			// V2 5-Pill Bar: [☰] [📷] [#] [☀/🌙] [⛶]
			MicroActivity act = ContextHolder.getActivity();
			boolean wide = act != null && act.isLemuroidWideMode();
			drawPill(canvas, pillRects[0], "☰", activePill == 0, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
			drawPill(canvas, pillRects[1], "📷", activePill == 1, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
			drawPill(canvas, pillRects[2], numpadOpen ? "✕" : "#", numpadOpen || activePill == 2, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
			drawPill(canvas, pillRects[3], dark ? "☀" : "🌙", activePill == 3, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
			drawPill(canvas, pillRects[4], wide ? "◰" : "⛶", wide || activePill == 4, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
		}

		if (editMode) {
			editDashPaint.setColor(0xCC5C8AFF);
			canvas.drawCircle(dpadCx, dpadCy, dpadRadius * 1.06f, editDashPaint);
			if (padMode == MODE_CONSOLE_DECK) {
				canvas.drawCircle((btnACx + btnBCx) * 0.5f, (btnACy + btnBCy) * 0.5f, actionRadius * 2.2f, editDashPaint);
			}
			drawPill(canvas, editResetRect, "↺ Reset", false, 245, padRgb, padStrokeRgb, accentRgb, textRgb);
			drawPill(canvas, editDoneRect, "✓ Done", true, 245, padRgb, padStrokeRgb, accentRgb, textRgb);
		} else if (numpadOpen) {
			drawNumpadPopup(canvas, alpha, dark, padRgb, padStrokeRgb, accentRgb, textRgb);
		}
	}

	private void drawDpadHighlightsAndArrows(Canvas canvas, int alpha, int accentRgb, int arrowRgb) {
		float arm = dpadRadius * 0.36f;
		float r = dpadRadius;
		float pad = Math.max(4f, dpadRadius * 0.045f);
		float corner = Math.max(8f, dpadRadius * 0.10f);
		dpadHighlightPaint.setColor((alpha << 24) | accentRgb);

		if ((dpadMask & 1) != 0) {
			canvas.drawRoundRect(dpadCx - arm + pad, dpadCy - r + pad, dpadCx + arm - pad, dpadCy - arm, corner, corner, dpadHighlightPaint);
		}
		if ((dpadMask & 2) != 0) {
			canvas.drawRoundRect(dpadCx + arm, dpadCy - arm + pad, dpadCx + r - pad, dpadCy + arm - pad, corner, corner, dpadHighlightPaint);
		}
		if ((dpadMask & 4) != 0) {
			canvas.drawRoundRect(dpadCx - arm + pad, dpadCy + arm, dpadCx + arm - pad, dpadCy + r - pad, corner, corner, dpadHighlightPaint);
		}
		if ((dpadMask & 8) != 0) {
			canvas.drawRoundRect(dpadCx - r + pad, dpadCy - arm + pad, dpadCx - arm, dpadCy + arm - pad, corner, corner, dpadHighlightPaint);
		}

		float midOffset = (arm + r) * 0.5f;
		float vShift = -(arrowPaint.descent() + arrowPaint.ascent()) * 0.5f;
		arrowPaint.setColor((alpha << 24) | ((dpadMask & 1) != 0 ? 0xFFFFFF : arrowRgb));
		canvas.drawText("▲", dpadCx, dpadCy - midOffset + vShift, arrowPaint);
		arrowPaint.setColor((alpha << 24) | ((dpadMask & 4) != 0 ? 0xFFFFFF : arrowRgb));
		canvas.drawText("▼", dpadCx, dpadCy + midOffset + vShift, arrowPaint);
		arrowPaint.setColor((alpha << 24) | ((dpadMask & 8) != 0 ? 0xFFFFFF : arrowRgb));
		canvas.drawText("◀", dpadCx - midOffset, dpadCy + vShift, arrowPaint);
		arrowPaint.setColor((alpha << 24) | ((dpadMask & 2) != 0 ? 0xFFFFFF : arrowRgb));
		canvas.drawText("▶", dpadCx + midOffset, dpadCy + vShift, arrowPaint);
	}

	private void drawCircleButton(Canvas canvas, float cx, float cy, float r, String label,
								  boolean pressed, int alpha, int baseRgb, int strokeRgb,
								  int activeArgb, int textRgb) {
		int fill = pressed ? ((alpha << 24) | (activeArgb & 0x00FFFFFF)) : ((alpha << 24) | baseRgb);
		btnPaint.setColor(fill);
		btnStrokePaint.setColor((alpha << 24) | strokeRgb);
		canvas.drawCircle(cx, cy, r, btnPaint);
		canvas.drawCircle(cx, cy, r, btnStrokePaint);

		textPaint.setColor((alpha << 24) | (pressed ? 0xFFFFFF : textRgb));
		float baseline = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f;
		canvas.drawText(label, cx, baseline, textPaint);
	}

	private void drawPill(Canvas canvas, RectF rect, String label, boolean pressed, int alpha,
						  int baseRgb, int strokeRgb, int accentRgb, int textRgb) {
		int fill = pressed ? ((alpha << 24) | accentRgb) : ((alpha << 24) | baseRgb);
		btnPaint.setColor(fill);
		btnStrokePaint.setColor((alpha << 24) | strokeRgb);
		float radius = rect.height() * 0.5f;
		canvas.drawRoundRect(rect, radius, radius, btnPaint);
		canvas.drawRoundRect(rect, radius, radius, btnStrokePaint);

		smallTextPaint.setColor((alpha << 24) | (pressed ? 0xFFFFFF : textRgb));
		float baseline = rect.centerY() - (smallTextPaint.descent() + smallTextPaint.ascent()) * 0.5f;
		canvas.drawText(label, rect.centerX(), baseline, smallTextPaint);
	}

	private void drawNumpadPopup(Canvas canvas, int alpha, boolean dark, int baseRgb, int strokeRgb,
								 int accentRgb, int textRgb) {
		int popAlpha = Math.max(230, alpha);
		btnPaint.setColor((popAlpha << 24) | (dark ? 0x1B1B23 : 0xF5F6FA));
		btnStrokePaint.setColor((popAlpha << 24) | strokeRgb);
		canvas.drawRoundRect(numpadPopupRect, 20f, 20f, btnPaint);
		canvas.drawRoundRect(numpadPopupRect, 20f, 20f, btnStrokePaint);

		for (int i = 0; i < 12; i++) {
			RectF cell = numCellRects[i];
			boolean pressed = (i == activeNumIndex);
			btnPaint.setColor((popAlpha << 24) | (pressed ? accentRgb : baseRgb));
			canvas.drawRoundRect(cell, 14f, 14f, btnPaint);
			canvas.drawRoundRect(cell, 14f, 14f, btnStrokePaint);
			smallTextPaint.setColor((popAlpha << 24) | (pressed ? 0xFFFFFF : textRgb));
			float baseline = cell.centerY() - (smallTextPaint.descent() + smallTextPaint.ascent()) * 0.5f;
			canvas.drawText(NUMPAD_LABELS[i], cell.centerX(), baseline, smallTextPaint);
		}
	}

	boolean pointerPressed(int pointer, float x, float y) {
		// In Pure Fullscreen: only top/bottom 44px edge strips listen for swipe gestures
		if (padMode == MODE_PURE_FULLSCREEN) {
			if (y < 48f || y > screenH - 48f) {
				edgeStartX = x;
				edgeStartY = y;
				edgeTriggered = false;
				pointerToBtn.put(pointer, BTN_EDGE_SWIPE);
				return true;
			}
			return false;
		}

		if (editMode) {
			if (editDoneRect.contains(x, y)) {
				vk.vibrateKey();
				setEditMode(false);
				vk.invalidateOverlay();
				return true;
			}
			if (editResetRect.contains(x, y)) {
				vk.vibrateKey();
				resetOffsets();
				recomputeGeometry();
				vk.invalidateOverlay();
				return true;
			}
			dragPointer = pointer;
			dragLastX = x;
			dragLastY = y;
			if (hitDpad(x, y)) {
				dragTarget = DRAG_DPAD;
				return true;
			}
			if (padMode == MODE_CONSOLE_DECK && hitCircle(x, y, (btnACx + btnBCx) * 0.5f, (btnACy + btnBCy) * 0.5f, actionRadius * 2.3f)) {
				dragTarget = DRAG_AB;
				return true;
			}
			if (selectRect.contains(x, y) || startRect.contains(x, y)) {
				dragTarget = DRAG_SS;
				return true;
			}
			dragTarget = DRAG_NONE;
			return true;
		}

		// 2-line handle: drag up/down to shift deck, swipe left/right to cycle pad mode!
		if (portrait && !handleRect.isEmpty() && Math.abs(x - handleRect.centerX()) <= handleRect.width() * 0.75f
				&& y >= handleRect.top - 10f && y <= handleRect.bottom + 10f) {
			vk.vibrateKey();
			dragTarget = DRAG_HANDLE;
			dragPointer = pointer;
			dragStartX = x;
			dragStartY = y;
			dragLastX = x;
			dragLastY = y;
			handleSwiped = false;
			pointerToBtn.put(pointer, BTN_HANDLE);
			vk.invalidateOverlay();
			return true;
		}

		if (!topBarHidden) {
			for (int i = 0; i < pillRects.length; i++) {
				if (pillRects[i].contains(x, y)) {
					vk.vibrateKey();
					activePill = i;
					pointerToBtn.put(pointer, BTN_PILL_BASE + i);
					if (i == 2) numpadOpen = !numpadOpen;
					vk.invalidateOverlay();
					return true;
				}
			}
		}

		if (numpadOpen) {
			if (numpadPopupRect.contains(x, y)) {
				for (int i = 0; i < 12; i++) {
					if (numCellRects[i].contains(x, y)) {
						vk.vibrateKey();
						activeNumIndex = i;
						pointerToBtn.put(pointer, BTN_NUM_BASE + i);
						vk.dispatchKeyDown(NUMPAD_KEY_INDICES[i]);
						vk.invalidateOverlay();
						return true;
					}
				}
				return true;
			} else {
				numpadOpen = false;
				vk.invalidateOverlay();
				return true;
			}
		}

		if (padMode == MODE_CENTER_PAD && hitCircle(x, y, dpadCx, dpadCy, centerBtnRadius * 1.15f)) {
			vk.vibrateKey();
			centerPressed = true;
			centerSecondaryTriggered = false;
			pointerToBtn.put(pointer, BTN_CENTER_ACT);
			vk.dispatchKeyDown(VirtualKeyboard.KEY_FIRE);
			holdHandler.removeCallbacks(centerHoldRunnable);
			holdHandler.postDelayed(centerHoldRunnable, CENTER_HOLD_MS);
			vk.invalidateOverlay();
			return true;
		}

		if (hitDpad(x, y)) {
			dpadPointer = pointer;
			pointerToBtn.put(pointer, BTN_DPAD);
			updateDpadDirection(x, y, true);
			return true;
		}

		if (padMode == MODE_CONSOLE_DECK) {
			if (hitCircle(x, y, btnACx, btnACy, actionRadius * 1.18f)) {
				vk.vibrateKey();
				aPressed = true;
				pointerToBtn.put(pointer, BTN_A);
				vk.dispatchKeyDown(VirtualKeyboard.KEY_FIRE);
				vk.invalidateOverlay();
				return true;
			}
			if (hitCircle(x, y, btnBCx, btnBCy, actionRadius * 1.18f)) {
				vk.vibrateKey();
				bPressed = true;
				pointerToBtn.put(pointer, BTN_B);
				vk.dispatchKeyDown(VirtualKeyboard.KEY_SOFT_RIGHT);
				vk.invalidateOverlay();
				return true;
			}
		}

		if (selectRect.contains(x, y)) {
			vk.vibrateKey();
			selectPressed = true;
			pointerToBtn.put(pointer, BTN_SELECT);
			vk.dispatchKeyDown(VirtualKeyboard.KEY_SOFT_LEFT);
			vk.invalidateOverlay();
			return true;
		}

		if (startRect.contains(x, y)) {
			vk.vibrateKey();
			startPressed = true;
			pointerToBtn.put(pointer, BTN_START);
			vk.dispatchKeyDown(VirtualKeyboard.KEY_SOFT_RIGHT);
			vk.invalidateOverlay();
			return true;
		}

		return portrait && deckRect.contains(x, y);
	}

	boolean pointerDragged(int pointer, float x, float y) {
		int btn = pointerToBtn.get(pointer, BTN_NONE);
		if (btn == BTN_EDGE_SWIPE) {
			if (!edgeTriggered) {
				float dx = x - edgeStartX;
				float dy = y - edgeStartY;
				if (edgeStartY < 48f && dy > 64f) {
					edgeTriggered = true;
					MicroActivity act = ContextHolder.getActivity();
					if (act != null) act.runOnUiThread(act::openOptionsMenu);
				} else if ((edgeStartY > screenH - 48f && dy < -64f) || Math.abs(dx) > 90f) {
					edgeTriggered = true;
					cycleMode();
				}
			}
			return true;
		}

		if (dragTarget == DRAG_HANDLE && pointer == dragPointer) {
			if (!handleSwiped && Math.abs(x - dragStartX) > 85f && Math.abs(x - dragStartX) > Math.abs(y - dragStartY) * 1.5f) {
				handleSwiped = true;
				dragTarget = DRAG_NONE;
				dragPointer = -1;
				pointerToBtn.delete(pointer);
				cycleMode();
				return true;
			}
			float dy = y - dragLastY;
			dragLastY = y;
			applyDrag(0f, dy);
			recomputeGeometry();
			vk.invalidateOverlay();
			return true;
		}

		if (editMode && pointer == dragPointer && dragTarget != DRAG_NONE) {
			float dx = x - dragLastX;
			float dy = y - dragLastY;
			dragLastX = x;
			dragLastY = y;
			applyDrag(dx, dy);
			recomputeGeometry();
			vk.invalidateOverlay();
			return true;
		}

		if (btn == BTN_DPAD || (pointer == dpadPointer && btn == BTN_DPAD)) {
			updateDpadDirection(x, y, false);
			return true;
		}
		return btn != BTN_NONE;
	}

	boolean pointerReleased(int pointer, float x, float y) {
		int btn = pointerToBtn.get(pointer, BTN_NONE);
		if (btn == BTN_EDGE_SWIPE) {
			pointerToBtn.delete(pointer);
			return true;
		}

		if ((editMode || dragTarget == DRAG_HANDLE) && pointer == dragPointer) {
			if (dragTarget == DRAG_HANDLE) {
				if (!handleSwiped && Math.abs(x - dragStartX) < 18f && Math.abs(y - dragStartY) < 18f) {
					toggleTopBar();
				} else {
					saveOffsets();
				}
			}
			dragTarget = DRAG_NONE;
			dragPointer = -1;
			pointerToBtn.delete(pointer);
			vk.invalidateOverlay();
			return true;
		}

		if (btn == BTN_NONE) return false;
		pointerToBtn.delete(pointer);

		if (btn == BTN_DPAD) {
			dpadPointer = -1;
			setDpadMask(0);
			vk.invalidateOverlay();
		} else if (btn == BTN_CENTER_ACT) {
			holdHandler.removeCallbacks(centerHoldRunnable);
			centerPressed = false;
			if (centerSecondaryTriggered) {
				vk.dispatchKeyUp(VirtualKeyboard.KEY_STAR);
			} else {
				vk.dispatchKeyUp(VirtualKeyboard.KEY_FIRE);
			}
			centerSecondaryTriggered = false;
			vk.invalidateOverlay();
		} else if (btn == BTN_A) {
			aPressed = false;
			vk.dispatchKeyUp(VirtualKeyboard.KEY_FIRE);
			vk.invalidateOverlay();
		} else if (btn == BTN_B) {
			bPressed = false;
			vk.dispatchKeyUp(VirtualKeyboard.KEY_SOFT_RIGHT);
			vk.invalidateOverlay();
		} else if (btn == BTN_SELECT) {
			selectPressed = false;
			vk.dispatchKeyUp(VirtualKeyboard.KEY_SOFT_LEFT);
			vk.invalidateOverlay();
		} else if (btn == BTN_START) {
			startPressed = false;
			vk.dispatchKeyUp(VirtualKeyboard.KEY_SOFT_RIGHT);
			vk.invalidateOverlay();
		} else if (btn >= BTN_PILL_BASE && btn < BTN_PILL_BASE + 5) {
			int idx = btn - BTN_PILL_BASE;
			activePill = -1;
			handlePillAction(idx);
			vk.invalidateOverlay();
		} else if (btn >= BTN_NUM_BASE && btn < BTN_NUM_BASE + 12) {
			int idx = btn - BTN_NUM_BASE;
			if (activeNumIndex == idx) activeNumIndex = -1;
			vk.dispatchKeyUp(NUMPAD_KEY_INDICES[idx]);
			vk.invalidateOverlay();
		}
		return true;
	}

	private void applyDrag(float dx, float dy) {
		float w = Math.max(1f, screenW);
		float h = Math.max(1f, screenH);
		if (dragTarget == DRAG_HANDLE) {
			float controlsH = Math.max(1f, deckH * 0.78f);
			portControlsBiasY = clamp(portControlsBiasY + dy / controlsH, -0.16f, 0.14f);
		} else if (portrait) {
			float controlsH = Math.max(1f, deckH * 0.78f);
			switch (dragTarget) {
				case DRAG_DPAD -> {
					portDpadDx = clamp(portDpadDx + dx / w, -0.18f, 0.35f);
					portDpadDy = clamp(portDpadDy + dy / controlsH, -0.25f, 0.30f);
				}
				case DRAG_AB -> {
					portAbDx = clamp(portAbDx + dx / w, -0.35f, 0.12f);
					portAbDy = clamp(portAbDy + dy / controlsH, -0.25f, 0.30f);
				}
				case DRAG_SS -> {
					portSsDx = clamp(portSsDx + dx / w, -0.25f, 0.25f);
					portSsDy = clamp(portSsDy + dy / controlsH, -0.45f, 0.12f);
				}
			}
		} else {
			switch (dragTarget) {
				case DRAG_DPAD -> {
					landDpadDx = clamp(landDpadDx + dx / w, -0.08f, 0.35f);
					landDpadDy = clamp(landDpadDy + dy / h, -0.32f, 0.32f);
				}
				case DRAG_AB -> {
					landAbDx = clamp(landAbDx + dx / w, -0.35f, 0.08f);
					landAbDy = clamp(landAbDy + dy / h, -0.32f, 0.32f);
				}
				case DRAG_SS -> {
					landSsDx = clamp(landSsDx + dx / w, -0.20f, 0.20f);
					landSsDy = clamp(landSsDy + dy / h, -0.45f, 0.08f);
				}
			}
		}
	}

	private void resetOffsets() {
		portControlsBiasY = -0.05f;
		portDpadDx = portDpadDy = 0f;
		portAbDx = portAbDy = 0f;
		portSsDx = portSsDy = 0f;
		landDpadDx = landDpadDy = 0f;
		landAbDx = landAbDy = 0f;
		landSsDx = landSsDy = 0f;
		saveOffsets();
	}

	private static float clamp(float v, float min, float max) {
		return Math.max(min, Math.min(max, v));
	}

	private void handlePillAction(int idx) {
		MicroActivity act = ContextHolder.getActivity();
		if (act == null) return;
		switch (idx) {
			case 0 -> act.runOnUiThread(act::openOptionsMenu);
			case 1 -> act.runOnUiThread(act::takeScreenshotFromPad);
			case 3 -> {
				boolean nextDark = !isDarkTheme();
				darkOverride = nextDark;
				SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(act.getApplicationContext());
				sp.edit().putString(Constants.PREF_THEME, nextDark ? "dark" : "light").apply();
			}
			case 4 -> act.runOnUiThread(act::toggleLemuroidWideMode);
		}
	}

	void resetAll() {
		resetAllInputs();
	}

	private void resetAllInputs() {
		holdHandler.removeCallbacks(centerHoldRunnable);
		pointerToBtn.clear();
		dpadPointer = -1;
		activePill = -1;
		dragTarget = DRAG_NONE;
		dragPointer = -1;
		setDpadMask(0);
		if (centerPressed) {
			centerPressed = false;
			vk.dispatchKeyUp(centerSecondaryTriggered ? VirtualKeyboard.KEY_STAR : VirtualKeyboard.KEY_FIRE);
			centerSecondaryTriggered = false;
		}
		if (aPressed) { aPressed = false; vk.dispatchKeyUp(VirtualKeyboard.KEY_FIRE); }
		if (bPressed) { bPressed = false; vk.dispatchKeyUp(VirtualKeyboard.KEY_SOFT_RIGHT); }
		if (selectPressed) { selectPressed = false; vk.dispatchKeyUp(VirtualKeyboard.KEY_SOFT_LEFT); }
		if (startPressed) { startPressed = false; vk.dispatchKeyUp(VirtualKeyboard.KEY_SOFT_RIGHT); }
		if (activeNumIndex >= 0) {
			vk.dispatchKeyUp(NUMPAD_KEY_INDICES[activeNumIndex]);
			activeNumIndex = -1;
		}
	}

	private boolean hitDpad(float x, float y) {
		float margin = dpadRadius * 1.25f;
		return Math.abs(x - dpadCx) <= margin && Math.abs(y - dpadCy) <= margin;
	}

	private boolean hitCircle(float x, float y, float cx, float cy, float r) {
		float dx = x - cx;
		float dy = y - cy;
		return dx * dx + dy * dy <= r * r;
	}

	private void updateDpadDirection(float x, float y, boolean initialPress) {
		float dx = x - dpadCx;
		float dy = y - dpadCy;
		float deadzone = (padMode == MODE_CENTER_PAD ? centerBtnRadius * 1.05f : dpadRadius * 0.20f);
		int newMask = 0;
		if (dx * dx + dy * dy > deadzone * deadzone) {
			double angle = Math.toDegrees(Math.atan2(dy, dx));
			if (angle >= -112.5 && angle <= -67.5) newMask = 1;
			else if (angle > -67.5 && angle < -22.5) newMask = 1 | 2;
			else if (angle >= -22.5 && angle <= 22.5) newMask = 2;
			else if (angle > 22.5 && angle < 67.5) newMask = 2 | 4;
			else if (angle >= 67.5 && angle <= 112.5) newMask = 4;
			else if (angle > 112.5 && angle < 157.5) newMask = 4 | 8;
			else if (angle >= 157.5 || angle <= -157.5) newMask = 8;
			else newMask = 8 | 1;
		}
		if (newMask != dpadMask) {
			if (initialPress || (newMask != 0 && dpadMask != newMask)) {
				vk.vibrateKey();
			}
			setDpadMask(newMask);
			vk.invalidateOverlay();
		}
	}

	private void setDpadMask(int newMask) {
		int oldMask = this.dpadMask;
		this.dpadMask = newMask;
		syncDpadBit(oldMask, newMask, 1, VirtualKeyboard.KEY_UP);
		syncDpadBit(oldMask, newMask, 2, VirtualKeyboard.KEY_RIGHT);
		syncDpadBit(oldMask, newMask, 4, VirtualKeyboard.KEY_DOWN);
		syncDpadBit(oldMask, newMask, 8, VirtualKeyboard.KEY_LEFT);
	}

	private void syncDpadBit(int oldMask, int newMask, int bit, int keyIndex) {
		boolean wasOn = (oldMask & bit) != 0;
		boolean isOn = (newMask & bit) != 0;
		if (wasOn && !isOn) {
			vk.dispatchKeyUp(keyIndex);
		} else if (!wasOn && isOn) {
			vk.dispatchKeyDown(keyIndex);
		}
	}
}

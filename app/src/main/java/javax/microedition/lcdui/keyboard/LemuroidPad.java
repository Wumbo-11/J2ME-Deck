/*
 * Copyright 2026 JL-Mod Lemuroid Contributors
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
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.SparseIntArray;

import androidx.preference.PreferenceManager;

import javax.microedition.lcdui.graphics.CanvasWrapper;
import javax.microedition.shell.MicroActivity;
import javax.microedition.util.ContextHolder;

import ru.playsoftware.j2meloader.util.Constants;

/**
 * Lightweight, zero-lag Lemuroid-style virtual gamepad for J2ME games.
 * <ul>
 *   <li>Portrait: solid matte deck below the game screen (D-Pad, A/B, Start/Select, utility pill bar).</li>
 *   <li>Landscape: semi-transparent controls on left &amp; right margins around the centered game screen.</li>
 * </ul>
 * Pre-allocates all Paint/Path/RectF objects so paint() and touch handling produce zero GC pressure.
 */
final class LemuroidPad {
	private static final int BTN_NONE = -1;
	private static final int BTN_DPAD = 100;
	private static final int BTN_A = 101;
	private static final int BTN_B = 102;
	private static final int BTN_SELECT = 103;
	private static final int BTN_START = 104;
	private static final int BTN_PILL_MENU = 105;
	private static final int BTN_PILL_SHOT = 106;
	private static final int BTN_PILL_NUM = 107;
	private static final int BTN_PILL_THEME = 108;
	private static final int BTN_PILL_WIDE = 109;
	private static final int BTN_NUM_BASE = 200; // 200..211 -> 1..9, *, 0, #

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

	// Layout geometry
	private float screenW;
	private float screenH;
	private boolean portrait;
	private final RectF deckRect = new RectF();
	private float dpadCx, dpadCy, dpadRadius;
	private float btnACx, btnACy, btnBCx, btnBCy, actionRadius;
	private final RectF selectRect = new RectF();
	private final RectF startRect = new RectF();
	private final RectF[] pillRects = new RectF[5]; // Menu, Shot, #, Theme, Wide
	private final RectF numpadPopupRect = new RectF();
	private final RectF[] numCellRects = new RectF[12];

	// Active touch tracking
	private final SparseIntArray pointerToBtn = new SparseIntArray(8);
	private int dpadMask = 0; // 1=UP, 2=RIGHT, 4=DOWN, 8=LEFT
	private int dpadPointer = -1;
	private boolean aPressed, bPressed, selectPressed, startPressed;
	private int activePill = -1;
	private int activeNumIndex = -1;
	private boolean numpadOpen = false;
	private Boolean darkOverride = null;

	// Pre-allocated drawing objects
	private final Paint deckPaint = new Paint();
	private final Paint borderPaint = new Paint();
	private final Paint dpadFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint dpadStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint dpadHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint btnPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint btnStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint smallTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path dpadPath = new Path();

	LemuroidPad(VirtualKeyboard vk) {
		this.vk = vk;
		for (int i = 0; i < pillRects.length; i++) {
			pillRects[i] = new RectF();
		}
		for (int i = 0; i < numCellRects.length; i++) {
			numCellRects[i] = new RectF();
		}

		deckPaint.setStyle(Paint.Style.FILL);
		borderPaint.setStyle(Paint.Style.STROKE);
		borderPaint.setStrokeWidth(2f);

		dpadFillPaint.setStyle(Paint.Style.FILL);
		dpadStrokePaint.setStyle(Paint.Style.STROKE);
		dpadHighlightPaint.setStyle(Paint.Style.FILL);

		btnPaint.setStyle(Paint.Style.FILL);
		btnStrokePaint.setStyle(Paint.Style.STROKE);

		textPaint.setTextAlign(Paint.Align.CENTER);
		textPaint.setFakeBoldText(true);

		smallTextPaint.setTextAlign(Paint.Align.CENTER);
		smallTextPaint.setFakeBoldText(true);

		arrowPaint.setTextAlign(Paint.Align.CENTER);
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
		this.portrait = w <= h;

		if (portrait) {
			float top = h - deckHeight;
			deckRect.set(0, top, w, h);

			// Top utility pill row: [☰] [📷] [#] [☀/🌙] [⛶]
			float pillW = Math.min(w * 0.145f, 118f);
			float pillH = Math.min(deckHeight * 0.115f, 52f);
			float pillGap = Math.min(w * 0.025f, 18f);
			float rowW = pillW * 5 + pillGap * 4;
			float rowStartX = (w - rowW) * 0.5f;
			float rowY = top + Math.max(12f, deckHeight * 0.045f);
			for (int i = 0; i < 5; i++) {
				float l = rowStartX + i * (pillW + pillGap);
				pillRects[i].set(l, rowY, l + pillW, rowY + pillH);
			}

			float controlsTop = rowY + pillH + 6f;
			float controlsH = h - controlsTop;

			dpadRadius = Math.min(w * 0.185f, controlsH * 0.37f);
			dpadCx = w * 0.24f;
			dpadCy = controlsTop + controlsH * 0.45f;

			actionRadius = Math.min(w * 0.095f, controlsH * 0.19f);
			btnBCx = w * 0.66f;
			btnBCy = controlsTop + controlsH * 0.54f;
			btnACx = w * 0.85f;
			btnACy = controlsTop + controlsH * 0.36f;

			float ssW = Math.min(w * 0.17f, 152f);
			float ssH = Math.min(controlsH * 0.14f, 50f);
			float ssY = h - ssH - Math.max(14f, controlsH * 0.06f);
			float ssGap = w * 0.04f;
			selectRect.set(w * 0.5f - ssGap * 0.5f - ssW, ssY, w * 0.5f - ssGap * 0.5f, ssY + ssH);
			startRect.set(w * 0.5f + ssGap * 0.5f, ssY, w * 0.5f + ssGap * 0.5f + ssW, ssY + ssH);

			float popW = Math.min(w * 0.72f, 640f);
			float popH = Math.min(deckHeight * 0.72f, 560f);
			layoutNumpadPopup((w - popW) * 0.5f, rowY + pillH + 10f, popW, popH);
		} else {
			deckRect.setEmpty();
			float minDim = Math.min(w, h);
			dpadRadius = minDim * 0.21f;
			dpadCx = Math.max(dpadRadius + 24f, w * 0.12f);
			dpadCy = h * 0.52f;

			actionRadius = minDim * 0.105f;
			btnACx = w - Math.max(actionRadius + 24f, w * 0.085f);
			btnACy = h * 0.45f;
			btnBCx = btnACx - actionRadius * 2.05f;
			btnBCy = h * 0.62f;

			float ssW = Math.min(w * 0.10f, 136f);
			float ssH = Math.min(h * 0.085f, 46f);
			float ssY = h - ssH - 18f;
			selectRect.set(dpadCx - ssW * 0.5f, ssY, dpadCx + ssW * 0.5f, ssY + ssH);
			startRect.set((btnACx + btnBCx) * 0.5f - ssW * 0.5f, ssY,
					(btnACx + btnBCx) * 0.5f + ssW * 0.5f, ssY + ssH);

			// Top-right compact pill bar in Landscape
			float pillW = Math.min(w * 0.055f, 82f);
			float pillH = Math.min(h * 0.085f, 46f);
			float pillGap = 10f;
			float rowStartX = w - (pillW * 5 + pillGap * 4) - 16f;
			float rowY = 16f;
			for (int i = 0; i < 5; i++) {
				float l = rowStartX + i * (pillW + pillGap);
				pillRects[i].set(l, rowY, l + pillW, rowY + pillH);
			}

			float popW = Math.min(w * 0.36f, 420f);
			float popH = Math.min(h * 0.64f, 420f);
			layoutNumpadPopup((w - popW) * 0.5f, (h - popH) * 0.5f, popW, popH);
		}

		buildDpadPath();
		textPaint.setTextSize(actionRadius * 0.78f);
		smallTextPaint.setTextSize(Math.max(20f, pillRects[0].height() * 0.44f));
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
		}

		// D-Pad base
		dpadFillPaint.setColor((alpha << 24) | padRgb);
		dpadStrokePaint.setColor((alpha << 24) | padStrokeRgb);
		canvas.drawPath(dpadPath, dpadFillPaint);
		canvas.drawPath(dpadPath, dpadStrokePaint);
		drawDpadHighlightsAndArrows(canvas, alpha, accentRgb, mutedTextRgb);

		// B & A Buttons
		drawCircleButton(canvas, btnBCx, btnBCy, actionRadius, "B", bPressed, alpha, padRgb, padStrokeRgb, 0xFFE55353, textRgb);
		drawCircleButton(canvas, btnACx, btnACy, actionRadius, "A", aPressed, alpha, padRgb, padStrokeRgb, 0xFF4CAF50, textRgb);

		// Select & Start
		drawPill(canvas, selectRect, "SELECT", selectPressed, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
		drawPill(canvas, startRect, "START", startPressed, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);

		// Utility Pill Bar: [☰] [📷] [#] [☀/🌙] [⛶]
		MicroActivity act = ContextHolder.getActivity();
		boolean wide = act != null && act.isLemuroidWideMode();
		drawPill(canvas, pillRects[0], "☰", activePill == 0, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
		drawPill(canvas, pillRects[1], "📷", activePill == 1, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
		drawPill(canvas, pillRects[2], numpadOpen ? "✕" : "#", numpadOpen || activePill == 2, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
		drawPill(canvas, pillRects[3], dark ? "☀" : "🌙", activePill == 3, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);
		drawPill(canvas, pillRects[4], wide ? "◰" : "⛶", wide || activePill == 4, alpha, padRgb, padStrokeRgb, accentRgb, mutedTextRgb);

		if (numpadOpen) {
			drawNumpadPopup(canvas, alpha, dark, padRgb, padStrokeRgb, accentRgb, textRgb);
		}
	}

	private void drawDpadHighlightsAndArrows(Canvas canvas, int alpha, int accentRgb, int arrowRgb) {
		float arm = dpadRadius * 0.36f;
		float r = dpadRadius;
		float pad = Math.max(3f, dpadRadius * 0.03f);
		dpadHighlightPaint.setColor((alpha << 24) | accentRgb);

		// Exact arm-aligned highlights (flush with dpadPath arms)
		if ((dpadMask & 1) != 0) { // UP
			canvas.drawRoundRect(dpadCx - arm + pad, dpadCy - r + pad,
					dpadCx + arm - pad, dpadCy - arm, 8f, 8f, dpadHighlightPaint);
		}
		if ((dpadMask & 2) != 0) { // RIGHT
			canvas.drawRoundRect(dpadCx + arm, dpadCy - arm + pad,
					dpadCx + r - pad, dpadCy + arm - pad, 8f, 8f, dpadHighlightPaint);
		}
		if ((dpadMask & 4) != 0) { // DOWN
			canvas.drawRoundRect(dpadCx - arm + pad, dpadCy + arm,
					dpadCx + arm - pad, dpadCy + r - pad, 8f, 8f, dpadHighlightPaint);
		}
		if ((dpadMask & 8) != 0) { // LEFT
			canvas.drawRoundRect(dpadCx - r + pad, dpadCy - arm + pad,
					dpadCx - arm, dpadCy + arm - pad, 8f, 8f, dpadHighlightPaint);
		}

		// Crisp directional chevrons centered in each arm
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
		// 1. Utility pills
		for (int i = 0; i < pillRects.length; i++) {
			if (pillRects[i].contains(x, y)) {
				vk.vibrateKey();
				activePill = i;
				pointerToBtn.put(pointer, BTN_PILL_MENU + i);
				if (i == 2) { // # Numpad toggle
					numpadOpen = !numpadOpen;
				}
				vk.invalidateOverlay();
				return true;
			}
		}

		// 2. If numpad is open: tap cell dispatches key; tap ANYWHERE outside closes it!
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

		// 3. D-Pad
		if (hitDpad(x, y)) {
			dpadPointer = pointer;
			pointerToBtn.put(pointer, BTN_DPAD);
			updateDpadDirection(x, y, true);
			return true;
		}

		// 4. A & B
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

		// 5. Select & Start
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
			vk.dispatchKeyDown(VirtualKeyboard.KEY_MENU);
			vk.invalidateOverlay();
			return true;
		}

		return portrait && deckRect.contains(x, y);
	}

	boolean pointerDragged(int pointer, float x, float y) {
		int btn = pointerToBtn.get(pointer, BTN_NONE);
		if (btn == BTN_DPAD || (pointer == dpadPointer && btn == BTN_DPAD)) {
			updateDpadDirection(x, y, false);
			return true;
		}
		return btn != BTN_NONE;
	}

	boolean pointerReleased(int pointer, float x, float y) {
		int btn = pointerToBtn.get(pointer, BTN_NONE);
		if (btn == BTN_NONE) return false;
		pointerToBtn.delete(pointer);

		if (btn == BTN_DPAD) {
			dpadPointer = -1;
			setDpadMask(0);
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
			vk.dispatchKeyUp(VirtualKeyboard.KEY_MENU);
			vk.invalidateOverlay();
		} else if (btn >= BTN_PILL_MENU && btn <= BTN_PILL_WIDE) {
			int idx = btn - BTN_PILL_MENU;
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
		pointerToBtn.clear();
		dpadPointer = -1;
		activePill = -1;
		setDpadMask(0);
		if (aPressed) { aPressed = false; vk.dispatchKeyUp(VirtualKeyboard.KEY_FIRE); }
		if (bPressed) { bPressed = false; vk.dispatchKeyUp(VirtualKeyboard.KEY_SOFT_RIGHT); }
		if (selectPressed) { selectPressed = false; vk.dispatchKeyUp(VirtualKeyboard.KEY_SOFT_LEFT); }
		if (startPressed) { startPressed = false; vk.dispatchKeyUp(VirtualKeyboard.KEY_MENU); }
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
		float deadzone = dpadRadius * 0.20f;
		int newMask = 0;
		if (dx * dx + dy * dy > deadzone * deadzone) {
			double angle = Math.toDegrees(Math.atan2(dy, dx));
			if (angle >= -112.5 && angle <= -67.5) newMask = 1;           // UP
			else if (angle > -67.5 && angle < -22.5) newMask = 1 | 2;     // UP-RIGHT
			else if (angle >= -22.5 && angle <= 22.5) newMask = 2;        // RIGHT
			else if (angle > 22.5 && angle < 67.5) newMask = 2 | 4;       // DOWN-RIGHT
			else if (angle >= 67.5 && angle <= 112.5) newMask = 4;        // DOWN
			else if (angle > 112.5 && angle < 157.5) newMask = 4 | 8;     // DOWN-LEFT
			else if (angle >= 157.5 || angle <= -157.5) newMask = 8;      // LEFT
			else newMask = 8 | 1;                                         // UP-LEFT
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

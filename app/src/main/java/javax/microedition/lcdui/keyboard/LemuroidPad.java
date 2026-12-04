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

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.SparseIntArray;

import javax.microedition.lcdui.graphics.CanvasWrapper;

/**
 * Lightweight, zero-lag Lemuroid-style virtual gamepad for J2ME games.
 * <ul>
 *   <li>Portrait: solid matte deck below the game screen (D-Pad, A/B, Start/Select, # numpad toggle).</li>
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
	private static final int BTN_NUMPAD_TOGGLE = 105;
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
	private final RectF dpadBounds = new RectF();
	private float dpadCx, dpadCy, dpadRadius;
	private float btnACx, btnACy, btnBCx, btnBCy, actionRadius;
	private final RectF selectRect = new RectF();
	private final RectF startRect = new RectF();
	private final RectF numToggleRect = new RectF();
	private final RectF numpadPopupRect = new RectF();
	private final RectF[] numCellRects = new RectF[12];

	// Active touch tracking (pointerId -> buttonId)
	private final SparseIntArray pointerToBtn = new SparseIntArray(8);
	// Active D-pad cardinal state (bitmask: 1=UP, 2=RIGHT, 4=DOWN, 8=LEFT)
	private int dpadMask = 0;
	private int dpadPointer = -1;
	private boolean aPressed, bPressed, selectPressed, startPressed;
	private int activeNumIndex = -1;
	private boolean numpadOpen = false;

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
	private final Path dpadPath = new Path();
	private final Path dirHighlightPath = new Path();

	LemuroidPad(VirtualKeyboard vk) {
		this.vk = vk;
		for (int i = 0; i < numCellRects.length; i++) {
			numCellRects[i] = new RectF();
		}

		deckPaint.setStyle(Paint.Style.FILL);
		deckPaint.setColor(0xFF16161A);

		borderPaint.setStyle(Paint.Style.STROKE);
		borderPaint.setStrokeWidth(2f);
		borderPaint.setColor(0xFF2B2B34);

		dpadFillPaint.setStyle(Paint.Style.FILL);
		dpadStrokePaint.setStyle(Paint.Style.STROKE);
		dpadHighlightPaint.setStyle(Paint.Style.FILL);

		btnPaint.setStyle(Paint.Style.FILL);
		btnStrokePaint.setStyle(Paint.Style.STROKE);

		textPaint.setTextAlign(Paint.Align.CENTER);
		textPaint.setFakeBoldText(true);

		smallTextPaint.setTextAlign(Paint.Align.CENTER);
		smallTextPaint.setFakeBoldText(true);
	}

	void resize(float w, float h, float deckHeight) {
		this.screenW = w;
		this.screenH = h;
		this.portrait = w <= h;

		if (portrait) {
			float top = h - deckHeight;
			deckRect.set(0, top, w, h);

			float padH = deckHeight;
			dpadRadius = Math.min(w * 0.19f, padH * 0.34f);
			dpadCx = w * 0.24f;
			dpadCy = top + padH * 0.48f;

			actionRadius = Math.min(w * 0.095f, padH * 0.175f);
			// Ergonomic Lemuroid diagonal placement for B (left-lower) and A (right-upper)
			btnBCx = w * 0.67f;
			btnBCy = top + padH * 0.56f;
			btnACx = w * 0.85f;
			btnACy = top + padH * 0.40f;

			float pillW = Math.min(w * 0.16f, 150f);
			float pillH = Math.min(padH * 0.11f, 54f);
			float pillY = h - pillH - Math.max(16f, padH * 0.08f);
			float gap = w * 0.04f;
			selectRect.set(w * 0.5f - gap * 0.5f - pillW, pillY, w * 0.5f - gap * 0.5f, pillY + pillH);
			startRect.set(w * 0.5f + gap * 0.5f, pillY, w * 0.5f + gap * 0.5f + pillW, pillY + pillH);

			float toggleSize = Math.min(w * 0.10f, 88f);
			numToggleRect.set(w * 0.5f - toggleSize * 0.5f, top + Math.max(12f, padH * 0.05f),
					w * 0.5f + toggleSize * 0.5f, top + Math.max(12f, padH * 0.05f) + toggleSize * 0.68f);

			layoutNumpadPopup(w * 0.5f - w * 0.34f, top + 10f, w * 0.68f, padH * 0.72f);
		} else {
			deckRect.setEmpty();
			float minDim = Math.min(w, h);
			dpadRadius = minDim * 0.21f;
			dpadCx = Math.max(dpadRadius + 24f, w * 0.13f);
			dpadCy = h * 0.52f;

			actionRadius = minDim * 0.105f;
			btnACx = w - Math.max(actionRadius + 24f, w * 0.085f);
			btnACy = h * 0.44f;
			btnBCx = btnACx - actionRadius * 2.05f;
			btnBCy = h * 0.60f;

			float pillW = Math.min(w * 0.10f, 140f);
			float pillH = Math.min(h * 0.085f, 48f);
			float pillY = h - pillH - 20f;
			selectRect.set(dpadCx - pillW * 0.5f, pillY, dpadCx + pillW * 0.5f, pillY + pillH);
			startRect.set((btnACx + btnBCx) * 0.5f - pillW * 0.5f, pillY,
					(btnACx + btnBCx) * 0.5f + pillW * 0.5f, pillY + pillH);

			float toggleW = Math.min(w * 0.075f, 84f);
			float toggleH = toggleW * 0.65f;
			numToggleRect.set(w - toggleW - 18f, 18f, w - 18f, 18f + toggleH);

			float popW = Math.min(w * 0.36f, 420f);
			float popH = Math.min(h * 0.64f, 420f);
			layoutNumpadPopup((w - popW) * 0.5f, (h - popH) * 0.5f, popW, popH);
		}

		dpadBounds.set(dpadCx - dpadRadius, dpadCy - dpadRadius, dpadCx + dpadRadius, dpadCy + dpadRadius);
		buildDpadPath();

		textPaint.setTextSize(actionRadius * 0.78f);
		smallTextPaint.setTextSize(Math.max(20f, selectRect.height() * 0.42f));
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

		int alpha = portrait ? 255 : Math.max(96, userAlpha);

		if (portrait) {
			canvas.drawRect(deckRect, deckPaint);
			canvas.drawLine(0, deckRect.top, screenW, deckRect.top, borderPaint);
		}

		// D-Pad
		dpadFillPaint.setColor((alpha << 24) | 0x26262E);
		dpadStrokePaint.setColor((alpha << 24) | 0x454554);
		canvas.drawPath(dpadPath, dpadFillPaint);
		canvas.drawPath(dpadPath, dpadStrokePaint);
		drawDpadHighlights(canvas, alpha);

		// B Button (Right Softkey / Back)
		drawCircleButton(canvas, btnBCx, btnBCy, actionRadius, "B", bPressed, alpha, 0xFF3A3A46, 0xFFE55353);
		// A Button (Fire / OK)
		drawCircleButton(canvas, btnACx, btnACy, actionRadius, "A", aPressed, alpha, 0xFF3A3A46, 0xFF4CAF50);

		// Select / Start / Numpad Toggle
		drawPill(canvas, selectRect, "SELECT", selectPressed, alpha);
		drawPill(canvas, startRect, "START", startPressed, alpha);
		drawPill(canvas, numToggleRect, numpadOpen ? "✕" : "#", numpadOpen, alpha);

		if (numpadOpen) {
			drawNumpadPopup(canvas, alpha);
		}
	}

	private void drawDpadHighlights(Canvas canvas, int alpha) {
		if (dpadMask == 0) return;
		dpadHighlightPaint.setColor((alpha << 24) | 0x5C8AFF);
		float arm = dpadRadius * 0.34f;
		float r = dpadRadius * 0.94f;
		if ((dpadMask & 1) != 0) { // UP
			canvas.drawRoundRect(dpadCx - arm, dpadCy - r, dpadCx + arm, dpadCy - arm * 0.6f, 8f, 8f, dpadHighlightPaint);
		}
		if ((dpadMask & 2) != 0) { // RIGHT
			canvas.drawRoundRect(dpadCx + arm * 0.6f, dpadCy - arm, dpadCx + r, dpadCy + arm, 8f, 8f, dpadHighlightPaint);
		}
		if ((dpadMask & 4) != 0) { // DOWN
			canvas.drawRoundRect(dpadCx - arm, dpadCy + arm * 0.6f, dpadCx + arm, dpadCy + r, 8f, 8f, dpadHighlightPaint);
		}
		if ((dpadMask & 8) != 0) { // LEFT
			canvas.drawRoundRect(dpadCx - r, dpadCy - arm, dpadCx - arm * 0.6f, dpadCy + arm, 8f, 8f, dpadHighlightPaint);
		}
	}

	private void drawCircleButton(Canvas canvas, float cx, float cy, float r, String label,
								  boolean pressed, int alpha, int baseRgb, int activeArgb) {
		int fill = pressed ? ((alpha << 24) | (activeArgb & 0x00FFFFFF)) : ((alpha << 24) | (baseRgb & 0x00FFFFFF));
		btnPaint.setColor(fill);
		btnStrokePaint.setColor((alpha << 24) | 0x5C5C6E);
		canvas.drawCircle(cx, cy, r, btnPaint);
		canvas.drawCircle(cx, cy, r, btnStrokePaint);

		textPaint.setColor((alpha << 24) | 0xF0F0F5);
		float baseline = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f;
		canvas.drawText(label, cx, baseline, textPaint);
	}

	private void drawPill(Canvas canvas, RectF rect, String label, boolean pressed, int alpha) {
		int fill = pressed ? ((alpha << 24) | 0x5C8AFF) : ((alpha << 24) | 0x26262E);
		btnPaint.setColor(fill);
		btnStrokePaint.setColor((alpha << 24) | 0x454554);
		float radius = rect.height() * 0.5f;
		canvas.drawRoundRect(rect, radius, radius, btnPaint);
		canvas.drawRoundRect(rect, radius, radius, btnStrokePaint);

		smallTextPaint.setColor((alpha << 24) | 0xD8D8E4);
		float baseline = rect.centerY() - (smallTextPaint.descent() + smallTextPaint.ascent()) * 0.5f;
		canvas.drawText(label, rect.centerX(), baseline, smallTextPaint);
	}

	private void drawNumpadPopup(Canvas canvas, int alpha) {
		int popAlpha = Math.max(220, alpha);
		btnPaint.setColor((popAlpha << 24) | 0x1E1E26);
		btnStrokePaint.setColor((popAlpha << 24) | 0x505062);
		canvas.drawRoundRect(numpadPopupRect, 18f, 18f, btnPaint);
		canvas.drawRoundRect(numpadPopupRect, 18f, 18f, btnStrokePaint);

		for (int i = 0; i < 12; i++) {
			RectF cell = numCellRects[i];
			boolean pressed = (i == activeNumIndex);
			btnPaint.setColor((popAlpha << 24) | (pressed ? 0x5C8AFF : 0x30303C));
			canvas.drawRoundRect(cell, 12f, 12f, btnPaint);
			smallTextPaint.setColor((popAlpha << 24) | 0xF5F5FA);
			float baseline = cell.centerY() - (smallTextPaint.descent() + smallTextPaint.ascent()) * 0.5f;
			canvas.drawText(NUMPAD_LABELS[i], cell.centerX(), baseline, smallTextPaint);
		}
	}

	boolean pointerPressed(int pointer, float x, float y) {
		if (numToggleRect.contains(x, y)) {
			vk.vibrateKey();
			numpadOpen = !numpadOpen;
			pointerToBtn.put(pointer, BTN_NUMPAD_TOGGLE);
			vk.invalidateOverlay();
			return true;
		}

		if (numpadOpen && numpadPopupRect.contains(x, y)) {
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
		}

		// Generous D-Pad hit box for smooth thumb slide
		if (hitDpad(x, y)) {
			dpadPointer = pointer;
			pointerToBtn.put(pointer, BTN_DPAD);
			updateDpadDirection(x, y, true);
			return true;
		}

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
		} else if (btn >= BTN_NUM_BASE && btn < BTN_NUM_BASE + 12) {
			int idx = btn - BTN_NUM_BASE;
			if (activeNumIndex == idx) activeNumIndex = -1;
			vk.dispatchKeyUp(NUMPAD_KEY_INDICES[idx]);
			vk.invalidateOverlay();
		}
		return true;
	}

	void resetAll() {
		pointerToBtn.clear();
		dpadPointer = -1;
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
			double angle = Math.toDegrees(Math.atan2(dy, dx)); // -180..180 (0 = right)
			// 8-way with 22.5 deg sectors for crisp cardinal + smooth diagonal transitions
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

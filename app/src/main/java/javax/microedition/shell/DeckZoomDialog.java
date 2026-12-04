/*
 * Copyright 2026 J2ME-Deck Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package javax.microedition.shell;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import javax.microedition.lcdui.Canvas;

/**
 * Live floating bottom panel for zooming Width/Height independently,
 * toggling Fit/Fill, swapping W↔H, rotating screen, and saving per-game.
 */
final class DeckZoomDialog {

	private DeckZoomDialog() {}

	static void show(MicroActivity activity) {
		Canvas canvas = activity.getActiveCanvas();
		if (canvas == null) return;

		Dialog dialog = new Dialog(activity);
		dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

		LinearLayout root = new LinearLayout(activity);
		root.setOrientation(LinearLayout.VERTICAL);
		GradientDrawable bg = new GradientDrawable();
		bg.setColor(0xE616171E);
		bg.setCornerRadius(dp(activity, 18));
		bg.setStroke(dp(activity, 1), 0xFF353746);
		root.setBackground(bg);
		root.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 14));

		TextView title = new TextView(activity);
		title.setText("Zoom & Fit Screen");
		title.setTextColor(0xFFF2F3F8);
		title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
		title.setTypeface(null, android.graphics.Typeface.BOLD);
		root.addView(title);

		final int[] zoom = {canvas.getZoomX(), canvas.getZoomY()};

		TextView lblX = makeLabel(activity, "Width Zoom: " + zoom[0] + "%");
		root.addView(lblX);
		SeekBar sbX = new SeekBar(activity);
		sbX.setMax(180); // 40..220
		sbX.setProgress(Math.max(0, Math.min(180, zoom[0] - 40)));
		sbX.setOnSeekBarChangeListener(new SimpleSeek(p -> {
			zoom[0] = p + 40;
			lblX.setText("Width Zoom: " + zoom[0] + "%");
			canvas.setZoom(zoom[0], zoom[1]);
		}));
		root.addView(sbX);

		TextView lblY = makeLabel(activity, "Height Zoom: " + zoom[1] + "%");
		root.addView(lblY);
		SeekBar sbY = new SeekBar(activity);
		sbY.setMax(180);
		sbY.setProgress(Math.max(0, Math.min(180, zoom[1] - 40)));
		sbY.setOnSeekBarChangeListener(new SimpleSeek(p -> {
			zoom[1] = p + 40;
			lblY.setText("Height Zoom: " + zoom[1] + "%");
			canvas.setZoom(zoom[0], zoom[1]);
		}));
		root.addView(sbY);

		// Quick action buttons row 1
		LinearLayout row1 = new LinearLayout(activity);
		row1.setOrientation(LinearLayout.HORIZONTAL);
		row1.setPadding(0, dp(activity, 8), 0, 0);
		addBtn(activity, row1, "Fit", () -> canvas.setScaleTypeMode(1));
		addBtn(activity, row1, "Fill", () -> canvas.setScaleTypeMode(2));
		addBtn(activity, row1, "Swap W↔H", canvas::swapScreenDimensions);
		addBtn(activity, row1, "Rotate", activity::toggleDeckOrientation);
		root.addView(row1);

		// Resolution presets row
		TextView lblRes = makeLabel(activity, "Game Resolution Preset:");
		root.addView(lblRes);
		LinearLayout rowRes = new LinearLayout(activity);
		rowRes.setOrientation(LinearLayout.HORIZONTAL);
		rowRes.setPadding(0, dp(activity, 4), 0, 0);
		addBtn(activity, rowRes, "240×320", () -> canvas.applyResolutionPreset(240, 320, false));
		addBtn(activity, rowRes, "240×400", () -> canvas.applyResolutionPreset(240, 400, false));
		addBtn(activity, rowRes, "360×640", () -> canvas.applyResolutionPreset(360, 640, false));
		addBtn(activity, rowRes, "480×800", () -> canvas.applyResolutionPreset(480, 800, false));
		root.addView(rowRes);

		// Quick action buttons row 2
		LinearLayout row2 = new LinearLayout(activity);
		row2.setOrientation(LinearLayout.HORIZONTAL);
		row2.setPadding(0, dp(activity, 6), 0, 0);
		addBtn(activity, row2, "Reset 100%", () -> {
			zoom[0] = 100;
			zoom[1] = 100;
			sbX.setProgress(60);
			sbY.setProgress(60);
			lblX.setText("Width Zoom: 100%");
			lblY.setText("Height Zoom: 100%");
			canvas.setZoom(100, 100);
		});
		addBtn(activity, row2, "Save & Close", () -> {
			activity.saveCurrentProfile();
			dialog.dismiss();
		});
		root.addView(row2);

		dialog.setContentView(root);
		Window window = dialog.getWindow();
		if (window != null) {
			window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
			WindowManager.LayoutParams lp = window.getAttributes();
			lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
			lp.y = dp(activity, 14);
			lp.width = Math.min(dp(activity, 420), (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.94f));
			window.setAttributes(lp);
		}
		dialog.show();
	}

	private static TextView makeLabel(MicroActivity act, String text) {
		TextView tv = new TextView(act);
		tv.setText(text);
		tv.setTextColor(0xFFD0D4E0);
		tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
		tv.setPadding(0, dp(act, 6), 0, dp(act, 2));
		return tv;
	}

	private static void addBtn(MicroActivity act, LinearLayout parent, String label, Runnable action) {
		Button b = new Button(act);
		b.setText(label);
		b.setAllCaps(false);
		b.setTextColor(0xFFF2F3F8);
		b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
		GradientDrawable bg = new GradientDrawable();
		bg.setColor(0xFF2B2D3A);
		bg.setCornerRadius(dp(act, 10));
		b.setBackground(bg);
		b.setPadding(dp(act, 6), dp(act, 4), dp(act, 6), dp(act, 4));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(act, 36), 1f);
		lp.setMargins(dp(act, 3), 0, dp(act, 3), 0);
		b.setOnClickListener(v -> action.run());
		parent.addView(b, lp);
	}

	private static int dp(MicroActivity act, int dp) {
		return Math.round(dp * act.getResources().getDisplayMetrics().density);
	}

	private static final class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
		interface OnChange { void onChange(int progress); }
		private final OnChange cb;
		SimpleSeek(OnChange cb) { this.cb = cb; }
		@Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
			if (fromUser) cb.onChange(progress);
		}
		@Override public void onStartTrackingTouch(SeekBar seekBar) {}
		@Override public void onStopTrackingTouch(SeekBar seekBar) {}
	}
}

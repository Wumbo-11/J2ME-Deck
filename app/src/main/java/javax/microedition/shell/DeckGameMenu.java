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
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import javax.microedition.lcdui.keyboard.VirtualKeyboard;
import javax.microedition.util.ContextHolder;

/**
 * Modern Material-style Game Menu drawer for J2ME-Deck.
 * Replaces the legacy J2ME options popup with quick Save/Load data, Restart,
 * Mute, Fast-Forward, Edit Controls, Lock Rotation, Screenshot, Settings, and Quit.
 */
final class DeckGameMenu {

	private DeckGameMenu() {}

	static void show(MicroActivity activity) {
		boolean dark = (activity.getResources().getConfiguration().uiMode
				& Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO;

		int bg = dark ? 0xFF1A1B22 : 0xFFF7F8FC;
		int dividerColor = dark ? 0xFF2B2D38 : 0xFFE2E5EE;
		int textPrimary = dark ? 0xFFF2F3F8 : 0xFF161820;
		int textSecondary = dark ? 0xFF9EA3B5 : 0xFF5D6275;

		Dialog dialog = new Dialog(activity);
		dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

		LinearLayout root = new LinearLayout(activity);
		root.setOrientation(LinearLayout.VERTICAL);
		GradientDrawable cardBg = new GradientDrawable();
		cardBg.setColor(bg);
		float r = dp(activity, 20);
		cardBg.setCornerRadii(new float[]{0, 0, r, r, r, r, 0, 0});
		root.setBackground(cardBg);
		root.setPadding(0, dp(activity, 12), 0, dp(activity, 16));

		// Header: [✕]  Game Menu
		LinearLayout header = new LinearLayout(activity);
		header.setOrientation(LinearLayout.HORIZONTAL);
		header.setGravity(Gravity.CENTER_VERTICAL);
		header.setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 12));

		TextView closeBtn = new TextView(activity);
		closeBtn.setText("✕");
		closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
		closeBtn.setTextColor(textPrimary);
		closeBtn.setPadding(dp(activity, 6), dp(activity, 4), dp(activity, 16), dp(activity, 4));
		closeBtn.setOnClickListener(v -> dialog.dismiss());
		header.addView(closeBtn);

		TextView title = new TextView(activity);
		title.setText(activity.getAppName() != null ? activity.getAppName() : "Game Menu");
		title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
		title.setTypeface(null, android.graphics.Typeface.BOLD);
		title.setTextColor(textPrimary);
		title.setSingleLine(true);
		header.addView(title);
		root.addView(header);

		View div = new View(activity);
		div.setBackgroundColor(dividerColor);
		root.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 1)));

		ScrollView scroll = new ScrollView(activity);
		LinearLayout list = new LinearLayout(activity);
		list.setOrientation(LinearLayout.VERTICAL);
		list.setPadding(0, dp(activity, 6), 0, dp(activity, 6));
		scroll.addView(list);
		root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

		addRow(activity, list, "🔍", "Zoom & Fit Screen (Live)", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			DeckZoomDialog.show(activity);
		});
		addRow(activity, list, "🎮", "Switch Pad Mode (Deck / Center / Full)", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			VirtualKeyboard padVk = ContextHolder.getVk();
			if (padVk != null) padVk.cycleLemuroidMode();
		});
		addRow(activity, list, "🔢", "Keypad (0-9, *, #)", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			VirtualKeyboard padVk = ContextHolder.getVk();
			if (padVk != null) padVk.openLemuroidNumpad();
		});
		VirtualKeyboard menuVk = ContextHolder.getVk();
		if (menuVk != null) {
			addSwitchRow(activity, list, "👁", "Hide Top Quick Bar", menuVk.isLemuroidTopBarHidden(),
					textPrimary, textSecondary, checked -> menuVk.toggleLemuroidTopBar());
		}
		addRow(activity, list, "⬇", "Save Progress (Backup)", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			activity.quickSaveData();
		});
		addRow(activity, list, "⬆", "Load Progress (Restore)", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			activity.quickLoadData();
		});
		addRow(activity, list, "↻", "Restart Game", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			activity.restartMidlet();
		});
		addSwitchRow(activity, list, "🔇", "Mute Audio", activity.isDeckMuted(), textPrimary, textSecondary, checked -> {
			activity.setDeckMuted(checked);
		});
		addSwitchRow(activity, list, "⏩", "Fast-Forward (2x FPS)", activity.isFastForward(), textPrimary, textSecondary, checked -> {
			activity.setFastForward(checked);
		});

		VirtualKeyboard vk = ContextHolder.getVk();
		boolean editMode = vk != null && vk.isLemuroidEditMode();
		addSwitchRow(activity, list, "✥", "Edit Control Positions", editMode, textPrimary, textSecondary, checked -> {
			dialog.dismiss();
			if (vk != null) {
				vk.setLemuroidEditMode(checked);
			}
		});
		addRow(activity, list, "🔄", "Rotate Screen (Portrait / Landscape)", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			activity.toggleDeckOrientation();
		});
		addSwitchRow(activity, list, "🔒", "Lock Rotation", activity.isOrientationLocked(), textPrimary, textSecondary, checked -> {
			activity.setDeckOrientationLocked(checked);
		});
		addRow(activity, list, "📷", "Take Screenshot", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			activity.takeScreenshotFromPad();
		});
		addRow(activity, list, "⚙", "Emulator Settings", textPrimary, textSecondary, () -> {
			dialog.dismiss();
			activity.openMidletSettings();
		});
		addRow(activity, list, "✕", "Quit Game", 0xFFE55353, 0xFFE55353, () -> {
			dialog.dismiss();
			activity.showExitConfirmation();
		});

		dialog.setContentView(root);
		Window window = dialog.getWindow();
		if (window != null) {
			window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
			WindowManager.LayoutParams lp = window.getAttributes();
			lp.gravity = Gravity.START | Gravity.TOP;
			int screenW = activity.getResources().getDisplayMetrics().widthPixels;
			int screenH = activity.getResources().getDisplayMetrics().heightPixels;
			lp.width = Math.min(dp(activity, 300), (int) (screenW * 0.78f));
			lp.height = screenH;
			window.setAttributes(lp);
		}
		dialog.show();
	}

	private static void addRow(MicroActivity act, LinearLayout parent, String icon, String label,
							   int textColor, int iconColor, Runnable onClick) {
		LinearLayout row = new LinearLayout(act);
		row.setOrientation(LinearLayout.HORIZONTAL);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(dp(act, 20), dp(act, 13), dp(act, 20), dp(act, 13));
		TypedValue out = new TypedValue();
		act.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, out, true);
		row.setBackgroundResource(out.resourceId);

		TextView iv = new TextView(act);
		iv.setText(icon);
		iv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
		iv.setTextColor(iconColor);
		iv.setGravity(Gravity.CENTER);
		row.addView(iv, new LinearLayout.LayoutParams(dp(act, 30), ViewGroup.LayoutParams.WRAP_CONTENT));

		TextView tv = new TextView(act);
		tv.setText(label);
		tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
		tv.setTextColor(textColor);
		tv.setPadding(dp(act, 14), 0, 0, 0);
		row.addView(tv);

		row.setOnClickListener(v -> onClick.run());
		parent.addView(row);
	}

	private interface OnToggle {
		void onToggle(boolean checked);
	}

	private static void addSwitchRow(MicroActivity act, LinearLayout parent, String icon, String label,
									 boolean initial, int textColor, int iconColor, OnToggle onToggle) {
		LinearLayout row = new LinearLayout(act);
		row.setOrientation(LinearLayout.HORIZONTAL);
		row.setGravity(Gravity.CENTER_VERTICAL);
		row.setPadding(dp(act, 20), dp(act, 10), dp(act, 16), dp(act, 10));

		TextView iv = new TextView(act);
		iv.setText(icon);
		iv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
		iv.setTextColor(iconColor);
		iv.setGravity(Gravity.CENTER);
		row.addView(iv, new LinearLayout.LayoutParams(dp(act, 30), ViewGroup.LayoutParams.WRAP_CONTENT));

		TextView tv = new TextView(act);
		tv.setText(label);
		tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
		tv.setTextColor(textColor);
		tv.setPadding(dp(act, 14), 0, 0, 0);
		row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

		SwitchCompat sw = new SwitchCompat(act);
		sw.setChecked(initial);
		sw.setOnCheckedChangeListener((buttonView, isChecked) -> onToggle.onToggle(isChecked));
		row.addView(sw);

		row.setOnClickListener(v -> sw.toggle());
		parent.addView(row);
	}

	private static int dp(MicroActivity act, int dp) {
		return Math.round(dp * act.getResources().getDisplayMetrics().density);
	}
}

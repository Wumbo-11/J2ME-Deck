/*
 * Copyright 2026 J2ME-Deck Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package ru.playsoftware.j2meloader.util;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.PreferenceManager;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

import ru.playsoftware.j2meloader.BuildConfig;

/**
 * Lightweight background update checker against GitHub Releases.
 * Checks at most once every 12 hours and prompts the user when a newer tag is published.
 */
public final class UpdateChecker {
	private static final String RELEASE_API = "https://api.github.com/repos/Wumbo-11/J2ME-Deck/releases/latest";
	private static final String PREF_LAST_CHECK = "deck_update_last_check";
	private static final String PREF_SKIP_TAG = "deck_update_skip_tag";
	private static final long CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L;

	private UpdateChecker() {}

	public static void checkIfNeeded(Activity activity) {
		SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(activity.getApplicationContext());
		long now = System.currentTimeMillis();
		if (now - sp.getLong(PREF_LAST_CHECK, 0L) < CHECK_INTERVAL_MS) {
			return;
		}
		sp.edit().putLong(PREF_LAST_CHECK, now).apply();

		new Thread(() -> {
			HttpURLConnection conn = null;
			try {
				URL url = new URL(RELEASE_API);
				conn = (HttpURLConnection) url.openConnection();
				conn.setConnectTimeout(5000);
				conn.setReadTimeout(5000);
				conn.setRequestProperty("Accept", "application/vnd.github+json");
				if (conn.getResponseCode() != 200) return;

				StringBuilder sb = new StringBuilder();
				try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
					String line;
					while ((line = br.readLine()) != null) sb.append(line);
				}

				JSONObject json = new JSONObject(sb.toString());
				String latestTag = json.optString("tag_name", "").trim();
				String htmlUrl = json.optString("html_url", "https://github.com/Wumbo-11/J2ME-Deck/releases/latest");
				String body = json.optString("body", "").trim();
				if (latestTag.isEmpty()) return;

				String current = BuildConfig.VERSION_NAME;
				if (latestTag.contains(current) || latestTag.equals(sp.getString(PREF_SKIP_TAG, ""))) {
					return;
				}

				activity.runOnUiThread(() -> {
					if (activity.isFinishing() || activity.isDestroyed()) return;
					new AlertDialog.Builder(activity)
							.setTitle("Update Available: " + latestTag)
							.setMessage(body.isEmpty() ? "A new version of J2ME-Deck is available on GitHub." : body)
							.setPositiveButton("Download", (d, w) -> {
								Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(htmlUrl));
								activity.startActivity(i);
							})
							.setNeutralButton("Skip", (d, w) -> sp.edit().putString(PREF_SKIP_TAG, latestTag).apply())
							.setNegativeButton("Later", null)
							.show();
				});
			} catch (Exception ignored) {
			} finally {
				if (conn != null) conn.disconnect();
			}
		}, "J2MEDeckUpdateCheck").start();
	}
}

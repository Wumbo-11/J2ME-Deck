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

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Scans a game's converted.dex for Dalvik packed-switch / sparse-switch
 * key-handler tables to auto-detect extra action keys (0, *, #, 7, 9, 1, 3).
 */
final class DexKeyScanner {

	private static final int[] CANDIDATE_ASCII = {48, 42, 35, 55, 57, 49, 51}; // 0, *, #, 7, 9, 1, 3
	private static final int[] CANDIDATE_VK = {
			VirtualKeyboard.KEY_NUM0,
			VirtualKeyboard.KEY_STAR,
			VirtualKeyboard.KEY_POUND,
			VirtualKeyboard.KEY_NUM7,
			VirtualKeyboard.KEY_NUM9,
			VirtualKeyboard.KEY_NUM1,
			VirtualKeyboard.KEY_NUM3
	};

	private DexKeyScanner() {}

	static int[] scanActionKeys(File dexFile) {
		int[] result = {
				VirtualKeyboard.KEY_NUM0,
				VirtualKeyboard.KEY_STAR,
				VirtualKeyboard.KEY_POUND
		};
		if (dexFile == null || !dexFile.isFile() || dexFile.length() > 16 * 1024 * 1024) {
			return result;
		}
		byte[] data;
		try (FileInputStream fis = new FileInputStream(dexFile)) {
			int len = (int) dexFile.length();
			data = new byte[len];
			int off = 0;
			while (off < len) {
				int r = fis.read(data, off, len - off);
				if (r <= 0) break;
				off += r;
			}
		} catch (Exception e) {
			return result;
		}

		Set<Integer> foundVk = new LinkedHashSet<>();
		int limit = data.length - 16;
		// Dalvik switch payloads are 2-byte aligned (ushort ident)
		for (int i = 0; i < limit; i += 2) {
			int ident = u16(data, i);
			if (ident == 0x0100) {
				int size = u16(data, i + 2);
				if (size >= 3 && size <= 48 && i + 8 + size * 4 <= data.length) {
					int firstKey = i32(data, i + 4);
					if (isJ2meKey(firstKey) && isJ2meKey(firstKey + size - 1)) {
						boolean validTargets = true;
						for (int k = 0; k < size; k++) {
							int t = i32(data, i + 8 + k * 4);
							if (t < -65536 || t > 65536) {
								validTargets = false;
								break;
							}
						}
						if (validTargets) {
							for (int k = 0; k < size; k++) {
								addIfActionKey(firstKey + k, foundVk);
							}
						}
					}
				}
			} else if (ident == 0x0200) {
				int size = u16(data, i + 2);
				if (size >= 3 && size <= 48 && i + 4 + size * 8 <= data.length) {
					int prev = Integer.MIN_VALUE;
					boolean sorted = true;
					int j2meCount = 0;
					for (int k = 0; k < size; k++) {
						int key = i32(data, i + 4 + k * 4);
						if (k > 0 && key <= prev) {
							sorted = false;
							break;
						}
						prev = key;
						if (isJ2meKey(key)) j2meCount++;
					}
					if (sorted && j2meCount >= 3) {
						for (int k = 0; k < size; k++) {
							addIfActionKey(i32(data, i + 4 + k * 4), foundVk);
						}
					}
				}
			}
		}

		if (!foundVk.isEmpty()) {
			List<Integer> ordered = new ArrayList<>(foundVk);
			for (int i = 0; i < 3 && i < ordered.size(); i++) {
				result[i] = ordered.get(i);
			}
		}
		return result;
	}

	private static boolean isJ2meKey(int k) {
		return (k >= 48 && k <= 57) || k == 42 || k == 35 || (k >= -7 && k <= -1);
	}

	private static void addIfActionKey(int ascii, Set<Integer> out) {
		for (int i = 0; i < CANDIDATE_ASCII.length; i++) {
			if (CANDIDATE_ASCII[i] == ascii) {
				out.add(CANDIDATE_VK[i]);
				return;
			}
		}
	}

	private static int u16(byte[] b, int off) {
		return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
	}

	private static int i32(byte[] b, int off) {
		return (b[off] & 0xFF)
				| ((b[off + 1] & 0xFF) << 8)
				| ((b[off + 2] & 0xFF) << 16)
				| (b[off + 3] << 24);
	}
}

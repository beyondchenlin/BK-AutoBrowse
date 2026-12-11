package com.example.videobrowseassistant;

import android.os.SystemClock;

/** Bounds optional tree inspection between synchronous accessibility calls. */
final class AccessibilityReadBudget {
    private static final long INSPECTION_MS = 1_200L;
    private final long deadline = SystemClock.elapsedRealtime() + INSPECTION_MS;

    boolean hasTime() {
        return SystemClock.elapsedRealtime() < deadline;
    }
}

package com.example.videobrowseassistant;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Window-list rule: the target app is still on screen while any TYPE_APPLICATION window of the
 * target package exists, even if the input method or an overlay is the active window.
 */
public class TargetWindowPresenceTest {
    private static final String TARGET = "com.ss.android.ugc.aweme";
    private static final String IME = "com.example.inputmethod";
    private static final String LAUNCHER = "com.example.launcher";
    private static final int TYPE_INPUT_METHOD = 2;
    private static final int TYPE_SYSTEM = 3;

    private static TargetWindowPresence.WindowDescriptor app(String pkg) {
        return new TargetWindowPresence.WindowDescriptor(
                pkg, TargetWindowPresence.TYPE_APPLICATION, 1080, 2400);
    }

    private static TargetWindowPresence.WindowDescriptor window(
            String pkg, int type, int width, int height) {
        return new TargetWindowPresence.WindowDescriptor(pkg, type, width, height);
    }

    @Test
    public void inputMethodActiveButTargetApplicationWindowPresentMeansStillOnScreen() {
        List<TargetWindowPresence.WindowDescriptor> windows = Arrays.asList(
                window(IME, TYPE_INPUT_METHOD, 1080, 900),
                app(TARGET));
        assertTrue(TargetWindowPresence.containsTargetApplicationWindow(TARGET, windows));
        assertTrue(TargetWindowPresence.isTargetPresent(TARGET, false, true, windows));
    }

    @Test
    public void systemOverlayActiveButTargetApplicationWindowPresentMeansStillOnScreen() {
        List<TargetWindowPresence.WindowDescriptor> windows = Arrays.asList(
                window("com.android.systemui", TYPE_SYSTEM, 1080, 120),
                app(TARGET));
        assertTrue(TargetWindowPresence.isTargetPresent(TARGET, false, true, windows));
    }

    @Test
    public void noTargetApplicationWindowMeansUserLeft() {
        List<TargetWindowPresence.WindowDescriptor> windows = Arrays.asList(
                app(LAUNCHER),
                window(IME, TYPE_INPUT_METHOD, 1080, 900));
        assertFalse(TargetWindowPresence.containsTargetApplicationWindow(TARGET, windows));
        assertFalse(TargetWindowPresence.isTargetPresent(TARGET, false, true, windows));
    }

    @Test
    public void inputMethodWindowReportingTargetPackageIsNotAnApplicationWindow() {
        List<TargetWindowPresence.WindowDescriptor> windows = Collections.singletonList(
                window(TARGET, TYPE_INPUT_METHOD, 1080, 900));
        assertFalse(TargetWindowPresence.isTargetPresent(TARGET, false, true, windows));
    }

    @Test
    public void activeRootOfTargetIsEnoughWithoutWindowList() {
        assertTrue(TargetWindowPresence.isTargetPresent(
                TARGET, true, false, Collections.emptyList()));
    }

    @Test
    public void unavailableWindowListAndNonTargetActiveRootIsNotPresent() {
        assertFalse(TargetWindowPresence.isTargetPresent(
                TARGET, false, false, Collections.singletonList(app(TARGET))));
    }

    @Test
    public void largestTargetApplicationWindowIsPreferredOverSmallTargetDialog() {
        List<TargetWindowPresence.WindowDescriptor> windows = Arrays.asList(
                window(IME, TYPE_INPUT_METHOD, 1080, 3000),
                window(TARGET, TargetWindowPresence.TYPE_APPLICATION, 600, 400),
                app(TARGET));
        assertEquals(2, TargetWindowPresence.indexOfLargestTargetApplicationWindow(
                TARGET, windows));
    }

    @Test
    public void emptyTargetOrNullListNeverMatches() {
        assertEquals(-1, TargetWindowPresence.indexOfLargestTargetApplicationWindow(
                "", Collections.singletonList(app(TARGET))));
        assertEquals(-1, TargetWindowPresence.indexOfLargestTargetApplicationWindow(TARGET, null));
        assertFalse(TargetWindowPresence.isTargetPresent(
                null, false, true, Collections.singletonList(app(TARGET))));
    }
}

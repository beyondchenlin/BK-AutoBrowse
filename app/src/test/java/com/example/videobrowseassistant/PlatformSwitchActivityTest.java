package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlatformSwitchActivityTest {
    @After
    public void cancelOutstandingRequest() {
        PlatformSwitchActivity.cancel();
    }

    @Test
    public void launchesOnlyOnceAfterTheWindowGainsFocus() {
        AtomicInteger launches = new AtomicInteger();
        PlatformSwitchActivity activity = requestLaunch(launches);

        activity.onWindowFocusChanged(false);
        assertEquals(0, launches.get());

        activity.onWindowFocusChanged(true);
        activity.onWindowFocusChanged(true);
        assertEquals(1, launches.get());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void cancelledRequestCannotLaunchAfterTheWindowGainsFocus() {
        AtomicInteger launches = new AtomicInteger();
        PlatformSwitchActivity activity = requestLaunch(launches);
        PlatformSwitchActivity.cancel();

        activity.onWindowFocusChanged(true);
        assertEquals(0, launches.get());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void olderWindowCannotConsumeNewerRequest() {
        AtomicInteger olderLaunches = new AtomicInteger();
        AtomicInteger newerLaunches = new AtomicInteger();
        PlatformSwitchActivity older = requestLaunch(olderLaunches);
        PlatformSwitchActivity newer = requestLaunch(newerLaunches);

        older.onWindowFocusChanged(true);
        newer.onWindowFocusChanged(true);

        assertEquals(0, olderLaunches.get());
        assertEquals(1, newerLaunches.get());
    }

    private PlatformSwitchActivity requestLaunch(AtomicInteger launches) {
        Application application = RuntimeEnvironment.getApplication();
        PlatformSwitchActivity.request(application, activity -> launches.incrementAndGet());
        Intent intent = Shadows.shadowOf(application).getNextStartedActivity();
        return Robolectric.buildActivity(PlatformSwitchActivity.class, intent).create().get();
    }
}

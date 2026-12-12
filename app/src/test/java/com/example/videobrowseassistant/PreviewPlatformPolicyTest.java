package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class PreviewPlatformPolicyTest {
    @Test
    public void fourResearchPlatformsArePresentButNotApproved() {
        Set<String> found = new HashSet<>();
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            found.add(platform.packageName);
            assertEquals(PreviewPlatformPolicy.Readiness.UNVERIFIED,
                    PreviewPlatformPolicy.readiness(platform.packageName));
            assertFalse(PreviewPlatformPolicy.isAutomaticPageApproved(platform.packageName));
        }
        assertEquals(new HashSet<>(Arrays.asList("com.ss.android.ugc.aweme", "com.smile.gifmaker",
                "tv.danmaku.bili", "com.xingin.xhs")), found);
    }

    @Test
    public void exactPhaseOneOrderAndDeferredWechat() {
        assertEquals(Arrays.asList(Platform.DOUYIN, Platform.KUAISHOU, Platform.BILIBILI, Platform.REDNOTE),
                Arrays.asList(PreviewPlatformPolicy.researchPlatforms()));
        assertEquals(PreviewPlatformPolicy.Readiness.UNSUPPORTED,
                PreviewPlatformPolicy.readiness("com.tencent.mm"));
        assertFalse(PreviewPlatformPolicy.isAutomaticPageApproved("com.tencent.mm"));
    }

    @Test
    public void unknownAndUnverifiedQueuesAreRejected() {
        assertEquals(PreviewPlatformPolicy.Readiness.UNSUPPORTED,
                PreviewPlatformPolicy.readiness("unknown.app"));
        assertFalse(PreviewPlatformPolicy.isAutomaticPageApproved(null));
        assertFalse(PreviewPlatformPolicy.isAutomaticTaskApproved(null));
        assertFalse(PreviewPlatformPolicy.isAutomaticTaskApproved(Collections.emptyList()));
        assertFalse(PreviewPlatformPolicy.isAutomaticTaskApproved(
                Arrays.asList("com.ss.android.ugc.aweme", "com.tencent.mm")));
    }

    @Test
    public void phaseOnePlatformsAreExecutableOnlyInTheDebugBuild() {
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            assertEquals(PreviewPlatformPolicy.Readiness.UNVERIFIED,
                    PreviewPlatformPolicy.readiness(platform.packageName));
            assertFalse(PreviewPlatformPolicy.isAutomaticPageApproved(platform.packageName));
            assertEquals(BuildConfig.DEBUG, PreviewPlatformPolicy.isInternalTestExecutable(platform.packageName));
            assertEquals(BuildConfig.DEBUG, EngagementPolicy.allowsAutomatedAction(platform.packageName,
                    "com.bk.autobrowse", EngagementPolicy.Action.COMMENT_SEND, true, 0, 1));
        }
        assertEquals(BuildConfig.DEBUG, PreviewPlatformPolicy.isInternalTestTaskExecutable(Arrays.asList(
                "com.ss.android.ugc.aweme", "com.smile.gifmaker",
                "tv.danmaku.bili", "com.xingin.xhs")));
        assertFalse(PreviewPlatformPolicy.isInternalTestExecutable("com.tencent.mm"));
        assertFalse(PreviewPlatformPolicy.isInternalTestExecutable("com.kuaishou.nebula"));
        assertFalse(PreviewPlatformPolicy.isInternalTestExecutable("unknown.app"));
        assertFalse(PreviewPlatformPolicy.isInternalTestExecutable(null));
        assertFalse(PreviewPlatformPolicy.isInternalTestTaskExecutable(null));
        assertFalse(PreviewPlatformPolicy.isInternalTestTaskExecutable(Collections.emptyList()));
        assertFalse(PreviewPlatformPolicy.isInternalTestTaskExecutable(
                Arrays.asList("com.ss.android.ugc.aweme", "com.tencent.mm")));
        assertFalse(PreviewPlatformPolicy.hasApprovedResearchPlatform());
    }
}

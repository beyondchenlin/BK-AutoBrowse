package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

public class EngagementPlanTest {
    @Test
    public void fiftyVideosGiveFiveToTenLikesAndFavorites() {
        assertEquals(5, EngagementPlan.likeFavoriteMinimum(50));
        assertEquals(10, EngagementPlan.likeFavoriteMaximum(50));
        boolean sawLow = false;
        boolean sawHigh = false;
        for (long seed = 0; seed < 500; seed++) {
            EngagementPlan.Plan plan = EngagementPlan.generate(50, new Random(seed));
            assertTrue("like " + plan.likeTarget, plan.likeTarget >= 5 && plan.likeTarget <= 10);
            assertTrue("favorite " + plan.favoriteTarget,
                    plan.favoriteTarget >= 5 && plan.favoriteTarget <= 10);
            sawLow |= plan.likeTarget == 5;
            sawHigh |= plan.likeTarget == 10;
        }
        assertTrue(sawLow && sawHigh);
    }

    @Test
    public void commentsAreOneOrTwoForTheWholeSessionAndNeverAboveThree() {
        boolean sawOne = false;
        boolean sawTwo = false;
        for (int total : new int[]{2, 5, 20, 50, 100, 300}) {
            for (long seed = 0; seed < 200; seed++) {
                EngagementPlan.Plan plan = EngagementPlan.generate(total, new Random(seed));
                assertTrue(plan.commentTarget == 1 || plan.commentTarget == 2);
                assertTrue(plan.commentTarget <= EngagementPlan.COMMENT_HARD_CAP);
                sawOne |= plan.commentTarget == 1;
                sawTwo |= plan.commentTarget == 2;
            }
        }
        assertTrue(sawOne && sawTwo);
    }

    @Test
    public void smallTotalsNeverExceedTotalVideos() {
        for (int total = 0; total <= 12; total++) {
            for (long seed = 0; seed < 100; seed++) {
                EngagementPlan.Plan plan = EngagementPlan.generate(total, new Random(seed));
                assertTrue(plan.likeTarget <= total);
                assertTrue(plan.favoriteTarget <= total);
                assertTrue(plan.commentTarget <= total);
                assertTrue(plan.likeTarget >= 0);
            }
        }
        assertEquals(0, EngagementPlan.generate(0, new Random(1)).commentTarget);
        assertEquals(1, EngagementPlan.generate(1, new Random(1)).commentTarget);
    }

    @Test
    public void ratioBoundsUseIntegerFloorAndCeil() {
        assertEquals(0, EngagementPlan.likeFavoriteMinimum(4));
        assertEquals(1, EngagementPlan.likeFavoriteMinimum(9));
        assertEquals(2, EngagementPlan.likeFavoriteMaximum(9));
        assertEquals(10, EngagementPlan.likeFavoriteMinimum(100));
        assertEquals(20, EngagementPlan.likeFavoriteMaximum(100));
        assertEquals(1, EngagementPlan.likeFavoriteMinimum(10));
        assertEquals(2, EngagementPlan.likeFavoriteMaximum(10));
    }

    @Test
    public void defaultFiveVideosAlwaysScheduleOneLikeAndOneFavorite() {
        for (long seed = 0; seed < 100; seed++) {
            EngagementPlan.Plan plan = EngagementPlan.generate(5, new Random(seed));
            assertEquals(1, plan.likeTarget);
            assertEquals(1, plan.favoriteTarget);
            assertTrue(plan.commentTarget >= 1 && plan.commentTarget <= 2);
        }
    }

    @Test
    public void ordinalsAreDistinctInRangeAndSpreadAcrossTheSession() {
        for (long seed = 0; seed < 300; seed++) {
            EngagementPlan.Plan plan = EngagementPlan.generate(50, new Random(seed));
            for (List<Integer> ordinals : Arrays.asList(plan.likeOrdinals, plan.favoriteOrdinals,
                    plan.commentOrdinals)) {
                assertEquals(ordinals.size(), new HashSet<>(ordinals).size());
                for (Integer ordinal : ordinals) {
                    assertTrue(ordinal >= 0 && ordinal < 50);
                }
            }
            // One pick per equal segment: with k likes, like i lies in segment i.
            int k = plan.likeTarget;
            for (int i = 0; i < k; i++) {
                int start = (int) ((long) i * 50 / k);
                int end = (int) ((long) (i + 1) * 50 / k);
                int ordinal = plan.likeOrdinals.get(i);
                assertTrue(ordinal >= start && ordinal < end);
            }
            // Two comments land in different halves of the session.
            if (plan.commentTarget == 2) {
                assertTrue(plan.commentOrdinals.get(0) < 25);
                assertTrue(plan.commentOrdinals.get(1) >= 25);
            }
        }
    }

    @Test
    public void sameSessionKeepsPlanAcrossReloadAndNewStartRedraws() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        List<String> queue = Arrays.asList("com.a", "com.b");
        SessionStore.start(preferences, queue, 25, 1000L, null, "");
        EngagementPlan.Plan first = EngagementPlan.loadOrCreate(preferences);
        assertEquals(50, first.totalVideos);
        for (int i = 0; i < 7; i++) {
            EngagementPlan.recordVideoCompleted(preferences);
        }
        // Simulate a rebuilt runner / revisit: read again from the same preferences.
        EngagementPlan.Plan again = EngagementPlan.loadOrCreate(preferences);
        assertEquals(first.likeOrdinals, again.likeOrdinals);
        assertEquals(first.favoriteOrdinals, again.favoriteOrdinals);
        assertEquals(first.commentOrdinals, again.commentOrdinals);
        assertEquals(first.likeTarget, again.likeTarget);
        assertEquals(first.commentTarget, again.commentTarget);
        assertEquals(7, EngagementPlan.currentVideoOrdinal(preferences));

        SessionStore.stop(preferences, "", true, 2000L);
        assertFalse(preferences.contains(EngagementPlan.KEY_LIKE_ORDINALS));
        assertEquals(0, EngagementPlan.completedVideos(preferences));

        SessionStore.start(preferences, queue, 25, 3000L, null, "");
        assertTrue(EngagementPlan.hasPlanFor(preferences, 3000L));
        assertFalse(EngagementPlan.hasPlanFor(preferences, 1000L));
    }

    @Test
    public void totalVideosUsesPerPlatformQuotasWhenFrozenPlanExists() {
        assertEquals(30, EngagementPlan.totalVideos(null, Arrays.asList("a", "b", "c"), 10));
        assertEquals(0, EngagementPlan.totalVideos(null, null, 10));

        InMemoryPreferences preferences = new InMemoryPreferences();
        String douyin = Platform.DOUYIN.packageName;
        String bilibili = Platform.BILIBILI.packageName;
        ResearchPlan plan = ResearchPlan.empty()
                .withQuota(douyin, 30).withSelected(douyin, true)
                .withQuota(bilibili, 20).withSelected(bilibili, true);
        SessionStore.start(preferences, plan, 1000L, ContentTargeting.Config.disabled(), "");
        assertEquals(50, EngagementPlan.loadOrCreate(preferences).totalVideos);
    }

    @Test
    public void runningSessionFromOlderBuildGetsOneStablePlan() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        SessionStore.start(preferences, Arrays.asList("a", "b"), 10, 1000L, null, "");
        SharedPreferences.Editor editor = preferences.edit();
        EngagementPlan.clearSession(editor);
        editor.apply();
        EngagementPlan.Plan drawn = EngagementPlan.loadOrCreate(preferences);
        assertEquals(20, drawn.totalVideos);
        EngagementPlan.Plan again = EngagementPlan.loadOrCreate(preferences);
        assertEquals(drawn.likeOrdinals, again.likeOrdinals);
        assertEquals(drawn.commentOrdinals, again.commentOrdinals);
    }

    @Test
    public void encodeDecodeRoundTrip() {
        List<Integer> values = Arrays.asList(1, 7, 42);
        assertEquals(values, EngagementPlan.decode(EngagementPlan.encode(values)));
        assertTrue(EngagementPlan.decode("x,,-3").isEmpty());
    }

    @Test
    public void describeUsesOneBasedHumanOrdinals() {
        EngagementPlan.Plan plan = new EngagementPlan.Plan(50, Arrays.asList(0, 12),
                Arrays.asList(), Arrays.asList(30));
        String text = EngagementPlan.describe(plan, true);
        assertTrue(text, text.contains("点赞 2 次（第 1、13 条）"));
        assertTrue(text, text.contains("收藏 0 次，"));
        assertTrue(text, text.contains("评论 1 次（第 31 条）"));
        assertTrue(EngagementPlan.describe(plan, false).endsWith("评论 0 次。"));
    }
}

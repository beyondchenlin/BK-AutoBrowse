package com.example.videobrowseassistant;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ResearchPlanTest {
    private static final String DOUYIN = Platform.DOUYIN.packageName;
    private static final String BILIBILI = Platform.BILIBILI.packageName;

    @Test
    public void independentCountsAndOrderRoundTrip() {
        ResearchPlan plan = ResearchPlan.empty().withSelected(DOUYIN, true)
                .withQuota(DOUYIN, 7).withSelected(BILIBILI, true)
                .withQuota(BILIBILI, 12).moveFirst(BILIBILI);
        ResearchPlan loaded = ResearchPlan.decode(plan.encode());
        assertEquals(Arrays.asList(BILIBILI, DOUYIN), loaded.order());
        assertEquals(19, loaded.total());
        assertEquals(7, loaded.quota(DOUYIN));
        assertEquals(12, loaded.quota(BILIBILI));
        assertEquals(0, loaded.uniformQuota());
    }

    @Test
    public void explicitSaveDoesNotCreateSessionOrChangeHistory() {
        InMemoryPreferences prefs = new InMemoryPreferences();
        prefs.edit().putInt(TaskStatsStore.KEY_COMPLETED_VIDEO_TASKS, 3)
                .putString(SessionKeys.SESSION_QUEUE, "existing").apply();
        ResearchPlan plan = ResearchPlan.empty().withSelected(BILIBILI, true);
        assertTrue(plan.save(prefs, "camera, composition"));
        assertEquals(5, ResearchPlan.load(prefs).total());
        assertFalse(SessionStore.isRunning(prefs));
        assertEquals("existing", prefs.getString(SessionKeys.SESSION_QUEUE, ""));
        assertEquals(3, prefs.getInt(TaskStatsStore.KEY_COMPLETED_VIDEO_TASKS, 0));
        assertEquals(ContentTargeting.sanitizeTerms("camera, composition"),
                prefs.getString(ContentTargeting.KEY_INCLUDE_TERMS, ""));
    }

    @Test
    public void overBudgetAndUnsupportedPackagesNeverBecomeSavedPlan() {
        InMemoryPreferences prefs = new InMemoryPreferences();
        ResearchPlan saved = ResearchPlan.empty().withSelected(DOUYIN, true);
        assertTrue(saved.save(prefs, "original"));
        ResearchPlan tooMany = saved.withQuota(DOUYIN, 100).withSelected(BILIBILI, true);
        assertFalse(tooMany.withinBudget());
        assertFalse(tooMany.save(prefs, "changed"));
        assertEquals(saved.encode(), ResearchPlan.load(prefs).encode());
        assertEquals("original", prefs.getString(ContentTargeting.KEY_INCLUDE_TERMS, ""));
        assertEquals(saved.encode(), saved.withSelected("com.tencent.mm", true).encode());
        assertEquals(saved.encode(), saved.withQuota(DOUYIN, -1).encode());
    }

    @Test
    public void legacySelectionIsFilteredAndExplicitEmptyStaysEmpty() {
        InMemoryPreferences prefs = new InMemoryPreferences();
        prefs.edit().putString(SessionKeys.SELECTED_PACKAGES, DOUYIN + ",com.tencent.mm," + BILIBILI)
                .putInt(SessionKeys.TASK_VIDEO_COUNT, 8)
                .putString(SessionKeys.TARGET_PACKAGE, DOUYIN).apply();
        ResearchPlan migrated = ResearchPlan.load(prefs);
        assertEquals(Arrays.asList(DOUYIN, BILIBILI), migrated.order());
        assertEquals(16, migrated.total());
        assertTrue(ResearchPlan.empty().save(prefs, ""));
        assertTrue(ResearchPlan.load(prefs).order().isEmpty());
        prefs.edit().remove(ResearchPlan.KEY).putString(SessionKeys.SELECTED_PACKAGES, "").apply();
        assertTrue(ResearchPlan.load(prefs).order().isEmpty());
    }

    @Test
    public void corruptOrFutureSchemaIsRejectedWithoutResurrectingLegacy() {
        InMemoryPreferences prefs = new InMemoryPreferences();
        prefs.edit().putString(SessionKeys.TARGET_PACKAGE, DOUYIN)
                .putString(ResearchPlan.KEY, "2|bad").apply();
        assertTrue(ResearchPlan.load(prefs).order().isEmpty());
        String raw = ResearchPlan.empty().withSelected(DOUYIN, true).encode();
        assertTrue(ResearchPlan.decode(raw.replace(DOUYIN + "=5", DOUYIN + "=101")).order().isEmpty());
        assertTrue(ResearchPlan.decode(raw.replace("1|" + DOUYIN, "1|" + DOUYIN + "," + DOUYIN))
                .order().isEmpty());
    }
}

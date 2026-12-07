package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class PageProbeEvidenceTest {
    private static PageStructure sample(boolean synthetic, boolean partial, String packageName) {
        PageStructure.Builder builder = new PageStructure.Builder();
        builder.add("android.widget.TextView", 0, 0, false, false);
        if (partial) {
            builder.incomplete();
        }
        return builder.build(packageName, "1.0 (3)", synthetic);
    }

    @Test
    public void reviewedRecordMatchesOfflineAuditSchema() throws Exception {
        PageStructure value = sample(false, false, "tv.danmaku.bili");
        JSONObject record = new JSONArray(PageProbeEvidence.export(value, "video", true)).getJSONObject(0);
        assertEquals(6, record.length());
        assertEquals("bilibili", record.getString("platform"));
        assertEquals("user_attested", record.getString("origin"));
        assertTrue(record.getBoolean("reviewed"));
        assertEquals("1.0 (3)", record.getString("version"));
        assertEquals(value.fingerprint, record.getString("fingerprint"));
        assertFalse(record.has("runtime_approved"));
    }

    @Test
    public void deferredWechatEvidenceCannotEnterPhaseOne() throws Exception {
        PageStructure value = sample(false, false, "com.tencent.mm");
        assertFalse(PageProbeEvidence.exportable(value));
        assertEquals("", PageProbeEvidence.export(value, "video", true));
        assertEquals(0, PageProbeEvidence.kinds("com.tencent.mm").length);
        assertTrue(PageProbeEvidence.export(sample(false, false, "tv.danmaku.bili"),
                "non_video", true).contains("bilibili"));
    }

    @Test
    public void syntheticPartialUnknownOrUnreviewedCannotExport() throws Exception {
        assertEquals("", PageProbeEvidence.export(sample(true, false, "tv.danmaku.bili"), "video", true));
        assertEquals("", PageProbeEvidence.export(sample(false, true, "tv.danmaku.bili"), "video", true));
        assertEquals("", PageProbeEvidence.export(sample(false, false, "unknown"), "video", true));
        assertEquals("", PageProbeEvidence.export(sample(false, false, "tv.danmaku.bili"), "video", false));
        assertEquals("", PageProbeEvidence.export(sample(false, false, "tv.danmaku.bili"), "moments", true));
    }
}

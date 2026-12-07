package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PageStructureTest {
    @Test
    public void unknownClassNamesDoNotEnterFingerprint() {
        PageStructure.Builder a = new PageStructure.Builder();
        PageStructure.Builder b = new PageStructure.Builder();
        a.add("arbitrary.private.name", 0, 0, false, false);
        b.add("different.private.name", 0, 0, false, false);
        PageStructure first = a.build("test", "1", true);
        PageStructure second = b.build("test", "1", true);
        assertEquals(first.fingerprint, second.fingerprint);
        assertTrue(first.fingerprint.matches("[a-f0-9]{64}"));
    }

    @Test
    public void structureDigestAndCountsChangeForDifferentLayout() {
        PageStructure.Builder a = new PageStructure.Builder();
        PageStructure.Builder b = new PageStructure.Builder();
        a.add("android.widget.TextView", 0, 0, false, false);
        b.add("android.widget.EditText", 0, 1, true, false);
        b.add("android.widget.ScrollView", 1, 0, false, true);
        PageStructure result = b.build("test", "1", true);
        assertNotEquals(a.build("test", "1", true).fingerprint, result.fingerprint);
        assertEquals(2, result.nodes);
        assertEquals(1, result.editable);
        assertEquals(1, result.scrollable);
        assertFalse(result.partial);
    }

    @Test
    public void truncationAndEmptyTreeAreExplicit() {
        PageStructure.Builder empty = new PageStructure.Builder();
        assertNull(empty.build("test", "1", true));
        PageStructure.Builder builder = new PageStructure.Builder();
        for (int i = 0; i < PageStructure.MAX_NODES + 10; i++) {
            builder.add("android.widget.TextView", 0, 0, false, false);
        }
        PageStructure result = builder.build("test", "1", true);
        assertEquals(PageStructure.MAX_NODES, result.nodes);
        assertTrue(result.partial);
        PageStructure.Builder wide = new PageStructure.Builder();
        wide.add("android.widget.FrameLayout", 0, PageStructure.MAX_CHILDREN + 1, false, false);
        assertTrue(wide.build("test", "1", true).partial);
    }
}

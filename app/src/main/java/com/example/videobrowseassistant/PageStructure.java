package com.example.videobrowseassistant;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** Bounded structural summary with optional test-only control metadata. */
final class PageStructure {
    static final int MAX_NODES = 160;
    static final int MAX_DEPTH = 10;
    static final int MAX_CHILDREN = 32;

    final String target;
    final String version;
    final boolean synthetic;
    final int nodes;
    final int editable;
    final int scrollable;
    final boolean partial;
    final String fingerprint;
    final PublicPageObservation observation;
    final String interactionControls;

    PageStructure(String target, String version, boolean synthetic, int nodes,
                  int editable, int scrollable, boolean partial, String fingerprint,
                  PublicPageObservation observation, String interactionControls) {
        this.target = target;
        this.version = version;
        this.synthetic = synthetic;
        this.nodes = nodes;
        this.editable = editable;
        this.scrollable = scrollable;
        this.partial = partial;
        this.fingerprint = fingerprint;
        this.observation = observation;
        this.interactionControls = interactionControls;
    }

    static final class Builder {
        private final StringBuilder shape = new StringBuilder();
        private int nodes;
        private int editable;
        private int scrollable;
        private boolean partial;
        private final PublicPageObservation.Builder semantic = new PublicPageObservation.Builder();

        boolean canVisit(int depth) {
            if (depth > MAX_DEPTH || nodes >= MAX_NODES) {
                partial = true;
                return false;
            }
            return true;
        }

        void add(CharSequence className, int depth, int children, boolean isEditable, boolean isScrollable) {
            if (!canVisit(depth)) {
                return;
            }
            nodes++;
            if (isEditable) {
                editable++;
            }
            if (isScrollable) {
                scrollable++;
            }
            if (children > MAX_CHILDREN) {
                partial = true;
            }
            shape.append(depth).append(':').append(bucket(className)).append(':')
                    .append(Math.min(Math.max(0, children), MAX_CHILDREN)).append(':')
                    .append(isEditable ? 'e' : '-').append(isScrollable ? 's' : '-').append(';');
        }

        void incomplete() {
            partial = true;
        }

        boolean mayReadActionDescriptions() {
            return !partial && editable == 0 && nodes > 0;
        }

        void observeControl(CharSequence description, CharSequence state) {
            semantic.observe(description, state);
        }

        void blockNonVideo() {
            semantic.block();
        }

        PageStructure build(String target, String version, boolean synthetic) {
            return build(target, version, synthetic, "");
        }

        PageStructure build(String target, String version, boolean synthetic, String interactionControls) {
            if (nodes == 0 || target == null || version == null || version.isEmpty()) {
                return null;
            }
            if (editable > 0) {
                semantic.block();
            }
            PublicPageObservation observation = semantic.finish(partial);
            String controls = !partial && observation.page != PublicPageObservation.Page.NON_VIDEO
                    ? interactionControls : "";
            return new PageStructure(target, version, synthetic, nodes, editable, scrollable,
                    partial, digest(shape.toString()), observation, controls);
        }
    }

    private static String bucket(CharSequence name) {
        if (name == null) {
            return "other";
        }
        switch (name.toString()) {
            case "android.widget.TextView":
                return "text";
            case "android.widget.Button":
            case "android.widget.ImageButton":
                return "button";
            case "android.widget.EditText":
                return "edit";
            case "android.widget.ImageView":
                return "image";
            case "android.widget.ScrollView":
            case "android.widget.ListView":
            case "androidx.recyclerview.widget.RecyclerView":
                return "list";
            case "android.widget.LinearLayout":
            case "android.widget.FrameLayout":
            case "android.view.ViewGroup":
                return "container";
            default:
                return "other";
        }
    }

    private static String digest(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64);
            for (byte b : bytes) {
                out.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

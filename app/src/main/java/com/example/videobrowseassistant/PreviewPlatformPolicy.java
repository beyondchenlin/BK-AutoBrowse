package com.example.videobrowseassistant;

import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/** Release readiness, separate from the list of known Android package identifiers. */
final class PreviewPlatformPolicy {
    enum Readiness {
        UNSUPPORTED,
        UNVERIFIED,
        VERIFIED
    }

    private PreviewPlatformPolicy() {
    }

    static Platform[] researchPlatforms() {
        return new Platform[]{Platform.DOUYIN, Platform.KUAISHOU,
                Platform.BILIBILI, Platform.REDNOTE};
    }

    static Readiness readiness(String packageName) {
        if (packageName != null) {
            for (Platform platform : researchPlatforms()) {
                if (platform.packageName.equals(packageName)) {
                    // No real-platform page has passed the required release validation yet.
                    return Readiness.UNVERIFIED;
                }
            }
        }
        return Readiness.UNSUPPORTED;
    }

    /**
     * Internal-test execution for the four phase-one packages only.
     * This is not release acceptance: {@link #readiness} stays {@link Readiness#UNVERIFIED}
     * and {@link #isAutomaticPageApproved} stays false until a platform is {@link Readiness#VERIFIED}.
     * WeChat, Channels and any other package stay refused.
     */
    static boolean isInternalTestExecutable(String packageName) {
        if (!BuildConfig.DEBUG || packageName == null) {
            return false;
        }
        for (Platform platform : researchPlatforms()) {
            if (platform.packageName.equals(packageName)) {
                return true;
            }
        }
        return false;
    }

    /** A user-started queue is executable only when every package is an internal-test platform. */
    static boolean isInternalTestTaskExecutable(List<String> packages) {
        if (packages == null || packages.isEmpty()) {
            return false;
        }
        for (String packageName : packages) {
            if (!isInternalTestExecutable(packageName)) {
                return false;
            }
        }
        return true;
    }

    static boolean hasApprovedResearchPlatform() {
        for (Platform platform : researchPlatforms()) {
            if (isAutomaticPageApproved(platform.packageName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Release acceptance. Stays false while readiness is {@link Readiness#UNVERIFIED}.
     * Comment capture and draft fill keep this gate so an internal test cannot send, or even
     * read and fill, a comment by itself.
     */
    static boolean isAutomaticPageApproved(String packageName) {
        return readiness(packageName) == Readiness.VERIFIED;
    }

    /**
     * Returns a content identity only when the bounded semantic inspector recognizes a feed.
     * Platform release approval remains a separate gate and is not changed by this classifier.
     */
    static String verifiedContentId(AccessibilityNodeInfo root, String packageName) {
        PageStateClassifier.Result result = AccessibilityPageInspector.inspect(root, packageName);
        return result.hasStableContentId() ? result.contentId : "";
    }

    static boolean isAutomaticTaskApproved(List<String> packages) {
        if (packages == null || packages.isEmpty()) {
            return false;
        }
        for (String packageName : packages) {
            if (!isAutomaticPageApproved(packageName)) {
                return false;
            }
        }
        return true;
    }
}

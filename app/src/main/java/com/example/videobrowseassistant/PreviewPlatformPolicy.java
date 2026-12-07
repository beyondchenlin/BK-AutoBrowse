package com.example.videobrowseassistant;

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
                Platform.REDNOTE, Platform.WECHAT_CHANNELS};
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

    static boolean isAutomaticPageApproved(String packageName) {
        return readiness(packageName) == Readiness.VERIFIED;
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

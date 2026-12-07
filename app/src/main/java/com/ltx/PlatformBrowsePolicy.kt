package com.ltx

/**
 * Four-platform, explicit opt-in guard for user-initiated content browsing.
 * No automatic likes, comments, follows or messages.
 *
 * Pure policy logic is intentionally kept independent of Android so that it
 * can be exercised by local unit tests.
 */
object PlatformBrowsePolicy {
    data class Target(val label: String, val packageName: String)

    val targets: List<Target> = listOf(
        Target("抖音", "com.ss.android.ugc.aweme"),
        Target("快手", "com.smile.gifmaker"),
        Target("微信视频号", "com.tencent.mm"),
        Target("小红书", "com.xingin.xhs")
    )

    /** Only a Finder-specific WeChat window is eligible, never the chat launcher. */
    fun isWechatFinderWindow(windowClassName: String?): Boolean {
        if (windowClassName.isNullOrBlank()) return false
        return windowClassName.contains("finder", ignoreCase = true) &&
            !windowClassName.contains("LauncherUI", ignoreCase = true)
    }

    const val MAX_SESSION_MS: Long = 30L * 60L * 1000L
    const val MAX_SLIDE_ATTEMPTS: Int = 100

    fun isAllowedPackage(enabled: Boolean, selectedPackages: Set<String>, packageName: String?): Boolean {
        if (!enabled) return true // Keep the original AutoSlide behaviour by default.
        return packageName != null &&
            targets.any { it.packageName == packageName } &&
            selectedPackages.contains(packageName)
    }

    fun withinBudget(elapsedMillis: Long, attempts: Int): Boolean =
        elapsedMillis >= 0 &&
            elapsedMillis < MAX_SESSION_MS &&
            attempts >= 0 &&
            attempts < MAX_SLIDE_ATTEMPTS

    /** Minimum 10 seconds per video in opt-in scope mode. Never an unbounded rapid loop. */
    fun intervalSeconds(mode: Int, fixedSeconds: Int, minSeconds: Int, maxSeconds: Int): IntRange {
        return when (mode) {
            PAUSE_MODE_FIXED -> {
                val s = fixedSeconds.coerceIn(10, 30)
                s..s
            }
            PAUSE_MODE_RANDOM -> {
                val a = minSeconds.coerceIn(10, 30)
                val b = maxSeconds.coerceIn(10, 30)
                minOf(a, b)..maxOf(a, b)
            }
            else -> 10..30
        }
    }
}

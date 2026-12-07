package com.ltx

import android.content.Context
import android.content.SharedPreferences
import android.view.accessibility.AccessibilityNodeInfo

/** Local-only preferences and narrowly scoped video-page check. */
object PlatformBrowseSettings {
    private const val KEY_ENABLED = "bk_browse_scope_enabled"
    private const val KEY_SELECTED = "bk_browse_target_packages"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun selected(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_SELECTED, emptySet())?.toSet() ?: emptySet()

    fun set(context: Context, enabled: Boolean, requested: Set<String>) {
        val validated = requested.intersect(PlatformBrowsePolicy.targets.map { it.packageName }.toSet())
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, enabled && validated.isNotEmpty())
            .putStringSet(KEY_SELECTED, validated)
            .apply()
    }

    /**
     * WeChat contains private chats. A package match is not enough for the
     * Video Channels tab: require multiple visible video-feed cues.
     *
     * This is deliberately conservative: unknown/self-drawn pages are blocked.
     * Content is inspected in memory only; nothing is logged or uploaded.
     */
    fun isWechatVideoFeed(root: AccessibilityNodeInfo?, windowClassName: String?): Boolean {
        if (root == null || root.packageName?.toString() != "com.tencent.mm") return false
        if (!PlatformBrowsePolicy.isWechatFinderWindow(windowClassName)) return false
        var sawFeedContext = false
        var sawEngagementControls = false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var count = 0
        while (queue.isNotEmpty() && count < 300) {
            val node = queue.removeFirst()
            count++
            val str = listOf(node.text?.toString().orEmpty(), node.contentDescription?.toString().orEmpty())
                .joinToString(" ")
            if (str.contains("视频号") || str.contains("推荐") || str.contains("关注")) {
                sawFeedContext = true
            }
            if (str.contains("评论") || str.contains("点赞") || str.contains("转发")) {
                sawEngagementControls = true
            }
            for (index in 0 until node.childCount.coerceAtMost(60)) {
                node.getChild(index)?.let { queue.addLast(it) }
            }
        }
        return sawFeedContext && sawEngagementControls
    }
}

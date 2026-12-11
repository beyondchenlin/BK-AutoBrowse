package com.example.videobrowseassistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AssociatedLaunchPromptPolicyTest {
    @Test
    public void associatedStartPromptForXiaohongshuIsRecognized() {
        assertTrue(AssociatedLaunchPromptPolicy.looksLikeOpenTargetPrompt(
                "“BK智能浏览助手”想要打开“小红书”\n拒绝\n允许", "小红书"));
        assertTrue(AssociatedLaunchPromptPolicy.isAllowOpenButton("允许"));
        assertTrue(AssociatedLaunchPromptPolicy.isAllowOpenButton("始终允许"));
    }

    @Test
    public void unrelatedPermissionOrOtherAppIsNotClicked() {
        assertFalse(AssociatedLaunchPromptPolicy.looksLikeOpenTargetPrompt(
                "允许访问位置信息\n拒绝\n允许", "小红书"));
        assertFalse(AssociatedLaunchPromptPolicy.looksLikeOpenTargetPrompt(
                "“BK智能浏览助手”想要打开“抖音”\n允许", "小红书"));
        assertFalse(AssociatedLaunchPromptPolicy.isAllowOpenButton("拒绝"));
        assertFalse(AssociatedLaunchPromptPolicy.isAllowOpenButton("同意"));
    }
}

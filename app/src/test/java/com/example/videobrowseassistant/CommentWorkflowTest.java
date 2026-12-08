package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicBoolean;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CommentWorkflowTest {
    @Test
    public void fillsOnlyTheFocusedEditableFieldAndNeverInvokesSend() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        EditText unfocused = new EditText(activity);
        unfocused.setText("保持原文");
        EditText focused = new EditText(activity);
        focused.setText("旧草稿");
        Button send = new Button(activity);
        AtomicBoolean sendInvoked = new AtomicBoolean(false);
        send.setOnClickListener(view -> sendInvoked.set(true));
        root.addView(unfocused, new LinearLayout.LayoutParams(-1, -2));
        root.addView(focused, new LinearLayout.LayoutParams(-1, -2));
        root.addView(send, new LinearLayout.LayoutParams(-1, -2));
        activity.setContentView(root);

        root.setFocusableInTouchMode(true);
        root.requestFocus();
        assertTrue(focused.requestFocus());
        assertTrue(focused.isFocused());
        root.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST));
        root.layout(0, 0, 480, root.getMeasuredHeight());

        AccessibilityNodeInfo unfocusedNode = unfocused.createAccessibilityNodeInfo();
        AccessibilityNodeInfo focusedNode = focused.createAccessibilityNodeInfo();
        // Robolectric does not calculate window visibility for detached test roots.
        unfocusedNode.setVisibleToUser(true);
        focusedNode.setVisibleToUser(true);
        assertFalse(unfocusedNode.isFocused());
        assertTrue(focusedNode.isVisibleToUser());
        assertTrue(focusedNode.isEditable());
        assertTrue(focusedNode.isFocused());
        Shadows.shadowOf(focusedNode).setOnPerformActionListener((action, arguments) -> {
            if (action != AccessibilityNodeInfo.ACTION_SET_TEXT) {
                return false;
            }
            focused.setText(arguments.getCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE));
            return true;
        });
        assertTrue(CommentWorkflow.setTextOnFocusedEditableNode(
                focusedNode, "用户选定的评论草稿"));
        assertFalse(CommentWorkflow.setTextOnFocusedEditableNode(
                unfocused.createAccessibilityNodeInfo(), "不应写入未聚焦字段"));

        assertEquals("保持原文", unfocused.getText().toString());
        assertEquals("用户选定的评论草稿", focused.getText().toString());
        assertFalse("填入草稿不得触发发送按钮", sendInvoked.get());
        activity.finish();
    }

    @Test
    public void missingFocusOrEmptyDraftFailsClosed() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout root = new LinearLayout(activity);
        root.setFocusableInTouchMode(true);
        EditText input = new EditText(activity);
        input.setText("保持原文");
        root.addView(input, new LinearLayout.LayoutParams(-1, -2));
        activity.setContentView(root);
        root.requestFocus();
        root.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST));
        root.layout(0, 0, 480, root.getMeasuredHeight());

        AccessibilityNodeInfo inputNode = input.createAccessibilityNodeInfo();
        assertFalse(inputNode.isFocused());
        assertFalse(CommentWorkflow.setTextOnFocusedEditableNode(inputNode, "不应填入"));
        assertEquals("保持原文", input.getText().toString());
        assertFalse(CommentWorkflow.setTextOnFocusedEditableNode(null, "草稿"));
        assertFalse(CommentWorkflow.setTextOnFocusedEditableNode(
                root.createAccessibilityNodeInfo(), ""));
        activity.finish();
    }

    @Test
    public void captureIsBoundToTheExpectedForegroundPackage() {
        AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
        node.setPackageName("com.example.videobrowseassistant");

        assertTrue(CommentWorkflow.isPackageRoot(node, "com.example.videobrowseassistant"));
        assertFalse(CommentWorkflow.isPackageRoot(node, "com.tencent.mm"));
        assertFalse(CommentWorkflow.isPackageRoot(node, null));
        assertFalse(CommentWorkflow.isPackageRoot(null, "com.example.videobrowseassistant"));
        ContentScanner.recycle(node);
    }
}

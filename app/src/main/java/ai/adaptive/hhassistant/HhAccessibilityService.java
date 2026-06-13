package ai.adaptive.hhassistant;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class HhAccessibilityService extends AccessibilityService {
    private long lastActionAt = 0L;
    private String lastVacancy = "";
    private final Set<String> clickedVacancies = new HashSet<>();

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        if (!prefs.getBoolean(MainActivity.PENDING_ENABLED, false)) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        long now = System.currentTimeMillis();
        if (now - lastActionAt < 1200) return;

        String vacancy = prefs.getString(MainActivity.PENDING_VACANCY, "");
        String cover = prefs.getString(MainActivity.PENDING_COVER, "");
        if (!vacancy.equals(lastVacancy)) {
            lastVacancy = vacancy;
            lastActionAt = 0L;
        }

        if (cover != null && !cover.isEmpty() && fillFirstEditable(root, cover)) {
            lastActionAt = now;
            return;
        }

        if (!clickedVacancies.contains(vacancy) && clickFirst(root, Arrays.asList("Откликнуться", "Отклик", "Respond", "Apply"))) {
            clickedVacancies.add(vacancy);
            lastActionAt = now;
        }
        // Финальную кнопку отправки намеренно не нажимаем: пользователь подтверждает сам.
    }

    @Override public void onInterrupt() { }

    private boolean clickFirst(AccessibilityNodeInfo node, List<String> labels) {
        if (node == null) return false;
        CharSequence text = node.getText();
        CharSequence desc = node.getContentDescription();
        String haystack = ((text == null ? "" : text.toString()) + " " + (desc == null ? "" : desc.toString())).toLowerCase();
        for (String label : labels) {
            if (haystack.contains(label.toLowerCase()) && click(node)) return true;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (clickFirst(node.getChild(i), labels)) return true;
        }
        return false;
    }

    private boolean click(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = node;
        while (current != null) {
            if (current.isClickable() && current.isEnabled()) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            current = current.getParent();
        }
        return false;
    }

    private boolean fillFirstEditable(AccessibilityNodeInfo node, String text) {
        if (node == null) return false;
        if (node.isEditable() && node.isEnabled()) {
            CharSequence currentText = node.getText();
            if (currentText != null && currentText.length() > 0) return false;
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (fillFirstEditable(node.getChild(i), text)) return true;
        }
        return false;
    }
}

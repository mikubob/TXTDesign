package txteditor.android;

import txteditor.core.EditorModel;
import txteditor.core.TextCodec;

/** Maps the platform's final text to one shared-core edit, including an IME commit. */
final class TextEdits {
    private TextEdits() { }

    static int boundary(String text, int offset, boolean forward) {
        int i = Math.max(0, Math.min(offset, text.length()));
        if (i > 0 && i < text.length() && Character.isHighSurrogate(text.charAt(i - 1))
                && Character.isLowSurrogate(text.charAt(i))) return forward ? i + 1 : i - 1;
        return i;
    }

    /** 平台文本本身就干净（无孤立代理项、无 \r）时为 true，此时核心文本与视图逐字一致。 */
    static boolean plain(String text) {
        int i = 0, length = text.length();
        while (i < length) {
            char c = text.charAt(i);
            if (c == '\r') return false;
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= length || !Character.isLowSurrogate(text.charAt(i + 1))) return false;
                i += 2;
            } else if (Character.isLowSurrogate(c)) return false;
            else i++;
        }
        return true;
    }

    /** 没有孤立代理项、也没有 \r 时直接复用平台给的字符串，省掉一次全文复制与规范化。 */
    static String committedText(String text) {
        if (plain(text)) return text;
        int length = text.length();
        StringBuilder valid = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < length && Character.isLowSurrogate(text.charAt(i + 1))) {
                    valid.append(c).append(text.charAt(++i));
                }
            } else if (!Character.isLowSurrogate(c)) valid.append(c);
        }
        return TextCodec.normalize(valid.toString());
    }

    /** 与 committedText(text.substring(0, end)).length() 等价，但不复制子串、也不规范化整段。 */
    private static int committedLength(String text, int end) {
        int out = 0;
        for (int i = 0; i < end; i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < end && Character.isLowSurrogate(text.charAt(i + 1))) { out += 2; i++; }
            } else if (c == '\r') {
                if (i + 1 < end && text.charAt(i + 1) == '\n') i++;
                out++;
            } else if (!Character.isLowSurrogate(c)) out++;
        }
        return out;
    }

    /**
     * 已贴色区间在同一次编辑之后的新位置。规则与 SpannableStringBuilder 对
     * SPAN_EXCLUSIVE_EXCLUSIVE 的平移一致，保证跟踪窗口始终覆盖仍然挂着的 span。
     */
    static int[] shiftRange(int from, int to, int start, int oldEnd, int newEnd) {
        int delta = newEnd - oldEnd;
        int a = Math.max(0, from), b = Math.max(a, to);
        if (oldEnd <= a) {                    // 编辑完全落在窗口之前，整体平移
            a = Math.max(0, a + delta);
            b = Math.max(a, b + delta);
        } else if (start < b) {               // 与窗口相交：起点可能被推到编辑起点，末端随增删伸缩
            a = Math.max(0, Math.min(a, start));
            b = Math.max(a, b + delta);
        }
        return new int[]{a, b};
    }

    /**
     * 把平台文本落到核心；返回 {start, oldEnd, newEnd}（UTF-16，相对替换前的文本），
     * 供增量高亮直接使用。文本没有变化时返回 null。
     */
    static int[] commit(EditorModel model, String platformText, int selectionStart, int selectionEnd) {
        String next = committedText(platformText);
        String old = model.getText();
        int start = 0;
        while (start < old.length() && start < next.length() && old.charAt(start) == next.charAt(start)) start++;
        start = Math.min(boundary(old, start, false), boundary(next, start, false));
        int endOld = old.length(), endNew = next.length();
        while (endOld > start && endNew > start && old.charAt(endOld - 1) == next.charAt(endNew - 1)) {
            endOld--; endNew--;
        }
        if (boundary(old, endOld, true) != endOld || boundary(next, endNew, true) != endNew) {
            endOld++; endNew++;
        }
        int[] change = null;
        if (!old.equals(next)) {
            model.replace(start, endOld, next.substring(start, endNew));
            change = new int[]{start, endOld, endNew};
        }
        int rawStart = boundary(platformText, Math.min(selectionStart, selectionEnd), false);
        int rawEnd = boundary(platformText, Math.max(selectionStart, selectionEnd), true);
        int a = boundary(next, committedLength(platformText, rawStart), false);
        int b = boundary(next, committedLength(platformText, rawEnd), true);
        model.setSelection(a, b);
        return change;
    }
}

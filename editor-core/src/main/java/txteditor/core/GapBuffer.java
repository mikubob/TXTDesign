package txteditor.core;

/** UTF-16 storage; callers enforce Unicode boundaries. */
public final class GapBuffer implements CharSequence {
    private char[] data = new char[32];
    private int gapStart;
    private int gapEnd = data.length;

    public int length() { return data.length - (gapEnd - gapStart); }

    public char charAt(int index) {
        if (index < 0 || index >= length()) throw new IndexOutOfBoundsException("index: " + index);
        return data[index < gapStart ? index : index + gapEnd - gapStart];
    }

    /** 按间隙分成左右两段直接拷字符，只有跨间隙时才需要拼一次。 */
    public String subSequence(int start, int end) {
        checkRange(start, end);
        int length = end - start;
        if (start >= gapStart) return new String(data, start + gapEnd - gapStart, length);
        if (end <= gapStart) return new String(data, start, length);
        char[] result = new char[length];
        int head = gapStart - start;
        System.arraycopy(data, start, result, 0, head);
        System.arraycopy(data, gapEnd, result, head, end - gapStart);
        return new String(result);
    }

    public void replace(int start, int end, String text) {
        checkRange(start, end);
        if (text == null) throw new NullPointerException("text");
        moveGap(start);
        gapEnd += end - start;
        if (text.length() > gapEnd - gapStart) grow(text.length());
        text.getChars(0, text.length(), data, gapStart);
        gapStart += text.length();
        checkInvariant();
    }

    /** 新数组 + 两次 arraycopy：旧数组只搬正文两段，间隙本身不必搬运。 */
    private void grow(int needed) {
        int capacity = Math.max(data.length * 2, length() + needed + 32);
        char[] grown = new char[capacity];
        int tail = data.length - gapEnd;
        System.arraycopy(data, 0, grown, 0, gapStart);
        System.arraycopy(data, gapEnd, grown, capacity - tail, tail);
        gapEnd = capacity - tail;
        data = grown;
    }

    private void moveGap(int position) {
        if (position == gapStart) return;
        if (position < gapStart) {
            int count = gapStart - position;
            System.arraycopy(data, position, data, gapEnd - count, count);
            gapEnd -= count;
        } else {
            int count = position - gapStart;
            System.arraycopy(data, gapEnd, data, gapStart, count);
            gapEnd += count;
        }
        gapStart = position;
    }

    private void checkRange(int start, int end) {
        if (start < 0 || end < start || end > length()) throw new IndexOutOfBoundsException(start + ".." + end);
    }

    void checkInvariant() {
        if (gapStart < 0 || gapStart > gapEnd || gapEnd > data.length) throw new AssertionError("invalid gap");
    }

    @Override public String toString() { return subSequence(0, length()); }
}

package txteditor.core;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Shared encoding rules without filesystem or platform dependencies. */
public final class TextCodec {
    private TextCodec() { }

    public static final int FILE_LIMIT_BYTES = 16 * 1024 * 1024;
    public static final int STYLING_LIMIT_BYTES = 2 * 1024 * 1024;

    /** 累计 [from, to) 的 UTF-8 字节数；超过 limit 立即返回 limit + 1。 */
    public static int utf8Length(CharSequence text, int from, int to, int limit) {
        int bytes = 0;
        for (int i = from; i < to; i++) {
            char ch = text.charAt(i);
            if (Character.isHighSurrogate(ch)) { bytes += 4; i++; }
            else bytes += ch <= 0x7f ? 1 : ch <= 0x7ff ? 2 : 3;
            if (bytes > limit) return limit + 1;
        }
        return bytes;
    }

    /** 用于已验证且换行已统一的编辑快照，超过预算即停止扫描。 */
    public static boolean exceedsUtf8Limit(CharSequence text, int limit) {
        if (text.length() > limit) return true;
        return utf8Length(text, 0, text.length(), limit) > limit;
    }

    /**
     * 合法性校验与换行统一合成一遍扫描；整串没有 {@code \r} 且代理项完整时直接返回原串，
     * 不给每次按键都造一个新字符串（Java 8 的 {@code replace} 还会先编译正则）。
     */
    public static String normalize(String text) {
        if (text == null) throw new NullPointerException("text");
        int length = text.length(), i = 0;
        while (i < length) {
            char c = text.charAt(i);
            if (c == '\r' || Character.isLowSurrogate(c)) break;
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= length || !Character.isLowSurrogate(text.charAt(i + 1))) break; // 交给慢路径报同一个错
                i += 2;
            } else i++;
        }
        return i == length ? text : rewrite(text, i);
    }

    /** 从 from 起重写一遍，顺带校验后面剩下的代理项。 */
    private static String rewrite(String text, int from) {
        StringBuilder out = new StringBuilder(text.length()).append(text, 0, from);
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(i + 1)))
                    throw new IllegalArgumentException("文本包含不完整的 UTF-16 代理项");
                out.append(c).append(text.charAt(++i));
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException("文本包含不完整的 UTF-16 代理项");
            } else if (c == '\r') {
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                out.append('\n');
            } else out.append(c);
        }
        return out.toString();
    }

    public static String decodeUtf8(byte[] bytes) throws CharacterCodingException {
        String text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString();
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        return normalize(text);
    }

    public static byte[] encodeUtf8(String text) throws CharacterCodingException {
        ByteBuffer bytes = StandardCharsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(normalize(text)));
        byte[] result = new byte[bytes.remaining()];
        bytes.get(result);
        return result;
    }

    public static void validateUnicode(String text) {
        if (text == null) throw new NullPointerException("text");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i >= text.length() || !Character.isLowSurrogate(text.charAt(i)))
                    throw new IllegalArgumentException("文本包含不完整的 UTF-16 代理项");
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException("文本包含不完整的 UTF-16 代理项");
            }
        }
    }
}

package txteditor.android;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import txteditor.core.SessionSnapshot;
import txteditor.core.TextCodec;

/** 草稿字节格式：共享 SessionSnapshot 加安卓侧的 SAF URI。 */
final class DraftFormat {
    private DraftFormat() { }

    /** 版本 3 追加原文件校验值；旧草稿仍可恢复。 */
    private static final int VERSION = 3;

    static final class Decoded {
        final SessionSnapshot snapshot;
        final String uri, fingerprint;
        Decoded(SessionSnapshot snapshot, String uri, String fingerprint) {
            this.snapshot = snapshot; this.uri = uri; this.fingerprint = fingerprint;
        }
    }

    // 字段顺序沿用旧 Draft 格式，升级前写下的草稿仍能恢复。
    static void write(DataOutputStream out, SessionSnapshot snapshot, String uri) throws IOException {
        write(out, snapshot, uri, "");
    }

    static void write(DataOutputStream out, SessionSnapshot snapshot, String uri, String fingerprint) throws IOException {
        out.writeInt(VERSION);
        writeString(out, snapshot.text); writeString(out, snapshot.savedText); writeString(out, uri);
        writeString(out, snapshot.fileName); writeString(out, snapshot.pattern); writeString(out, snapshot.replacement);
        out.writeInt(snapshot.selectionStart); out.writeInt(snapshot.selectionEnd); out.writeInt(snapshot.scroll);
        out.writeBoolean(snapshot.searchOpen);
        writeString(out, snapshot.language); out.writeInt(snapshot.viewMode);
        writeString(out, fingerprint);
    }

    static Decoded read(DataInputStream in, long byteLength) throws IOException {
        Reader fields = new Reader(in, byteLength);
        fields.consume(Integer.BYTES);
        int version = in.readInt();
        if (version < 1 || version > VERSION) throw new IOException("草稿版本不支持");
        String text = fields.readString(); String saved = fields.readString(); String uri = fields.readString();
        String name = fields.readString(); String pattern = fields.readString(); String replacement = fields.readString();
        fields.consume(3 * Integer.BYTES + 1);
        int start = in.readInt(); int end = in.readInt(); int scroll = in.readInt(); boolean search = in.readBoolean();
        String language = "PLAIN";
        int viewMode = 0;
        if (version >= 2) {
            language = fields.readString();
            fields.consume(Integer.BYTES);
            viewMode = in.readInt() == 1 ? 1 : 0;
        }
        return new Decoded(new SessionSnapshot(text, saved, name, start, end, scroll, pattern, replacement, search,
                language, viewMode), uri, version >= 3 ? fields.readString() : "");
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = TextCodec.encodeUtf8(value); out.writeInt(bytes.length); out.write(bytes);
    }

    /** 按已打开文件的实际字节数检查长度；草稿允许保留超过保存上限的编辑内容。 */
    private static final class Reader {
        private final DataInputStream in;
        private long remaining;

        Reader(DataInputStream in, long byteLength) {
            this.in = in;
            remaining = byteLength;
        }

        void consume(int length) throws IOException {
            if (length < 0 || length > remaining) throw new IOException("草稿字段长度无效");
            remaining -= length;
        }

        String readString() throws IOException {
            consume(Integer.BYTES);
            int length = in.readInt();
            consume(length);
            byte[] bytes = new byte[length];
            in.readFully(bytes);
            return TextCodec.decodeUtf8(bytes);
        }
    }
}

package txteditor.android;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.recyclerview.widget.RecyclerView;
import java.util.Locale;
import txteditor.core.TextKeys;
import txteditor.core.text.LanguageId;
import txteditor.core.text.SyntaxHighlighter;
import txteditor.core.text.TokenSink;
import txteditor.core.text.TokenType;
import txteditor.core.text.md.MdDocument;
import txteditor.core.text.md.MdParser;
import txteditor.core.text.md.MdSpan;

/** Markdown 预览：一个块一项，长文只测量可视块。只读，覆盖标题/段落/列表/引用/代码/表格/分割线。 */
final class MarkdownAdapter extends RecyclerView.Adapter<MarkdownAdapter.Holder> {
    private static final int BLOCK = 0, CODE = 1, RULE = 2;
    private final Context context;
    private final LayoutInflater inflater;
    private MdDocument doc;
    private boolean tooLarge, closed;
    private final java.util.function.IntConsumer locate;
    /** 代码块词法在单线程里排队；主线程只负责把结果贴成 span。 */
    private final java.util.concurrent.ExecutorService lexer = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    /** 只在 worker 线程访问。 */
    private SyntaxHighlighter engine = new SyntaxHighlighter();
    private final TokenSink sink = new TokenSink();

    MarkdownAdapter(Context context, java.util.function.IntConsumer locate) {
        this.context = context;
        this.locate = locate;
        this.inflater = LayoutInflater.from(context);
    }

    void shutdown() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        lexer.shutdownNow();
    }

    private boolean serif;

    void setSerif(boolean serif) {
        if (this.serif == serif) return;
        this.serif = serif;
        notifyItemRangeChanged(0, getItemCount());
    }

    MdDocument document() { return doc; }

    void setDocument(MdDocument value) { setDocument(value, false); }

    void showTooLarge() { setDocument(null, true); }

    private void setDocument(MdDocument value, boolean limited) {
        // 整篇换文档：位置全部重排，按"先清空再插入"通知，比 notifyDataSetChanged 精确。
        int before = getItemCount();
        doc = value;
        tooLarge = limited;
        int after = getItemCount();
        if (before > 0) notifyItemRangeRemoved(0, before);
        if (after > 0) notifyItemRangeInserted(0, after);
    }

    @Override public int getItemCount() { return tooLarge ? 1 : doc == null ? 0 : doc.count() + (doc.isPlain() ? 1 : 0); }

    @Override public int getItemViewType(int position) {
        if (tooLarge || doc.isPlain()) return BLOCK;
        byte type = doc.type(position);
        if (type == MdDocument.CODE || type == MdDocument.TABLE) return CODE;
        return type == MdDocument.RULE ? RULE : BLOCK;
    }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        int layout = viewType == CODE ? R.layout.preview_code : viewType == RULE ? R.layout.preview_rule : R.layout.preview_block;
        return new Holder(inflater.inflate(layout, parent, false), this);
    }

    @Override public void onBindViewHolder(Holder holder, int position) {
        TextView text = holder.text;
        if (text == null) return; // 分割线只有 1 dp，不参与点击。
        boolean clickable = !tooLarge && !doc.isPlain();
        text.setMovementMethod(text.isTextSelectable() ? android.text.method.ArrowKeyMovementMethod.getInstance() : null);
        text.setOnClickListener(clickable ? holder.click : null);
        text.setClickable(clickable);
        text.setMinHeight(clickable ? dp(48) : 0);
        // 回收复用：字号、字重、缩进每项都显式复位。
        text.setTypeface(serif ? Typeface.SERIF : Typeface.DEFAULT);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        text.setPadding(0, dp(4), 0, dp(4));
        if (tooLarge) {
            text.setText(TextKeys.STYLING_TOO_LARGE);
            return;
        }
        if (doc.isPlain()) {
            text.setText(position == 0 ? TextKeys.PREVIEW_NODE_LIMIT : doc.source(position - 1));
            return;
        }
        switch (doc.type(position)) {
            case MdDocument.HEADING: heading(text, position); break;
            case MdDocument.CODE: code(text, position); break;
            case MdDocument.TABLE: table(text, position); break;
            case MdDocument.QUOTE: quote(text, position); break;
            case MdDocument.LIST_ITEM: listItem(text, position); break;
            case MdDocument.RULE: break;
            default: text.setText(inline(position)); break;
        }
        CharSequence rendered = text.getText();
        if (rendered instanceof Spanned
                && ((Spanned) rendered).getSpans(0, rendered.length(), ClickableSpan.class).length > 0) {
            text.setMovementMethod(LinkMovementMethod.getInstance());
        }
    }

    private void heading(TextView text, int block) {
        int level = Math.max(1, Math.min(6, doc.level(block)));
        int[] sizes = {26, 22, 19, 17, 16, 15};
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizes[level - 1]);
        text.setTypeface(serif ? Typeface.SERIF : Typeface.DEFAULT, Typeface.BOLD);
        text.setPadding(0, dp(level <= 2 ? 12 : 8), 0, dp(4));
        text.setText(inline(block));
    }

    private void quote(TextView text, int block) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        for (int i = 0; i < Math.max(1, doc.quote(block)); i++) out.append("▎ ");
        out.append(inline(block));
        out.setSpan(new ForegroundColorSpan(context.getColor(R.color.on_surface_variant)),
                0, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setText(out);
    }

    private void listItem(TextView text, int block) {
        SpannableStringBuilder out = new SpannableStringBuilder(doc.listPrefix(block));
        out.append(inline(block));
        text.setPadding(Math.max(0, doc.level(block)) * dp(16), dp(2), 0, dp(2));
        text.setText(out);
    }

    private void code(TextView text, int block) {
        // 复用 Holder 时上面的复位会把布局里的 monospace / 13sp 覆盖掉，这里显式再设一次。
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        final String source = doc.source(block);
        final SpannableStringBuilder out = new SpannableStringBuilder(source);
        text.setText(out);
        LanguageId language = fenceLanguage(doc.language(block));
        if (language == LanguageId.PLAIN) return;
        // 整段词法在 onBindViewHolder 里做会直接卡滑动帧：先出无色的等宽文本，算完再补语法色。
        lexer.execute(() -> {
            final int[] tokens = lex(source, language);
            if (tokens.length == 0) return;
            main.post(() -> {
                // Holder 已被复用（文本不是这一份）就丢弃，避免把 A 块的颜色贴到 B 块上。
                if (closed || text.getText() != out) return;
                int[] colors = HighlightController.palette(context);
                for (int i = 0; i < tokens.length; i += 3) {
                    int color = HighlightController.color(colors, (byte) tokens[i + 2]);
                    if (color == 0) continue;
                    out.setSpan(new ForegroundColorSpan(color), tokens[i], tokens[i + 1],
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                // 贴在 setText 之后再重设一次同一份 CharSequence，强制按新色重新排版。
                text.setText(out);
            });
        });
    }

    /** 只在词法线程调用：复用一份 highlighter 与 sink，返回 {start, end, type} 三元组。 */
    private int[] lex(String source, LanguageId language) {
        if (engine.language() != language) {
            engine = new SyntaxHighlighter();
            engine.setLanguage(language);
        }
        engine.load(source);
        sink.clear();
        engine.paint(0, engine.lineCount() - 1, sink);
        int size = sink.size(), at = 0;
        int[] out = new int[size * 3];
        for (int i = 0; i < size; i++) {
            if (sink.start(i) >= sink.end(i)) continue;
            out[at++] = sink.start(i);
            out[at++] = sink.end(i);
            out[at++] = sink.type(i);
        }
        if (at == out.length) return out;
        int[] trimmed = new int[at];
        System.arraycopy(out, 0, trimmed, 0, at);
        return trimmed;
    }

    /** 表格首版按等宽源码显示，去掉只用于对齐的分隔行；自绘列对齐留待后续。 */
    private void table(TextView text, int block) {
        String[] lines = doc.raw(block).split("\n");
        SpannableStringBuilder out = new SpannableStringBuilder(lines[0]);
        out.setSpan(new StyleSpan(Typeface.BOLD), 0, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        for (int i = 1; i < lines.length; i++) {
            if (i == 1 && MdParser.tableDelimiter(lines[i], 0, lines[i].length())) continue;
            out.append('\n').append(lines[i]);
        }
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        text.setText(out);
    }

    /** 行内样式；marker 片段是标记符本身，直接跳过不显示。 */
    private CharSequence inline(int block) {
        String text = doc.text();
        int from = doc.content(block), to = Math.min(doc.contentEnd(block), text.length());
        SpannableStringBuilder out = new SpannableStringBuilder();
        int pos = from;
        for (MdSpan span : doc.inline(block)) {
            if (span.start < pos || span.end > to || span.end <= span.start) continue;
            out.append(text, pos, span.start);
            if (!span.marker) {
                int start = out.length();
                out.append(text, span.start, span.end);
                style(out, span, start, out.length());
            }
            pos = span.end;
        }
        if (pos < to) out.append(text, pos, to);
        return out;
    }

    private void style(SpannableStringBuilder out, MdSpan span, int start, int end) {
        switch (span.type) {
            case MdSpan.BOLD: out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); break;
            case MdSpan.ITALIC: out.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); break;
            case MdSpan.STRIKE: out.setSpan(new StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); break;
            case MdSpan.CODE:
                out.setSpan(new TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(HighlightController.color(context, TokenType.CODE)),
                        start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                break;
            case MdSpan.LINK:
                if (!MdDocument.isSafeLink(span.linkTarget)) break;
                out.setSpan(new ClickableSpan() {
                    @Override public void onClick(View widget) { openLink(span.linkTarget); }
                    @Override public void updateDrawState(TextPaint paint) {
                        paint.setUnderlineText(true);
                        paint.setColor(HighlightController.color(context, TokenType.LINK));
                    }
                }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                break;
            default: break;
        }
    }

    private void openLink(String target) {
        Uri uri = Uri.parse(target).normalizeScheme();
        Intent intent = "mailto".equals(uri.getScheme()) ? new Intent(Intent.ACTION_SENDTO, uri)
                : new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            if (intent.resolveActivity(context.getPackageManager()) != null) {
                context.startActivity(intent);
                return;
            }
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            // 应用可能在查询后被移除或停用。
        }
        Toast.makeText(context, R.string.no_link_handler, Toast.LENGTH_SHORT).show();
    }

    private static LanguageId fenceLanguage(String fence) {
        if (fence == null || fence.isEmpty()) return LanguageId.PLAIN;
        String name = fence.toLowerCase(Locale.ROOT);
        if (name.equals("c++") || name.equals("cxx")) return LanguageId.CPP;
        return LanguageId.forFileName("fence." + name);
    }

    private void click(Holder holder) {
        int block = holder.getAdapterPosition();
        if (block == RecyclerView.NO_POSITION || doc == null || doc.isPlain()) return;
        locate.accept(doc.start(block));
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView text;
        /** 复用同一个监听器：每次 bind 都 new 一个会被无障碍与点击状态缓存放大。 */
        final View.OnClickListener click;

        Holder(View root, MarkdownAdapter owner) {
            super(root);
            text = root instanceof TextView ? (TextView) root : root.findViewById(R.id.code);
            click = v -> owner.click(this);
        }
    }
}

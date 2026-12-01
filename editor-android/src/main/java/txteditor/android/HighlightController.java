package txteditor.android;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Layout;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.view.inputmethod.BaseInputConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import txteditor.core.TextCodec;
import txteditor.core.text.LanguageId;
import txteditor.core.text.SyntaxHighlighter;
import txteditor.core.text.TokenSink;
import txteditor.core.text.TokenType;

/**
 * 源码高亮：词法与 token 只在后台线程算，主线程按版本号贴 span。
 * 样式是视图状态，不进 EditorModel、不进撤销历史；setSpan 不改字符，不会触发 TextWatcher。
 */
final class HighlightController {
    /** 可视窗口上下各多贴的行数。 */
    private static final int MARGIN = 50;
    /** 连续输入只跑最后一次。 */
    private static final long DEBOUNCE = 80;
    /** span 复用池上限，避免超大文件的窗口把上万条 span 长期钉在内存里。 */
    private static final int MAX_POOL = 4096;
    private static final int[] NONE = new int[0];

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final TokenSink sink = new TokenSink();
    private final List<TokenSpan> pool = new ArrayList<TokenSpan>();
    /** 只在 worker 线程访问；语言变化时整体重建。 */
    private SyntaxHighlighter engine = new SyntaxHighlighter();
    private CoreEditText view;
    private final Runnable limitChanged;
    private boolean limited;
    private volatile LanguageId language = LanguageId.PLAIN;
    /** 文本版本与已贴 span 的版本；不相等时旧 span 视为过期。 */
    private int version, applied = -1;
    /** 已贴 span 覆盖的字符区间，滚动时判断是否需要补色。 */
    private int paintedFrom = -1, paintedTo = -1;
    /** 上次派发之后累计的变更；只有恰好一次编辑才能直接喂增量三元组。 */
    private int changeStart, changeOldEnd, changeNewEnd, changes;
    /** 上一次派发被跳过（超限/纯文本），下次必须全量对齐。 */
    private boolean forceFull;
    private boolean paintQueued;
    private volatile txteditor.core.text.BracketPairs bracketIndex;
    private int bracketVersion = -1;
    private final Runnable lex = () -> dispatch(false);

    HighlightController(Runnable limitChanged) { this.limitChanged = limitChanged; }

    boolean isLimited() { return limited; }

    void attach(CoreEditText target) { view = target; }

    void shutdown() {
        version++;
        main.removeCallbacksAndMessages(null);
        view = null;
        worker.shutdownNow();
    }

    void setLanguage(LanguageId id) {
        LanguageId next = id == null ? LanguageId.PLAIN : id;
        if (next == language) return;
        language = next;
        reload();
    }

    /** 文本被整体回写（撤销、查找替换、恢复草稿）后重扫全文。 */
    void reload() {
        main.removeCallbacks(lex);
        version++;
        changes = 0;
        clearSpans();
        dispatch(true);
    }

    /** 由 CoreEditText 在提交一次编辑后调用，三元组来自 TextEdits.commit。 */
    void onTextChanged(int start, int oldEnd, int newEnd) {
        changes++;
        if (changes == 1) {
            changeStart = start;
            changeOldEnd = oldEnd;
            changeNewEnd = newEnd;
        }
        // Editable 会自行平移已贴的 span，跟踪窗口必须跟着走，否则边缘 span 会漏清。
        if (paintedFrom >= 0) {
            int[] window = TextEdits.shiftRange(paintedFrom, paintedTo, start, oldEnd, newEnd);
            paintedFrom = window[0];
            paintedTo = window[1];
        }
        version++;
        applied = -1;
        onSelection();
        main.removeCallbacks(lex);
        main.postDelayed(lex, DEBOUNCE);
    }

    /** 组合被取消时文本没有变化，sync 不会再报一次编辑；把累积的变更补发出去，否则高亮停在旧文本上。 */
    void flushPending() {
        if (changes == 0) return;
        main.removeCallbacks(lex);
        main.post(lex);
    }

    int[] fold(int caret) {
        switch (language) {
            case JAVA: case C: case CPP: case JSON: break;
            default: return new int[0];
        }
        return bracketVersion == version && bracketIndex != null ? bracketIndex.fold(caret) : NONE;
    }

    void onSelection() {
        if (view == null) return;
        Editable text = view.getText();
        for (BracketSpan span : text.getSpans(0, text.length(), BracketSpan.class)) text.removeSpan(span);
        if (bracketVersion != version || bracketIndex == null || BaseInputConnection.getComposingSpanStart(text) >= 0) return;
        int[] pair = bracketIndex.near(view.getSelectionEnd());
        boolean dark = (view.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        for (int position : pair) {
            if (position < text.length()) text.setSpan(new BracketSpan(dark ? 0xFF26486F : 0xFFDBEAFE), position, position + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static final class BracketSpan extends CharacterStyle {
        private final int background;
        BracketSpan(int background) { this.background = background; }
        @Override public void updateDrawState(TextPaint paint) {
            paint.setUnderlineText(true);
            paint.bgColor = background;
        }
    }

    void onScroll() {
        if (view == null || language == LanguageId.PLAIN || applied != version) return;
        if (visibleFrom() >= paintedFrom && visibleTo() <= paintedTo) return;
        requestPaint();
    }

    private void dispatch(boolean full) {
        if (view == null) return;
        main.removeCallbacks(lex);
        // 组合态文本尚未进入核心，此时不更新阈值或覆盖输入法样式。
        if (BaseInputConnection.getComposingSpanStart(view.getText()) >= 0) return;
        // shortcut: 80 ms 内多次编辑就整体重扫；要连打也增量，需先合并脏区间再喂 update。
        // UTF-8 上限统计是 O(N) 整篇扫描，一并放到 worker 里做，主线程不再每次按键数一遍字节。
        boolean whole = full || forceFull || changes != 1;
        Job job = new Job(version, view.getText().toString(), language, whole,
                changeStart, changeOldEnd, changeNewEnd, visibleFrom(), visibleTo());
        forceFull = false;
        changes = 0;
        worker.execute(() -> run(job));
    }

    private void run(Job job) {
        if (TextCodec.exceedsUtf8Limit(job.text, TextCodec.STYLING_LIMIT_BYTES)) {
            main.post(() -> {
                if (job.version != version) return;
                if (!limited) { limited = true; limitChanged.run(); }
                forceFull = true;
                clearSpans();
                bracketIndex = null;
                onSelection();
            });
            return;
        }
        try {
            if (engine.language() != job.language) {
                engine = new SyntaxHighlighter();
                engine.setLanguage(job.language);
                engine.load(job.text);
            } else if (job.full) engine.load(job.text);
            else engine.update(job.text, job.start, job.oldEnd, job.newEnd);
        } catch (RuntimeException error) {
            // 三元组与缓存文本失配时退回全量，保证颜色最终正确。
            engine = new SyntaxHighlighter();
            engine.setLanguage(job.language);
            engine.load(job.text);
        }
        Painted painted = tokens(job.from, job.to);
        txteditor.core.text.BracketPairs brackets = engine.brackets();
        main.post(() -> {
            if (job.version == version) {
                if (limited) { limited = false; limitChanged.run(); }
                bracketIndex = brackets;
                bracketVersion = job.version;
                apply(painted);
                onSelection();
            }
        });
    }

    private void requestPaint() {
        if (paintQueued) return;
        paintQueued = true;
        final int expected = version, from = visibleFrom(), to = visibleTo();
        worker.execute(() -> {
            Painted painted = tokens(from, to);
            main.post(() -> {
                paintQueued = false;
                if (expected == version) apply(painted);
            });
        });
    }

    /** 现算 [fromOffset, toOffset] 覆盖的行窗口，返回绝对偏移的 token 流。 */
    private Painted tokens(int fromOffset, int toOffset) {
        int lines = engine.lineCount();
        if (lines <= 0) return new Painted(NONE, 0, 0);
        int topLine = engine.lineOf(fromOffset), bottomLine = engine.lineOf(toOffset);
        int first = topLine, last = bottomLine;
        while (first > 0 && first > topLine - MARGIN && !longLine(first - 1)) first--;
        while (last < lines - 1 && last < bottomLine + MARGIN && !longLine(last + 1)) last++;
        sink.clear();
        engine.paintVisible(first, last, fromOffset, toOffset, sink);
        int size = sink.size();
        int[] out = new int[size * 3];
        for (int i = 0; i < size; i++) {
            out[i * 3] = sink.start(i);
            out[i * 3 + 1] = sink.end(i);
            out[i * 3 + 2] = sink.type(i);
        }
        int top = longLine(topLine) ? fromOffset : engine.lineStart(first);
        int bottom = longLine(bottomLine) ? toOffset : engine.lineEnd(last);
        return new Painted(out, top, bottom);
    }

    private boolean longLine(int line) { return engine.lineEnd(line) - engine.lineStart(line) > SyntaxHighlighter.LONG_LINE; }

    private void apply(Painted painted) {
        if (view == null || painted == null) return;
        Editable text = view.getText();
        // 上一次贴色覆盖区间之外的 TokenSpan 在更早的 apply 里已经清过，只需清旧窗口；
        // 窗口已随编辑平移（见 onTextChanged），所以这里不会漏掉边缘 span。
        int width = text.length();
        int clearTo = paintedTo < 0 ? width : Math.min(paintedTo, width);
        int clearFrom = paintedFrom < 0 || paintedFrom > clearTo ? 0 : paintedFrom;
        for (TokenSpan span : text.getSpans(clearFrom, clearTo, TokenSpan.class)) text.removeSpan(span);
        int[] colors = palette(view.getContext());
        int size = painted.tokens.length / 3, used = 0;
        for (int i = 0; i < size; i++) {
            int start = painted.tokens[i * 3], end = painted.tokens[i * 3 + 1], type = painted.tokens[i * 3 + 2];
            int color = color(colors, (byte) type);
            if (color == 0) continue;
            // 同色相邻 token 合并，span 数量通常能减半。
            while (i + 1 < size && painted.tokens[(i + 1) * 3 + 2] == type && painted.tokens[(i + 1) * 3] == end) {
                i++;
                end = painted.tokens[i * 3 + 1];
            }
            if (start >= end || end > width) continue;
            TokenSpan span = used < pool.size() ? pool.get(used) : create();
            span.color = color;
            text.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            used++;
        }
        applied = version;
        paintedFrom = painted.from;
        paintedTo = painted.to;
        // 贴色期间可能已经滚动（例如恢复草稿后跳到远处），窗口没盖住可视区就再补一次。
        if (visibleFrom() < paintedFrom || visibleTo() > paintedTo) requestPaint();
    }

    private TokenSpan create() {
        TokenSpan span = new TokenSpan();
        // 池按需增长但有上限：超大文件里一次窗口可能有上万个 token，无上限复用表等于把内存钉死。
        if (pool.size() < MAX_POOL) pool.add(span);
        return span;
    }

    private void clearSpans() {
        applied = -1;
        paintedFrom = paintedTo = -1;
        if (view == null) return;
        Editable text = view.getText();
        for (TokenSpan span : text.getSpans(0, text.length(), TokenSpan.class)) text.removeSpan(span);
    }

    private int visibleFrom() {
        Layout layout = view == null ? null : view.getLayout();
        return layout == null ? 0 : layout.getLineStart(visualLine(layout, 0));
    }

    private int visibleTo() {
        Layout layout = view == null ? null : view.getLayout();
        return layout == null ? 0 : layout.getLineEnd(visualLine(layout, view.getHeight()));
    }

    private int visualLine(Layout layout, int offsetY) {
        // 布局坐标从 paddingTop 之下开始，漏减会把可视窗口整体下移一屏，顶部一行永远补不上色。
        int padding = view.getTotalPaddingTop();
        int line = layout.getLineForVertical(Math.max(0, view.getScrollY() + offsetY - padding));
        return Math.max(0, Math.min(line, layout.getLineCount() - 1));
    }

    /** 可变色的 span：ForegroundColorSpan 色值不可改，无法按池复用。 */
    private static final class TokenSpan extends CharacterStyle {
        int color;

        @Override public void updateDrawState(TextPaint paint) { paint.setColor(color); }
    }

    private static final class Job {
        final int version;
        final String text;
        final LanguageId language;
        final boolean full;
        final int start, oldEnd, newEnd, from, to;

        Job(int version, String text, LanguageId language, boolean full,
            int start, int oldEnd, int newEnd, int from, int to) {
            this.version = version;
            this.text = text;
            this.language = language;
            this.full = full;
            this.start = start;
            this.oldEnd = oldEnd;
            this.newEnd = newEnd;
            this.from = from;
            this.to = to;
        }
    }

    private static final class Painted {
        final int[] tokens;
        final int from, to;

        Painted(int[] tokens, int from, int to) {
            this.tokens = tokens;
            this.from = from;
            this.to = to;
        }
    }

    /** token 类型 → 颜色；0 表示不上色。明暗两套取自设计文档附录 A。 */
    static int color(Context context, byte type) { return color(palette(context), type); }

    static int color(int[] table, byte type) {
        return type >= 0 && type < table.length ? table[type] : 0;
    }

    /** 整批贴色/整块着色用的颜色表：一次配置读取换掉每个 token 一次。 */
    static int[] palette(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES ? DARK : LIGHT;
    }

    private static final int[] DARK = new int[TokenType.COUNT];
    private static final int[] LIGHT = new int[TokenType.COUNT];

    static {
        LIGHT[TokenType.KEYWORD] = 0xFFAF00DB;
        LIGHT[TokenType.TYPE] = 0xFF206B83;
        LIGHT[TokenType.LITERAL] = 0xFF0000FF;
        LIGHT[TokenType.NUMBER] = 0xFF067249;
        LIGHT[TokenType.STRING] = 0xFFA31515;
        LIGHT[TokenType.CHAR] = 0xFFA31515;
        LIGHT[TokenType.COMMENT] = 0xFF007500;
        LIGHT[TokenType.ANNOTATION] = 0xFF6B6B00;
        LIGHT[TokenType.PREPROCESSOR] = 0xFF6B6B6B;
        LIGHT[TokenType.OPERATOR] = 0xFF1A2130;
        LIGHT[TokenType.TAG] = 0xFF800000;
        LIGHT[TokenType.ATTRIBUTE] = 0xFFA31515;
        LIGHT[TokenType.HEADING] = 0xFF2859BD;
        LIGHT[TokenType.LINK] = 0xFF084FBA;
        LIGHT[TokenType.CODE] = 0xFFA31515;
        LIGHT[TokenType.MARKER] = 0xFF526279;
        LIGHT[TokenType.LIST_MARKER] = 0xFF526279;
        LIGHT[TokenType.QUOTE] = 0xFF526279;
        LIGHT[TokenType.TABLE] = 0xFF526279;

        DARK[TokenType.KEYWORD] = 0xFFC586C0;
        DARK[TokenType.TYPE] = 0xFF4EC9B0;
        DARK[TokenType.LITERAL] = 0xFF6CACDF;
        DARK[TokenType.NUMBER] = 0xFFB5CEA8;
        DARK[TokenType.STRING] = 0xFFCE9178;
        DARK[TokenType.CHAR] = 0xFFCE9178;
        DARK[TokenType.COMMENT] = 0xFF89B575;
        DARK[TokenType.ANNOTATION] = 0xFFDCDCAA;
        DARK[TokenType.PREPROCESSOR] = 0xFF9CDCFE;
        DARK[TokenType.OPERATOR] = 0xFFD4D4D4;
        DARK[TokenType.TAG] = 0xFF6CACDF;
        DARK[TokenType.ATTRIBUTE] = 0xFF9CDCFE;
        DARK[TokenType.HEADING] = 0xFF9CDCFE;
        DARK[TokenType.LINK] = 0xFF4FA3FF;
        DARK[TokenType.CODE] = 0xFFCE9178;
        DARK[TokenType.MARKER] = 0xFFA3B0C2;
        DARK[TokenType.LIST_MARKER] = 0xFFA3B0C2;
        DARK[TokenType.QUOTE] = 0xFFA3B0C2;
        DARK[TokenType.TABLE] = 0xFFA3B0C2;
    }
}

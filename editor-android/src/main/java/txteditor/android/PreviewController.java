package txteditor.android;

import android.view.View;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.function.IntConsumer;
import txteditor.core.TextCodec;
import txteditor.core.text.LanguageId;
import txteditor.core.text.md.MdDocument;

/** 调度 Markdown 预览重建，维护预览与源码的块级滚动映射。 */
final class PreviewController {
    private final EditorViewModel state;
    private final CoreEditText editor;
    private final RecyclerView preview;
    private final MarkdownAdapter previewAdapter;
    private final Runnable rebuildPreview = this::buildPreview;
    private final Runnable syncPreview = this::syncPreviewToEditor;
    private int documentVersion, previewVersion = -1, renderedPreviewVersion = -1, previewPos = -1;
    private boolean closed, syncingScroll;

    PreviewController(EditorViewModel state, CoreEditText editor, RecyclerView preview, IntConsumer revealSource) {
        this.state = state;
        this.documentVersion = state.documentVersion;
        this.editor = editor;
        this.preview = preview;
        preview.setLayoutManager(new LinearLayoutManager(preview.getContext()));
        // 编辑时逐块重排；默认的增删动画会让整屏先淡出再淡入，看起来像闪一下。
        preview.setItemAnimator(null);
        previewAdapter = new MarkdownAdapter(preview.getContext(), offset -> { if (validPreview()) revealSource.accept(offset); });
        editor.setOnScrollChangeListener((v, x, y, oldX, oldY) -> syncPreviewToEditor());
        preview.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView list, int dx, int dy) {
                if (dy == 0 || !validPreview() || editor.getVisibility() != View.VISIBLE) return;
                int block = ((LinearLayoutManager) list.getLayoutManager()).findFirstVisibleItemPosition();
                if (block < 0) return;
                syncingScroll = true;
                try { scrollSource(previewAdapter.document().start(block)); }
                finally { syncingScroll = false; }
            }
        });
        preview.setAdapter(previewAdapter);
    }

    void setSerif(boolean serif) { previewAdapter.setSerif(serif); }

    private boolean isPreview() {
        return state.language == LanguageId.MARKDOWN && state.viewMode == EditorViewModel.PREVIEW;
    }

    MdDocument document(int version) {
        return isPreview() && renderedPreviewVersion == version ? previewAdapter.document() : null;
    }

    void update(boolean visible) {
        if (documentVersion != state.documentVersion) {
            documentVersion = state.documentVersion;
            renderedPreviewVersion = -1;
            previewPos = -1;
            previewAdapter.setDocument(null);
        }
        preview.setVisibility(visible ? View.VISIBLE : View.GONE);
        preview.removeCallbacks(rebuildPreview);
        if (visible && previewVersion != state.textVersion) preview.postDelayed(rebuildPreview, 200);
    }

    int position() { return previewPos; }
    void restorePosition(int position) { previewPos = position; }

    void close() {
        closed = true;
        preview.removeCallbacks(rebuildPreview);
        preview.removeCallbacks(syncPreview);
        preview.clearOnScrollListeners();
        editor.setOnScrollChangeListener(null);
        preview.setAdapter(null);
        previewAdapter.shutdown();
    }

    private boolean validPreview() {
        return isPreview() && renderedPreviewVersion == state.textVersion
                && previewAdapter.document() != null && !previewAdapter.document().isPlain();
    }

    private void syncPreviewToEditor() {
        if (syncingScroll || !validPreview() || editor.getVisibility() != View.VISIBLE || editor.getLayout() == null || preview.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) return;
        int offset = topSourceOffset();
        int block = previewAdapter.document().blockAt(offset);
        LinearLayoutManager layout = (LinearLayoutManager) preview.getLayoutManager();
        if (block >= 0 && block != layout.findFirstVisibleItemPosition()) layout.scrollToPositionWithOffset(block, 0);
    }

    void scrollSource(int offset) {
        android.text.Layout layout = editor.getLayout();
        if (layout == null) return;
        int line = layout.getLineForOffset(state.core.clampOffset(offset));
        editor.restoreScroll(line == 0 ? 0 : layout.getLineTop(line) + editor.getTotalPaddingTop());
    }

    int topSourceOffset() {
        android.text.Layout layout = editor.getLayout();
        if (layout == null) return 0;
        int y = Math.max(0, editor.getScrollY() - editor.getTotalPaddingTop());
        return state.core.clampOffset(layout.getLineStart(layout.getLineForVertical(y)));
    }

    private void buildPreview() {
        if (!isPreview()) return;
        previewVersion = state.textVersion;
        if (preview.getVisibility() == View.VISIBLE && previewAdapter.getItemCount() > 0) saveScroll();
        String text = state.core.getText();
        if (TextCodec.exceedsUtf8Limit(text, TextCodec.STYLING_LIMIT_BYTES)) {
            previewAdapter.showTooLarge();
            preview.scrollToPosition(0);
            return;
        }
        int version = previewVersion;
        state.preview(text, document -> {
            if (closed || version != state.textVersion) return;
            previewAdapter.setDocument(document);
            renderedPreviewVersion = version;
            if (document.isPlain()) preview.scrollToPosition(Math.max(0, previewPos));
            else if (editor.getVisibility() == View.VISIBLE) preview.post(syncPreview);
            else {
                int block = previewPos >= 0 ? previewPos : document.blockAt(state.positionTop);
                if (document.count() > 0) preview.scrollToPosition(Math.max(0, Math.min(block, document.count() - 1)));
            }
        });
    }

    void saveScroll() {
        RecyclerView.LayoutManager manager = preview.getLayoutManager();
        int position = ((LinearLayoutManager) manager).findFirstVisibleItemPosition();
        if (preview.getVisibility() == View.VISIBLE && position >= 0) previewPos = position;
    }

}

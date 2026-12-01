package txteditor.core;

import java.util.Locale;

/** 两端共用的用户可见文案键；默认中文文案放在核心，平台只负责呈现方式。 */
public final class TextKeys {
    public static final String SAVE_FAILED = "save.failed";
    public static final String NOT_UTF8 = "file.notUtf8";
    public static final String NOT_FOUND = "search.notFound";
    public static final String EXTERNALLY_MODIFIED = "file.externallyModified";
    /** 超限且只读取了开头部分时使用；文案必须说明显示的不是完整内容。 */
    public static final String TOO_LARGE_PARTIAL = "file.tooLargePartial";
    /** 超限且不能按只读打开时使用；文案必须说明文件没有被打开。 */
    public static final String TOO_LARGE_REFUSED = "file.tooLargeRefused";

    public static final String RECENT_FILES = "最近文件";
    public static final String NEED_PATTERN = "请输入查找词";
    public static final String FIND_PATTERN = "查找词 · 区分大小写";
    public static final String LEAVE_TITLE = "离开前保存";
    public static final String LEAVE_MESSAGE = "file.leave";
    public static final String SAVE = "保存";
    public static final String SAVE_AS = "另存为";
    public static final String DISCARD = "放弃修改";
    public static final String CANCEL = "取消";
    public static final String SAVE_INCOMPLETE = "保存未完成";
    public static final String CONTINUE_EDITING = "继续编辑";
    public static final String OVERWRITE = "覆盖原文件";

    public static final String PREVIOUS_MATCH = "上一处";
    public static final String TOGGLE_FOLD = "折叠或展开代码块";
    public static final String NO_FOLD = "当前行附近没有可折叠的代码块。";
    public static final String LINE_NUMBERS = "显示行号";
    public static final String OUTLINE = "Markdown 大纲";
    public static final String NO_HEADINGS = "当前没有可定位的 Markdown 标题。";
    public static final String GO_TO_SOURCE = "定位到源码";
    public static final String INDENT = "缩进";
    public static final String OUTDENT = "反缩进";
    public static final String DUPLICATE_LINE = "复制当前行";
    public static final String INSERT_TASK = "插入待办";
    public static final String INSERT_FENCE = "插入代码围栏";
    public static final String REPLACE_TOO_LARGE = "全部替换后的文档会超过 16 MiB，已保留原文。";
    public static final String UI_STYLE = "界面风格";
    public static final String STYLE_CLASSIC = "经典";
    public static final String STYLE_PAPER = "纸本编辑室";
    public static final String STYLE_STUDIO = "蓝图工作台";
    public static final String STYLE_TACTILE = "复古按键编辑器";
    public static final String STYLE_MICA = "云母工作台";
    public static final String STYLE_NOTEBOOK = "纸页与笔记";
    public static final String STYLE_STICKY = "便签编辑板";
    public static final String STYLE_RETRO = "复古机械台";
    public static final String REPLACE_ALL = "全部替换";
    public static final String REPLACED_COUNT = "search.replacedCount";
    public static final String MATCH_COUNT = "search.matchCount";
    public static final String GO_TO_LINE = "跳转到行";
    public static final String LINE_RANGE = "search.lineRange";
    public static final String STYLING_TOO_LARGE = "文档超过 2 MiB，自动高亮与预览已关闭。";
    public static final String PREVIEW_NODE_LIMIT = "Markdown 块超过 200,000 个，预览以纯文本显示。";
    public static final String TOO_LARGE_TO_SAVE = "文档超过 16 MiB，无法保存；编辑内容仍保留。";

    private TextKeys() { }

    /** Returns the default text for a key; unknown keys echo the key so a typo stays visible. */
    public static String of(String key, Object... args) {
        String template;
        if (SAVE_FAILED.equals(key)) template = "保存失败；编辑内容仍在窗口中。";
        else if (NOT_UTF8.equals(key)) template = "文件不是有效 UTF-8；请先在其他工具中转换编码。当前内容保留。";
        else if (REPLACED_COUNT.equals(key)) template = "已替换 %d 处";
        else if (MATCH_COUNT.equals(key)) template = "共 %d 处匹配";
        else if (LINE_RANGE.equals(key)) template = "输入行号（1–%d）";
        else if (NOT_FOUND.equals(key)) template = "未找到：%s";
        else if (EXTERNALLY_MODIFIED.equals(key)) template = "无法确认原文件 %s 未被修改。覆盖会替换它的现有内容。";
        else if (LEAVE_MESSAGE.equals(key)) template = "“%s”有未保存的修改。放弃会丢失这些修改。";
        else if (TOO_LARGE_PARTIAL.equals(key)) template = "文件超过 %s 上限，仅显示开头部分，已按只读方式打开。";
        else if (TOO_LARGE_REFUSED.equals(key)) template = "文件超过 %s 上限，未打开；当前内容保留。";
        else return args.length == 0 ? key : key + "：" + args[0];
        return args.length == 0 ? template : String.format(Locale.ROOT, template, args);
    }
}

package txteditor.core;

import java.util.Arrays;
import java.util.Random;
import txteditor.core.text.LanguageId;
import txteditor.core.text.SyntaxHighlighter;
import txteditor.core.text.TokenSink;
import txteditor.core.text.md.MdParser;

/** Small reproducible experiment, not a microbenchmark framework. */
public final class Benchmark {
    private static volatile int sink;
    public static void main(String[] args) {
        System.out.println("java=" + System.getProperty("java.runtime.version") + ", vm=" + System.getProperty("java.vm.name"));
        System.out.println("os=" + System.getProperty("os.name") + ", arch=" + System.getProperty("os.arch")
                + ", processors=" + Runtime.getRuntime().availableProcessors());
        System.out.println("UTF16_units,operation,runs,median_ms,max_ms");
        for (int size : new int[] {1000, 10000, 100000}) {
            String text = CoreTest.repeat("abc中\n", size / 5);
            for (int operation = 0; operation < 4; operation++) {
                long[] values = new long[30];
                for (int run = -10; run < 30; run++) {
                    EditorModel model = new EditorModel(); model.load(text);
                    Random random = new Random(17);
                    String paste = CoreTest.repeat("粘贴😀\n", 2000);
                    long start = System.nanoTime();
                    switch (operation) {
                        case 0:
                            for (int j = 0; j < 200; j++) model.replace(model.length(), model.length(), "字");
                            break;
                        case 1:
                            for (int j = 0; j < 100; j++) { int at = random.nextInt(model.length()); model.replace(at, at + 1, "改"); }
                            break;
                        case 2: model.replace(size / 2, size / 2, paste); break;
                        case 3: sink = model.findNext("不存在aaaaab", 0); break;
                        default: throw new AssertionError();
                    }
                    long elapsed = System.nanoTime() - start;
                    sink = model.length();
                    if (run >= 0) values[run] = elapsed;
                }
                Arrays.sort(values);
                System.out.printf(java.util.Locale.ROOT, "%d,%s,30,%.6f,%.6f%n", size,
                        new String[] {"append_200", "random_replace_100", "paste_10000", "KMP_no_match"}[operation],
                        (values[14] + values[15]) / 2.0 / 1_000_000, values[29] / 1_000_000.0);
            }
        }
        budget();
    }

    /** 设计 §11 的两条硬指标：1 MB Java 全量词法与 1 MB Markdown 块解析。 */
    private static void budget() {
        final String javaSource = fill("public class A { int x = 42; // 注释\n    String s = \"hi\";\n}\n", 1 << 20);
        final String markdown = fill("# 标题\n\n正文 **粗体** 与 `code`。\n\n- 甲\n- 乙\n\n> 引用\n\n```java\nint x;\n```\n", 1 << 20);
        measure(javaSource.length(), "java_1mb_full_lex", () -> {
            SyntaxHighlighter highlighter = new SyntaxHighlighter();
            highlighter.setLanguage(LanguageId.JAVA);
            highlighter.load(javaSource);
            TokenSink out = new TokenSink();
            highlighter.paint(0, highlighter.lineCount() - 1, out);
            sink = out.size();
        });
        measure(markdown.length(), "markdown_1mb_parse", () -> sink = MdParser.parse(markdown).count());
    }

    private static void measure(int units, String operation, Runnable task) {
        int runs = 30;
        long[] values = new long[runs];
        for (int run = -10; run < runs; run++) {
            long start = System.nanoTime();
            task.run();
            long elapsed = System.nanoTime() - start;
            if (run >= 0) values[run] = elapsed;
        }
        Arrays.sort(values);
        System.out.printf(java.util.Locale.ROOT, "%d,%s,%d,%.3f,%.3f%n", units, operation, runs,
                (values[runs / 2 - 1] + values[runs / 2]) / 2.0 / 1_000_000, values[runs - 1] / 1_000_000.0);
    }

    private static String fill(String unit, int chars) {
        StringBuilder out = new StringBuilder(chars + unit.length());
        while (out.length() < chars) out.append(unit);
        return out.toString();
    }
}

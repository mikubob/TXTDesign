# Windows 验证记录

## 2026-12-01 v1.11.0 按钮圆角与工具栏对齐修复

- `powershell -ExecutionPolicy Bypass -File .\editor-windows\build.ps1 -GuiTest` 通过。CoreTest 48,585 项、TextTest 8,045 项、DesktopTest 301 项、125% GuiTest 1,739 项。用 `-Dflatlaf.uiScale=1.5` 重跑 GuiTest，150% 同样通过 1,739 项。
- 新增 `checkToolbarAlignment()`，在浅色与深色下的全部八款风格中逐一断言：工具栏内所有可见按钮高度与纵坐标一致、「打开 / 最近文件」和「撤销 / 重做」组合按钮零缝隙拼接且等高、撤销与重做等宽。
- 实测检查 125% 与 150% 下的 `build/preview-style-*.png`、`build/preview-light-compact.png` 与 `build/preview-markdown-search.png`，确认大圆角三次贝塞尔无歪曲、高 DPI 矢量图标不再二次放大、工具栏分隔线清晰可见、窄窗风格按钮呈正圆、复古机械台文字与 LED 垂直居中、查找栏按钮与输入框中线对齐且关闭按钮方正。真人输入法未实测。

## 2026-12-01 七款原生界面风格

- `powershell -ExecutionPolicy Bypass -File .\editor-windows\build.ps1 -GuiTest` 通过。CoreTest 48,585 项、TextTest 8,045 项、DesktopTest 301 项、125% GuiTest 1,288 项。用 `-Dflatlaf.uiScale=1.5` 重跑 GuiTest，1,279 项通过。
- 明暗下逐一切换经典和七款风格，检查菜单选中、偏好落盘、文档文本、修改状态、UTF-16 选区、预览模式、撤销和新窗口恢复。两套色板的正文和语法文字在各自编辑区底色上通过 4.5:1 对比度检查。
- 另用两个独立 JVM、同一临时偏好目录经真实菜单保存并重开，确认复古机械台与深色模式均已恢复。
- 七款风格各生成明暗 Swing 组件渲染图，存于 `build/preview-style-*.png`，150% 图带 `-150`。日志仍有 JDK `WInputMethod.openCandidateWindow` 候选窗异常，真人输入法未复测。

## 双端 UI 改造（2026-12-01）

- `powershell -ExecutionPolicy Bypass -File .\editor-windows\build.ps1 -GuiTest` 通过。CoreTest 48,585 项，TextTest 8,045 项，DesktopTest 301 项，125% GuiTest 860 项。从本模块运行 `java -ea '-Dflatlaf.uiScale=1.5' -cp 'build/classes;build/test-classes;build/core-classes;libs/flatlaf-3.7.2.jar' txteditor.windows.GuiTest`，150% 通过 842 项。覆盖最近文件下拉、查找与分屏并存、最小窗口单区切换及返回查找焦点，也执行了既有文件保护和会话恢复回归。
- 同一机器、窗口目标尺寸 1080×780、相同样例和字号下，正文视口可容纳的完整行高在 125% 从 16 增至 26，在 150% 从 14 增至 24。改造前后渲染位于 `build/ui-baseline/run/build/` 和 `build/`，并新增 `preview-markdown-search*.png`、`preview-markdown-compact*.png`。
- 在同一 JDK 21、125% 缩放下运行改造前后的 `txteditor.windows.DesktopBenchmark`，每组预热 10 次、记录 30 次。插入一个字符至同步重绘的中位数（1,000 / 10,000 / 100,000 个 UTF-16 单元）从 6.130 / 6.288 / 19.398 ms 变为 9.535 / 5.474 / 16.464 ms。100,000 单元组仍超过 16 ms 目标。此计时从 EDT 上的编辑调用开始，日志在 `build/ui-baseline/ui-benchmark.csv` 与 `build/ui-benchmark.csv`。
- 归档日志仍出现 JDK 的 `WInputMethod.openCandidateWindow` 候选窗异常，改造前后均复现。真人候选操作和屏幕阅读器未实测。

## v1.9.0 发布复验（2026-12-01）

- `editor-core/build.ps1`、`editor-windows/build.ps1 -GuiTest` 通过。CoreTest 48,585 项，TextTest 8,045 项，DesktopTest 301 项，125% 和 150% GuiTest 各 821 项。
- `editor-windows/package.ps1 -Version 1.9.0` 在 Temurin JDK 21 和 NSIS 3.13 下通过，本地生成 `build/installer/TXTDesign-1.9.0-Setup-win-x64.exe`。真人输入法和安装向导页面未复验。

## P3 工程与测试覆盖（2026-12-01）

- `powershell -ExecutionPolicy Bypass -File .\editor-core\build.ps1` 通过，CoreTest 48,585 项、TextTest 8,045 项。新增全部替换的 UTF-8 上限及事务语义、带反引号的围栏、带制表符的反缩进，以及 C++、JSON、XML 增量对照。
- `java -cp 'editor-core/build/classes;editor-core/build/test-classes' txteditor.core.Benchmark` 执行 30 次。1 MB Java 全量词法中位数 27.569 ms，最大值 40.244 ms，预算 < 60 ms。1 MB Markdown 块解析中位数 11.733 ms，最大值 17.011 ms，预算 < 120 ms。
- `powershell -ExecutionPolicy Bypass -File .\editor-windows\build.ps1 -GuiTest` 通过，DesktopTest 301 项、125% GuiTest 821 项。从 Windows 模块运行 `java -ea '-Dflatlaf.uiScale=1.5' -cp 'build/classes;build/test-classes;build/core-classes;libs/flatlaf-3.7.2.jar' txteditor.windows.GuiTest`，150% 同样通过 821 项，日志仍出现 JDK `WInputMethod.openCandidateWindow` 的候选窗异常。新增或核销合成 IME 提交后高亮快照同步、两行块折叠、读到一半文件跨限，以及超 16 MiB 时保存动作保留原文件和未保存文本。
- 将 `run.cmd` 复制到没有 JAR 的临时目录执行，显示中文提示并返回 1。`git ls-files --eol` 核对了清单列出的六个文件。
- 本地解析 CI YAML 并执行版本步骤，普通分支、PR 引用和 `v1.8.0` 输出 `1.8.0`，`v1.8.1` 与 `vv1.8.0` 均被拒绝。核对 Gradle 缓存配置和安装器精确文件名。GitHub runner 缓存命中、制品上传及发布未实跑。
- `powershell -ExecutionPolicy Bypass -File .\editor-windows\package.ps1 -Version 1.8.0` 使用 Temurin JDK 21、NSIS 3.13 通过，生成 `build/installer/TXTDesign-1.8.0-Setup-win-x64.exe`，18,454,252 字节。NSIS 报既有的版本资源 `LegalCopyright` 警告。正式产物 `/S` 对运行中同名测试进程对应的目标返回 2，目标 EXE 哈希保持一致。另用相同脚本和应用镜像构建隔离测试包，替换注册表键和快捷方式目录后实测结束同名测试进程后即可覆盖，`Publisher=mikubob`、`EstimatedSize=77082` KiB。卸载清除注册表项、快捷方式和应用文件，保留安装目录内预置的其他文件。未走正式安装向导的交互页面，也未复测真人输入法。

## P2 一致性、生命周期与无障碍回归（2026-12-01）

- `powershell -ExecutionPolicy Bypass -File .\editor-core\build.ps1` 通过，CoreTest 48,562 项，TextTest 4,443 项。新增链接协议、图片替代文本、空行内标记、语言识别与 Locale 数字校验。
- `powershell -ExecutionPolicy Bypass -File .\editor-windows\build.ps1 -GuiTest` 通过，DesktopTest 295 项，GuiTest 在默认 125% 下通过 816 项。
- 从 Windows 模块执行 `java -ea '-Dflatlaf.uiScale=1.5' -cp 'build/classes;build/test-classes;build/core-classes;libs/flatlaf-3.7.2.jar' txteditor.windows.GuiTest`，150% 下通过 816 项。新增小键盘缩放、主题切换时缩放比例稳定、纯文本和只读菜单状态断言。
- 自动化覆盖 Swing 交互和布局。真人输入法、读屏软件及注册表读取超时未实测。

## P1 性能与流畅度批次回归（2026-11-30）

对应 v1.9.0 前的 P1 性能与流畅度优化批次。

- `powershell -ExecutionPolicy Bypass -File .\editor-core\build.ps1` 通过。CoreTest **48,562** 项、TextTest **4,414** 项。新增断言：`TextCodec.normalize` 在干净文本上返回同一引用（零分配）、`GapBuffer.subSequence` 跨间隙分段拷贝、代理项计数与保存点缓存使 `isModified`/`getCodePointCount` 为 O(1)、`replaceAll` 只重建首末匹配之间区间、`TokenSink` 扩容后 `start/end` 与 `type` 仍对齐、`SyntaxHighlighter.paintVisible` 超长行只扫到可视末尾。
- `java -cp build\classes;build\test-classes txteditor.core.Benchmark` 实测（30 次取中位数）：`1048582,java_1mb_full_lex,30,16.297,23.901`、`1048590,markdown_1mb_parse,30,4.935,9.675`，即 **1 MB Java 全量词法 16.3 ms**（预算 < 60 ms）、**1 MB Markdown 块解析 4.9 ms**（预算 < 120 ms）；同批次早前一次运行为 15.5 ms / 6.5 ms，两次都在预算内。
- `powershell -ExecutionPolicy Bypass -File .\editor-windows\build.ps1 -GuiTest` 通过。DesktopTest **295** 项，GuiTest 默认 125% 通过 **824** 项（`scale=1.25`）。
- 本轮非平凡逻辑都配了"去掉修复就会失败"的检查：`callbackTests()` 断言光标移动不触发 `changed`、80 ms 内两次插入经 `merge` 后 `painter.reloads()` 仍为 0（回退成每次改语言/每键重扫就会 > 0）；`previewBudgetTests()` 断言 30 万字符文档走后台建稿、短文档同步生效。
- 未执行：150% 复跑、真人输入法、实体机。`reg.exe` 主题跟随路径在沙箱下被拦截，GuiTest 该分支未覆盖，断言不受影响。

## P0 优化批次回归（2026-11-30）

对应 v1.9.0 前的 P0 正确性与数据安全优化批次。

- `powershell -ExecutionPolicy Bypass -File .\editor-core\build.ps1` 通过。CoreTest 48,520 项、TextTest 3,802 项，新增代理项 token 边界、`S_CHAR` 移除后的撇号、C++ `"""`、XML 跨行属性、4+ 字符分割线、单行反引号串、`- [x](url)`、`a | b\n---`、`> > nested` 与制表符用例。
- `powershell -ExecutionPolicy Bypass -File .\editor-windows\build.ps1 -GuiTest` 通过。DesktopTest 284 项，GuiTest 默认 125% 通过 824 项。
- 本轮修复覆盖：IME 提交后高亮快照喂增量（DesktopTest 断言可失败验证）、保存前 16 MiB 校验、`SafeFiles.readForDisplay` 一次 `FileChannel` 读 `cap + 1` 字节、草稿落盘移出 EDT 且退出不再写后即删、保存失败“另存为”透传后续动作、拖放先 `dropComplete` 再 `leave`、两行代码块折叠不再误藏闭括号、`DesktopBenchmark` 改用临时 `txteditor.data`。
- `GuiTest` 日志仍出现 JDK 侧 `WInputMethod.openCandidateWindow` 的 `NullPointerException: peer`（窗口销毁时候选窗打开），断言全部通过，非本项目代码路径。真人输入法、150% 复跑与性能预算本轮未复测。

## 双端编辑与定位功能的本地回归（2026-11-25）

- `powershell -ExecutionPolicy Bypass -File .\editor-core\build.ps1` 通过。CoreTest 48,520 项、TextTest 3,707 项，新增单次撤销、代理项吸附、长围栏和词法括号配对与折叠范围检查。
- `powershell -ExecutionPolicy Bypass -File .\editor-windows\build.ps1 -GuiTest` 通过。DesktopTest 283 项，GuiTest 默认 125% 通过 791 项。用 `-Dflatlaf.uiScale=1.5` 复跑 GuiTest 同样通过 791 项。
- GUI 覆盖全部替换和撤销、重开恢复光标、行号开关、括号标记、折叠展开前后的布局与历史、分屏双向滚动和预览定位。150% 运行仍出现 JDK `WInputMethod.openCandidateWindow` 的候选窗异常，GUI 断言均通过。真人输入法和性能预算未复测。

## 历史验证

更早版本的测试环境、完整结果和截图说明见 [v1.8.0 发布时的验证记录](https://github.com/mikubob/TXTDesign/blob/v1.8.0/editor-windows/TEST-REPORT.md)。

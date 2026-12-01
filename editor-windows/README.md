# Windows 文本编辑器

单文档、中文、离线的纯文本编辑器。Java + Swing + **FlatLaf 3.7.2**，共享 `../editor-core` 的间隙缓冲区、100 条历史和 KMP；正文使用标准 `JTextPane`，通过原有 `DocumentFilter` 同步编辑。

## 启动与交付

运行需桌面版 Java 8+；本机实际构建和测试为 Windows 11 / JDK 21.0.9。Java 8 仅经过 `--release 8` 编译检查，未实机运行。

```powershell
cd editor-windows
java -jar .\build\txteditor-windows.jar
```

也可双击 `run.cmd`。最终 JAR 已包含共享核心、FlatLaf 类、资源、原生库和 Apache-2.0 许可；复制单个 JAR 到有 Java 的电脑即可启动，无需配置第三方 classpath。原生库正常由 FlatLaf 解压到临时目录；有执行限制的机器可能无法使用原生窗口装饰，见官方[原生库分发说明](https://www.formdev.com/flatlaf/native-libraries/)。

[GitHub Releases](https://github.com/mikubob/TXTDesign/releases/latest) 提供 Windows 10/11 x64 的 NSIS 简体中文安装向导，自带 Temurin Java 21。安装范围是当前用户，可以选择目录，创建开始菜单和桌面快捷方式。覆盖安装前请保存文档并关闭 TXTDesign。构建使用 Temurin JDK 21 x64 和 NSIS 3.13，运行 `powershell -ExecutionPolicy Bypass -File .\package.ps1 -Version 1.11.0`，产物位于 `build/installer/TXTDesign-1.11.0-Setup-win-x64.exe`。NSIS 安装在默认位置时可直接运行脚本，自定义位置可传 `-Nsis` 指定编译器。安装器未使用商业代码签名证书，运行时包含 `java.desktop` 和 `java.logging`。

从 v1.6.0 或更早的旧安装器迁移时，关闭应用后通过 Windows「已安装的应用」卸载旧版，再安装新版。草稿、主题和最近文件继续读取当前用户的会话目录。

## 界面与操作

- 顶部是一行文件、编辑、查找和预览操作，系统标题栏显示文件名及未保存状态。工具栏「新建」直接建纯文本，「文件 → 新建」可选 Markdown、Java、C、C++、JSON 或 XML。浅色、深色和跟随系统在「视图」菜单选择，当前主题、窗口几何及缩放会随会话保存。
- 工具栏右侧提供带色卡圆点的快捷「界面风格」选择器与一键明暗切换按钮；「视图 → 界面风格」同样保留经典、纸本编辑室、蓝图工作台、复古按键编辑器、云母工作台、纸页与笔记、便签编辑板和复古机械台八款风格，选择后立即保存并同步适配按钮造型、动效与 Markdown 预览配色。
- 「打开」直达系统文件对话框，旁边的下拉箭头和「文件 → 最近文件」列出最近 8 个文档。同名条目附带父目录，缺失文件置灰。续开恢复光标和源码滚动位置，旧记录从文档开头打开。
- Markdown 文档使用 Ctrl+E 或工具栏的「预览／分屏」。空间足够时左右分屏，分隔条可拖动，两侧按块联动。最小窗口使用单区「编辑／预览」切换，窗口加宽后恢复分屏。停下编辑约 0.2 秒后重排预览。在「视图 → Markdown 大纲」选标题后按 Enter 或双击定位。双击预览块或选右键菜单「定位到源码」可回到对应源码。
- Ctrl+F 或工具栏打开查找，Ctrl+H 或查找栏「替换」展开替换行。宽度 ≥ 960 逻辑像素且未启用预览时查找停靠右侧（上限 320），其余情况下使用正文上方的紧凑查找条。Escape 或关闭按钮收起并将焦点还给正文，查找词和替换词保留。Enter 查找下一处或执行单次替换，结果区给出总数。
- 底部显示光标行列、码点数、逻辑行数、类型、UTF-8 / LF 和缩放。完整路径与统计可在「文件 → 文件信息」查看。正文缩放 70%–200%，使用底部 − / +、Ctrl+减号 / 等号、小键盘 Ctrl+− / + 或 Ctrl+滚轮，Ctrl+0 或点击百分比重置。最小窗口为 720×520 逻辑像素。

其他快捷键：Ctrl+N/O/S、Ctrl+Shift+S、Ctrl+Z/Y、Ctrl+X/C/V/A、F3（下一处）、Shift+F3（上一处）、Ctrl+G（跳转到行）、Alt+F4。查找区分大小写、按字面匹配。下一处从选区末尾开始，上一处查找选区开头之前的完整命中，两个方向各最多回绕一次。空词时查找方向及替换按钮禁用。“替换当前”在当前选区等于查找词时替换，否则先查找再替换；「全部替换」从头替换非重叠命中，显示替换数，留空可删除，可一次撤销。超出 16 MiB 时保留原文。

「编辑」菜单可缩进、反缩进、复制当前行，Markdown 中也可插入待办和代码围栏。「视图」菜单可开关行号，并折叠或展开 Java、C、C++、JSON 的多行括号块。每次折叠一个块，保留首尾行，编辑正文自动展开。光标邻近有效括号时标出配对。

## 从源码构建与验证

需要 JDK 9+，同时具备 java、javac、jar。固定依赖已位于 `libs/`，无需 Maven、Gradle 或在线下载。依赖来源、SHA-256 和恢复下载方式见 [libs/README.md](libs/README.md)；第三方许可见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
# 可见窗口自动交互与组件渲染预览（需要交互桌面）
powershell -ExecutionPolicy Bypass -File .\build.ps1 -GuiTest
# 构建、测试后启动
powershell -ExecutionPolicy Bypass -File .\build.ps1 -Run
# 指定 150% FlatLaf 用户缩放的同一 GUI 回归
java -ea '-Dflatlaf.uiScale=1.5' -cp 'build/classes;build/test-classes;build/core-classes;libs/flatlaf-3.7.2.jar' txteditor.windows.GuiTest
# 10 次预热、30 次测量，会显示测试窗口
powershell -ExecutionPolicy Bypass -File .\benchmark.ps1
```

构建只读取 `../editor-core/src`，在本模块 `build/core-classes`、`build/core-test-classes` 编译并执行核心回归；不会调用核心构建脚本或改写核心 / 安卓目录。桌面源码和测试分别输出到 `build/classes`、`build/test-classes`，最终生成 `build/txteditor-windows.jar`。全体源码采用 `--release 8 -encoding UTF-8`。FlatLaf 保留官方原生库和多版本 JAR 资源，最终清单保留 `Multi-Release: true`。

默认构建执行核心、无头适配层及安全文件回归；`-GuiTest` 加测主题、缩放、快捷键绑定、查找面板显示 / 关闭 / 焦点、可见窗口剪贴板和文件对话框，并检查普通 / 最小窗口组件边界和文本对比度。GUI 测试通过 Swing 动作和组件驱动窗口，不代替真人输入法或系统真实按键验收。

预览位于 `build/preview-light.png`、`build/preview-dark.png` 和 `build/preview-*-compact.png`；查找与预览同时打开和单区预览分别见 `build/preview-markdown-search*.png` 和 `build/preview-markdown-compact*.png`。这些图片来自实际 Swing 组件渲染，150% 布局场景另加 `-150` 后缀。七款风格的明暗分屏效果见 `build/preview-style-*.png`。Robot 系统截图尝试另存为 `build/windows-screen-attempt*.png`，结果见 [TEST-REPORT.md](TEST-REPORT.md)。

## 文本和文件保护

打开严格 UTF-8，可读 BOM；CRLF / CR 统一为 LF，保存使用无 BOM 的 UTF-8、LF。非 UTF-8 显示编码提示并保留旧内容。另存为使用所选文件名，不自动追加后缀。取消选择、覆盖或离开保留当前状态。超过 16 MiB 的文件按只读方式打开：只读取开头 16 MiB 用于展示（不会把整份文件读进内存），保存入口一并置灰并说明"仅显示开头部分"，「另存为」仍可用；安卓端受内存限制直接拒绝打开（`TextKeys.TOO_LARGE_REFUSED`）。

会话草稿把文本、光标、选区、滚动、查找词和保存基准写入 `%LOCALAPPDATA%\TXTDesign\session\session.dat`，复用同一套临时文件加原子移动。编辑后 700ms 防抖落盘，切到后台与退出前各落一次；启动时若会话文件晚于上次正常退出（`lastExit`）就恢复文本与光标，状态栏只提示一次「已恢复上次会话」，新建或打开文件后清空会话。落盘失败只提示一次，不打断编辑；会话文件损坏时丢弃恢复但保留文件。

文件通路还包括拖放打开（多文件只取第一个并提示，未保存内容先走离开确认）、最近 8 条（缺失文件置灰）和保存前比对修改时间与大小（被其他程序改过时给「覆盖 / 另存为」两条路）。保存失败给「另存为 / 继续编辑」两条路，与安卓端一致；提示文案统一由 `TextKeys` 提供。

码点数不等同于复杂字形数量；空文档 1 行。内部索引采用 UTF-16，光标与选区吸附到完整代理项边界。修改状态比较最近成功保存文本，撤销回该文本后星号消失；历史保留最近 100 条，连续输入按编辑事务合并成一条（相邻、同段落、间隔小于 500ms），停顿、换行或保存 / 查找等动作会断开合并。

正常输入使用 `DocumentFilter` 局部回写；组合输入暂留控件，提交时以边界安全差分生成核心命令。撤销 / 重做 / 加载使用抑制标记。文件、查找、历史和主题切换前请求输入法提交，避免直接丢弃组合文本。

文件读写在 SwingWorker 中运行，等待期间禁用编辑、菜单和共用工具栏 Action。保存先写同目录 `.txteditor-*.pending` 临时文件并 force / 关闭，再尝试原子替换。不支持原子移动时，先复制 `.backup`，替换失败尝试恢复原文并保留恢复材料；错误框给出路径。只有成功完成才更新路径和保存基准。写入临时文件失败时会清理残缺的 `.pending`。完整临时文件写成后若替换失败，错误框会给出恢复路径，可继续编辑或另存为。该机制不承诺断电、硬盘故障或其他程序并发改写的事务保证。

## 验收材料与范围

实际验证、未测项目和预览记录见 [TEST-REPORT.md](TEST-REPORT.md)，算法设计见 [DESIGN.md](DESIGN.md)。

FlatLaf 配置依据官方[入门](https://www.formdev.com/flatlaf/)、[主题定制](https://www.formdev.com/flatlaf/customizing/)和[组件属性](https://www.formdev.com/flatlaf/client-properties/)说明。

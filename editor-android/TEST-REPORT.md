# Android 验证记录

## 2026-12-01 v1.12.0 移动端对齐、暗色模式与查找栏截断修复

- `powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Test` 通过。`assembleRelease`（R8 混淆与资源裁剪）构建成功，AdapterTest 7,676 项通过，`lintDebug` 通过，APK v2 签名校验通过。
- 修复 `fitSearchPanel()` 实时测量查找内容高度并在空间充足时使用 `WRAP_CONTENT`、统一全端按钮 40dp 视觉高度（保留 48dp 触区）与输入框多风格配色/圆角、状态栏改用轻盈顶边分割线，并新增底部一键深浅切换与「更多 → 深浅主题（跟随系统 / 浅色 / 深色）」。
- 本轮未连接实体机或模拟器运行 `device-test.ps1` 与真机截图，也未实测真人中文输入法。

## 2026-12-01 七款原生界面风格

- `powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Test` 通过。AdapterTest 7,676 项，Lint 0 错误、8 警告，APK v2 签名校验通过。调试 APK 与测试 APK 也通过构建。
- MuMu「TXTDesign QA」Android 15 专用模拟器中，`adb -s 127.0.0.1:16800 shell am instrument -w -e appearance check txteditor.android.tests/txteditor.android.DeviceTests` 浅色和深色各通过 96 项。逐一切换八项外观，检查原文、修改状态、撤销、选区、预览和蓝图工具栏位置，旋转后复核同一编辑模型和预览状态。
- 每种明暗模式下执行 `am force-stop txteditor.android`，再以 `-e appearance restore` 运行同一测试，均通过 7 项，覆盖已选风格和未保存的 Markdown 草稿恢复。七款风格各生成两张横屏实拍图，共 14 张，位于 `build/theme-previews/files/`。
- `powershell -ExecutionPolicy Bypass -File .\editor-android\device-test.ps1 -Serial 127.0.0.1:16800 -TestInstance` 最终复跑通过，常规回归 118 项、强停恢复 5 项。首轮在 Markdown 最近文件滚动位置断言中止，复跑通过。
- 本轮未验证实体机、真人中文输入法及 TalkBack。

## 双端 UI 改造（2026-12-01）

- `powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Test` 通过，DeviceTests 所用的调试 APK 与测试 APK 同样编译通过。AdapterTest 7,676 项，Lint 0 错误、8 警告，APK v2 签名校验通过。
- `powershell -ExecutionPolicy Bypass -File .\editor-android\device-test.ps1 -Serial emulator-5554` 在 API 37 专用模拟器上复现既有合成输入法断言，`zhong` 在候选提交前进入模型。改造前缓存 APK 同样复现，见 `build/ui-baseline/device-test-false.log`。默认测试保留这项断言。
- 在同一模拟器分别运行 `adb -s emulator-5554 shell am instrument -w -e nonCompositionFlows true txteditor.android.tests/txteditor.android.DeviceTests`、`-e restore true`、`-e stageThree true`，通过 116、5、10 项。定向检查覆盖查找替换、撤销、实际 SAF 取消、保存失败、强杀恢复及损坏恢复副本的回退。
- 定向运行 `adb -s emulator-5554 shell am instrument -w -e markdownLayout narrow txteditor.android.tests/txteditor.android.DeviceTests`，单区通过 19 项。把模拟器设为 1600×2800 并运行同一命令的 `-e markdownLayout wide`，横屏分屏通过 17 项。验证单区保留选区和源码锚点、预览块定位，以及分屏双向滚动。
- `powershell -ExecutionPolicy Bypass -File .\editor-android\preview.ps1 -Serial emulator-5554` 的 12 组布局生成 14 张真实屏幕截图，包含明暗、横竖屏、Markdown 单区／分屏、210 dp 窄屏及 200% 字体与键盘组合。大字体键盘场景执行 8 项断言，覆盖跨两行的查找命中完整位于正文视口内。
- 同一模拟器、相同样例和 100% 字体下，竖屏首屏可见非空视觉行从 9 增至 10，最后一行完整出现。改造前截图在 `build/ui-baseline/`，改造后在 `build/previews/`。
- 真人中文输入法、TalkBack 和中端 Android 实机的按键到重绘延迟未实测。

## v1.9.0 发布复验（2026-12-01）

- `editor-android/device-test.ps1 -Serial emulator-5554` 调用的 `build.ps1 -Test` 通过。AdapterTest 7,676 项，Lint 0 错误、10 警告，APK v2 签名校验通过。
- API 37 专用模拟器上的完整脚本在合成输入法测试复现 `zhong` 提前进入模型。后续设备用例和第二阶段的强杀恢复未执行。超限打开与旋转定向回归各通过 10 项。
- `editor-android/preview.ps1 -Serial emulator-5554` 的 11 组截图检查通过，截图和断言日志写入 `build/previews/`。

## P3 工程与测试覆盖（2026-12-01）

- `powershell -ExecutionPolicy Bypass -File .\editor-android\device-test.ps1 -Serial emulator-5554` 中的 `build.ps1 -Test` 通过。AdapterTest 7,676 项，Lint 0 错误、10 警告，APK v2 签名校验通过。新增草稿 v2 兼容、负数和截断字段长度、孤立低代理项输入回归。另以不存在的 `-Sdk` 运行构建脚本，确认报错且 `local.properties` 的 SHA-256 保持一致。
- 在专用 API 37 模拟器运行 `adb -s emulator-5554 shell am instrument -w -e oversizedOpen true txteditor.android.tests/txteditor.android.DeviceTests`，通过 10 项。覆盖提供者声明超 16 MiB 与未给大小、流式读取超限两条拒绝路径，断言提示、正文、未保存状态和 URI 均正确。另用 `-e stageThree true` 复跑原有定向回归，通过 10 项，包含旋转保留行号。
- 完整设备脚本通过新增超限用例后，在既有合成 `InputConnection` 组合态断言再次失败，`zhong` 提前进入模型。该断言之后的用例与脚本第二阶段的强杀恢复未执行。本批未验证实体机或真人输入法。

## P2 一致性、生命周期与无障碍回归（2026-12-01）

- `powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Test` 通过。AdapterTest 7,667 项，Lint 0 错误、10 警告，APK v2 签名校验通过。新增畸形草稿字段校验，超过 32 MiB 的旧草稿往返用例仍通过。
- 已安装调试包和测试包后，在专用 API 37 模拟器运行 `adb -s emulator-5554 shell am instrument -w -e stageThree true txteditor.android.tests/txteditor.android.DeviceTests`，通过 10 项。覆盖损坏恢复副本回退、旋转保留行号、UTF-16 光标列与 LF、预览链接和图片文本、预览块触摸高度、超 2 MiB 提示。
- `powershell -ExecutionPolicy Bypass -File .\editor-android\device-test.ps1 -Serial emulator-5554` 已执行。完整脚本在合成输入连接的 `zhong` 组合态断言失败，模型在预期提交前已有组合文本，后续完整设备与强杀恢复用例未通过此脚本验收。实体机、读屏和外部应用跳转未实测。

## P1 性能与流畅度批次回归（2026-11-30）

对应 v1.9.0 前的 P1 性能与流畅度优化批次（安卓部分）。

- `.\editor-android\build.ps1 -Test` 通过：`assembleRelease` + `adapterCheck` + `lintDebug` 全部 `BUILD SUCCESSFUL`，Lint **0 errors, 10 warnings**，APK 1,679,202 字节并由 `apksigner` v2 校验通过。脚本末尾删除 `.idsig` 的一步在沙箱下被拒（`[safe-delete] path-not-found`），不影响构建与断言。
- AdapterTest **7,666** 项（本批次新增 30 项）：`TextEdits.committedText` 在干净文本上返回同一引用（`!=` 即失败）、`\r\n` 与孤立代理项仍被重写、`TextEdits.shiftRange` 六种编辑位形（窗口前插入 / 紧贴末尾插入不扩张 / 窗内插入 / 跨越起点删除 / 整窗删空 / 头部插入整体右移）、`RecentFiles` 内存快照版与文件版行为一致（去重置顶、位置记忆、无变化不写盘）。
- 本轮改动覆盖：`CoreEditText` 用 `textSynced` 标记 + `model.isBoundary` 消除光标移动时的 3 次全文拷贝、`sync()` 复用同一份平台文本快照；`HighlightController` 修正 `visualLine()` 漏减 `getTotalPaddingTop()`、`exceedsUtf8Limit` 下沉 worker、`apply()` 只清旧贴色窗口并按主题缓存颜色表、span 池上限 4096；`MarkdownAdapter` 代码块词法移出主线程、`ItemAnimator` 置 null、Holder 复用 `OnClickListener`；`EditorViewModel` 先查 `OpenableColumns.SIZE` 快速拒绝并按大小预分配、`RecentFiles` 改为内存快照；`MainActivity` 缓存 28 个高频 View 并给 `fitSearchPanel()` 加尺寸/状态短路。
- 未执行：`device-test.ps1`、`preview.ps1` 与实体机验证。光标吸附、预览代码块配色、深浅色刷新时序、键盘动画下的面板高度属于渲染与输入法行为，JVM/构建检查不能覆盖，需在模拟器或测试机上回归；`visualLine()` 的 padding 修正在纯 JVM 里没有 Layout 可测。

## P0 优化批次回归（2026-11-30）

对应 v1.9.0 前的 P0 正确性与数据安全优化批次（安卓部分）。

- `powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Test` 通过：`BUILD SUCCESSFUL`，含 `assembleDebug`/`assembleRelease`、`adapterCheck`、`lintDebug` 与 APK 签名校验（v2 通过，debug 证书）。
- 本轮改动：`EditorViewModel` 把 `MdParser.parse` 移到独立 `parse` 单线程执行器并用 `volatile latestPreview` 跳过过期请求；`HighlightController.flushPending()` 在组合被取消、文本无增量时补派发一次；`CoreEditText.sync()` 在该路径调用它；`CoreEditText.toggleFold()` 去掉全局 `setLineSpacing(0, ...)`、补 `highlight` 判空与两行块早退；`MarkdownAdapter.code()` 在 Holder 复用后重设 `monospace` / `13sp`。
- 未执行：`device-test.ps1`、`preview.ps1` 与实体机验证。折叠行距、预览字体、输入法组合取消后的高亮这三项属渲染与输入法行为，JVM/构建检查不能覆盖，需在模拟器或专用测试机上回归。

## 双端编辑与定位功能的本地回归（2026-11-25）

- `powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Test` 通过。AdapterTest 7,636 项，包含最近打开记录版本 1 兼容及版本 2 位置往返。Lint 0 错误、10 警告，APK v2 签名验证通过。
- `powershell -ExecutionPolicy Bypass -File .\editor-android\device-test.ps1 -Serial 127.0.0.1:16800 -TestInstance` 在本次新建的 MuMu Android 15 实例 TXTDesign QA 通过。主流程 102 项、强杀恢复 5 项。新增覆盖全部替换与撤销、标题大纲、分屏双向滚动、预览定位、最近文档恢复光标与视口，以及折叠布局与正文历史。
- 设备检查由 Instrumentation 驱动。实体手机、真人输入法和性能预算未复测。

## 历史验证

更早版本的测试环境、完整结果和截图说明见 [v1.8.0 发布时的验证记录](https://github.com/mikubob/TXTDesign/blob/v1.8.0/editor-android/TEST-REPORT.md)。

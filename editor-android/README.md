# 简文本安卓端

Java + XML 的 Material 3 单文档 UTF-8 编辑器，最低 Android 8.0（API 26）。共享编辑核心直接编译相邻 `../editor-core/src/main/java`；没有复制核心或改写为 Compose/Kotlin。

## 构建与安装

这是可由 Android Studio 直接打开的标准 Gradle Android 工程，工程根目录为 **editor-android/**。固定版本：Gradle Wrapper **8.11.1**（含官方 SHA-256 校验）、AGP **8.9.2**、Material Components **1.12.0**、AppCompat **1.7.0**、Lifecycle ViewModel **2.8.7**。使用 API **35 revision 2**、Build Tools **36.0.0**、minSdk **26**、targetSdk **35**、Java **8** 字节码。本机已验证构建 JDK **21.0.9**；AGP 的 JDK 基线为 17，本工程已验证 JDK 21。

在项目根目录的 PowerShell 执行：

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Test
```

首次构建需联网下载 Wrapper 与 Maven 依赖；SDK Manager 安装 Android SDK Platform 35 和 Build Tools 36.0.0。脚本也接受 `-Sdk 'SDK目录'`，默认依次读取 ANDROID_HOME、ANDROID_SDK_ROOT、LOCALAPPDATA/Android/Sdk。脚本生成本机 `local.properties`；它不纳入版本管理。

产物：**build/txteditor-android.apk**（脚本便捷副本）；Gradle 原始产物位于 `build/outputs/apk/release/SimpleText-release.apk`。发布变体启用 R8 混淆与资源裁剪并沿用调试证书签名，体积约为调试包的四分之一。`-Test` 执行真实编译、JVM 适配检查、Android Lint 和 APK 签名校验。依赖下载完成后，可在本模块运行：

```powershell
.\gradlew.bat --offline assembleRelease adapterCheck lintDebug
```

连接一台已授权手机或模拟器：

```powershell
powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Install
# 多设备时明确指定：
powershell -ExecutionPolicy Bypass -File .\editor-android\build.ps1 -Install -Serial emulator-5554
```

也可直接把 APK 复制到手机并安装。包名保持 `txteditor.android`。现有调试证书从 `build/debug.keystore` 迁移至 **signing/debug.keystore**，新 APK 与旧版同签名，可覆盖安装保留草稿。请备份这个本地演示证书；Gradle clean 不会删除它。新检出首次使用脚本时会优先迁移旧证书，否则生成调试证书。证书不提交版本库，不用于商店发行。若安装报告签名不一致，脚本会停止，**不会卸载或清除用户数据**。

## 操作与界面

- 顶部显示文件名、未保存状态、保存和更多操作。长文件名从中间省略，窄屏或大字体时保存可显示为图标，保留 48 dp 触区、无障碍名称和长按提示。更多菜单提供新建、打开、最近文件、另存为、关闭和文件信息。
- 「最近文件」子菜单按打开时间倒序列出最近 8 个文档（同一 URI 只留最新一条），点一下即可续开并恢复光标和源码滚动位置。授权失效时提示重新选择。记录写在应用私有目录 `recent.bin`，旧记录从文档开头打开。
- Markdown 文档在底部切换「编辑／预览」，较宽且有足够高度时切换「编辑／分屏」。单区切回源码保留选区与滚动位置，分屏左右对照并按块联动，停止输入约 0.2 秒后重新渲染。点预览块定位到源码，或在更多菜单打开「Markdown 大纲」并点选标题。`http`、`https` 和 `mailto` 链接交给系统应用打开，图片显示替代文本。超过 2 MiB 时预览区显示降级提示。
- 撤销、重做和查找位于正文下方。撤销、重做使用紧凑图标按钮，48 dp 点击区域、文字无障碍说明和长按提示。禁用状态会变淡。Ctrl+Z、Ctrl+Shift+Z、Ctrl+Y 仍进入同一共享核心，保留最近 100 条历史。
- 查找可展开、关闭；替换单独展开。Material 输入框支持清空，键盘“搜索”执行下一处，“完成”执行单次替换。按字面区分大小写。下一处从选区末尾查找，上一处查找选区开头之前的完整命中，两个方向都支持回绕。面板显示匹配总数，替换词留空表示删除。当前选区不是匹配时先查找再替换。「更多文件操作」里的「跳转到行」将光标移到输入行号的行首。「全部替换」从头替换非重叠命中，显示替换数，可一次撤销。超出 16 MiB 时保留原文。
- 更多菜单提供缩进、反缩进、复制当前行、Markdown 待办与代码围栏、行号开关和代码块折叠。Java、C、C++、JSON 每次可折叠一个多行括号块，保留首尾行，编辑正文自动展开。旋转或切换主题后保留行号开关。光标邻近有效括号时以底色和下划线标出配对。源码语言关闭句首自动大写。
- 底部操作栏提供一键明暗切换按钮，「更多 → 深浅主题」可选跟随系统、浅色或深色；「更多 → 界面风格」提供经典、纸本编辑室、蓝图工作台、复古按键编辑器、云母工作台、纸页与笔记、便签编辑板和复古机械台。选择均存入应用偏好。蓝图将编辑操作放到文档标题下方，纸本和笔记使用衬线预览，便签在空间允许时直接显示大纲按钮。
- 查找条包含查找词、上一处、下一处和关闭，替换可单独展开。横屏宽度足够时查找停靠左侧。键盘出现时优先显示源码和当前查找命中，并收起统计。空间不足时编辑动作可从更多菜单打开，可用高度不足 160 dp 时暂时隐藏顶部工具栏。搜索区可滚动，键盘、系统栏及刘海区域通过 WindowInsetsCompat 处理。
- 返回先收起查找面板或预览，再进入未保存离开流程。新建、打开、关闭及返回可保存、放弃或取消；保存失败、取消文件选择均不执行后续离开操作。
- 状态栏和「文件信息」显示光标行列、Unicode 码点数、逻辑行数和 `UTF-8 / LF`。空文档为 1 行，末尾换行增加 1 行，列按 UTF-16 单元计数。文件 I/O 期间暂停编辑。

## 文件与恢复

SAF 的 ACTION_OPEN_DOCUMENT / ACTION_CREATE_DOCUMENT 通过 ContentResolver 访问 URI，不转换文件路径，不申请存储或联网权限；提供者允许时保留持久化授权。URI 失效、文档移动或读取失败仍保留当前文本。

共享 TextCodec 严格解码 UTF-8，接受首 BOM，将 CRLF/CR 转 LF，保存不添加 BOM。非法 UTF-8 拒绝打开。文件打开和保存的上限为 16 MiB，按 UTF-8 字节计。超过保存上限时保留编辑内容与私有草稿。完整文本镜像与统计仍有 O(N) 成本。

保存回原 URI 前比较打开时或上次成功保存时的 SHA-256。原文件已变化、无法重读或旧草稿缺少校验值时，先询问覆盖、另存为或取消。真正写入前用 AtomicFile 落盘应用私有 recovery.bin，备份失败就停止。提供者写入或关闭失败时，保留文本、原 URI、修改状态和恢复副本，Material 对话框提供“另存为”。成功后才更新保存基准并清理恢复副本。SAF 提供者不保证原子覆盖，失败后原目标可能部分写入，恢复副本用于保护编辑内容。

AppCompatActivity 通过自身 ViewModelStore / ViewModelProvider 管理唯一 EditorViewModel，不再手工保留 Store。旋转保留同一核心对象、选区、历史、查找字段及滚动位置；I/O 在单线程执行器进行，核心只在主线程访问。

编辑空闲 700 ms 和退到后台时写 draft.bin，包含文本、最近保存快照、URI、内容校验值、选区与查找状态。版本 1 和 2 的草稿仍能读取。重启选择较新的草稿或覆盖前恢复副本。较新的恢复副本损坏时会尝试普通草稿，并保留损坏副本。进程重建后历史重新开始，旋转保留历史。明确放弃后新建/关闭替换旧草稿。断电或草稿写入前强杀，仍可能丢失最后不到 700 ms 的输入。

CoreEditText 保留输入法组合区、代理项边界和核心同步适配，仅将控件基类接入 AppCompatEditText。候选提交后以一次最小区间替换送入核心；保存、后台与旋转前提交组合。不逐字 setText，不启用第二套原生撤销；程序回写抑制监听。UTF-16 选区吸附完整代理项边界，半个代理项删除会删除整个表情；完整字素簇处理不在本期范围。

## 设备回归与预览

```powershell
# 会替换测试安装的当前文档与草稿，只对测试模拟器执行
powershell -ExecutionPolicy Bypass -File .\editor-android\device-test.ps1 -Serial emulator-5554

# 先执行设备回归安装测试 APK，再生成真实屏幕截图
powershell -ExecutionPolicy Bypass -File .\editor-android\preview.ps1 -Serial emulator-5554
```

设备脚本构建主/测试 APK，再检查编辑、中文组合、选区、100 条历史、查找替换、旋转、SAF 取消、UTF-8 读写、失败恢复副本与强杀恢复。仅独立测试 APK 包含故障文档 Provider。实体测试机需显式加 `-TestInstance`；不要在含工作文档的安装上运行。脚本不会卸载主应用。

预览脚本仅接受模拟器，会写演示草稿、切换明暗/横竖屏/字体与屏幕尺寸；结束时恢复原显示设置。新生成的截图与断言日志存放在 `build/previews/`。仓库 `previews/` 中保留已有的示例截图。InputConnection 合成测试不能代替所有真机中文输入法候选点击。七款风格的明暗切换、旋转和强停恢复由 `DeviceTests` 的 `appearance` 模式检查。当前实测及未测项见 [TEST-REPORT.md](TEST-REPORT.md)。

## 结构与版本依据

`src/main/java`：Activity、核心控件适配、ViewModel、私有草稿；`src/main/res`：Material XML 与明暗主题；`src/test`：无设备 JVM 自检；`src/androidTest`：独立回归与截图；`gradle/wrapper`：标准 Wrapper；`signing`：本机调试签名。

采用已验证的稳定版本进行渐进升级，未追随最新组件版本：
[AGP 8.9 官方兼容表与 8.9.2 修复](https://developer.android.com/build/releases/agp-8-9-0-release-notes)、
[Gradle 8.11.1 Java 兼容表](https://docs.gradle.org/8.11.1/userguide/compatibility.html)、
[Material 1.12.0 官方发布](https://github.com/material-components/material-components-android/releases/tag/1.12.0)、
[Material3 / AppCompat 接入指南](https://github.com/material-components/material-components-android/blob/1.12.0/docs/getting-started.md)、
[AppCompat 官方版本记录](https://developer.android.com/jetpack/androidx/releases/appcompat#1.7.0)、
[SAF 官方文档](https://developer.android.com/training/data-storage/shared/documents-files)。

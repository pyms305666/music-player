# 项目进度

## 2026-12-29　5.3.0 正式发布

[GitHub Release 5.3.0](https://github.com/pyms305666/music-player/releases/tag/5.3.0) 已设为最新正式版。[源码构建检查](https://github.com/pyms305666/music-player/actions/runs/52493289119) 7 项通过，标签对应 `3ee0a73`。已从公开链接重新下载 Windows EXE、Android 签名 APK、构建记录和 SHA-256 清单，四份附件均与本地一致。详见[发布说明](release-5.3.0.md)和[项目进度](../项目进度.md)。

## 2026-12-29　5.3.0 双端磨砂玻璃与 Windows 标题栏

- [界面实测与预览包](glass-5.3.0.md) 记录了 Windows 11 标题栏、四处菜单、播放工具和手机端站内弹窗的更新。桌面下拉菜单只模糊播放器自身的一小块背景。Android 根据设备能力启用跨窗口模糊，沿用原生文件选择器。
- 桌面打包 JAR 经 JUnit Platform 定向复测 20 项通过，Gradle 测试进程遇到本机缓存锁占用。青绿及暖色两套 JavaFX 场景共检查 28 张快照，另核对原生标题栏三种显示状态。Android 模拟器 6 项 UI 用例通过，三种封面下复查了文字对比度、选项和音效滑杆。试用包保存在 `build/glass-530/`，未进行全量回归、物理设备验收或正式发布。

## 2026-12-29　5.3.0（50300）双端修复与播放工具升级 · 本地预览版

- [升级说明、截图和核对记录](upgrade-5.3.0.md) 逐项对应 [5.2.1 定向检查](review-5.2.1.md) 中的 10 项修复和 2 项优化。涉及选词持久化、歌单换版与重复判断、预览隔离、曲库筛选、歌词偏移与翻译匹配、桌面布局、Android 格式文案、刷新合并和共享频谱。
- Windows「播放工具」和 Android「更多」提供校准、音效、详情、定时及动效选择。队列可编辑，Windows 支持迷你播放器。音效、淡入淡出和交叉淡化默认关闭。
- 定向测试共 102 项通过，含共享 50、桌面 36、Android 模拟器 16。桌面实际播放交互与音效检查另列。验证中修复了临时开启淡化后音量过低、Media3 空缓冲区导致的播放错误及小屏布局问题。
- 已在 `build/upgrade-20261229/` 生成并核对 Windows x64 免安装包与 Android 调试包。没有全量回归、物理设备、真实平台联网或长期耗电验收。未提交、推送或正式发布。

## 2026-12-29　5.2.1 代码、算法、界面与功能定向检查

- [检查报告和截图](review-5.2.1.md) 列出 10 项待修复问题与 2 项优化。先处理手选歌词持久化、歌单换版、预览误跳转和缺少主 ID 时的错曲问题，再修复歌词时间、曲库筛选和界面遮挡。
- Windows 与共享模块 31 项定向测试通过，另做受控复现和静态核对。Android 歌词写入试验使用真实控制器和内存替身。未做全量检查、设备验收或在线下载测试，未修改应用源码与版本。

## 2026-12-23：5.2.1 双端磨砂玻璃统一、60fps 高动态音柱升级与手机端歌词区扩展

- 桌面端视觉统一与「我的歌单」玻璃化：五色流体氛围层上提至 `desktopWindowRoot` 全窗铺底，常规三栏顶栏/侧栏/在线抽屉/底部 `20px` 悬浮坞、沉浸模式 `22px` 悬浮控制坞及 `PlaylistWindow`（「我的歌单」及预览/对话框）全部统一为随封面主色动态微染的半透明磨砂玻璃材质（不使用 `GaussianBlur`）。
- 双端 32 柱高动态音柱对齐：共享 `AudioSpectrumAnalyzer` 升级至 `32` 柱 / `-72dB` 门限（对数分窗 + 高频斜率补偿 + 对比拉伸 + `stepPhysics` 峰值小帽物理）；桌面 `SpectrumWaveView` 与 Android `AndroidSpectrumWaveView` 同步实现 AGC、瞬态爆发增强、60fps 弹性律动（静止自动停帧）、亮度呼吸、上下对称慢落 Peak Cap 与高潮柔光。
- Android 统一与歌词区扩展：播放控制坞、底部导航栏、歌词卡片、右上角按钮及 `PlaylistActivity` 统一接入动态磨砂玻璃（`DynamicGlassPanelStyle`）；优化垂直/水平边距使歌词区可视行数从 ~2 行增至 6–7 行，修复三键导航 `BottomNavigationView` 底部留白重复叠加与封面光晕首帧硬边问题，经 `PocketTab-Test` 模拟器实机截图确认。
- 升版 5.2.1（versionCode 50201），发布说明见 [docs/release-5.2.1.md](release-5.2.1.md)；从干净提交重建双端产物，推送 `codex/playlist-import` 并等待 CI 通过后以 `scripts/publish-release.ps1` 发布，最终状态以 GitHub Release 与 CI 页面为准。

## 2026-12-13：5.1.4 手机端光效、动效、全界面动态变色与歌词效果对齐电脑版

- 全页流体光效与实时频谱：共享模块新增 `DynamicThemeColors` 与 `AudioSpectrumAnalyzer`（256 点 FFT）；Android 端新增全页五色流体氛围层（`AmbientFluidView`）、ExoPlayer `TeeAudioProcessor` 免权限频谱总线（`AudioSpectrumBus`）、24 根对称声波条（`AndroidSpectrumWaveView`）、曲库三柱跳动音浪（`MiniEqualizerView`）与封面呼吸缩放/渐显。
- 全界面动态变色与歌词对齐：播放键、进度条、竖向音量条、导航栏、主按钮、搜索边框、无损角标及曲库高亮均随封面 700ms 平滑变色；`AndroidLyricsPresenter` 对齐桌面端四级景深发光、44dp 上下边缘渐隐、340ms 平滑居中缓动、防抢滚保护及点击歌词跳转播放。
- 升版 5.1.4（versionCode 50104），发布说明见 [docs/release-5.1.4.md](release-5.1.4.md)；从干净提交重建双端产物，推送 `codex/playlist-import` 并等待 CI 通过后以 `scripts/publish-release.ps1` 发布，最终状态以 GitHub Release 与 CI 页面为准。

## 2026-12-13：5.1.3 专辑封面搜索修复与多语种歌词选择

- 专辑封面修复与自愈：网易云改用 `cloudsearch/pc` + Gson 层级解析并兜底 `song/detail`；QQ 音乐迁至 `musicu.fcg` 拼 800×800 封面；酷狗清洗 `{size}` 模板为 `400` 并升级 HTTPS；新增 `ItunesArtworkProvider` 覆盖外语及小语种曲目；修复历史缓存空封面/`{size}` 坏链接并在远程封面下载失败时保留已有内嵌封面。
- 多语种多版本歌词选择：桌面端与 Android 端均新增「选择歌词版本」按钮与弹窗，并行汇聚网易云、QQ、酷狗、LRCLIB 多条候选（支持原词、双语合并与自定义关键词重搜），切换时同步更新候选封面（无封面时保留原封面）。
- 升版 5.1.3（versionCode 50103），发布说明见 [docs/release-5.1.3.md](release-5.1.3.md)；从干净提交重建双端产物，推送 `codex/playlist-import` 并等待 CI 通过后以 `scripts/publish-release.ps1` 发布，最终状态以 GitHub Release 与 CI 页面为准。

## 2026-12-13：5.1.2 桌面端沉浸视觉升级、样式修复与发布

- 桌面端新增 Apple Music 风格全窗口双栏沉浸模式与平滑切换动画、封面主题强调色派生与色板平滑插值（`DominantColorExtractor`）、对称细丝声波条（`SpectrumWaveView`）、曲库当前播放行三柱跳动音浪（`MiniEqualizer`）、矢量 SVG 图标（`UiIcons`）、浮动磨砂状态提示（`ToastOverlay`）、进度条悬停预览气泡与静音按钮。
- 样式细节修复：去掉底部圆形播放控制按钮与静音按钮在常规、悬停、按下与聚焦态下的方形边缘框；为 `ComboBox` 下拉菜单与 `ContextMenu` 右键菜单设置不透明深色背景（`#17202E`）并去除弹窗选项聚焦蓝框。
- 升版 5.1.2（versionCode 50102），发布说明见 [docs/release-5.1.2.md](release-5.1.2.md)；从干净提交重建双端产物，推送 `codex/playlist-import` 并等待 CI 通过后以 `scripts/publish-release.ps1` 发布，最终状态以 GitHub Release 与 CI 页面为准。

## 2026-11-07：4.3.1 深空流光 UI 方案差距补齐

状态：源码修改、桌面全量验证与 Android 调试 APK 构建已完成。针对《2026-11-04 幽蓝深空流光感设计方案》的差距评估结论，补齐剩余项并修复桌面歌词工具栏遮挡。

### 已完成

- 桌面播放条音质徽章：`AudioFileInspector` 新增 `qualityLabel(Path)`，沿用"看文件头不看后缀"的设计，识别 FLAC/WAV/APE 魔数与 MP3 帧头码率（区分 MPEG1/MPEG2 码率表，如 320K）；`PlaybackControls` 在歌名旁新增胶囊徽章，播放解析成功后异步检测实际播放文件并展示，识别不出时按扩展名兜底。
- 桌面歌词工具栏遮挡修复：工具栏从歌词卡片悬浮层改为独占一行置于歌词区上方，滚动歌词不再被锁定/字号/纯歌词按钮遮挡（用户截图反馈）。
- Android 动态流光：`MainActivity` 通过 Glide 加载回调异步采样封面主色（降采样 16x16 取平均，饱和度 0.30–0.70、明度 0.15–0.35 夹取，与桌面同规则），程序化重建封面背后径向流光层；加载失败或无封面恢复默认幽蓝。
- 歌词样式按规范统一（双端）：焦点行纯白 `#FFFFFF` 加粗，桌面端附白色外发光；非焦点行褪光为 45% 白。Android 无时间戳歌词整体保持纯白可读。
- 取色亮度钳制按规范调整为 15%–35%（原 20%–40%），单元测试断言同步更新并对 HSB 往返浮点误差加容差。
- Android 细节修正：播放面板改半透明深空色（`surface_glass`）保持浮岛质感，输入框圆角 10dp→16dp，新增底部导航半透明浮岛背景（1dp 顶部微光高光线）。

### 未实施项（含原因）

- 在线搜索结果逐首音质徽章（规范 6.3 第二条）：当前五个来源的搜索接口响应不含每首歌的码率/格式字段，音质仅在实际取源时由来源策略决定（如酷我 320k→flac→128k）；实施方案的 Global Constraints 明确"严禁修改网络解析 API"，补齐该徽章需扩展 shared 的 `OnlineTrackInfo` 模型与全部来源提供器，属业务层改动，超出本次 UI 范围，未实施。Android 播放条徽章维持扩展名判定（本地 SAF 场景头部探测成本高，价值有限）。

### 自动验证与构建

- 桌面验证（verify.ps1）：107 项测试全部通过（含更新后的 `DominantColorExtractorTest` 钳制断言），1 个既有 Windows 符号链接用例跳过；构建发布工具门禁、正式签名门禁与发布状态检查通过。
- Android 调试 APK：`android-app\build-apk.ps1` 构建成功，产物 `android-app\dist\ZA音乐-Android-4.3.1-debug.apk`（2026-11-07 10:36）。
- 未做模拟器视觉走查：性能 AVD 为无头挂具环境（盘符映射与临时分区参数），本次未复现；桌面与 Android 的界面效果建议以 `run.ps1 run` 与 `build-apk.ps1` 实机运行确认。

### 用户反馈与流光可见性增强（同日）

用户在真机与桌面验收 4.3.6 时反馈看不到流光效果。分析确认机制在工作但可见性不足，已增强并经运行截图验证：

- 桌面内容区流光径向渐变透明度 0.25→0.40、半径 65%→78%，封面阴影光晕同步增强（0.35→0.50）。
- Android 封面光晕层从封面外扩 24dp 加大到 72dp（四周各留 36dp 可见光环），起始透明度 0x4D→0x99，并对小面积光环渲染色提亮至明度 0.45–0.70（取样规范值不变，仅渲染时提亮）。
- 双端取色增加灰白封面回退：平均色饱和度低于 0.10（近灰白封面）时直接使用默认幽蓝，避免 HSB 色相归零产生脏红色光晕。
- 运行截图验证（PrintWindow 捕获真实窗口内容）：流光清晰可见；歌词工具栏不再遮挡歌词；播放条音质徽章正确显示（AAC 实测）；歌词焦点行纯白加粗发光、非焦点褪光。
- 版本号升至 4.3.6（versionCode 40306），双端重新打包交付用户验收。

### 4.3.7 发布（同日）

- 用户验收 4.3.6 后要求正式发布。版本升至 4.3.7（versionCode 40307），发布说明见 `docs/release-4.3.7.md`。
- `scripts/android-signing.py` 在未安装 PowerShell 7 的机器上会失败，已增加回退：优先 `pwsh`，缺失时使用系统自带 Windows PowerShell 执行既有 `Invoke-ZaGradle` 流程，构建与签名行为不变。
- 流程：提交全部 UI 改动与文档 → 从干净源码重建 Windows 安装包（`package.ps1`）与正式签名 Android APK（`scripts/android-signing.py`，DPAPI 签名材料 + 密钥轮换链校验）→ 推送 `codex/playlist-import` → 等待该提交的 `build.yml` CI 通过 → `scripts/publish-release.ps1` 创建并核验 GitHub Release。
- 发布结果：源码提交 `2ff1a18`（远端分支与提交一致），CI [Build and verify #42336659462](https://github.com/pyms305666/music-player/actions/runs/42336659462) 通过；[Release 4.3.7](https://github.com/pyms305666/music-player/releases/tag/4.3.7) 已发布为 latest，附件 `ZA-Music-Windows-4.3.7.exe`（70,684,672 字节）、`ZA-Music-Android-4.3.7.apk`（19,414,797 字节，正式签名）、`build-info.json` 与 `SHA256SUMS.txt`，脚本已逐项核对远端附件散列与标签指向。`gh auth login` 在用户设备上以浏览器设备流完成。

### 2026-11-07：4.3.8 流体流光升级与发布

- 用户验收后确认光效为静态，要求 Apple Music 式大面积流体光效并明确授权越过性能红线。
- 实现：背景铺设多个大尺寸软边径向渐变色团（桌面 5 个、Android 3 个），颜色来自封面整体与四象限区域色板（`DominantColorExtractor.extractPalette`）；各色团以互错周期独立漂移与呼吸，叠加形成非重复的流动感。色板只贡献色相，渲染时统一提升到高饱和（0.72）高亮度（0.92）——封面平均色的原始明度叠加透明度后在深底上会显得灰暗（像素取样证实：平均色 (180,139,99) 叠 65% 透明度后为 (124,99,77)，观感等于没有）。
- 关键缺陷与修复：① 色团尺寸绑定父容器宽高形成循环布局依赖，播放触发的重布局使尺寸变为无穷大、色团整体消失（探针实测 w=2147483647），改用 setScaleX/Y 固定放大倍数；② 桌面 GaussianBlur 色团层在 Media 播放器初始化后停止渲染（播放后背景全黑），桌面移除真实模糊、保留软边渐变（视觉等效），Android 在 API 31+ 用 RenderEffect 模糊并有版本回退；③ 播放不显示内嵌封面（原依赖歌词查询回调携带封面 URL），改为 onReady 即显示内嵌封面并驱动流光，歌词查询无封面时不再清除已有封面。
- 其他：桌面封面 ColorAdjust 提亮 12%；删除 styles-desktop.css 中 JavaFX 不支持的 `--app-*` 变量组（消除 4.3.1 以来的 CSS 解析错误）；`scripts/android-signing.py` 在无 PowerShell 7 的机器回退使用 Windows PowerShell。
- 验证：桌面 107 项测试通过；真实窗口像素取样确认待机（默认幽蓝）与播放（封面暖色调）两态色团持续渲染，漂移与呼吸动画正常，封面亮度提升。
- 发布：升版 4.3.8（versionCode 40308），发布说明见 `docs/release-4.3.8.md`；从干净提交重建双端产物，推送 `codex/playlist-import` 并等 CI 通过后以 `scripts/publish-release.ps1` 发布，实时状态以 GitHub Release 与 CI 页面为准。

## 2026-11-01：歌手搜索与歌曲下载优化

状态：源码修改、自动验证、联网实测和本地构建已完成。针对用户搜索“黄霄云”结果不全的问题，增加可见结果，并优先验证酷我、咪咕的实际下载。

### 已完成

- 酷狗和酷我每次请求及解析的上限从 10 首提高到 50 首，网易云从 8 首提高到 50 首；结构化解析和已有正则后备同步调整。
- 咪咕接口每页最多返回 20 首，播放器最多读取前三页并按 contentId 去重。后续页报错时保留已取得的歌曲；第一页报错仍报告来源失败；取消会中止请求。
- 网易云实际响应可能在歌曲 ID、名称之前放置嵌套专辑和歌手信息。旧解析会误读嵌套 ID（例如 0），接着用后备规则生成“未知歌手”；现在按 JSON 对象层级读取歌曲、歌手及专辑。
- 用户主动选择的歌曲仍先尝试其原来源。需要换源时，先筛选全部匹配候选，再按酷我、咪咕、其他来源排序，最后保留最多 6 个候选，避免候选尚未排序就被截断。
- 版本更新为 4.2.5（Android versionCode 40205），同时更新 README、项目说明和全量附录。

### 实际联网验证

2026-11-01，使用最终构建的共享代码查询“黄霄云”，五个来源均完成，共返回 214 条来源结果：酷狗 50、酷我 50、咪咕 60、QQ 4、网易云 50。结果可能包含跨来源重复歌曲、其他歌手或不同版本，不能当作 214 首不同歌曲；在线来源数量会随接口和网络变化。

直接关闭自动换源，分别完成以下下载并通过程序的音频文件校验：

| 来源 | 实测歌曲 | 文件大小 | JavaFX 读取时长 |
| --- | --- | --- | --- |
| 酷我 | 黄霄雲《星辰大海》 | 8,317,585 字节 | 约 3 分 28 秒 |
| 咪咕 | 黄霄雲《烟火里的尘埃》 | 12,402,105 字节 | 约 5 分 10 秒 |

两份文件通过 JavaFX Media 加载并读取时长；没有以人工听完整首的方式验收。测试文件保存在项目的 `build/search-download-qa-20261101/final-kuwo` 与 `final-migu`，未使用或修改个人曲库。上述验证仅证明当时这两首歌可从各自来源下载；其他歌曲受来源可用性和授权条件影响，不能保证均可下载。完整命令输出见 `build/readability/search-live-final.log`。

### 自动验证与构建

- 桌面验证：72 项，0 失败、0 错误、1 个既有 Windows 符号链接用例跳过；构建与发布工具门禁通过。
- shared 桌面与 Android Java 17：各 130 项，全部通过；新测试覆盖 50 条解析、网易云嵌套字段、咪咕三页及失败恢复、酷我和咪咕换源优先级。
- Android 调试 APK、测试 APK 和 lint 构建通过；lint 0 错误、33 个已有警告。本轮没有在 Android 设备上进行真实在线下载。
- 新 Windows 安装包：[ZA音乐-4.2.5.exe](../build/installer/4.2.5-20261101-162550/ZA音乐-4.2.5.exe)，SHA-256 为 `91e5bd03721aa78ab5e2f6b1132f9b3e3620cc8193c2b688c64263c2300669ed`。本轮已构建，未在隔离 Windows 系统实际安装或发布。
- 构建证据：`build/readability/search-package.log`、`build/readability/search-android.log`；全量附录的最终扫描和覆盖结果见 `build/readability/search-inventory.log`。

搜索总预算、取消和按来源增量显示沿用现有机制；咪咕分页最多三页，QQ 当前使用的建议接口返回数量较少。需要寻找更靠后的歌曲时，可以使用“歌手 + 歌名”缩小范围。程序仍需联网访问各来源，接口或服务条件变化时结果可能不同。

### 发布验证中的 Windows 路径修复

首次远端 Windows CI 使用 `RUNNER~1` 短路径，迁移测试发现曲库中已有文件可能以短路径或目录链接引用同一真实音频。数据库迁移现在匹配实际源文件，并在目标已有别名记录时复用该记录，避免重复曲库或留下失效的歌曲及歌单引用；已新增源和目标目录链接回归。测试临时目录先解析真实路径，子进程参数使用 Base64 包装 UTF-8，避免英文 Windows 代码页损坏中文路径和阶段名。修复后的桌面及共享回归、六个迁移界面场景和实际 Windows 短路径临时目录中的迁移测试已通过；Android 正式签名隔离探针通过。最终重建、CI 及发布状态以对应提交的 GitHub 运行记录和 Release 为准。

### GitHub CLI 发布门禁兼容修复

首次调用发布脚本时，发现 `gh run list --json` 的字段名逗号后包含空格。PowerShell 将这些字段拆开传给 GitHub CLI，导致 CI 查询失败；当时没有创建 Release。现已移除多余空格。脚本修改提交后，必须以新提交重新构建 Windows 安装包和正式签名 Android APK，并等待该提交的全部 CI 成功，再重试发布。

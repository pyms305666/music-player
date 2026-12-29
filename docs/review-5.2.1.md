# ZA音乐 5.2.1 定向检查

2026-12-29　·　基线 `05a6243`　·　Windows JavaFX、Android、共享 Java 模块

建议下一版先解决**手选内容丢失、错曲关联、预览误跳转**。这三类问题都会让实际结果偏离用户刚做的选择。下文列出 10 项待修复问题和 2 项优化。应用源码、版本号和发布包未改动。

## 第一批 · 优先修复

### 1. 手选歌词被较早的请求覆盖　双端

自动查词尚未结束时选定另一版歌词，等自动查询返回后再播放同一首。界面可能仍显示手选版，重播却变回旧词。

- Windows 用模拟慢源和独立 SQLite 复现。手选后数据库是 `chosen`，旧结果返回后数据库、缓存 LRC 和重播读出的都是 `automatic`，加载标记仍为 `true`。[选词入口](../src/main/java/app/musicplayer/MusicPlayerApp.java#L1953) 只让界面回调失效，[查词服务](../src/main/java/app/musicplayer/lyrics/LyricsService.java#L184) 仍可写库写文件。
- Android 用真实 [AndroidLyricsController](../android-app/app/src/main/java/app/musicplayer/android/AndroidLyricsController.java#L110) 和内存数据库替身控制先后顺序。自动查词和补封面分别晚到时，均出现界面为 NEW、缓存及重载为 OLD。两组先返回的对照均保留 NEW。[补图与查词](../android-app/app/src/main/java/app/musicplayer/android/AndroidLyricsController.java#L168) 在判定回调有效性前就调用了[整行替换](../android-app/app/src/main/java/app/musicplayer/android/data/AndroidMusicDatabase.java#L342)。

**改法和验收**　把同曲结果的有效性判断放在实际写入处，手选后让旧写入失效并清掉加载状态。补图只更新仍然缺失的封面字段。两种返回顺序下，界面、数据库、桌面缓存文件及重播都应保留手选版。

### 2. 给已下载曲目换版本，仍播放原文件　双端

已有普通版 `studio.mp3`，勾选该首，选择本地没有的 Live 版并确认下载。[selectVersion](../shared/src/main/java/app/musicplayer/playlist/NamedPlaylist.java#L126) 继承了旧路径和 `READY`。查重没有匹配时，[Windows](../src/main/java/app/musicplayer/ui/PlaylistWindow.java#L722) 与 [Android](../android-app/app/src/main/java/app/musicplayer/android/PlaylistActivity.java#L517) 都原样接受，再从待下载列表排除已就绪项。

**实测**　共享层查重为 0，选中版本已是 Live，路径仍为 `studio.mp3`。调用桌面 [missingIds](../src/main/java/app/musicplayer/ui/PlaylistWindow.java#L916) 得到空集合。再对 Live 查重，普通版文件被判定为确认重复。Android 的[下载入口](../android-app/app/src/main/java/app/musicplayer/android/PlaylistActivity.java#L834) 为静态核对。

**改法和验收**　选择不同版本时先解除旧关联并标记待下载，保留旧音频文件。只有明确复用或新文件发布成功才标记就绪。取消选择应保持原状态，确认换版后应发出一次新下载并指向新文件。

### 3. 在线预览 B 的歌词会跳转本地 A　双端

A 已载入播放器，单击在线结果 B，点击 B 的带时间歌词。[桌面预览](../src/main/java/app/musicplayer/MusicPlayerApp.java#L2685) 拦截了自动高亮，[歌词点击](../src/main/java/app/musicplayer/MusicPlayerApp.java#L2320) 仍直接操作 A。用静音 WAV 和真实 JavaFX MediaPlayer 暂停 A，注入 B 的预览状态，调用点击处理使用的定位方法，A 从约 111 ms 跳到 17,000 ms。

Android 的[预览入口](../android-app/app/src/main/java/app/musicplayer/android/MainActivity.java#L1441) 替换标题和歌词，但[点击回调](../android-app/app/src/main/java/app/musicplayer/android/MainActivity.java#L252) 和[进度跟随](../android-app/app/src/main/java/app/musicplayer/android/MainActivity.java#L1745) 仍使用 A。这部分仅核对了代码。

**改法和验收**　预览时标明曲目并提供“返回正在播放”，关闭预览歌词的跟随、跳转和可点击样式。选词、刷新需明确作用对象。预览 B 时操作歌词不能改变 A 的进度或缓存，返回后按 A 的位置恢复高亮。

### 4. 缺少平台主 ID 时，不同歌曲共用同一文件　共享层，有触发条件

[QQ 歌单解析](../shared/src/main/java/app/musicplayer/online/PlaylistImportService.java#L240) 允许主 ID 为空。[歌曲标识](../shared/src/main/java/app/musicplayer/model/OnlineTrackInfo.java#L68) 仅拼接来源和主 ID，[下载分组](../shared/src/main/java/app/musicplayer/playlist/PlaylistDownloads.java#L222) 和[确认重复](../shared/src/main/java/app/musicplayer/playlist/PlaylistDuplicates.java#L59) 都使用它。

**实测**　构造两首标题、歌手、`songid` 均不同且缺少 `songmid` 和 `mid` 的条目。两者标识均为 `QQ音乐|`。用真实解析器、下载调度和模拟传输，2 行只传输 1 次，《蓝》和《绿》都标为本地可用并指向 `蓝.mp3`。未测真实接口中缺 ID 的频率。

**改法和验收**　缺少可靠主 ID 时按歌单条目独立调度，禁止用空标识确认重复。标题和歌手相同可以提示人工核对。验证缺 ID 的两首各自下载，有效同 ID 的重复行仍能共用一次传输。

## 第二批 · 歌词算法、曲库与界面

| 编号 | 问题与证据 | 最小改动与验收 |
| --- | --- | --- |
| 5 | **Windows 后台刷新清掉搜索过滤。** [下载完成](../src/main/java/app/musicplayer/MusicPlayerApp.java#L520) 后调用[恢复曲库](../src/main/java/app/musicplayer/MusicPlayerApp.java#L1489)，排序已按搜索词重建列表，随后又传入空查询并强选首行。用两首静音 WAV 直接调用恢复入口，搜索框保持 Beta，可见项从 Beta 变成 Alpha、Beta。 | 去掉多余的空查询和强选首行，沿用现有选择恢复逻辑。下载完成后关键词、符合条件的结果和仍有效的选择应一致。 |
| 6 | **双端忽略 LRC 时间偏移。** [解析器](../shared/src/main/java/app/musicplayer/lyrics/LrcParser.java#L71) 只过滤偏移标签。分别在 `[00:10.00]A` 前加 `[offset:+500]`、`[offset:0]`、`[offset:-500]`，实测均为 10,000 ms。 | 在共享解析入口读取一次偏移，统一调整时间轴。正负两组各自与基准相差 500 ms 且方向相反，点击与高亮用同一校正值，重新加载不重复偏移。 |
| 7 | **一行译文被拼到两行原文。** [合并逻辑](../shared/src/main/java/app/musicplayer/lyrics/LrcParser.java#L177) 对每行原文[从头扫描](../shared/src/main/java/app/musicplayer/lyrics/LrcParser.java#L211)全体译文。原文在 1.00 秒和 1.20 秒，只有一行译文 X 在 1.11 秒。实测输出 A / X 和 B / X，还绕过了至少匹配两行的要求。 | 用已排序的时间轴推进匹配，150 ms 内冲突优先给更近的行，每条译文最多计一次。该样本应达不到两行门槛，避免生成误导性的双语候选。 |
| 8 | **桌面歌词工具栏覆盖第一行。** [歌词和工具栏叠放](../src/main/java/app/musicplayer/MusicPlayerApp.java#L901)，[列表顶部内边距](../src/main/resources/styles-desktop.css#L355) 只有 14。在线抽屉打开时，1120×560 和 1320×720 都能复现长首行重叠。 | 让工具栏独占一行或按实际高度预留空间，检查长句、字号放大、悬停以及滚到首行，文字与按钮的点击区域应分离。 |
| 9 | **小窗口沉浸模式底栏遮住声波和歌词滚动条。** [固定封面和留白](../src/main/java/app/musicplayer/MusicPlayerApp.java#L1181) 在 1120×560 下使声波落在纵坐标 456–514，控制栏覆盖 444–544。1320×720 下声波与控制栏分开。 | 控制栏独占实际所需高度，按剩余高度收缩封面和间距。检查切换模式、缩放窗口后，频谱和歌词滚动区域都在控制栏上方。 |
| 10 | **Android 曲库和播放页误标格式。** [曲库行](../android-app/app/src/main/java/app/musicplayer/android/ui/TrackAdapter.java#L141) 及[播放页](../android-app/app/src/main/java/app/musicplayer/android/MainActivity.java#L909) 把 WAV、APE 等写成 FLAC，把 M4A、AAC、OGG 写成 MP3。此项为静态核对。 | 两处使用同一份格式文案，颜色样式单独计算。能识别编码时使用编码，无法判断时只展示已知容器名。验证 WAV、M4A、OGG 的列表和播放页一致。 |

### 桌面实测截图

以下是 JavaFX 原场景组件和样式表的离屏快照，曲名和歌词为测试输入，尺寸为内容区逻辑像素。截图未经过后期编辑。

**常规三栏，1120×560**　第一行右半段与工具栏叠在一起，歌词区还出现了水平滚动条。

![三栏界面中长首行与工具栏重叠](review-5.2.1/compact.png)

**沉浸模式，1120×560**　左侧声波和右侧水平滚动条都进入了底部控制栏。

![沉浸模式下控制栏覆盖频谱和歌词底部](review-5.2.1/small-immersive.png)

## 两项值得做的优化

1. **合并下载期间的歌单刷新。** [批量下载](../shared/src/main/java/app/musicplayer/playlist/PlaylistDownloads.java#L329) 在 100 首、无重试、每首一次成功的模拟下发出 301 次状态通知。[桌面](../src/main/java/app/musicplayer/ui/PlaylistWindow.java#L392) 和 [Android](../android-app/app/src/main/java/app/musicplayer/android/PlaylistActivity.java#L271) 的窗口监听器会先提交[读取所有歌单](../shared/src/main/java/app/musicplayer/playlist/PlaylistWorkspace.java#L39)，回调时再扔掉过期结果。建议先把正在执行期间的新通知合成一次后续刷新，保留最终状态，再评估按歌单 ID 刷新。301 是通知数，实际查库耗时及卡顿尚未测量。
2. **复用现有共享频谱算法。** 桌面 [SpectrumWaveView](../src/main/java/app/musicplayer/ui/SpectrumWaveView.java#L88) 与[取色类](../src/main/java/app/musicplayer/artwork/DominantColorExtractor.java#L190) 重复了 [AudioSpectrumAnalyzer](../shared/src/main/java/app/musicplayer/util/AudioSpectrumAnalyzer.java#L94) 的频带映射、峰值物理和能量平滑。用 32 和 48 个频带各 240 帧，交替 16 / 33 ms 步长，含静音衰减，最大绝对差为 0，活动标记完全一致。可直接复用共享方法，平台各保留采样和绘制。对照只说明相同输入的计算结果，未测真实帧率。

## 验证范围与复查入口

- 离线 Gradle 定向测试 **31 项通过，0 失败，0 跳过**。共享模块 19 项，覆盖歌词时间轴、队列、歌单匹配与重复判断、音频频谱。桌面 12 项，覆盖歌词控制器、播放控件和声波组件。以上问题由另外的受控样本和代码检查发现。
- 本机证据目录为 `build/review-20261229-155223/`，包括 `test-summary.csv`、两组 JUnit XML、`player.log`、`layout.log`、四张快照、`lyrics-result.txt`、`android-cache-test/result.txt`、`playlist-result.txt`、`bars-result.txt` 及对应临时 Java 验证程序。该目录由 Git 忽略，清理构建目录会移除本地证据。
- JavaFX 离屏运行记录了若干颜色查找和选中行边框样式警告。尚未在正常安装版窗口确认影响，未计入上述 10 项。
- 未做全量回归、真实平台联网下载、Android 真机或模拟器验收、长时间播放与耗电评测。未读写用户曲库，未提交、打包或发布。

本次更新统一了桌面端（常规三栏主界面、沉浸模式及「我的歌单」窗口）与手机端（Android）的动态流光及磨砂玻璃视觉语言，全面升级双端 32 柱高动态 60fps 声波可视化，并扩大了 Android 歌词可视区域，版本升至 `5.2.1`。

- **桌面端全窗流光铺底与统一磨砂玻璃材质**：
  - 将五色软边流体氛围层 `glowBlobHost` 上提至窗口根节点 `desktopWindowRoot` 全窗铺底（保持无 `GaussianBlur`、无色团宽高反向绑定），常规三栏顶栏、左侧曲库栏、右侧在线抽屉与底部悬浮控制坞均升级为随封面主色动态微染的半透明磨砂玻璃层，沉浸模式采用更通透的 `22px` 圆角悬浮控制坞（`normalControlsHost` / `immersiveDockHost`）。
  - 「我的歌单」独立窗口、导入预览窗口及子对话框（`PlaylistWindow` / `styles-playlists.css`）同步接入当前封面主色与磨砂玻璃材质。
- **双端对齐的高动态 32 柱 60fps 音柱可视化**：
  - 共享模块 `AudioSpectrumAnalyzer` 升级至 `32` 柱 / `-72dB` 门限，引入对数分窗、粉红噪声高频斜率补偿、对比度拉伸、柔和对称拱形包络及帧率无关的峰值小帽重力物理（`stepPhysics`）。
  - 桌面端 `SpectrumWaveView` 与 Android 端 `AndroidSpectrumWaveView` 同步实现自适应增益（AGC）、瞬态爆发增强（Flux Boost）、轻度空间耦合、60fps 弹性律动（暂停/后台/退出自动停帧）、亮度呼吸、上下对称慢落峰值小点（Peak Cap，180ms 悬停）与高潮柔和环境光晕。
- **Android 手机端磨砂玻璃统一与歌词界面优化**：
  - 新增 `DynamicThemeColors.glassTint(...)` 与 `AndroidThemeControls.DynamicGlassPanelStyle`，将播放控制坞、底部导航栏、歌词灵动岛卡片、右上角歌词按钮及「我的歌单」页面统一为随封面主色实时微染的半透明圆角磨砂玻璃。
  - 收紧顶栏、封面容器与垂直间距，将歌词卡左右边距与底栏对齐（`12dp`）并将渐隐与上下内边距调整为 `24dp`，实机可视歌词行数从约 2 行提升至 6–7 行。
  - 修复三键导航设备上 `BottomNavigationView` 重复叠加系统底部留白导致图标/文字被挤出的问题，以及封面光晕首帧测量前因回退半径过大导致的硬边圆盘问题。

本地验证包括桌面与共享模块单元测试、`verify.ps1 -SkipClean`（含构建门禁、正式签名门禁与发布状态检查）、Android `:shared:test` / `assembleDebug` / `assembleDebugAndroidTest` / `lintDebug`、正式 APK 签名构建及 `lintRelease`，并在本地 `PocketTab-Test` 模拟器（1080×2340, 440dpi）完成播放态多行歌词与待机态运行截图检查。

Android 正式包沿用既有签名及证书轮换策略；Windows 安装包内含运行时。源码提交、CI、附件签名和 SHA-256 以 Release 中的 `build-info.json` 与 `SHA256SUMS.txt` 为准。

本次更新重点将手机端（Android）的流体光效、动效细节、全界面动态变色以及歌词视觉与交互全面对齐桌面端，版本升至 `5.1.4`。

- **全页五色流体氛围光效与切歌 700ms 平滑渐变**：
  - 在共享模块新增 `DynamicThemeColors`，提取封面整体与四象限五点色板，并派生高饱和主题强调色与辅助流光色（无封面或灰白封面回退默认幽蓝 `#4FA5FF` → `#2CE6E6`）。
  - Android 端新增 `AmbientFluidView` 并置于主页面最底层，结合 API 31+ 实时高斯模糊呈现 5 色团异步漂移与呼吸；切歌时执行 700ms 色板交叉渐变，播放/暂停平滑切换流速（1.0x ↔ 0.2x）与亮度（100% ↔ 62%），曲库与在线页自动降为柔和衬底，退入后台停止帧循环省电。
- **免权限实时音频频谱与律动动效**：
  - 在 `PlaybackService` 通过 ExoPlayer `TeeAudioProcessor` 旁路接通 `AudioSpectrumBus` 与共享 `AudioSpectrumAnalyzer`（256 点 Hann 窗 FFT），无需额外申请录音权限。
  - 播放页新增 24 根对称细丝实时声波条（`AndroidSpectrumWaveView`），曲库当前播放行新增三柱跳动音浪（`MiniEqualizerView`），封面支持加载渐显、播放态微缩放（1.03x / 0.96x）与背后光环随低中频节拍脉动。
- **全界面控件随封面同步变色与按压手感**：
  - 播放键渐变底与外发光光环、进度条双色渐变轨与发光白点滑块（含拖动实时时间预览）、竖向音量条渐变轨与柔光滑块、底部导航栏选中与水波纹、导入/歌单/下载/搜索主按钮、搜索框焦点边框、模式与音量激活态、无损 `FLAC` 角标以及曲库当前播放行渐变底与左侧高亮竖条全部随封面主色 700ms 同步联动，播放及工具按钮接入弹簧按压微交互。
- **歌词效果全面对齐桌面端**：
  - `AndroidLyricsPresenter` 还原桌面端景深层级（焦点行纯白加粗 1.20x 并带主题强调色外发光，邻行 62% 微粗、次邻行 38%、远行 22%），配合半透明玻璃歌词卡与上下 44dp 边缘渐隐。
  - 进度同步提速至 180ms，切行采用 340ms 物理缓动居中，支持手势浏览防抢滚（2.5s 暂留）及点击带时间戳歌词行直接跳转播放。

本地验证包括共享模块单元测试（含 `DynamicThemeColorsTest` 与 `AudioSpectrumAnalyzerTest`）、桌面端全量 `verify.ps1 -SkipClean`（含构建门禁与正式签名门禁）、Android `:shared:test` / `assembleDebug` / `compileDebugAndroidTestJavaWithJavac` / `lintDebug`（0 错误）以及正式 APK 签名构建。交互式视觉与音频播放效果尚未在 Android 真机或隔离 Windows 系统上进行设备端手工实测。

Android 正式包沿用既有签名及证书轮换策略；Windows 安装包内含运行时。源码提交、CI、附件签名和 SHA-256 以 Release 中的 `build-info.json` 与 `SHA256SUMS.txt` 为准。

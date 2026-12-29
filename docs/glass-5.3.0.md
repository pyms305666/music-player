# ZA音乐 5.3.0 · 磨砂玻璃界面预览

2026-12-29 · 沿用 5.3.0（50300）版本号 · Windows x64 与 Android

[下载 5.3.0 正式版](https://github.com/pyms305666/music-player/releases/tag/5.3.0)。下文保留开发阶段的预览截图与本地测试记录。

这次更新从曲库排序、导入音乐、播放工具、播放模式和窗口顶部白条五处开始。主窗与独立窗口使用同一封面配色，菜单选中项加浅色描边。操作入口沿用 [5.3.0 播放工具说明](upgrade-5.3.0.md)。

## Windows 标题栏

保留 Windows 原生标题栏、边框和窗口按钮。标题文字使用白色，标题栏采用与顶栏相近的深色。以下为独立测试曲库运行时的真实窗口，包含系统绘制的标题栏。

![青绿色封面对应的原生标题栏与窗口](glass-5.3.0/teal-window.png)

![暖色封面对应的原生标题栏与窗口](glass-5.3.0/warm-window.png)

实测 Windows 11，缩放 200%。标题栏背景分别为 `#1F4849` 和 `#493025`，隐藏再显示后保持暖色。测试采用系统窗口绘制结果的像素进行核对。窗口保留系统控制按钮，未逐项测试物理拖动和贴靠。旧系统可能保留系统配色，标题栏颜色属性的支持条件见 [Microsoft 窗口属性说明](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/ne-dwmapi-dwmwindowattribute)。

## 四处菜单与播放工具

![曲库排序](glass-5.3.0/teal-sort-layer1.png)
![导入音乐](glass-5.3.0/teal-import-layer1.png)
![播放工具](glass-5.3.0/teal-tools-layer1.png)
![播放模式](glass-5.3.0/teal-mode-layer1.png)

菜单打开并定位后，截取本应用内部对应的背景区域，以六分之一的宽高模糊一次，随后叠加封面色、渐变和亮边。文字与选中状态保持清晰。窗口和菜单图层按 JavaFX 的实际位置合成下图，便于查看菜单覆盖曲库时的效果。

![主界面打开播放工具](glass-5.3.0/teal-tools.png)

队列、歌曲详情、校准、音效、定时、迷你播放器、歌词选择、歌单和下载位置等窗口采用同一套色板。独立窗口内用封面色渐变和高光构成磨砂层，不采集其他应用画面。

![播放队列](glass-5.3.0/teal-queue-layer1.png)
![暖色音效](glass-5.3.0/warm-eq-layer1.png)
![迷你播放器](glass-5.3.0/teal-mini-layer1.png)

## Android

站内弹窗打开时使用当前主题色。系统支持且允许跨窗口模糊时，对话框后景增加模糊。下拉列表使用更厚的着色渐变，减少后方文字干扰。系统文件选择器保留系统外观。

<img src="glass-5.3.0/final-tools.png" alt="播放工具" width="260"> <img src="glass-5.3.0/final-effects.png" alt="封面色音效滑杆" width="260"> <img src="glass-5.3.0/final-sortlist.png" alt="排序菜单" width="260">

## 本地试用包及验证

试用包在 `build/glass-530/` 目录中，清理构建目录会移除本地试用包和日志。

- Windows 解压 `ZA-Music-5.3.0-Windows-x64-glass.zip` 后，保留完整目录启动 `ZA音乐.exe`。正常启动沿用原用户曲库，试用前请先退出旧版。Android 使用 `ZA-Music-5.3.0-Android-glass-debug.apk`。调试签名与正式签名不一致时无法直接覆盖安装。
- 桌面编译和分发目录生成成功。Gradle 的测试工作进程遇到本机 `workerMain.lock` 占用，改用同版本 JUnit Platform 直接加载打包后的 JAR，四个界面相关测试类共 20 项通过。详见 `junit.log`。启动日志仍有 JavaFX 模块和类路径提示。
- 青绿与暖色两套场景共 28 张 JavaFX 快照，包含菜单与工具窗口。原生标题栏核对 3 项通过，使用独立曲库启动 EXE 后已正常关闭。Windows 压缩包 CRC 校验及 283 个文件逐个比对通过。见 `final/probe.log`、`native-final.log`、`native-window-launch.log`、`SHA256SUMS.txt`。
- Android 使用 API 35 模拟器、720×1280 分辨率、320 dpi，使用测试 WAV、歌词和模拟封面。曲库、在线列表、歌词显示共 6 项定向用例通过。调试包与设备实际安装的 APK 哈希一致。见 `android-proof/final-ui-tests.log`、`android-proof/final-installed.txt` 和 `android-proof/final-*.png`。
- 在橙、绿、紫三套测试封面下，播放工具第一行文字与相邻底色的局部对比度约为 10.34、8.45、11.44，旧版同位置为 6.55。数据取自截图采样，仅代表这些测试画面，见 `android-proof/contrast.csv`。
- 本轮聚焦外观及所涉及的控件，未做全量回归、Android 物理设备、所有系统版本及长期耗电测试。未提交代码或发布正式包。

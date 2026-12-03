# 小李游戏厅（XiaoLi GameHall）

极简 Android FC（NES / Famicom）游戏模拟器。只保留游戏文件导入、游戏列表、游戏运行和悟饭风格触屏虚拟按键，不做游戏商城、推荐、广告或复杂游戏大厅。

## 已确定的产品要求

- Android 手机优先，默认游戏横屏全屏。
- 首期支持用户导入合法取得的 `.nes` 文件。
- 使用系统文件选择器导入，复制到应用私有目录 `files/games/FC`。
- 游戏列表只显示文件名称。
- 游戏运行界面：左侧方向摇杆，右侧 A/B/X/Y，START/SELECT；L/R 为可选项。
- 虚拟按键支持多点触控；后续实现位置、大小、透明度自定义。
- 本地存档，不上传游戏文件或存档。
- 不包含 ROM 游戏文件。

## 构建

GitHub Actions 会在推送代码后自动构建 Debug APK。构建产物在 Actions 对应运行记录的 Artifacts 中。

## 开发状态

当前版本已集成 FCEUmm（libretro-fceumm）原生核心源码构建流程，并接入 JNI、独立模拟线程、AudioTrack 音频输出、SurfaceView 视频输出和触屏按键输入。正在通过 GitHub Actions 进行首次完整构建与兼容性验证；构建通过不等于所有 ROM 均已实机验证。

## License

项目自身代码的许可将在确认模拟核心及依赖许可兼容性后统一确定。

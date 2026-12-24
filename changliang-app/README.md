# 长亮 APP 1.0

这是从十字习惯主仓库中提取的独立 Android 应用模块，拥有独立 applicationId：`com.shizi.changliang`，不依赖十字习惯 APK。

## 功能
- 一直亮、10 分钟、30 分钟、自定义分钟数、关闭。
- 1×1 桌面组件；亮/灭灯泡保持相同尺寸。
- 点亮时灯泡与“常亮中”文字同步显示黄色；关闭时显示灰色“已关闭”。
- 通过系统“屏幕休眠时间”设置实现桌面与应用间的长亮；结束或关闭时恢复此前保存的休眠时间。
- 定时到期由系统闹钟接收器恢复原设置；重启后检查并恢复剩余计时。
- 首次使用需要允许“修改系统设置”。

## 构建
在主仓库根目录运行：
`./gradlew :changliang-app:testDebugUnitTest :changliang-app:assembleRelease`

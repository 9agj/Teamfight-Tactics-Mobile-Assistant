# Android 原型（功能迁移未完成）

此目录包含早期 Android 原型，不是桌面端的完整功能移植。当前界面为手动输入工作台，刷新、锁定与升级使用本地演示状态；核心阵容快查、真实羁绊计算、站位推荐、阵容码等桌面能力尚未迁移，棋盘格也不能点击。

AWS Lightsail 验证：使用 JDK 17、Android SDK 35、Gradle 9.4.1 执行单元测试以及 Debug/Release 构建，结果成功。`DecisionState` 有 3 个测试通过。Debug APK 的 v2 签名验证通过；Release APK 未签名。构建环境没有 Android 设备或 AVD，因此实际安装、启动和运行截图未验证。

可安装的 Debug APK 作为原型评估包发布于 [GitHub Release](https://github.com/9agj/Teamfight-Tactics-Mobile-Assistant/releases/tag/android-prototype-v0.1.0)。该 APK 不是完整产品，不代表功能迁移已完成。
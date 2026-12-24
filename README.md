<p align="center">
  <img src="tft_assistant/assets/logo.png" alt="TDE Logo" width="96" height="96" />
</p>

<h1 align="center">云顶决策助手 · TDE (TFT Decision Engine)</h1>

<p align="center">
  面向《云顶之弈》国服 PC 端的纯本地 2D 视觉决策助手<br/>
  无付费 API 依赖 · 不读取内存 · 不模拟键鼠操作 · 100% 绿色合规
</p>

---

## Android 原型与构建产物

仓库中的 `android/` 是 Android 原型工程，不是桌面端的完整功能移植。当前原型覆盖刷新、锁定、升级等基础决策状态和文字搜索；棋盘格不支持点击，核心快查、羁绊、站位和阵容码功能尚未接入。

AWS 远端验证结果：3/3 `DecisionState` 单元测试通过，`debug` 与 `release unsigned` APK 构建成功。由于构建环境没有 Android 设备或 AVD，APK 的安装和启动尚未实测；`app-release-unsigned.apk` 也需要签名后才能直接安装。对应 APK 构建产物随 GitHub Release 发布，并附 SHA-256 校验值。

完整桌面端源码、Android 工程与构建产物已在本地提交，远端同步正在进行。

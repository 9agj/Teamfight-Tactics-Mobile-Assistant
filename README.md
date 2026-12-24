<p align="center">
  <img src="TFT_Decision_Engine/tft_assistant/assets/logo.png" alt="TDE Logo" width="96" height="96" />
</p>

<h1 align="center">云顶决策助手 · TDE (TFT Decision Engine)</h1>

<p align="center">
  面向《云顶之弈》国服 PC 端的纯本地 2D 视觉决策助手<br/>
  无付费 API 依赖 · 不读取内存 · 不模拟键鼠操作 · 100% 绿色合规
</p>

---

## Android 原型与构建状态

`android/` 是早期 Android 原型，不是桌面端的完整功能迁移。它当前提供手动输入棋盘和基础刷新、锁定、升级状态；棋盘单元不能点击，核心阵容快查、羁绊计算、站位与阵容码等功能尚未接入。

AWS 验证：`DecisionState` 单元测试 3/3 通过，Debug 与 unsigned Release APK 均构建成功。可安装的 Debug APK 在 [GitHub Release](https://github.com/9agj/Teamfight-Tactics-Mobile-Assistant/releases/tag/android-prototype-v0.1.0) 提供，v2 签名已验证，SHA-256：`039f3e64c610bfc51bdcb0f0ac753d27b559bf170cae8807de29f112d9a66680`。由于构建环境没有 Android 设备或 AVD，安装与启动尚未验证；unsigned Release APK 不适合直接安装，也未作为安装包发布。

完整桌面项目位于 [`TFT_Decision_Engine/`](TFT_Decision_Engine/)。
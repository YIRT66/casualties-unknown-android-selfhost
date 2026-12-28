<div align="center">

# 未知伤亡 · Android

**账号 App 3.3.1　·　游戏 6.7.2 v30**

[官网下载](https://furuwu.xyz/app/) · [账号 App](https://furuwu.xyz/downloads/account) · [游戏本体](https://furuwu.xyz/downloads/android) · [在线画室](https://furuwu.xyz/skins/)

</div>

---

## 当前版本

| 组件 | 版本 | 源码和构建 | GitHub 下载 |
| --- | --- | --- | --- |
| 未知伤亡账号 | 3.3.1 · 版本码 16 | [companion](companion/) | [账号 APK](https://raw.githubusercontent.com/YIRT66/casualties-unknown-android-selfhost/82097944b6331ea38f547b9d000cbeaa85efbe31/CU-Account-3.3.1.apk) |
| 游戏联机版 | 6.7.2 · v30 | [game-v30](game-v30/) | [游戏 Release](https://github.com/YIRT66/casualties-unknown-android-selfhost/releases/tag/android-6.7.2-v30) |
| 内置画室 | 随账号 App 发布 | [studio](studio/) | 已包含在账号 APK 中 |

## 安装与使用

- **只玩游戏**　安装游戏后，从桌面图标打开即可。也可以使用账号 App 首页的「启动游戏」。
- **联机授权**　登录账号 App，在游戏中选择账号授权，输入自己游戏显示的授权码，确认后返回游戏。
- **绘制皮肤**　在账号 App 首页进入「皮肤工坊」。选择原生角色，编辑图层并导出手机包。解压后在游戏内选择包含 Head 和 Body 的作品目录。

> [!IMPORTANT]
> 账号 App 3.3.1 可覆盖安装 3.3.0，游戏 v30 可覆盖安装 v29。v28 使用独立存档，请保留旧版。游戏要求 Android 7.0 及以上和 ARM64 设备。

## 更新记录

### 账号 App 3.3.1

- 修复部分设备进入画室时出现网页加载错误的问题。画室从安装包内打开，支持本机草稿、云端作品和 AI 对话绘制。
- 账号 App 优先从官网下载更新，失败时使用 [GitHub 备用分支](https://github.com/YIRT66/casualties-unknown-android-selfhost/tree/account-v3-apk)。
- 正式包 SHA-256 为 `c1d814e524db2e3e9a29a77d2a2a86d2af060ee4a0121c038a8586d7198af28e`。

### 游戏 6.7.2 v30

- 恢复桌面图标，账号 App 改用 Android 系统启动入口。
- 修正 Unity 启动时使用的资源表包名。保留官网登录和游戏主服设置。

## 开发导航

[账号 App 构建](companion/README.md) · [画室前端构建](studio/README.md) · [v30 移植构建](game-v30/README.md) · [历史版本说明](LEGACY-v17.md)

根目录的旧版构建脚本、校验清单与 `android/` 保留用于早期版本维护。当前 v30 的 Android 适配代码位于 [game-v30/android](game-v30/android/)。仓库不包含原始 Unity 工程、发布密钥或玩家数据。

# 未知伤亡账号 2.0.1 · Android 原生预览版

新增首页背景缩放、页面转场、卡片依次入场、底部导航回弹与按压反馈。
Android 7.0 及以上。原生 Android 视图绘制界面，使用官网游戏素材、明暗配色和圆角卡片。账号操作通过 HTTPS 调用服务端 API。游戏文件下载与 QQ 好友链接由系统打开。

- 可覆盖安装 1.0.0，首次升级后需要重新登录。原生界面目前使用简体中文。
- 首页提供游戏下载、联机指南和官方群验证。「我的」提供资料、账号安全、验证器、设备与会话、QQ 绑定、授权应用和设置。
- 管理员可在「我的」或「更多」进入后台。权限以服务端核验为准。
- 第 28 版游戏选「使用账号 App 授权」，保持网络不变，3 分钟内切回 App 填写自己游戏显示的授权码，确认后 2 分钟内返回游戏。

此预览包最后一轮界面调整后未测试。请勿在公开反馈中附上验证码、令牌或个人资料。

## 构建

包名为 `com.yirt66.cu.account`。使用 JDK 21、Android SDK Platform 35、Build Tools 35.0.0、Bash、curl 和 zip。在本目录设置 ANDROID_HOME、CU_KEYSTORE（私有签名库路径）和 CU_STORE_PASS（密钥与库使用同一密码），密钥别名为 cu-account。执行 `bash build.sh`，已签名的 APK 位于 bin/。构建时下载 [ZXing Core 3.5.3](https://github.com/zxing/zxing) 用于生成验证器二维码，使用 Apache License 2.0。签名材料请勿提交。

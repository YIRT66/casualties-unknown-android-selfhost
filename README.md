# 未知伤亡 Android 联机版

从主分支下载 [维基中文 v2.0 联机修复版 APK](https://media.githubusercontent.com/media/YIRT66/casualties-unknown-android-selfhost/main/dist/CasualtiesUnknown-6.6.0-WikiChinese-v2.0-Multiplayer-fresh-install.apk)。安装包适用于 ARM64、Android 7.0 及以上的设备，游戏联机功能要求 Android 8.0 及以上。独立包名为 `com.Orsoniks.CasualtiesUnknown.webpreview`，可以与原版同时安装。首次启动默认使用维基中文 v2.0。进入多人联机后，填写游戏主服的 HTTPS 地址，按网页提示登录并返回游戏。

已签名 APK 可以全新安装，也可以覆盖上一版使用相同测试签名的联机修复包。使用其他签名安装过同包名版本时，请用原来的密钥签署 [已对齐的未签名 APK](https://media.githubusercontent.com/media/YIRT66/casualties-unknown-android-selfhost/main/dist/CasualtiesUnknown-6.6.0-WikiChinese-v2.0-Multiplayer-unsigned-aligned.apk) 后覆盖安装。[SHA-256 校验文件](dist/WikiChinese-v2.0-Multiplayer-SHA256SUMS.txt)

[原网页联机版](https://github.com/YIRT66/casualties-unknown-android-selfhost/releases/tag/v6.6.0-web-login) 提供重新打包所需的 `CasualtiesUnknown-6.6.0-SelfHost-Account-Relay.apk` 和校验文件 `SHA256SUMS.txt`。

## 设置游戏昵称

使用包含本次修复的 APK 登录后，在游戏弹出的「游戏昵称」窗口中自行填写 3–20 个英文字母（大小写均可）。网页登录用于验证账号，游戏昵称单独保存在本机。已有登录会话的玩家升级后首次启动也会看到这个窗口。Android 8.0 及以上可长按游戏图标，选择「游戏昵称」修改，保存后游戏会重新启动。

房间内自己的那一行和对局玩家名单使用游戏昵称。访客连上房主后通过游戏原有的改名消息同步昵称。开房列表和房间内其他成员的账号名来自中继服务，好友及房管功能也使用账号名。

## 验证「加入游戏」按钮

房主和成员使用本次更新的 APK。房间内的「房主设置」会显示「允许中途加入（始终开启）」。成员可以滚动查看设置，房主可以编辑其他开房规则。

1. 成员先进入房间，房主开始新局或继续联机存档。地图加载完成后，成员可点击「加入游戏」。
2. 房主加载完成后，让另一位成员进房并点击「加入游戏」。检查成员进入房主当前层级，并确认两台设备上房主附近的地形一致。
3. 在房主切换地图层级时让成员加入，再测一次离开对局后重进。中途加入会等待房主当前地图就绪，地图区块发送失败后会重试。房主退回大厅后，「加入游戏」应恢复为不可点击，直到新地图就绪。
4. 成员在房间里点「返回」，确认回到房间列表，然后重新加入或创建房间。房主可通过「解散房间」退出自己创建的房间。

在「主服」设置中分别填写账号服务的公网 HTTPS 地址和同一套主服的 UDP 中继地址。默认 UDP 中继为 `103.39.66.4:36028`。如果使用 Cloudflare HTTPS 隧道登录，UDP 中继仍应填写实际的公网 UDP 地址和映射端口。

Android 网页登录的 Java 源码在 `android/`，打包及联机补丁在 `build_browser_login_apk.py`。Unity 游戏本体在 APK 中以原生库和资源形式提供。

## 重新打包

安装 Python 3.10 及以上、JDK 和 Android SDK，并运行 `python -m pip install UnityPy==1.25.4`。以下 CMD 命令使用 Android SDK Platform 36 与 Build Tools 36.0.0，请按实际安装路径调整。将账号联机输入 APK 放在仓库根目录。[Apktool 下载](https://github.com/iBotPeaches/Apktool/releases)

```cmd
python build_browser_login_apk.py CasualtiesUnknown-6.6.0-SelfHost-Account-Relay.apk game-unsigned.apk --certificate certificates/xw_selfsigned.pem --apktool C:/tools/apktool.jar --android-jar C:/Android/platforms/android-36/android.jar --build-tools C:/Android/build-tools/36.0.0 --runtime-game-api --preview-package
C:\Android\build-tools\36.0.0\zipalign.exe -P 16 4 game-unsigned.apk game-aligned.apk
C:\Android\build-tools\36.0.0\apksigner.bat sign --ks your-key.jks --out game.apk game-aligned.apk
C:\Android\build-tools\36.0.0\apksigner.bat verify game.apk
```

`certificates/xw_selfsigned.pem` 是打包时验证合作方登录站点的公用证书。覆盖安装已发布版本时，使用原 APK 的签名密钥。

### 内置维基中文

联机版打包时自动使用仓库内的 `translations/WikiChinese-v2.0.json`，并在「维基中文 v2.0」和「简体中文」中补充开房、房主设置和联机状态词条。首次运行且没有已保存的语言选择时使用维基中文 v2.0。已有选择会保留，可以在游戏设置中切换。

APK 同时收录语言包原件与安卓版兼容文件。兼容版使用通用暂停提示，缺失的旧词条由原有简体中文补齐。汉字备用字库使用可写的图集，游戏可以在运行时补绘菜单和玩家名称中的生僻字。汉化由 miaosu1097 和维基中文组提供。[维基中文](https://www.nexusmods.com/scavprototype/mods/64)

# 未知伤亡 Android 联机版

从 [最新正式版](https://github.com/YIRT66/casualties-unknown-android-selfhost/releases/latest) 下载已签名的《维基中文 v2.0》APK。安装包适用于 ARM64、Android 7.0 及以上的设备。使用独立包名 `com.Orsoniks.CasualtiesUnknown.webpreview`，可以与原版同时安装。进入多人联机后，填写游戏主服的 HTTPS 地址，按网页提示登录并返回游戏。

[原网页联机版](https://github.com/YIRT66/casualties-unknown-android-selfhost/releases/tag/v6.6.0-web-login) 提供重新打包所需的 `CasualtiesUnknown-6.6.0-SelfHost-Account-Relay.apk` 和校验文件 `SHA256SUMS.txt`。

## 验证「加入游戏」按钮

房主使用包含此修改的 APK 建房，在「房主设置」打开「允许中途加入」，然后开始游戏。房主地图加载完成后会再发一次当前的加入状态。让成员在房主加载期间进入大厅并等待，确认地图就绪后「加入游戏」按钮可点。关闭「允许中途加入」后重复，确认按钮保持灰色。

测试包放在本分支的 `dist/`。克隆本分支后运行 `git lfs pull` 下载 APK，再用 `Join-Button-SHA256SUMS.txt` 核对文件。已签名的 `fresh-install.apk` 适用于尚未安装旧版同包名 APK 的测试设备。覆盖安装时用原 APK 的签名密钥签署 `unsigned-aligned.apk`。

`dist/CasualtiesUnknown-6.6.0-Join-Button-apktool-decoded.zip` 是同一测试包的完整 Apktool 解包结果，校验值在 `Unpacked-SHA256SUMS.txt`。Android 网页登录的 Java 源码在 `android/`，打包及联机补丁在 `build_browser_login_apk.py`。Unity 游戏本体在 APK 中以原生库和资源形式提供。

## 重新打包

安装 Python 3.10 及以上、JDK 和 Android SDK。以下 CMD 命令使用 Android SDK Platform 36 与 Build Tools 36.0.0，请按实际安装路径调整。将账号联机输入 APK 放在仓库根目录。[Apktool 下载](https://github.com/iBotPeaches/Apktool/releases)

```cmd
python build_browser_login_apk.py CasualtiesUnknown-6.6.0-SelfHost-Account-Relay.apk game-unsigned.apk --certificate certificates/xw_selfsigned.pem --apktool C:/tools/apktool.jar --android-jar C:/Android/platforms/android-36/android.jar --build-tools C:/Android/build-tools/36.0.0 --runtime-game-api --preview-package
C:\Android\build-tools\36.0.0\zipalign.exe -P 16 4 game-unsigned.apk game-aligned.apk
C:\Android\build-tools\36.0.0\apksigner.bat sign --ks your-key.jks --out game.apk game-aligned.apk
C:\Android\build-tools\36.0.0\apksigner.bat verify game.apk
```

`certificates/xw_selfsigned.pem` 是打包时验证合作方登录站点的公用证书。覆盖安装已发布版本时，使用原 APK 的签名密钥。

### 内置维基中文

安装 `python -m pip install UnityPy==1.25.4`，再在打包命令加上 `--wiki-chinese-json translations/WikiChinese-v2.0.json`。附件原件和供安卓游戏读取的版本都会收录进 APK。兼容版使用通用暂停提示，并用安卓版原有简体中文补齐缺失的旧词条。

首次启动后，在游戏设置的语言列表选择「维基中文 v2.0」。原有语言仍可切换。汉化由 miaosu1097 和维基中文组提供，原页面列出了基准翻译的贡献者。[维基中文](https://www.nexusmods.com/scavprototype/mods/64)

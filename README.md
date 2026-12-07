# 未知伤亡 Android 联机版

从 [最新正式版](https://github.com/YIRT66/casualties-unknown-android-selfhost/releases/latest) 下载已签名的《维基中文 v2.0》APK。安装包适用于 ARM64、Android 7.0 及以上的设备。使用独立包名 `com.Orsoniks.CasualtiesUnknown.webpreview`，可以与原版同时安装。进入多人联机后，填写游戏主服的 HTTPS 地址，按网页提示登录并返回游戏。

[原网页联机版](https://github.com/YIRT66/casualties-unknown-android-selfhost/releases/tag/v6.6.0-web-login) 提供重新打包所需的 `CasualtiesUnknown-6.6.0-SelfHost-Account-Relay.apk` 和校验文件 `SHA256SUMS.txt`。

## 重新打包

安装 Python 3.10 及以上、JDK 和 Android SDK。以下 CMD 命令使用 Android SDK Platform 36 与 Build Tools 36.0.0，请按实际安装路径调整。将账号联机输入 APK 放在仓库根目录。[Apktool 下载](https://github.com/iBotPeaches/Apktool/releases)

```cmd
python build_browser_login_apk.py CasualtiesUnknown-6.6.0-SelfHost-Account-Relay.apk game-unsigned.apk --certificate certificates/xw_selfsigned.pem --apktool C:/tools/apktool.jar --android-jar C:/Android/platforms/android-36/android.jar --build-tools C:/Android/build-tools/36.0.0 --runtime-game-api --preview-package
C:\Android\build-tools\36.0.0\zipalign.exe -P 16 4 game-unsigned.apk game-aligned.apk
C:\Android\build-tools\36.0.0\apksigner.bat sign --ks your-key.jks --out game.apk game-aligned.apk
C:\Android\build-tools\36.0.0\apksigner.bat verify game.apk
```

`certificates/xw_selfsigned.pem` 是打包时验证合作方登录站点的公用证书。覆盖安装已发布版本时，使用原 APK 的签名密钥。

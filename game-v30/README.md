[项目首页](../README.md) / Android 6.7.2 v30

# 游戏移植 · v30

[正式版下载](https://github.com/YIRT66/casualties-unknown-android-selfhost/releases/tag/android-6.7.2-v30) · [Android 清单](AndroidManifest.xml) · [移植代码](android/)

包名为 `com.Orsoniks.CasualtiesUnknown.furuwu`，版本码 30。恢复桌面启动入口，账号 App 使用同一个系统入口。构建时同步资源表包名，确保 Unity 可以定位视图资源。v29 可使用原签名覆盖更新。v28 存档独立，请保留旧应用。

## 从本机基包构建

需要 Python 3.11+、JDK 21 或更新版本、Android SDK Platform 35、Build Tools 35.0.0、Apktool 2.12.1。设置 `JAVA_HOME`，准备本机已有的 v28 Furuwu 基包。构建脚本校验基包 SHA-256，只在临时目录提取构建所需资源。

```sh
python build.py --base /path/to/game28.apk --apktool /path/to/apktool.jar --android-jar /path/to/android-35/android.jar --build-tools /path/to/build-tools/35.0.0 --out /path/to/v30-unsigned.apk
```

默认生成未签名包。需要签名时设置环境变量 `CU_STORE_PASS`，追加 `--keystore /path/to/release.p12 --alias cu-account`，并选择新的输出路径。覆盖正式版需要相同的发布证书。

| 校验项 | SHA-256 |
| --- | --- |
| v28 Furuwu 输入 | `a13f29d70cd2624c4b75cbc78d7b1071896830af35097610a96ea9659202d9e5` |
| v30 已发布 APK | `d06bcc31ff7ef7ac5a30507e21d8a3399a008867c73981b28b1f248f0897e122` |

这里维护 Android 适配层和打包流程。Unity 工程、原生角色资源、基础 APK 和发布密钥均不随源码分发。原发布标签保留历史指向，当前移植代码以主分支本目录为准。

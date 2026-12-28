[项目首页](../README.md) / 内置画室

# 拾色 · 账号 App 3.3.1

[绘画逻辑](client.js) · [手机工具](paint.inc) · [草稿与原生桥接](phone.inc) · [触屏布局](phone.css) · [Android 页面](../companion/src/StudioActivity.java)

在本目录使用 Node.js 22、npm 和 Python 3 重新构建。

```sh
npm ci
npm run build
```

[phone.py](phone.py) 从画室源码生成手机端页面，再由 [bundle-studio.py](bundle-studio.py) 把脚本和样式合并到 [studio_page.html](../companion/res/raw/studio_page.html)。重新构建后回到 [companion](../companion/) 编译 App。

3.3.1 的 WebView 从原始资源直接读取画室。页面本身可离线打开，首次获取原生角色模板、同步云端和使用 AI 需要网络。不要把模板、用户作品和模型配置加入仓库。

发布前验证冷启动、双指缩放、撤销、图层、草稿恢复、工程导入导出和云端版本恢复。

# Windows 自建联机主服升级

6.6.8 的在线玩家统计同样只需更新 `SelfHost.dll`。沿用现有账号库和主服启动方式。安卓客户端登录后向 `POST /api/game-presence` 上报版本与游戏状态，主服结合实际 UDP 中继房间验证账号并转交网站。管理员登录网站后打开「游戏运营」即可查看。

网站登录已启用时，新主服每 15 秒向网站报告自身中继的在线房间成员。先更新网站的房间接口，再构建并更新主服；旧版客户端无需更换 APK。不要把网站密钥或房间密码写入日志。

6.6.6 的运行诊断只需更新 `SelfHost.dll`。沿用当前启动方式。主服通过 `POST /api/game-diagnostics` 接收已登录游戏客户端的诊断记录，再用网页登录密钥派生的独立写入凭证转交 Universal API。手机本地保存、查看和导出无需更新主服。网站查询和 GPTDot 接入见 [诊断接口说明](https://github.com/YIRT66/universal-api/blob/main/docs/game-diagnostics.md)。

已安装 6.6.3 配套主服时，6.6.4 的自定义歌曲分享只需更新 `SelfHost.dll`。停止主服并备份原 DLL，替换后使用原来的启动方式。音频接口沿用账号 HTTPS 地址和现有游戏会话。房主开启「同步 MP3 播放」后，主服仅向同室玩家提供临时音频下载。

本补丁用于已启用网页登录的 Windows x64 主服。沿用当前的账号库、好友、端口、HTTPS 和中继配置。先升级主服，再让房主与房客安装同一版游戏。游戏端修复不依赖昵称接口，网站改名同步需要主服和网站都更新。

## 已有服务器

1. 在当前游戏服务的 CMD 窗口按 Ctrl+C，等联机服务和 PocketBase 都停止。保留 Cloudflare 隧道窗口，避免临时公网地址变化。
2. 将原目录备份到其他位置，至少保留 `pb_data`、`pb_hooks`、`pb_migrations`、`SelfHost.dll` 及原有启动脚本和配置。备份不要发给其他玩家。
3. 把升级包解压到包含 `SelfHost.exe`、`pocketbase.exe` 的目录，合并同名文件夹并覆盖对应文件。如果是源代码目录结构，则把 DLL 放到 `bin\windows-x64`，钩子与迁移放在 `start_server.py` 所在目录下。压缩包里不包含账号数据和密钥。
4. 在资源管理器里双击 `Start-Web-Login.cmd`。已有的 `CU_BROWSER_LOGIN_WEBSITE` 和 `CU_BROWSER_LOGIN_KEY` 会继续使用。若弹出「启动游戏主服」，在窗口里粘贴 Railway 的 `GAME_LOGIN_KEY`，然后点「启动」。可以用 Ctrl+V 或「粘贴」按钮。默认网站是 `https://universal-api-production-fde6f480.up.railway.app`。如果习惯用 CMD，可以在主服目录运行下面的命令。

```cmd
python start_server.py --http-listen http://127.0.0.1:8080 --udp-bind 0.0.0.0 --udp-port 7777 --website-login
```

这里假设同机 HTTPS 隧道连接 `127.0.0.1:8080`。如果已有其他监听配置，沿用原方式。HTTP 反向代理需要转发 HTTPS 来源信息。UDP 仍使用原映射，账号服务 8090 仅在本机运行。

5. 主服启动时会显示「网站登录与昵称同步 已启用」。在公网 HTTPS 地址访问 `/api/status`，确认 `profileSync` 为 `true`。在网站保存显示名后回到游戏前台，检查自己的昵称和房间玩家名单。客户端通常每 10 秒刷新一次，网络异常时最多每 30 秒重试。优先采用网站显示名，改名后游戏账号保持原样。
6. 若无法启动，先检查钩子、DLL、环境变量是否配套更新。需要回退时，停止应用并恢复旧 DLL 与钩子。不要覆盖仍在使用的数据库。

## 原理和源码构建

客户端使用已签发的游戏会话调用 `POST /api/browser-login/profile`。主服通过本机 PocketBase 查找已绑定的网站用户 ID，向网站的 `POST /api/v1/auth/game/profile` 查询昵称，写入关联记录，在中继线程刷新房间名单。客户端无法指定别人的网站用户 ID。主服不会把网站密钥发送给客户端。

在仓库根目录用 .NET SDK 构建。现有部署使用 .NET 8.0.34 与 LiteNetLib 1.3.5。PocketBase 可执行文件沿用原服务器版本。

```cmd
dotnet publish server\SelfHost.csproj -c Release -r win-x64 --self-contained true -p:RuntimeFrameworkVersion=8.0.34 -o obj\win-x64
dotnet run --project tests\ProfileSmoke -- C:\Tools\pocketbase.exe server
```

测试会启动临时本机 PocketBase，使用独立数据库和模拟网站，对登录、账号绑定、昵称更新和错误响应进行验证。

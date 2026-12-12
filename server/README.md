# Windows 自建联机主服升级

本补丁用于已启用网页登录的 Windows x64 主服。沿用当前的账号库、好友、端口、HTTPS 和中继配置。先升级主服，再让房主与房客安装同一版游戏。游戏端修复不依赖昵称接口，网站改名同步需要主服和网站都更新。

## 已有服务器

1. 在当前游戏服务的 CMD 窗口按 Ctrl+C，等联机服务和 PocketBase 都停止。保留 Cloudflare 隧道窗口，避免临时公网地址变化。
2. 将原目录备份到其他位置，至少保留 `pb_data`、`pb_hooks`、`pb_migrations`、`SelfHost.dll` 及原有启动脚本和配置。备份不要发给其他玩家。
3. 把升级包解压到包含 `SelfHost.exe`、`pocketbase.exe` 的目录，合并同名文件夹并覆盖对应文件。如果是源代码目录结构，则把 DLL 放到 `bin\windows-x64`，钩子与迁移放在 `start_server.py` 所在目录下。压缩包里不包含账号数据和密钥。
4. 确认使用原来的环境变量 `CU_BROWSER_LOGIN_WEBSITE` 和 `CU_BROWSER_LOGIN_KEY`。网站地址沿用 `https://universal-api-production-fde6f480.up.railway.app`，密钥与网站游戏授权配置保持一致。用原来的启动方式运行，确保采用账号中继模式。若环境变量已在当前 CMD 生效，可在服务目录运行以下命令。

```cmd
python start_server.py --http-listen http://127.0.0.1:8080 --udp-bind 0.0.0.0 --udp-port 7777 --relay-auth account
```

这里假设同机 HTTPS 隧道连接 `127.0.0.1:8080`。如果已有其他监听配置，沿用原方式。HTTP 反向代理需要转发 HTTPS 来源信息。UDP 仍使用原映射，账号服务 8090 仅在本机运行。

5. 登录后在网站修改显示名，回到游戏前台，检查自己的名称、房主列表及其他玩家看到的名称。客户端约每 10 秒刷新一次，网络异常时逐步延迟到最多 120 秒重试。显示名优先，其次是用户名，最长 32 个 Unicode 码点。网站邮箱不会用作昵称。仅修改昵称不会创建新账号。
6. 若无法启动，先检查钩子、DLL、环境变量是否配套更新。需要回退时，停止应用并恢复旧 DLL 与钩子。不要覆盖仍在使用的数据库。

## 原理和源码构建

客户端使用已签发的游戏会话调用 `POST /api/browser-login/profile`。主服通过本机 PocketBase 查找已绑定的网站用户 ID，向网站的 `POST /api/v1/auth/game/profile` 查询昵称，写入关联记录，在中继线程刷新房间名单。客户端无法指定别人的网站用户 ID。主服不会把网站密钥发送给客户端。

在仓库根目录用 .NET SDK 构建。现有部署使用 .NET 8.0.34 与 LiteNetLib 1.3.5。PocketBase 可执行文件沿用原服务器版本。

```cmd
dotnet publish server\SelfHost.csproj -c Release -r win-x64 --self-contained true -p:RuntimeFrameworkVersion=8.0.34 -o obj\win-x64
dotnet run --project tests\ProfileSmoke -- C:\Tools\pocketbase.exe server
```

测试会启动临时本机 PocketBase，使用独立数据库和模拟网站，对登录、账号绑定、昵称更新和错误响应进行验证。

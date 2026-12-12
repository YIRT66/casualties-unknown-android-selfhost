"""启动 Windows 版自建联机后端。"""

import argparse
import getpass
import os
import signal
import socket
import subprocess
import sys
import time
from contextlib import ExitStack
from pathlib import Path
from urllib.error import URLError
from urllib.request import ProxyHandler, build_opener


ROOT = Path(__file__).resolve().parent
DEFAULT_WEBSITE = 'https://universal-api-production-fde6f480.up.railway.app'


def port(value: str) -> int:
    number = int(value)
    if not 1 <= number <= 65535:
        raise argparse.ArgumentTypeError('端口须在 1 到 65535 之间。')
    return number


def stop(process: subprocess.Popen) -> None:
    if process.poll() is not None:
        return
    try:
        process.send_signal(signal.CTRL_BREAK_EVENT)
    except OSError:
        process.terminate()
    try:
        process.wait(timeout=5)
    except subprocess.TimeoutExpired:
        process.kill()
        process.wait()


def wait_for_accounts(process: subprocess.Popen, origin: str, log_file: Path) -> None:
    http = build_opener(ProxyHandler({}))
    deadline = time.monotonic() + 20
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f'账号服务退出，退出码 {process.returncode}。日志见 {log_file}')
        try:
            with http.open(f'{origin}/api/health', timeout=0.6) as response:
                if response.status == 200 and process.poll() is None:
                    return
        except (URLError, TimeoutError):
            pass
        time.sleep(0.2)
    raise RuntimeError(f'等待账号服务超时。日志见 {log_file}')


def prompt_website_key() -> str:
    if not sys.stdin.isatty():
        raise RuntimeError('请在启动环境中配置 CU_BROWSER_LOGIN_KEY。')

    try:
        import tkinter as tk
        from tkinter import ttk
    except ImportError:
        return getpass.getpass('请输入 Railway 的 GAME_LOGIN_KEY（输入不显示）：')
    try:
        window = tk.Tk()
    except tk.TclError:
        return getpass.getpass('请输入 Railway 的 GAME_LOGIN_KEY（输入不显示）：')

    key = ''
    try:
        window.title('启动游戏主服')
        window.resizable(False, False)
        window.attributes('-topmost', True)
        content = ttk.Frame(window, padding=16)
        content.grid(sticky='nsew')
        ttk.Label(content, text='请粘贴 Railway 的 GAME_LOGIN_KEY。').grid(
            row=0, column=0, columnspan=2, sticky='w')
        field = ttk.Entry(content, width=42, show='*')
        field.grid(row=1, column=0, pady=(8, 4), sticky='ew')
        status = ttk.Label(content)
        status.grid(row=2, column=0, columnspan=2, sticky='w')

        def paste():
            try:
                value = window.clipboard_get().rstrip('\r\n')
            except tk.TclError:
                status.configure(text='剪贴板没有文字，请先复制密钥。')
                return
            field.delete(0, tk.END)
            field.insert(0, value)
            status.configure(text='')
            field.focus_set()

        def confirm(_event=None):
            nonlocal key
            value = field.get().rstrip('\r\n')
            if len(value) < 32 or '\n' in value or '\r' in value:
                status.configure(text='请输入一行密钥，至少 32 个字符。')
                return
            key = value
            window.quit()

        ttk.Button(content, text='粘贴', command=paste).grid(row=1, column=1, padx=(8, 0))
        ttk.Button(content, text='取消', command=window.quit).grid(row=3, column=0, pady=(8, 0), sticky='e')
        ttk.Button(content, text='启动', command=confirm).grid(row=3, column=1, padx=(8, 0), pady=(8, 0))
        window.bind('<Return>', confirm)
        window.bind('<Escape>', lambda _event: window.quit())
        window.protocol('WM_DELETE_WINDOW', window.quit)
        field.focus_force()
        window.mainloop()
    finally:
        window.destroy()
    if not key:
        raise RuntimeError('已取消启动。')
    return key


def launch(args: argparse.Namespace) -> int:
    binary_dir = ROOT if (ROOT / 'SelfHost.exe').is_file() else ROOT / 'bin' / 'windows-x64'
    accounts_exe = binary_dir / 'pocketbase.exe'
    backend_exe = binary_dir / 'SelfHost.exe'
    if not accounts_exe.is_file() or not backend_exe.is_file():
        raise RuntimeError('找不到服务端程序。请在完整解压的 Windows 部署包中运行。')

    for folder in ('pb_migrations', 'pb_hooks'):
        if not (ROOT / folder).is_dir():
            raise RuntimeError(f'缺少 {folder} 目录。请重新解压完整部署包。')

    env = os.environ.copy()
    if args.website_login:
        if args.relay_auth == 'device':
            raise RuntimeError('网页登录需要账号联机模式。')
        if not env.get('CU_BROWSER_LOGIN_WEBSITE'):
            env['CU_BROWSER_LOGIN_WEBSITE'] = DEFAULT_WEBSITE
        if not env.get('CU_BROWSER_LOGIN_KEY'):
            env['CU_BROWSER_LOGIN_KEY'] = prompt_website_key()
        if len(env['CU_BROWSER_LOGIN_KEY']) < 32:
            raise RuntimeError('网页登录密钥至少需要 32 个字符。')
        env['CU_RELAY_AUTH'] = 'account'
    if not env.get('CU_BROWSER_LOGIN_KEY'):
        print('网站登录和昵称同步未启用。使用 --website-login 启用。', flush=True)

    with socket.socket() as listener:
        listener.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        try:
            listener.bind(('127.0.0.1', args.accounts_port))
        except OSError as error:
            raise RuntimeError(f'账号服务无法绑定端口 {args.accounts_port}，请检查端口占用。{error}') from error

    log_file = ROOT / 'logs' / 'accounts.log'
    log_file.parent.mkdir(exist_ok=True)
    data_dir = args.data_dir.resolve()
    data_dir.mkdir(parents=True, exist_ok=True)
    accounts_origin = f'http://127.0.0.1:{args.accounts_port}'
    env.update(CU_ACCOUNTS_INTERNAL=accounts_origin, CU_HTTP_LISTEN=args.http_listen,
               CU_UDP_BIND=args.udp_bind, CU_UDP_PORT=str(args.udp_port))
    if args.android_signers:
        env['CU_ANDROID_SIGNERS'] = args.android_signers
    if args.relay_auth:
        env['CU_RELAY_AUTH'] = args.relay_auth

    process_flags = subprocess.CREATE_NEW_PROCESS_GROUP
    with ExitStack() as cleanup:
        log = cleanup.enter_context(log_file.open('ab', buffering=0))
        accounts = subprocess.Popen(
            [str(accounts_exe), 'serve', f'--http=127.0.0.1:{args.accounts_port}', '--automigrate=false',
             '--dir', str(data_dir), '--migrationsDir', str(ROOT / 'pb_migrations'), '--hooksDir', str(ROOT / 'pb_hooks')],
            cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT, creationflags=process_flags,
        )
        cleanup.callback(stop, accounts)
        wait_for_accounts(accounts, accounts_origin, log_file)
        print(f'账号服务已就绪，正在启动联机服务。数据目录为 {data_dir}', flush=True)
        backend = subprocess.Popen([str(backend_exe)], cwd=ROOT, env=env, creationflags=process_flags)
        cleanup.callback(stop, backend)
        while True:
            try:
                code = backend.wait(timeout=0.5)
            except subprocess.TimeoutExpired:
                if accounts.poll() is not None:
                    raise RuntimeError(f'账号服务意外退出，退出码 {accounts.returncode}。日志见 {log_file}')
            else:
                if code:
                    raise RuntimeError(f'联机服务退出，退出码 {code}。请查看上方日志。')
                return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--http-listen', default='http://127.0.0.1:8080', help='账号和大厅 API 监听地址')
    parser.add_argument('--udp-bind', default='127.0.0.1', help='UDP 中继监听地址。对外联机时可设为 0.0.0.0')
    parser.add_argument('--udp-port', type=port, default=7777, help='UDP 中继端口，客户端默认使用 7777')
    parser.add_argument('--accounts-port', type=port, default=8090, help='本机 PocketBase 端口')
    parser.add_argument('--android-signers', help='允许的 APK 签名证书 SHA-256 指纹，多枚以逗号分隔')
    parser.add_argument('--relay-auth', choices=('device', 'account'), help='联机认证方式。account 允许已登录账号直接联机')
    parser.add_argument('--website-login', action='store_true',
                        help='启用 Universal API 网页登录和昵称同步，优先使用已有的 CU_BROWSER_LOGIN_KEY')
    parser.add_argument('--data-dir', type=Path, default=ROOT / 'pb_data', help='账号及好友数据目录')
    args = parser.parse_args()
    if os.name != 'nt':
        parser.error('此部署包需要 Windows x64。')
    signal.signal(signal.SIGBREAK, signal.default_int_handler)
    try:
        return launch(args)
    except KeyboardInterrupt:
        print('\n联机服务已停止。', flush=True)
        return 0
    except (OSError, RuntimeError) as error:
        print(f'启动失败。{error}', file=sys.stderr, flush=True)
        return 1


if __name__ == '__main__':
    sys.exit(main())

"""将一个公网 UDP 节点接入同一台游戏主服。"""

import argparse
import ipaddress
import selectors
import socket
import time
from dataclasses import dataclass


CONNECT = 5
MAX_ROUTES = 480  # Windows select() 最多监视 512 个套接字，包括监听套接字。
IDLE_SECONDS = 75
PROBE_IDLE_SECONDS = 4


def port(value: str) -> int:
    number = int(value)
    if not 1 <= number <= 65535:
        raise argparse.ArgumentTypeError('端口须在 1 到 65535 之间。')
    return number


@dataclass
class Route:
    peer: tuple[str, int]
    upstream: socket.socket
    expires: float
    connected: bool

    def touch(self) -> None:
        self.expires = time.monotonic() + (IDLE_SECONDS if self.connected else PROBE_IDLE_SECONDS)


def is_probe(payload: bytes) -> bool:
    return len(payload) == 10 and payload[:2] == b'\x08\xc5'


def is_connect(payload: bytes) -> bool:
    return 34 <= len(payload) <= 2100 and payload[0] & 31 == CONNECT and payload[1:5] == b'\x0d\x00\x00\x00'


def serve(bind: tuple[str, int], origin: tuple[str, int]) -> None:
    routes: dict[tuple[str, int], Route] = {}
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as listener, selectors.DefaultSelector() as selector:
        listener.bind(bind)
        listener.setblocking(False)
        selector.register(listener, selectors.EVENT_READ)

        def close(route: Route) -> None:
            selector.unregister(route.upstream)
            routes.pop(route.peer)
            route.upstream.close()

        print(f'UDP 节点监听 {bind[0]}:{bind[1]}，主服 {origin[0]}:{origin[1]}。', flush=True)
        try:
            while True:
                now = time.monotonic()
                for route in list(routes.values()):
                    if route.expires <= now:
                        close(route)
                for key, _ in selector.select(1):
                    route = key.data
                    if route is None:
                        try:
                            payload, peer = listener.recvfrom(65535)
                            route = routes.get(peer)
                            if route is None:
                                if len(routes) >= MAX_ROUTES or not (is_probe(payload) or is_connect(payload)):
                                    continue
                                upstream = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
                                try:
                                    upstream.connect(origin)
                                    upstream.setblocking(False)
                                    route = Route(peer, upstream, now, is_connect(payload))
                                    selector.register(upstream, selectors.EVENT_READ, route)
                                    routes[peer] = route
                                except OSError:
                                    upstream.close()
                                    continue
                            route.connected |= is_connect(payload)
                            route.touch()
                            route.upstream.send(payload)
                        except OSError:
                            continue
                    elif routes.get(route.peer) is route:
                        try:
                            payload = route.upstream.recv(65535)
                            listener.sendto(payload, route.peer)
                            route.touch()
                        except ConnectionResetError:
                            close(route)
                        except OSError:
                            continue
        finally:
            for route in list(routes.values()):
                close(route)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--bind', default='0.0.0.0', help='节点监听的 IPv4 地址')
    parser.add_argument('--port', type=port, default=7777, help='节点的本机 UDP 端口')
    parser.add_argument('--origin-host', required=True, help='由你管理的主服 IPv4 地址或域名')
    parser.add_argument('--origin-port', type=port, default=7777, help='节点访问主服时使用的 UDP 端口')
    args = parser.parse_args()
    try:
        bind = (str(ipaddress.IPv4Address(args.bind)), args.port)
        origin = (socket.gethostbyname(args.origin_host), args.origin_port)
        if bind[1] == origin[1] and (bind[0] == origin[0] or
                                    bind[0] == '0.0.0.0' and ipaddress.IPv4Address(origin[0]).is_loopback):
            parser.error('监听端口与主服地址指向同一个本地套接字。')
        serve(bind, origin)
    except KeyboardInterrupt:
        print('\nUDP 节点已停止。', flush=True)
    except (OSError, ValueError) as error:
        parser.error(str(error))


if __name__ == '__main__':
    main()

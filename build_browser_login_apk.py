"""在现有账号联机 APK 中加入验证合作方证书的网页入口。"""

import argparse
import hashlib
import json
import re
import shutil
import ssl
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path
from urllib.parse import urlsplit
from zipfile import ZipFile


ANDROID = 'http://schemas.android.com/apk/res/android'
PARTNER_FINGERPRINT = 'a6f582736a6231e14d4ae8b1e8d6cce48b651973ed4fa6619f781ca34027ab5d'
JAVA_PACKAGE = 'com.casualtiesport.selfhost'
APP_ID = 'com.Orsoniks.CasualtiesUnknown'
LOGIN_SCHEME = 'com.orsoniks.casualtiesunknown.selfhost'
LOGIN_URI = LOGIN_SCHEME + '://web-login'
PREVIOUS_API = b'http://103.39.66.4:36283'
ARM64_BINARY = 'lib/arm64-v8a/libil2cpp.so'
METADATA = 'assets/bin/Data/Managed/Metadata/global-metadata.dat'
UNITY_ASSETS = 'assets/bin/Data/data.unity3d'
LANGUAGE_ASSETS = 'assets/cu-language'
WIKI_CHINESE_ORIGINAL = 'assets/cu-language-original/WikiChinese.json'
TRANSLATIONS = Path(__file__).resolve().parent / 'translations'
WIKI_CHINESE_SOURCE = TRANSLATIONS / 'WikiChinese-v2.0.json'
LOBBY_CHINESE_SOURCE = TRANSLATIONS / 'AndroidLobby-zh-CN.json'
LATE_JOIN_LABEL = 'runsethdrmplatejoin'
NETWORK_CONFIG = """<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <base-config cleartextTrafficPermitted="true">
        <trust-anchors><certificates src="system" /></trust-anchors>
    </base-config>
    <domain-config cleartextTrafficPermitted="false">
        <domain includeSubdomains="false">192.238.143.158</domain>
        <trust-anchors><certificates src="@raw/cu_partner_certificate" /></trust-anchors>
    </domain-config>
</network-security-config>
"""


def update_manifest(manifest: Path, preview_package: str | None, game_login: bool) -> None:
    ET.register_namespace('android', ANDROID)
    tree = ET.parse(manifest)
    root = tree.getroot()
    app = root.find('application')
    prefix = '{' + ANDROID + '}'
    if root.get('package') != APP_ID or app is None:
        raise ValueError('请使用现有未知伤亡 6.6.0 账号联机 APK。')
    if prefix + 'name' in app.attrib or prefix + 'networkSecurityConfig' in app.attrib:
        raise ValueError('输入 APK 已配置 Application 类或自定义证书，请使用单节点账号联机原包。')
    if preview_package:
        root.set('package', preview_package)
        app.set(prefix + 'label', '未知伤亡 · 网页联机' if game_login else '未知伤亡 · 网页登录预览')
    app.set(prefix + 'name', JAVA_PACKAGE + '.BrowserLoginApplication')
    app.set(prefix + 'networkSecurityConfig', '@xml/cu_partner_network')
    activity = ET.SubElement(app, 'activity', {
        prefix + 'name': JAVA_PACKAGE + '.PartnerBrowserActivity',
        prefix + 'theme': '@android:style/Theme.Material.Light.NoActionBar',
        prefix + 'exported': 'true' if game_login else 'false',
        prefix + 'hardwareAccelerated': 'true',
        prefix + 'configChanges': 'orientation|screenSize|keyboardHidden|keyboard|uiMode',
    })
    if game_login:
        intent = ET.SubElement(activity, 'intent-filter')
        ET.SubElement(intent, 'action', {prefix + 'name': 'android.intent.action.VIEW'})
        ET.SubElement(intent, 'category', {prefix + 'name': 'android.intent.category.DEFAULT'})
        ET.SubElement(intent, 'category', {prefix + 'name': 'android.intent.category.BROWSABLE'})
        ET.SubElement(intent, 'data', {prefix + 'scheme': LOGIN_SCHEME, prefix + 'host': 'web-login'})
    tree.write(manifest, encoding='utf-8', xml_declaration=True)


def arm64_branch(offset: int, destination: int, *, link: bool = False) -> int:
    displacement = destination - offset
    if displacement % 4 or not -(1 << 27) <= displacement < (1 << 27):
        raise ValueError('ARM64 跳转超出了指令可表示的范围。')
    opcode = 0x94000000 if link else 0x14000000
    return opcode | ((displacement // 4) & 0x03ffffff)


def patch_multiplayer(binary: bytearray) -> None:
    # All addresses here are file offsets for the SHA-256-checked ARM64 input.
    # CuHostRules.get_LateJoin always returns true, including for existing saves.
    late_join = 0x1AFDB04
    ret = 0xD65F03C0
    struct.pack_into('<II', binary, late_join, 0x52800020, ret)  # mov w0, #1 / ret

    # Construct a read-only RunSettingHeader for this row instead of a toggle.
    # x22 holds the initialized RunSettingHeader_TypeInfo slot.
    struct.pack_into('<I', binary, 0x19496FC, 0xF94002C0)  # ldr x0, [x22]

    # Keep the guest settings panel readable while its controls are locked.
    struct.pack_into('<I', binary, 0x1A60B18, 0x1E2E1000)  # fmov s0, #1.0

    # SendRunState already checks InRun and connectivity. Also require
    # HostWorldReady before advertising that the join button is available.
    send_run_state = 0x1B96880
    struct.pack_into('<IIII', binary, 0x1B96960,
                     0xF94002A8,  # ldr x8, [x21] (CuServer class)
                     0xF9405D08,  # ldr x8, [x8, #0xb8] (static fields)
                     0x39415100,  # ldrb w0, [x8, #0x54] (HostWorldReady)
                     arm64_branch(0x1B9696C, 0x1B96988))

    # Admission advertises the current run. The guest requests SessionStart
    # from the lobby button. OnSeedCaptured still starts a run for guests
    # already in the lobby when the host starts playing.
    struct.pack_into('<I', binary, 0x1B92B9C, arm64_branch(0x1B92B9C, 0x1B92CA8))
    struct.pack_into('<I', binary, 0x1B9A21C, arm64_branch(0x1B9A21C, send_run_state, link=True))

    # A repeated request from a player already in the world only refreshes
    # the run status. The old LateJoin getter body is unreachable.
    join_and_refresh = late_join + 8
    send_session_start = 0x1B95EFC
    struct.pack_into('<IIIIIIII', binary, join_and_refresh,
                     0xA9BF7BF3,  # stp x19, x30, [sp, #-16]!
                     0xAA0003F3,  # mov x19, x0
                     0x3941A408,  # ldrb w8, [x0, #0x69] (player.worldReady)
                     0x35000048,  # cbnz w8, join_and_refresh + 20
                     arm64_branch(join_and_refresh + 16, send_session_start, link=True),
                     0xAA1303E0,  # mov x0, x19
                     0xA8C17BF3,  # ldp x19, x30, [sp], #16
                     arm64_branch(join_and_refresh + 28, send_run_state))
    struct.pack_into('<I', binary, 0x1B947E4, arm64_branch(0x1B947E4, join_and_refresh, link=True))

    # The guest's Back button takes the same path as Leave Lobby. A host can
    # still close the room from the dedicated button.
    lobby_back = 0x1A5EE10
    struct.pack_into('<IIIIIIII', binary, lobby_back,
                     0x35000080,  # cbnz w0, lobby_back + 16 (owns lobby)
                     0xAA1303E0,  # mov x0, x19 (CuMpMenu)
                     arm64_branch(lobby_back + 8, 0x1A6AB78, link=True),  # OnLeaveLobbyClicked
                     arm64_branch(lobby_back + 12, 0x1A5EE8C),  # OnBackClicked epilogue
                     0xF000FAE8,  # adrp x8, #0x39c1000
                     0xF940D508,  # ldr x8, [x8, #0x1a8] (mpbackblocked)
                     0xAA1F03E1,  # mov x1, xzr
                     0xF9400100)  # ldr x0, [x8]

    # Returning from a run keeps the room seat and reconnects the game link.
    # Clear both WantsRun and HostInRun until that link reports the host state.
    struct.pack_into('<I', binary, 0x1B2C9A4, 0x7900491F)  # strh wzr, [x8, #0x24]

    # OnLeave invalidates the outstanding attestation. Cancel its deadlines
    # too, so a timeout from the abandoned room cannot clear the next room.
    clear_lobby_timers = late_join + 40
    leave_attest_generation = 0x1B2659C
    struct.pack_into('<IIIII', binary, clear_lobby_timers,
                     0xB9008A68,  # str w8, [x19, #0x88] (_attestGen)
                     0xB9005E7F,  # str wzr, [x19, #0x5c] (_connectDeadline)
                     0xB900627F,  # str wzr, [x19, #0x60] (_gameConnectDeadline)
                     0xB9008E7F,  # str wzr, [x19, #0x8c] (_nextGameConnectRetry)
                     arm64_branch(clear_lobby_timers + 16, leave_attest_generation + 4))
    struct.pack_into('<I', binary, leave_attest_generation,
                     arm64_branch(leave_attest_generation, clear_lobby_timers))

    # OnSeedCaptured sends the loading state. OnWorldChanged finishes updating
    # the host map and its players, then republishes the state to the room.
    world_ready_return = 0x1B983E8
    struct.pack_into('<I', binary, world_ready_return, arm64_branch(world_ready_return, 0x1B96B50))

    patch_join_sync(binary, send_run_state)
    patch_player_nickname(binary)


def patch_join_sync(binary: bytearray, send_run_state: int) -> None:
    # SessionStart sets the pending flag, and HostWorldReady confirms its
    # epoch. An explicit join waits for readiness. Guests already in the
    # run can still generate a new layer alongside the host.
    # Reuse the same-epoch SessionStart debug log for the two out-of-line paths.
    duplicate_session_log = 0x1AB6304
    handle_message_return = 0x1AB40A4
    struct.pack_into('<I', binary, duplicate_session_log,
                     arm64_branch(duplicate_session_log, handle_message_return))
    consume_load = 0x1AB7150
    consume_load_return = 0x1AB7168
    wait_for_host = duplicate_session_log + 4
    struct.pack_into('<6I', binary, consume_load,
                     arm64_branch(consume_load, wait_for_host),
                     0x3900917F,  # strb wzr, [x11, #0x24] (WantsRun)
                     0x3903191F,  # strb wzr, [x8, #0xc6] (_loadWorldPending)
                     arm64_branch(consume_load + 12, consume_load_return),
                     0x2A1F03F4,  # mov w20, wzr (still waiting)
                     arm64_branch(consume_load + 20, consume_load_return))
    struct.pack_into('<15I', binary, wait_for_host,
                     0xF000F7C9,  # adrp x9, CuSession_TypeInfo slot page
                     0xF947E529,  # ldr x9, [x9, #0xfc8]
                     0xF9400129,  # ldr x9, [x9]
                     0xF9405D29,  # ldr x9, [x9, #0xb8]
                     0x39411129,  # ldrb w9, [x9, #0x44] (HostReady)
                     0xF000F7EB,  # adrp x11, CuLobbySession_TypeInfo slot page
                     0xF944456B,  # ldr x11, [x11, #0x888]
                     0xF940016B,  # ldr x11, [x11]
                     0xB400718B,  # cbz x11, consume_load + 8 (no lobby class)
                     0xF9405D6B,  # ldr x11, [x11, #0xb8]
                     0xB400714B,  # cbz x11, consume_load + 8 (no lobby fields)
                     0x3940916A,  # ldrb w10, [x11, #0x24] (WantsRun)
                     0x0A290149,  # bic w9, w10, w9 (WantsRun && !HostReady)
                     0x35007129,  # cbnz w9, consume_load + 16
                     arm64_branch(wait_for_host + 56, consume_load + 4))

    # Use the existing 2-second ping to recover a missing join-button state
    # for connected lobby guests and retry an explicit request before receipt.
    send_pong = 0x1B930D8
    refresh_after_pong = wait_for_host + 60
    struct.pack_into('<I', binary, send_pong, arm64_branch(send_pong, refresh_after_pong))
    struct.pack_into('<6I', binary, refresh_after_pong,
                     arm64_branch(refresh_after_pong, 0x1B8FAE4, link=True),  # CuPlayer.Send
                     0x3941A668,  # ldrb w8, [x19, #0x69] (player.worldReady)
                     0x35000068,  # cbnz w8, refresh_after_pong + 20
                     0xAA1303E0,  # mov x0, x19
                     arm64_branch(refresh_after_pong + 16, send_run_state, link=True),
                     arm64_branch(refresh_after_pong + 20, send_pong + 4))

    # Replace RequestRunJoin's send/queue debug logs, retaining its epilogue.
    send_ping = 0x1AB8C0C
    send_join_request = 0x1AB81A4
    retry_after_ping = 0x1AB82DC
    struct.pack_into('<I', binary, 0x1AB8288, 0x540004C1)  # b.ne RequestRunJoin epilogue
    struct.pack_into('<I', binary, 0x1AB82D8, arm64_branch(0x1AB82D8, 0x1AB8320))
    # Both request paths bypass the log argument setup. Return after restoring
    # the frame, instead of passing the stale x0 to the debug logger.
    struct.pack_into('<I', binary, 0x1AB832C, 0xD65F03C0)  # ret
    struct.pack_into('<I', binary, send_ping, arm64_branch(send_ping, retry_after_ping))
    struct.pack_into('<17I', binary, retry_after_ping,
                     arm64_branch(retry_after_ping, 0x1AB32F8, link=True),  # CuClient.Send
                     0xB000F7E8,  # adrp x8, CuLobbySession_TypeInfo slot page
                     0xF9444508,  # ldr x8, [x8, #0x888]
                     0xF9400108,  # ldr x8, [x8]
                     0xB4000168,  # cbz x8, retry_after_ping + 60
                     0xF9405D08,  # ldr x8, [x8, #0xb8]
                     0xB4000128,  # cbz x8, retry_after_ping + 60
                     0x39409108,  # ldrb w8, [x8, #0x24] (WantsRun)
                     0x340000E8,  # cbz w8, retry_after_ping + 60
                     0xF9400288,  # ldr x8, [x20] (CuClient class)
                     0xF9405D08,  # ldr x8, [x8, #0xb8]
                     0x39431908,  # ldrb w8, [x8, #0xc6] (_loadWorldPending)
                     0x35000068,  # cbnz w8, retry_after_ping + 60
                     0xAA1F03E0,  # mov x0, xzr
                     arm64_branch(retry_after_ping + 56, send_join_request, link=True),
                     0xF9400280,  # ldr x0, [x20]
                     arm64_branch(retry_after_ping + 64, send_ping + 8))

    # An empty snapshot also replaces the previous run's settings. The
    # existing ApplyRunSettings handles the fallback to lobby settings.
    struct.pack_into('<I', binary, 0x1AB4E50, arm64_branch(0x1AB4E50, 0x1AB4E6C))

    # Commit the player's session epoch and send floating items only after
    # the map snapshot was queued. Reuse the trailing SessionStart debug log.
    nop = 0xD503201F
    struct.pack_into('<3I', binary, 0x1B963C0, nop, nop, nop)
    session_sent = 0x1B9668C
    struct.pack_into('<9I', binary, session_sent,
                     0x34000880,  # cbz w0, SendSessionStart epilogue
                     0xF9400348,  # ldr x8, [x26] (CuSession class)
                     0xF9405D08,  # ldr x8, [x8, #0xb8]
                     0xB9403D08,  # ldr w8, [x8, #0x3c] (HostEpoch)
                     0xB9007A68,  # str w8, [x19, #0x78] (player.sessionEpoch)
                     0xAA1303E0,  # mov x0, x19
                     0xAA1F03E1,  # mov x1, xzr
                     arm64_branch(session_sent + 28, 0x1B039C8, link=True),  # CuItemFloating.SendTo
                     arm64_branch(session_sent + 32, 0x1B9679C))

    # StreamChunks used to remember a chunk even if it could not be read or
    # its send failed. Leave it eligible for the next streaming pass.
    chunk_send = 0x1B97934
    failed_read = 0x1B97978
    struct.pack_into('<I', binary, chunk_send, arm64_branch(chunk_send, failed_read + 4))
    struct.pack_into('<9I', binary, failed_read,
                     arm64_branch(failed_read, failed_read + 24),
                     arm64_branch(failed_read + 4, 0x1B8FAE4, link=True),  # CuPlayer.Send
                     0x34000080,  # cbz w0, failed_read + 24
                     0xF94042A0,  # ldr x0, [x21, #0x80] (player.sentChunks)
                     0xB40003E0,  # cbz x0, StreamChunks null guard
                     arm64_branch(failed_read + 20, chunk_send + 12),
                     0xD000F0D9,  # adrp x25, WorldGeneration_TypeInfo slot page
                     0xF947DF39,  # ldr x25, [x25, #0xfb8]
                     arm64_branch(failed_read + 32, 0x1B9799C))


def patch_player_nickname(binary: bytearray) -> None:
    # Unity refreshes cu_auth_username from the account server. Read the
    # local preference separately, in the unused SessionStart logging code.
    read_nickname = 0x1B966B0
    nickname_key = read_nickname + 44
    key = b'cu_local_player_name\0'
    struct.pack_into('<11I', binary, read_nickname,
                     0xF81F0FFE,  # str x30, [sp, #-16]!
                     0x10000140,  # adr x0, nickname_key
                     arm64_branch(read_nickname + 8, 0x1789A80, link=True),  # il2cpp_string_new
                     0xAA1F03E1,  # mov x1, xzr
                     arm64_branch(read_nickname + 16, 0x35A4FE0, link=True),  # PlayerPrefs.GetString(key)
                     0xB4000080,  # cbz x0, restore
                     0xB9401008,  # ldr w8, [x0, #0x10] (string length)
                     0x7100011F,  # cmp w8, #0
                     0x9A9F1000,  # csel x0, x0, xzr, ne
                     0xF84107FE,  # restore: ldr x30, [sp], #16
                     0xD65F03C0)  # ret
    binary[nickname_key:nickname_key + len(key)] = key

    # The host's initial player display name may use the nickname. The
    # relay handshake and account checks still call CuAccounts.PlayerName.
    host_name = 0x1B966F4
    struct.pack_into('<6I', binary, host_name,
                     0xF81F0FFE,  # str x30, [sp, #-16]!
                     arm64_branch(host_name + 4, read_nickname, link=True),
                     0xF84107FE,  # ldr x30, [sp], #16
                     0xB5000040,  # cbnz x0, ret
                     arm64_branch(host_name + 16, 0x1A74D68),  # CuAccounts.PlayerName fallback
                     0xD65F03C0)  # ret
    struct.pack_into('<I', binary, 0x1B91590, arm64_branch(0x1B91590, host_name, link=True))

    # After Welcome, the host has admitted the player using the original
    # name. RequestSetName(0, nickname) renames only the sender and publishes
    # the existing game roster without changing the saved rejoin key.
    welcome_log = 0x1AB3B44
    rename_guard = 0x1ABAFB8
    struct.pack_into('<I', binary, rename_guard,
                     arm64_branch(rename_guard, 0x1AB717C, link=True))  # CuClient.IsConnected
    struct.pack_into('<7I', binary, welcome_log,
                     arm64_branch(welcome_log, read_nickname, link=True),
                     0xB40000A0,  # cbz x0, skip_rename
                     0xAA0003E1,  # mov x1, x0
                     0x2A1F03E0,  # mov w0, wzr (self)
                     0xAA1F03E2,  # mov x2, xzr
                     arm64_branch(welcome_log + 20, 0x1ABAF50, link=True),  # CuClient.RequestSetName
                     arm64_branch(welcome_log + 24, 0x1AB40A4))  # skip_rename: HandleMessage epilogue

    # Substitute the nickname only when drawing the local member row.
    # Keep the relay member name available for friend and moderation actions.
    row_text = 0x1B9670C
    struct.pack_into('<32I', binary, row_text,
                     0xF81D0FFE,  # str x30, [sp, #-48]!
                     0xA90153F3,  # stp x19, x20, [sp, #16]
                     0xAA0003F3,  # mov x19, x0 (member)
                     0x2A0103F4,  # mov w20, w1 (badge)
                     0xF9400A60,  # ldr x0, [x19, #0x10] (member.id)
                     0x910083E1,  # add x1, sp, #32
                     0xAA1F03E2,  # mov x2, xzr
                     arm64_branch(row_text + 28, 0x2BBE7F8, link=True),  # Byte.TryParse
                     0x36000240,  # tbz w0, #0, account_name
                     0x394083E9,  # ldrb w9, [sp, #32] (member's relay slot)
                     0xD000F128,  # adrp x8, CuLobbyBackend_TypeInfo slot page
                     0xF9461908,  # ldr x8, [x8, #0xc30]
                     0xF9400108,  # ldr x8, [x8]
                     0xB40001A8,  # cbz x8, account_name
                     0x37000188,  # tbnz w8, #0, account_name (unresolved metadata)
                     0xF9405D08,  # ldr x8, [x8, #0xb8] (static fields)
                     0xB4000148,  # cbz x8, account_name
                     0xF9400108,  # ldr x8, [x8] (Instance)
                     0xB4000108,  # cbz x8, account_name
                     0xF9401108,  # ldr x8, [x8, #0x20] (_link)
                     0xB40000C8,  # cbz x8, account_name
                     0x39410108,  # ldrb w8, [x8, #0x40] (MySlot)
                     0x6B09011F,  # cmp w8, w9
                     0x54000061,  # b.ne account_name
                     arm64_branch(row_text + 96, read_nickname, link=True),
                     0xB5000040,  # cbnz x0, wrap
                     0xF9400E60,  # account_name: ldr x0, [x19, #0x18] (member.name)
                     0x2A1403E1,  # wrap: mov w1, w20
                     0xAA1F03E2,  # mov x2, xzr
                     0xA94153F3,  # ldp x19, x20, [sp, #16]
                     0xF84307FE,  # ldr x30, [sp], #48
                     arm64_branch(row_text + 124, 0x1A7D4A8))  # CuBadges.Wrap
    struct.pack_into('<I', binary, 0x1A689F8, 0xAA1603E0)  # mov x0, x22 (member)
    struct.pack_into('<I', binary, 0x1A68A08, arm64_branch(0x1A68A08, row_text, link=True))


def load_wiki_chinese(path: Path) -> dict:
    language = json.loads(path.read_text(encoding='utf-8-sig'))
    if (not isinstance(language, dict) or not isinstance(language.get('name'), str)
            or not language['name'].strip() or not isinstance(language.get('main'), dict)):
        raise ValueError('维基中文 JSON 需要包含语言名称 name 和词条对象 main。')
    quotes = language.get('pauseQuotes')
    if isinstance(quotes, dict):
        # 7.0.1 has one generic pause screen and expects a list of strings.
        quotes = quotes.get('normal')
        language['pauseQuotes'] = quotes
    if quotes is not None and (not isinstance(quotes, list)
                               or any(not isinstance(quote, str) for quote in quotes)):
        raise ValueError('维基中文 JSON 的暂停提示格式与此游戏版本不兼容。')
    return language


def bundle_languages(decoded: Path, source: Path, wiki_chinese: dict) -> None:
    import UnityPy
    from UnityPy.enums import TextureFormat

    # When Lang exists, this game enumerates its files instead of the packaged
    # resources. Copy the original languages into Lang too.
    unity_assets = decoded / UNITY_ASSETS
    resources = UnityPy.load(str(unity_assets))
    manager = next((obj.read() for obj in resources.objects if obj.type.name == 'ResourceManager'), None)
    if manager is None:
        raise ValueError('游戏资源中没有找到原有语言列表。')
    destination = decoded / LANGUAGE_ASSETS
    destination.mkdir()
    languages = {}
    for resource_path, pointer in manager.m_Container:
        if not resource_path.startswith('lang/'):
            continue
        asset = pointer.read()
        if not re.fullmatch(r'[A-Za-z]{2}(?:-[A-Za-z0-9]{2,8})?', asset.m_Name):
            raise ValueError(f'发现意外的游戏语言资源名称：{asset.m_Name}')
        language = json.loads(asset.m_Script.lstrip('\ufeff'))
        language['other'][LATE_JOIN_LABEL] = 'Mid-run join: always on'
        languages[asset.m_Name] = language

    if not {'EN', 'zh-CN'} <= languages.keys():
        raise ValueError('原有英文或简体中文语言资源未找到。')
    chinese = languages['zh-CN']
    lobby = json.loads(LOBBY_CHINESE_SOURCE.read_text(encoding='utf-8'))
    if lobby.keys() - languages['EN']['other'].keys():
        raise ValueError('联机汉化含有此游戏版本不支持的词条。')
    for section in ('main', 'buildings', 'moodles', 'other'):
        wiki_chinese[section] = chinese[section] | wiki_chinese.get(section, {})
    wiki_chinese['other'].update(lobby)
    chinese['other'].update(lobby)
    languages['WikiChinese'] = wiki_chinese
    for name, language in languages.items():
        (destination / f'{name}.json').write_text(
            json.dumps(language, ensure_ascii=False, separators=(',', ':')) + '\n', encoding='utf-8',
        )
    original = decoded / WIKI_CHINESE_ORIGINAL
    original.parent.mkdir()
    shutil.copyfile(source, original)

    # The game's dynamic CJK font appends new glyphs into its current atlas.
    # ETC2 textures can show the baked glyphs but cannot be updated by TMP.
    atlases = []
    for obj in resources.objects:
        if obj.type.name == 'Texture2D' and obj.peek_name().startswith('unifont-17.0.04 Atlas'):
            atlases.append(obj.read())
    if len(atlases) != 6 or any(atlas.m_TextureFormat != TextureFormat.ETC2_RGBA8 or
                                (atlas.m_Width, atlas.m_Height) != (1024, 1024) or
                                not atlas.m_IsReadable for atlas in atlases):
        raise ValueError('客户端的中文备用字体与已验证的账号联机包不符。')
    for atlas in atlases:
        # Preserve the existing glyph rectangles and their alpha values.
        atlas.set_image(atlas.image, TextureFormat.Alpha8)
        atlas.save()
    unity_assets.write_bytes(resources.file.save(packer='lz4'))


def set_game_login(decoded: Path, game_api: str, runtime_game_api: bool, wiki_chinese: bool = False) -> None:
    native = decoded / ARM64_BINARY
    binary = bytearray(native.read_bytes())
    if hashlib.sha256(binary).hexdigest() != '98a279a3e2e2e39db5e14d29c6672f24da077770841deab0e6b9454ab4ed6e44':
        raise ValueError('请使用已验证的 6.6.0 单节点账号联机包作为输入。')
    # OpenMpMode 的未登录尾分支和旧的密码提交按钮都调用现成的 OpenURL 处理器。
    for offset in (0x1A5EB88, 0x1A536D8):
        struct.pack_into('<I', binary, offset, arm64_branch(offset, 0x1A53AE0))

    patch_multiplayer(binary)
    if wiki_chinese:
        # On Android dataPath points to the APK. Locale's JSON enumeration and
        # loading calls need the writable persistentDataPath/Lang directory.
        data_path, persistent_path = 0x3579D84, 0x3579DAC
        for offset in (0x18CFFBC, 0x18CF440, 0x18CF480):
            if struct.unpack_from('<I', binary, offset)[0] != arm64_branch(offset, data_path, link=True):
                raise ValueError('客户端的语言读取路径与已验证的账号联机包不符。')
            struct.pack_into('<I', binary, offset, arm64_branch(offset, persistent_path, link=True))
    native.write_bytes(binary)
    legacy = decoded / 'lib' / 'armeabi-v7a'
    if legacy.exists():
        for library in legacy.glob('*.so'):
            library.unlink()

    metadata = decoded / METADATA
    output = bytearray(metadata.read_bytes())
    if struct.unpack_from('<II', output) != (0xFAB11BAF, 31):
        raise ValueError('客户端字符串表不符合 6.6.0 格式。')
    table, size, base, total = struct.unpack_from('<IIII', output, 8)
    strings = output[base:base + total]
    destination = game_api.encode('ascii')
    replacements = {
        PREVIOUS_API: (destination, 2),
        PREVIOUS_API + b'/admins?t=': (destination + b'/admins?t=', 1),
        PREVIOUS_API + b'/reset': (LOGIN_URI.encode('ascii'), 1),
    }
    counts = dict.fromkeys(replacements, 0)
    for entry in range(table, table + size, 8):
        length, start = struct.unpack_from('<II', output, entry)
        literal = bytes(strings[start:start + length])
        if literal not in replacements:
            continue
        replacement, _ = replacements[literal]
        struct.pack_into('<II', output, entry, len(replacement), len(strings))
        strings.extend(replacement)
        counts[literal] += 1
    if any(counts[key] != count for key, (_, count) in replacements.items()):
        raise ValueError('客户端账号地址与已验证的账号联机包不符。')
    output.extend(b'\0' * (-len(output) % 4))
    struct.pack_into('<II', output, 16, len(output), len(strings))
    output.extend(strings)
    metadata.write_bytes(output)
    origin_setting = 'configure' if runtime_game_api else game_api
    (decoded / 'assets' / 'cu-game-api.txt').write_text(origin_setting + '\n', encoding='ascii')


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--certificate', type=Path, required=True, help='合作方提供的 xw_selfsigned.pem')
    parser.add_argument('--apktool', type=Path, required=True)
    parser.add_argument('--android-jar', type=Path, required=True)
    parser.add_argument('--build-tools', type=Path, required=True)
    parser.add_argument('--wiki-chinese-json', type=Path, metavar='FILE',
                        help='覆盖联机包默认内置的维基中文 v2.0 JSON 原文件')
    parser.add_argument('--preview-package', action='store_true',
                        help='使用独立包名，便于保留原版并安装浏览器预览')
    game_api_flags = parser.add_mutually_exclusive_group()
    game_api_flags.add_argument('--game-api', help='启用完整网页登录的游戏 HTTPS 账号地址，目前生成 ARM64 版本')
    game_api_flags.add_argument('--runtime-game-api', action='store_true', help='由玩家在游戏内填写 HTTPS 主服地址')
    args = parser.parse_args()
    if args.apk.resolve() == args.output.resolve():
        parser.error('请为输出 APK 选择新路径。')
    if args.output.exists():
        parser.error('输出文件已存在，请选择新路径。')
    game_api = args.game_api.rstrip('/') if args.game_api else ('https://game-api.invalid' if args.runtime_game_api else '')
    wiki_chinese = None
    if args.wiki_chinese_json and not game_api:
        parser.error('--wiki-chinese-json 需要同时指定 --game-api 或 --runtime-game-api。')
    language_source = (args.wiki_chinese_json or WIKI_CHINESE_SOURCE) if game_api else None
    if language_source is not None:
        try:
            wiki_chinese = load_wiki_chinese(language_source)
        except (OSError, ValueError) as error:
            parser.error(f'无法读取维基中文 JSON：{error}')
        try:
            import UnityPy
        except ImportError:
            parser.error('内置语言包需要 UnityPy 1.25.4，请运行 python -m pip install UnityPy==1.25.4。')
    if game_api:
        parsed = urlsplit(game_api)
        if (parsed.scheme != 'https' or not parsed.hostname or not game_api.isascii() or
                parsed.username is not None or parsed.path or parsed.query or parsed.fragment):
            parser.error('游戏地址必须是只有主机和可选端口的 HTTPS 地址。')
    d8 = (args.build_tools / 'lib' / 'd8.jar').resolve()
    for file in (args.apk, args.certificate, args.apktool, args.android_jar, d8):
        if not file.is_file():
            parser.error(f'所需文件不存在：{file}')
    try:
        der = ssl.PEM_cert_to_DER_cert(args.certificate.read_text(encoding='ascii').strip())
    except ValueError as error:
        parser.error(str(error))
    if hashlib.sha256(der).hexdigest() != PARTNER_FINGERPRINT:
        parser.error('证书指纹与合作方公布的值不符。')
    java = ['java', '-jar', str(args.apktool.resolve())]
    sources = Path(__file__).resolve().parent / 'android'

    with tempfile.TemporaryDirectory(prefix='cu-browser-') as folder:
        temp = Path(folder)
        decoded = temp / 'app'
        subprocess.run([*java, 'd', '--no-src', '-o', str(decoded), str(args.apk.resolve())], check=True)
        update_manifest(decoded / 'AndroidManifest.xml', APP_ID + '.webpreview' if args.preview_package else None,
                        bool(game_api))
        if game_api:
            set_game_login(decoded, game_api, args.runtime_game_api, wiki_chinese is not None)
        if language_source is not None:
            bundle_languages(decoded, language_source, wiki_chinese)
        xml = decoded / 'res' / 'xml'
        raw = decoded / 'res' / 'raw'
        xml.mkdir(exist_ok=True)
        raw.mkdir(exist_ok=True)
        security = NETWORK_CONFIG.replace('Permitted="true"', 'Permitted="false"') if game_api else NETWORK_CONFIG
        (xml / 'cu_partner_network.xml').write_text(security, encoding='utf-8')
        (raw / 'cu_partner_certificate.der').write_bytes(der)
        classes, dex = temp / 'classes', temp / 'dex'
        classes.mkdir()
        dex.mkdir()
        subprocess.run(['javac', '-Xlint:-options', '-encoding', 'UTF-8', '--release', '8',
                        '-cp', str(args.android_jar.resolve()), '-d', str(classes),
                        str(sources / 'BrowserLoginApplication.java'), str(sources / 'PartnerBrowserActivity.java')],
                       check=True)
        subprocess.run(['java', '-cp', str(d8), 'com.android.tools.r8.D8', '--release', '--min-api', '23',
                        '--lib', str(args.android_jar.resolve()), '--output', str(dex),
                        *map(str, sorted(classes.rglob('*.class')))], check=True)
        if (decoded / 'classes2.dex').exists():
            parser.error('输入 APK 已含 classes2.dex，请使用原单节点账号联机包。')
        shutil.copyfile(dex / 'classes.dex', decoded / 'classes2.dex')

        built = temp / 'browser-login.apk'
        subprocess.run([*java, 'b', '-o', str(built), str(decoded)], check=True)
        with ZipFile(args.apk) as source, ZipFile(built) as output:
            assert 'classes2.dex' in output.namelist(), '新安卓登录类未打包'
            unchanged = [entry for entry in source.infolist()
                         if not entry.is_dir() and entry.filename.startswith(('assets/', 'lib/'))]
            if game_api:
                unchanged = [entry for entry in unchanged if entry.filename not in (ARM64_BINARY, METADATA)
                             and not entry.filename.startswith('lib/armeabi-v7a/')]
            if language_source is not None:
                unchanged = [entry for entry in unchanged if entry.filename != UNITY_ASSETS]
            if not unchanged or any(output.getinfo(entry.filename).CRC != entry.CRC for entry in unchanged):
                raise ValueError('打包后原游戏资源校验失败。')
        shutil.copyfile(built, args.output)
    print(f'已生成待对齐和签名的 APK。{args.output.resolve()}')


if __name__ == '__main__':
    main()

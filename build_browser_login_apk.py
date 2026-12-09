"""在现有账号联机 APK 中加入 Universal API 网页登录入口。"""

import argparse
import hashlib
import json
import re
import shutil
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path
from urllib.parse import urlsplit
from zipfile import ZipFile


ANDROID = 'http://schemas.android.com/apk/res/android'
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
    root.set(prefix + 'installLocation', 'internalOnly')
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
    patch_legacy_player_names(binary)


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
    lobby_fields = 0x1B966B0  # tail of the replaced SendSessionStart log
    struct.pack_into('<9I', binary, lobby_fields,
                     0xF000F0EB,  # adrp x11, CuLobbySession_TypeInfo slot page
                     0xF944456B,  # ldr x11, [x11, #0x888]
                     0xF940016B,  # ldr x11, [x11]
                     0xB400006B,  # cbz x11, done
                     0x3700006B,  # tbnz w11, #0, unresolved (lazy metadata)
                     0xF9405D6B,  # ldr x11, [x11, #0xb8] (static fields)
                     0xD65F03C0,  # done: ret
                     0xAA1F03EB,  # unresolved: mov x11, xzr
                     0xD65F03C0)  # ret
    struct.pack_into('<6I', binary, consume_load,
                     arm64_branch(consume_load, wait_for_host),
                     0x3900917F,  # strb wzr, [x11, #0x24] (WantsRun)
                     0x3903191F,  # strb wzr, [x8, #0xc6] (_loadWorldPending)
                     arm64_branch(consume_load + 12, consume_load_return),
                     0x2A1F03F4,  # mov w20, wzr (still waiting)
                     arm64_branch(consume_load + 20, consume_load_return))
    struct.pack_into('<15I', binary, wait_for_host,
                     arm64_branch(wait_for_host, lobby_fields, link=True),
                     0xB400726B,  # cbz x11, consume_load + 8
                     0x3940916A,  # ldrb w10, [x11, #0x24] (WantsRun)
                     0x3400014A,  # cbz w10, allow (automatic layer sync)
                     0xF000F7C9,  # adrp x9, CuSession_TypeInfo slot page
                     0xF947E529,  # ldr x9, [x9, #0xfc8]
                     0xF9400129,  # ldr x9, [x9]
                     0xB40000E9,  # cbz x9, wait
                     0x370000C9,  # tbnz w9, #0, wait (lazy metadata)
                     0xF9405D29,  # ldr x9, [x9, #0xb8] (static fields)
                     0xB4000089,  # cbz x9, wait
                     0x39411129,  # ldrb w9, [x9, #0x44] (HostReady)
                     0x34000049,  # cbz w9, wait
                     arm64_branch(wait_for_host + 52, consume_load + 4),  # allow
                     arm64_branch(wait_for_host + 56, consume_load + 16))  # wait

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
    struct.pack_into('<13I', binary, retry_after_ping,
                     arm64_branch(retry_after_ping, 0x1AB32F8, link=True),  # CuClient.Send
                     arm64_branch(retry_after_ping + 4, lobby_fields, link=True),
                     0xB400012B,  # cbz x11, resume
                     0x39409168,  # ldrb w8, [x11, #0x24] (WantsRun)
                     0x340000E8,  # cbz w8, resume
                     0xF9400288,  # ldr x8, [x20] (CuClient class)
                     0xF9405D08,  # ldr x8, [x8, #0xb8]
                     0x39431908,  # ldrb w8, [x8, #0xc6] (_loadWorldPending)
                     0x35000068,  # cbnz w8, resume
                     0xAA1F03E0,  # mov x0, xzr
                     arm64_branch(retry_after_ping + 40, send_join_request, link=True),
                     0xF9400280,  # resume: ldr x0, [x20]
                     arm64_branch(retry_after_ping + 48, send_ping + 8))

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


def patch_legacy_player_names(binary: bytearray) -> None:
    # Replace the Welcome debug log. The guest state is committed before it.
    # Use its space for display and admission without modifying relay identity.
    struct.pack_into('<I', binary, 0x1AB3B44, arm64_branch(0x1AB3B44, 0x1AB40A4))
    display_name = 0x1AB3B60
    struct.pack_into('<13I', binary, display_name,
                     0xB4000140,  # cbz x0, done
                     0xB9401008,  # ldr w8, [x0, #0x10] (UTF-16 length)
                     0x34000108,  # cbz w8, done
                     0x91005009,  # add x9, x0, #0x14 (first UTF-16 unit)
                     0x7840252A,  # next: ldrh w10, [x9], #2
                     0x5100814A,  # sub w10, w10, #0x20
                     0x7101795F,  # cmp w10, #0x5e (printable ASCII)
                     0x54000088,  # b.hi fallback
                     0x71000508,  # subs w8, w8, #1
                     0x54FFFF61,  # b.ne next
                     0xD65F03C0,  # done: ret
                     0x10000040,  # fallback: adr x0, "Player"
                     arm64_branch(display_name + 48, 0x1789A80))  # il2cpp_string_new
    binary[display_name + 52:display_name + 59] = b'Player\0'

    wrap_name = 0x1AB3B9C
    struct.pack_into('<4I', binary, wrap_name,
                     arm64_branch(wrap_name, display_name, link=True),
                     0xAA0003F3,  # mov x19, x0 (display label)
                     0x397BF2A8,  # ldrb w8, [x21, #0xefc] (Wrap metadata flag)
                     arm64_branch(wrap_name + 12, 0x1A7D4C4))
    struct.pack_into('<I', binary, 0x1A7D4C0, arm64_branch(0x1A7D4C0, wrap_name))

    # RebuildMemberRows assigns the text before calling CuBadges.Wrap.
    prepare_member = 0x1AB3BAC
    struct.pack_into('<9I', binary, prepare_member,
                     0xA9BE03FE,  # stp x30, x0, [sp, #-32]!
                     0xA9010FE1,  # stp x1, x3, [sp, #16]
                     0xAA0203E0,  # mov x0, x2 (label value)
                     arm64_branch(prepare_member + 12, display_name, link=True),
                     0xAA0003E2,  # mov x2, x0
                     0xA9410FE1,  # ldp x1, x3, [sp, #16]
                     0xA8C203FE,  # ldp x30, x0, [sp], #32
                     0xAA1F03E4,  # mov x4, xzr
                     arm64_branch(prepare_member + 32, 0x1A62C20))  # CuMpMenu.PrepareRowText
    struct.pack_into('<I', binary, 0x1A688A4, arm64_branch(0x1A688A4, prepare_member, link=True))

    host_label = 0x1AB3BD0
    struct.pack_into('<6I', binary, host_label,
                     0xA9BF23E0,  # stp x0, x8, [sp, #-16]! (localized prefix and separator)
                     0xF9401260,  # ldr x0, [x19, #0x20] (lobby.hostName)
                     arm64_branch(host_label + 8, display_name, link=True),
                     0xAA0003E2,  # mov x2, x0
                     0xA8C123E0,  # ldp x0, x8, [sp], #16
                     arm64_branch(host_label + 20, 0x1A62FD8))
    struct.pack_into('<I', binary, 0x1A62FD4, arm64_branch(0x1A62FD4, host_label))

    body_label = 0x1AB3BE8
    struct.pack_into('<7I', binary, body_label,
                     0xAA1303E0,  # mov x0, x19
                     arm64_branch(body_label + 4, display_name, link=True),
                     0xAA0003F3,  # mov x19, x0
                     0x39655AA8,  # ldrb w8, [x21, #0x956] (ApplyNameAndColor metadata flag)
                     0x37000048,  # tbnz w8, #0, ready
                     arm64_branch(body_label + 20, 0x1C16988),  # initialize metadata
                     arm64_branch(body_label + 24, 0x1C169A8))  # ready
    struct.pack_into('<I', binary, 0x1C16984, arm64_branch(0x1C16984, body_label))
    remote_label = 0x1AB3C04
    struct.pack_into('<2I', binary, remote_label,
                     arm64_branch(remote_label, display_name, link=True),
                     arm64_branch(remote_label + 4, 0x1B78C28))  # CuRemoteBodies.NameFor epilogue
    struct.pack_into('<I', binary, 0x1B78BFC, arm64_branch(0x1B78BFC, remote_label))

    # A pure Chinese name is stripped entirely by CuProtocol.SanitiseName,
    # so it never reaches Welcome and cannot apply the nickname. Use a
    # stable ASCII admission name for that case to preserve the rejoin key.
    join_name = 0x1AB3C0C
    admission_id = 0x1AB3C68
    struct.pack_into('<11I', binary, join_name,
                     0xF81E0FFE,  # str x30, [sp, #-32]!
                     arm64_branch(join_name + 4, 0x1B69748, link=True),  # CuProtocol.SanitiseName
                     0xB50000E0,  # cbnz x0, done
                     arm64_branch(join_name + 12, 0x1A74B18, link=True),  # CuAccounts.UserId
                     0xB40000A0,  # cbz x0, done
                     0xB9401008,  # ldr w8, [x0, #0x10]
                     0x71003D1F,  # cmp w8, #15 (game account ID length)
                     0x54000041,  # b.ne done
                     arm64_branch(join_name + 32, admission_id, link=True),
                     0xF84207FE,  # done: ldr x30, [sp], #32
                     0xD65F03C0)  # ret
    struct.pack_into('<I', binary, 0x1AB7BD8, arm64_branch(0x1AB7BD8, join_name, link=True))

    safe_account_label = 0x1AB3C58
    struct.pack_into('<4I', binary, safe_account_label,
                     0xF81F0FFE,  # str x30, [sp, #-16]!
                     arm64_branch(safe_account_label + 4, 0x1A74D68, link=True),
                     0xF84107FE,  # ldr x30, [sp], #16
                     arm64_branch(safe_account_label + 12, display_name))
    for offset in (0x1B250F8, 0x1B91590):  # default room title and the host's player label
        struct.pack_into('<I', binary, offset, arm64_branch(offset, safe_account_label, link=True))

    # Render the low 60 bits of FNV-1a as "#"+15 hex digits. This fits the
    # game's 16-character admission limit without sending the raw account ID.
    struct.pack_into('<32I', binary, admission_id,
                     0xF81D0FFE,  # str x30, [sp, #-48]!
                     0x91005009,  # add x9, x0, #0x14 (first ID character)
                     0xD28464AC,  # mov x12, #0x2325 (FNV offset basis, low bits)
                     0xF2B0844C,  # movk x12, #0x8422, lsl #16
                     0xF2D39C8C,  # movk x12, #0x9ce4, lsl #32
                     0xF2F97E4C,  # movk x12, #0xcbf2, lsl #48
                     0xD280366B,  # mov x11, #0x1b3 (FNV prime, low bits)
                     0xF2C0200B,  # movk x11, #0x100, lsl #32
                     0x528001E8,  # mov w8, #15
                     0x7840252A,  # hash: ldrh w10, [x9], #2
                     0xCA0A018C,  # eor x12, x12, x10
                     0x9B0B7D8C,  # mul x12, x12, x11
                     0x71000508,  # subs w8, w8, #1
                     0x54FFFF81,  # b.ne hash
                     0x910083E9,  # add x9, sp, #32 (end of output)
                     0x3900013F,  # strb wzr, [x9]
                     0x528001E8,  # mov w8, #15
                     0x12000D8A,  # hex: and w10, w12, #0xf
                     0x1100C14B,  # add w11, w10, #0x30 (digit)
                     0x11015D4A,  # add w10, w10, #0x57 (letter)
                     0x7100E57F,  # cmp w11, #0x39
                     0x1A8A916A,  # csel w10, w11, w10, ls
                     0x381FFD2A,  # strb w10, [x9, #-1]!
                     0xD344FD8C,  # lsr x12, x12, #4
                     0x71000508,  # subs w8, w8, #1
                     0x54FFFF01,  # b.ne hex
                     0x52800468,  # mov w8, #0x23 ("#")
                     0x381FFD28,  # strb w8, [x9, #-1]!
                     0xAA0903E0,  # mov x0, x9
                     arm64_branch(admission_id + 116, 0x1789A80, link=True),
                     0xF84307FE,  # ldr x30, [sp], #48
                     0xD65F03C0)  # ret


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
    parser.add_argument('--certificate', type=Path, help='兼容旧构建命令。本站网页登录使用系统证书。')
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
    parser.add_argument('--udp-relay', metavar='HOST:PORT', help='为 --game-api 内置 UDP 中继，默认 103.39.66.4:36028')
    args = parser.parse_args()
    if args.apk.resolve() == args.output.resolve():
        parser.error('请为输出 APK 选择新路径。')
    if args.output.exists():
        parser.error('输出文件已存在，请选择新路径。')
    game_api = args.game_api.strip().rstrip('/') if args.game_api else ('https://game-api.invalid' if args.runtime_game_api else '')
    if args.udp_relay is not None and not args.game_api:
        parser.error('--udp-relay 需要同时指定 --game-api。')
    bundled_relay = ''
    if args.game_api:
        bundled_relay = (args.udp_relay or '103.39.66.4:36028').strip()
        try:
            relay = urlsplit('udp://' + bundled_relay)
            if (not relay.hostname or not relay.port or not bundled_relay.isascii()
                    or relay.username is not None or relay.path or relay.query or relay.fragment):
                raise ValueError
        except ValueError:
            parser.error('UDP 中继地址必须是主机和端口，例如 relay.example.com:36028。')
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
        try:
            parsed = urlsplit(game_api)
            if (parsed.scheme != 'https' or not parsed.hostname or not game_api.isascii() or parsed.port == 0 or
                    parsed.username is not None or parsed.path or parsed.query or parsed.fragment):
                raise ValueError
        except ValueError:
            parser.error('游戏地址必须是只有主机和可选端口的 HTTPS 地址。')
    d8 = (args.build_tools / 'lib' / 'd8.jar').resolve()
    for file in (args.apk, args.apktool, args.android_jar, d8):
        if not file.is_file():
            parser.error(f'所需文件不存在：{file}')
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
        if bundled_relay:
            (decoded / 'assets' / 'cu-game-relay.txt').write_text(bundled_relay + '\n', encoding='ascii')
        if language_source is not None:
            bundle_languages(decoded, language_source, wiki_chinese)
        xml = decoded / 'res' / 'xml'
        xml.mkdir(exist_ok=True)
        security = NETWORK_CONFIG.replace('Permitted="true"', 'Permitted="false"') if game_api else NETWORK_CONFIG
        (xml / 'cu_partner_network.xml').write_text(security, encoding='utf-8')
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

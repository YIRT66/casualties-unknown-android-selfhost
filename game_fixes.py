"""仅适用于已核对的 6.6.0 安卓 ARM64 主程序。下列地址均为 ELF 虚拟地址。"""
from hashlib import sha256

from keystone import Ks, KS_ARCH_ARM64, KS_MODE_LITTLE_ENDIAN
from multiplayer_fixes import fix_multiplayer


def fix_game(original: bytes) -> bytes:
    if sha256(original).hexdigest() != "0b30d3ae9f4dae4c38d759713a0e887239c410c074774e888bb2f9a91534ecbb":
        raise ValueError("主程序版本不匹配，拒绝写入地址补丁")
    binary = bytearray(original)
    assembler = Ks(KS_ARCH_ARM64, KS_MODE_LITTLE_ENDIAN)

    def emit(va, asm, end=None):
        code, _ = assembler.asm(asm, addr=va, as_bytes=True)
        if not code or va + len(code) > (end or va + 4):
            raise ValueError(f"代码空间不足 {va:x}")
        offset = va - 0x4000
        binary[offset:offset + len(code)] = code

    # 仅复用 ServerHandleCraft 尾部原成功日志的空间，保留验证、错误和退出路径。
    # MakeFor 的两个调用点分别是成品和返还的电池。返回注册对象，失败返回 null。
    emit(0x1ACDCDC, "b 0x1acd514")
    emit(0x1ACDD84, "tbnz w0, #0, 0x1acd514")
    emit(0x1ACDDD8, "mov x0, x21")
    emit(0x1ACD514, "mov x0, xzr; b 0x1acdddc", 0x1ACD51C)
    emit(0x1ACD354, "b 0x1acd4f8")
    emit(0x1ACD4F8, """
        bl 0x1acd880
        cbz x0, 0x1acd358
        mov x1, x0
        mov x0, x19
        mov x2, xzr
        bl 0x1b09ee0
        b 0x1acd358
    """, 0x1ACD514)

    # 完成原配方校验后，先生成全部成品。数量是 GetByte，最多 255 个引用。
    # 预留 256 个指针，保持 16 字节栈对齐，原帧中的数量移到 sp+0x828。
    emit(0x1ACD248, "b 0x1acd3b8")
    emit(0x1ACD3D8, "b 0x1acd440")
    emit(0x1ACD440, """
        b.lt 0x1accc40
        sub sp, sp, #0x800
        b 0x1acd3dc
    """, 0x1ACD450)
    emit(0x1ACD414, "b 0x1acd450")
    emit(0x1ACD450, """
        cbz x0, 0x1acd460
        str x0, [sp, x23, lsl #3]
        ldr w8, [sp, #0x828]
        b 0x1acd418
    """, 0x1ACD460)
    # 任一成品注册失败，撤销同批已注册对象，不动材料。
    emit(0x1ACD460, """
        cbz w23, 0x1acd4e0
        sub w23, w23, #1
        ldr x8, [sp, x23, lsl #3]
        ldr w0, [x8, #0x20]
        ldr x1, [x22, #0x20]
        mov x2, xzr
        bl 0x1b4509c
        b 0x1acd460
    """, 0x1ACD480)
    # 成品齐备后走原材料消耗逻辑，再按原顺序交给房客，避免占满物品栏。
    emit(0x1ACD424, """
        ldr w8, [x25, #0x18]
        cmp w8, #1
        b.lt 0x1acd490
        b 0x1acd254
    """, 0x1ACD440)
    emit(0x1ACD3B4, "b 0x1acd48c")
    emit(0x1ACD48C, """
        b.lt 0x1acd270
        mov w23, wzr
    give:
        ldr x1, [sp, x23, lsl #3]
        mov x0, x19
        mov x2, xzr
        bl 0x1b09ee0
        add w23, w23, #1
        ldr w8, [sp, #0x828]
        cmp w23, w8
        b.lt give
        b 0x1acd4e0
    """, 0x1ACD4E0)
    emit(0x1ACD4E0, "add sp, sp, #0x800; b 0x1accc40", 0x1ACD4F8)

    # 6.6.0 移植包另外有一处界面过滤，任意非 ASCII 字符都把整名换成 Player。
    # 房间标题、名单和局内姓名共用它。保留对 0x00–0x1f、0x7f–0x9f 的拒绝，
    # 其余 Unicode 字符原样返回，上游仍校验显示名和长度。
    emit(0x1AB7B7C, "b.hi 0x1acd4e8")
    emit(0x1ACD4E8, """
        sub w10, w10, #0x80
        tst w10, #0xffff0000
        b.ne 0x1ab7b8c
        b 0x1ab7b80
    """, 0x1ACD4F8)

    # 用生成时 Resources.Load 的原资源名注册洞穴蜱虫。ServerAutoRegister
    # 自带主机权限、重复注册和资源可解析性检查，沿用现有联机对象同步。
    emit(0x19845AC, "b 0x1acd520")
    emit(0x1ACD520, """
        bl 0x35b2b60
        adrp x8, 0x39bc000
        ldr x8, [x8, #0xa68]
        ldr x1, [x8]
        mov x2, xzr
        bl 0x1b4066c
        b 0x19845b0
    """, 0x1ACD540)

    # 在 Unity 主线程刷新账号显示缓存，不在后台线程调用 Unity API。
    emit(0x1A5A1D4, "b 0x1acd540")
    emit(0x1ACD540, """
        bl 0x1a59a0c
        mov x0, xzr
        bl 0x35b6548
        tst w0, #63
        b.ne 0x1acd55c
        mov x0, xzr
        bl 0x1a78e14
        b 0x1a5a1d8
    """, 0x1ACD5AC)

    # 名字校验原本只接受 ASCII。保留原有标点规则及长度限制，
    # 非 ASCII 字符按 Unity 的 Unicode 字母和数字分类校验。
    for branch, stub, accept, reject in (
        (0x1B6D828, 0x1ACD560, 0x1B6D838, 0x1B6D844),
        (0x1B7B8F0, 0x1ACD584, 0x1B7B900, 0x1B7B910),
    ):
        emit(branch, f"b.hi {stub:#x}")
        emit(stub, f"""
            cmp w1, #0x80
            b.lo {reject:#x}
            mov w0, w1
            str x1, [sp, #-16]!
            mov x1, xzr
            bl 0x2bc3a60
            ldr x1, [sp], #16
            cbz w0, {reject:#x}
            b {accept:#x}
        """, stub + 0x24)
    fix_multiplayer(binary, assembler, emit)
    return bytes(binary)

"""已固定版本的 ARM64 联机补丁。地址为原始 ELF 虚拟地址。"""
import struct
from combat_fixes import add_combat_fixes


TEXT_END = 0x37EB510
TEXT_OFFSET = 0x37E7510
PAGE = 0x4000
PLAYBACK_POINTER = 0x3E504A0


def extend_text(binary, code):
    # 给可执行段末尾添加代码。保留原有虚拟地址以及各段的 16 KiB 对齐。
    if len(code) > PAGE - TEXT_END % PAGE:
        raise ValueError("联机补丁超出可执行段尾页")
    programs, sections = struct.unpack_from("<QQ", binary, 32)
    ph_size, ph_count, sh_size, sh_count = struct.unpack_from("<4H", binary, 54)
    for position in range(programs, programs + ph_size * ph_count, ph_size):
        kind, flags, offset, addr, _, size, memory = struct.unpack_from("<II5Q", binary, position)
        if kind == 1 and flags == 5 and addr + size == TEXT_END:
            struct.pack_into("<QQ", binary, position + 32, size + len(code), size + len(code))
        if kind == 1 and flags == 6 and addr + memory == PLAYBACK_POINTER:
            struct.pack_into("<Q", binary, position + 40, memory + 8)
        if offset >= TEXT_OFFSET:
            struct.pack_into("<Q", binary, position + 8, offset + PAGE)
    for position in range(sections, sections + sh_size * sh_count, sh_size):
        kind, _, addr, offset, size = struct.unpack_from("<I4Q", binary, position + 4)
        if kind == 8 and addr + size == PLAYBACK_POINTER:
            struct.pack_into("<Q", binary, position + 32, size + 8)
        if offset >= TEXT_OFFSET:
            struct.pack_into("<Q", binary, position + 24, offset + PAGE)
    struct.pack_into("<Q", binary, 40, sections + PAGE)
    binary[TEXT_OFFSET:TEXT_OFFSET] = code.ljust(PAGE, b"\0")


def fix_multiplayer(binary, assembler, emit):
    # 房主在 Update 中处理远处商人。掉落仍用原死亡阈值和库存，清空后不再执行。
    trader = TEXT_END
    emit(0x19D3E60, f"bl {trader:#x}")
    code, _ = assembler.asm(f"""
        stp x19, x30, [sp, #-16]!
        mov x19, x0
        ldr x8, [x0, #0x20]
        cbz x8, tick
        ldr s0, [x8, #0x28]
        mov w8, #0x43480000
        fmov s1, w8
        fcmp s0, s1
        b.pl tick
        ldr x8, [x19, #0x50]
        cbz x8, done
        ldr w8, [x8, #0x18]
        cbz w8, done
        bl 0x19d2ecc
    done:
        ldp x19, x30, [sp], #16
        ret
    tick:
        mov x0, x19
        ldp x19, x30, [sp], #16
        b 0x19d16a0
    """, addr=trader, as_bytes=True)

    # 写入类型和电量，读包时一起应用。包尾缺少电量的客户端仍可读取旧字段。
    guest_send = TEXT_END + 0x60
    host_send = TEXT_END + 0x68
    spawn_send = TEXT_END + 0x70
    guest_receive = TEXT_END + 0x120
    host_receive = TEXT_END + 0x1a0
    note = TEXT_END + 0x2c0
    apply = TEXT_END + 0x2d0
    apply_condition = TEXT_END + 0x2e0
    for location, target in (
        (0x1A82D00, guest_send), (0x1A83064, host_send), (0x1A8397C, spawn_send),
        (0x1AB98D8, guest_receive), (0x1B9851C, host_receive),
        (0x1A831A4, note), (0x1A8331C, apply), (0x1A8372C, apply_condition),
    ):
        emit(location, f"{'bl' if target in (guest_send, host_send, spawn_send) else 'b'} {target:#x}")
    blocks = [(trader, code)]

    def add(address, source):
        machine, _ = assembler.asm(source, addr=address, as_bytes=True)
        if address < blocks[-1][0] + len(blocks[-1][1]):
            raise ValueError("联机补丁代码重叠")
        blocks.append((address, machine))

    add(guest_send, f"sub x2, x23, #0x20; b {spawn_send + 4:#x}")
    add(host_send, f"sub x2, x20, #0x20; b {spawn_send + 4:#x}")
    add(spawn_send, """
        mov x2, x20
        stp x19, x30, [sp, #-32]!
        stp x20, x21, [sp, #16]
        mov x19, x0
        mov x20, x2
        mov x21, x1
        mov x2, xzr
        bl 0x2a8764c
        cbz x21, exit
        ldr w8, [x21, #0x10]
        cbz w8, exit
        adrp x0, 0x39b6000
        add x0, x0, #0xd08
        bl 0x17acde0
        adrp x8, 0x39b6000
        ldr x8, [x8, #0xd08]
        mov x0, x20
        ldr x1, [x8]
        bl 0x1db74c4
        cbz x0, exit
        ldr x8, [x0, #0x38]
        cbz x8, exit
        ldr w1, [x8, #0x28]
        mov x0, x19
        mov x2, xzr
        bl 0x2a87e94
    exit:
        ldp x20, x21, [sp, #16]
        ldp x19, x30, [sp], #32
        ret
    """)
    add(guest_receive, """
        mov x0, x19
        mov x1, xzr
        bl 0x2a85b94
        mov w20, w0
        mov x0, x19
        mov x1, xzr
        bl 0x2a85d24
        str x0, [sp, #-16]!
        mov x0, x19
        add x1, sp, #8
        mov x2, xzr
        str wzr, [sp, #8]
        bl 0x2a86f28
        mov w8, #0xbf800000
        ldr w9, [sp, #8]
        cmp w0, #0
        csel w8, w8, w9, eq
        ldr x1, [sp], #16
        fmov s0, w8
        mov w0, w20
        mov x2, xzr
        bl 0x1a8331c
        b 0x1ab80a4
    """)
    add(host_receive, """
        sub sp, sp, #16
        mov x0, x20
        mov x1, xzr
        bl 0x2a85b94
        mov w21, w0
        mov x0, x20
        mov x1, xzr
        bl 0x2a85d24
        str x0, [sp]
        mov x0, x20
        add x1, sp, #8
        mov x2, xzr
        str wzr, [sp, #8]
        bl 0x2a86f28
        mov w8, #0xbf800000
        ldr s0, [sp, #8]
        cbnz w0, got_charge
        fmov s0, w8
    got_charge:
        str s0, [sp, #8]
        mov w0, w21
        ldr x1, [sp]
        mov x20, x1
        cbz x19, done
        ldrb w3, [x19, #0x10]
        mov x2, xzr
        bl 0x1a831a4
        cbz w0, done
        mov w0, #0xbf
        mov x1, xzr
        bl 0x1b86ac4
        mov x22, x0
        cbz x22, done
        mov w1, w21
        mov x2, xzr
        bl 0x2a87e94
        mov x0, x22
        adrp x8, #0x39b5000
        ldr x8, [x8, #0xed8]
        ldr x8, [x8]
        cmp x20, #0
        csel x1, x8, x20, eq
        mov x2, xzr
        bl 0x2a8764c
        ldr w1, [sp, #8]
        mov x0, x22
        mov x2, xzr
        bl 0x2a87e94
        mov x0, x19
        mov x1, x22
        mov w2, #2
        mov x3, xzr
        bl 0x1ba0c5c
    done:
        add sp, sp, #16
        b 0x1b970dc
    """)
    add(note, """
        str x30, [sp, #-0x30]!
        str s0, [sp]
        str w3, [sp, #4]
        b 0x1a831a8
    """)
    emit(0x1A83304, f"b {TEXT_END + 0x330:#x}")
    add(apply, """
        sub sp, sp, #0x40
        str s0, [sp, #0x18]
        b 0x1a83320
    """)
    add(apply_condition, """
        ldr s1, [sp, #0x18]
        fcmp s1, #0.0
        b.lt capacity
        fmov s2, #1.0
        fcmp s1, s2
        b.hi capacity
        ldr x8, [x21, #0x10]
        cbz x8, capacity
        str s1, [x8, #0x28]
    capacity:
        adrp x8, #0x39b5000
        b 0x1a83730
    """)
    add(TEXT_END + 0x330, """
        ldr s0, [sp]
        bl 0x1a8331c
        mov w0, #1
        b 0x1a83308
    """)

    # 包名相同的原游戏方法仍为回退入口。首次使用时解析新增库的导出函数。
    dispatcher = TEXT_END + 0x420
    for operation, (patch, fallback, args) in enumerate((
        (0x18EDEE4, 0x37E1D74, "ldr x1, [x19, #0x48]"),
        (0x18ED3A4, 0x1B3C0B8, "mov x2, x20"),
        (0x1B3C8B0, 0x18ED990, "nop"),
        (0x1A3ECA0, 0x1A827E8, "nop"),
    )):
        stub = TEXT_END + 0x350 + operation * 0x20
        emit(patch, f"bl {stub:#x}")
        if operation == 2:
            emit(0x1B3CC00, f"bl {stub:#x}")
        add(stub, f"""
            {args}
            mov w4, #{operation}
            adrp x5, {fallback & ~0xfff:#x}
            add x5, x5, #{fallback & 0xfff}
            b {dispatcher:#x}
        """)
    library = TEXT_END + 0x500
    symbol = TEXT_END + 0x514
    add(dispatcher, f"""
        adrp x3, #0
        adrp x17, {PLAYBACK_POINTER & ~0xfff:#x}
        ldr x16, [x17, #{PLAYBACK_POINTER & 0xfff}]
        cbnz x16, call
        sub sp, sp, #64
        stp x0, x1, [sp]
        stp x2, x4, [sp, #16]
        stp x5, x30, [sp, #32]
        adrp x0, {library & ~0xfff:#x}
        add x0, x0, #{library & 0xfff}
        mov w1, #2
        bl 0x37ea460
        cbz x0, restore
        adrp x1, {symbol & ~0xfff:#x}
        add x1, x1, #{symbol & 0xfff}
        bl 0x37ea480
    restore:
        mov x16, x0
        ldp x0, x1, [sp]
        ldp x2, x4, [sp, #16]
        ldp x5, x30, [sp, #32]
        add sp, sp, #64
        adrp x3, #0
        adrp x17, {PLAYBACK_POINTER & ~0xfff:#x}
        str x16, [x17, #{PLAYBACK_POINTER & 0xfff}]
        cbnz x16, call
        cmp w4, #0
        csel x1, xzr, x1, eq
        mov x2, xzr
        br x5
    call:
        br x16
    """)
    blocks.extend([(library, b"libcuplayback.so\0"), (symbol, b"cu_playback\0")])

    # 取出电池时 BatteryItem 会把电量清零。重力袋仅在装有电池时走耗尽销毁。
    depleted = TEXT_END + 0x540
    emit(0x189C520, f"b {depleted:#x}")
    add(depleted, """
        ldr x8, [x19, #0x20]
        cbz x8, original
        ldr w9, [x8, #0x10]
        cmp w9, #7
        b.ne original
        ldur x9, [x8, #0x14]
        mov x10, #0x67
        movk x10, #0x72, lsl #16
        movk x10, #0x61, lsl #32
        movk x10, #0x76, lsl #48
        cmp x9, x10
        b.ne original
        ldur w9, [x8, #0x1c]
        mov w10, #0x62
        movk w10, #0x61, lsl #16
        cmp w9, w10
        b.ne original
        ldrh w9, [x8, #0x20]
        cmp w9, #0x67
        b.ne original
        ldr x8, [x19, #0x50]
        cbz x8, original
        ldr x8, [x8, #0x28]
        cbz x8, empty
        ldr w9, [x8, #0x10]
        cbnz w9, original
    empty:
        mov w0, wzr
        b 0x189caa4
    original:
        mov x0, x19
        b 0x189c524
    """)
    # 只接受玩家自己持有的物品发来的新电量数据。
    check_battery_owner = TEXT_END + 0x5c0
    emit(0x1A832AC, f"b {check_battery_owner:#x}")
    add(check_battery_owner, """
        ldr x0, [sp, #8]
        cbz x0, 0x1a83318
        ldr s0, [sp]
        fcmp s0, #0.0
        b.lt accept
        fmov s1, #1.0
        fcmp s0, s1
        b.hi reject
        ldrb w8, [x0, #0x60]
        ldr w9, [sp, #4]
        cmp w8, w9
        b.ne reject
    accept:
        b 0x1a832b4
    reject:
        mov w0, wzr
        b 0x1a83308
    """)

    add_combat_fixes(add, emit, TEXT_END)

    # 原方法入口前写入限流的诊断记录。保留原方法的参数、返回地址和首条指令。
    diagnostics = TEXT_END + 0xA80
    for index, (address, first) in enumerate((
        (0x1C48730, "stp x30, x21, [sp, #-0x20]!"),  # 长老启用
        (0x1C48D8C, "sub sp, sp, #0x90"),             # 长老出现在画面
        (0x189CFC0, "str d8, [sp, #-0x40]!"),         # 物品渲染
        (0x1ABB990, "sub sp, sp, #0x60"),             # 请求中继连接
        (0x1AC1C34, "sub sp, sp, #0x40"),             # 中继连接成功
        (0x1ABC1A4, "str x30, [sp, #-0x20]!"),        # 请求加入地图
    )):
        stub = TEXT_END + 0x990 + index * 0x20
        original, _ = assembler.asm(first, addr=address, as_bytes=True)
        if binary[address - 0x4000:address - 0x3ffc] != original:
            raise ValueError(f"诊断入口的原始指令不匹配 {address:x}")
        emit(address, f"b {stub:#x}")
        add(stub, f"""
            mov w9, #{index + 4}
            adr x10, original
            b {diagnostics:#x}
        original:
            {first}
            b {address + 4:#x}
        """)
    add(diagnostics, f"""
        adrp x17, {PLAYBACK_POINTER & ~0xfff:#x}
        ldr x16, [x17, #{PLAYBACK_POINTER & 0xfff}]
        cbz x16, resume
        stp x0, x1, [sp, #-0x60]!
        stp x2, x3, [sp, #0x10]
        stp x4, x5, [sp, #0x20]
        stp x6, x7, [sp, #0x30]
        stp x8, x10, [sp, #0x40]
        str x30, [sp, #0x50]
        adrp x3, #0
        mov w4, w9
        blr x16
        ldr x30, [sp, #0x50]
        ldp x8, x10, [sp, #0x40]
        ldp x6, x7, [sp, #0x30]
        ldp x4, x5, [sp, #0x20]
        ldp x2, x3, [sp, #0x10]
        ldp x0, x1, [sp], #0x60
    resume:
        br x10
    """)

    # 物品和长老在地图载入或销毁期间可能暂时缺少渲染组件。
    # 这两处只处理本帧的绘制和可见性，组件未就绪时从原 epilogue 返回。
    emit(0x189D1F8, "b 0x189d1e4")  # Item.OnWillRenderObject
    emit(0x1C48F88, "b 0x1c48e14")  # ElderThornbackBehaviour.OnScreen
    elder_render_return = TEXT_END + 0xAD0
    emit(0x1C4967C, f"b {elder_render_return:#x}")
    add(elder_render_return, """
        ldp x20, x19, [sp, #0x10]
        ldr x30, [sp], #0x20
        ret
    """)
    tail = bytearray()
    for address, machine in blocks:
        tail.extend(bytes(address - TEXT_END - len(tail)))
        tail.extend(machine)
    extend_text(binary, tail)

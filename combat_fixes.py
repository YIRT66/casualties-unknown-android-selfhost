"""让联网建筑和生物的伤害、冲力和地形校正由房主处理。"""


def add_combat_fixes(add, emit, text_end):
    # 枪械伤害使用已有的物体伤害消息，房主和单机沿用原始扣血及效果。
    animal_hit = text_end + 0x620
    building_hit = text_end + 0x680
    emit(0x19FBC08, f"b {animal_hit:#x}")
    add(animal_hit, """
        sub sp, sp, #32
        str x9, [sp]
        str s0, [sp, #8]
        ldr s0, [x19, #0x30]
        fmul s0, s8, s0
        mov x0, x9
        fmov s1, wzr
        fmov s2, wzr
        fmov s3, wzr
        fmov s4, wzr
        mov x1, xzr
        bl 0x1b47350
        ldr x9, [sp]
        ldr s0, [sp, #8]
        add sp, sp, #32
        tbnz w0, #0, forwarded
        str s0, [x9, #0x28]
        mov x0, x26
        mov x1, xzr
        b 0x19fbc0c
    forwarded:
        b 0x19fbc54
    """)
    emit(0x19FBE24, f"b {building_hit:#x}")
    add(building_hit, """
        stp x8, x30, [sp, #-32]!
        str s0, [sp, #16]
        mov x0, x8
        fmov s0, s1
        fmov s1, wzr
        fmov s2, wzr
        fmov s3, wzr
        fmov s4, wzr
        mov x1, xzr
        bl 0x1b47350
        ldr s0, [sp, #16]
        ldp x8, x30, [sp], #32
        tbnz w0, #0, forwarded
        str s0, [x8, #0x28]
    forwarded:
        b 0x19fbe28
    """)

    # 近战原本已发冲力，但房客还会立即推自己的副本。
    # 枪击另行发原冲力，已有消息允许只带冲力而不扣血。
    melee_force = text_end + 0x6d0
    shot_force = text_end + 0x730
    emit(0x187F0A4, f"bl {melee_force:#x}")
    add(melee_force, """
        ldr x3, [sp, #0x108]
        stp x0, x30, [sp, #-64]!
        stp d0, d1, [sp, #16]
        stp d2, d3, [sp, #32]
        mov x0, x3
        mov x1, xzr
        bl 0x1b477c8
        mov w8, w0
        ldp d2, d3, [sp, #32]
        ldp d0, d1, [sp, #16]
        ldp x0, x30, [sp], #64
        tbnz w8, #0, handed_off
        mov w1, #1
        mov x2, xzr
        b 0x36045d8
    handed_off:
        ret
    """)
    emit(0x19FBA18, f"bl {shot_force:#x}")
    add(shot_force, """
        stp x0, x30, [sp, #-64]!
        stp d0, d1, [sp, #16]
        stp d2, d3, [sp, #32]
        fmov s4, s3
        fmov s3, s2
        fmov s2, s1
        fmov s1, s0
        fmov s0, wzr
        mov x1, xzr
        bl 0x1b47350
        mov w8, w0
        ldp d2, d3, [sp, #32]
        ldp d0, d1, [sp, #16]
        ldp x0, x30, [sp], #64
        tbnz w8, #0, handed_off
        mov w1, #1
        mov x2, xzr
        b 0x36045d8
    handed_off:
        ret
    """)
    accept_impulse = text_end + 0x790
    emit(0x1B473F4, f"b {accept_impulse:#x}")
    add(accept_impulse, """
        b.gt accept
        b.ne deny
        fmul s0, s11, s11
        fmadd s0, s10, s10, s0
        fcmp s0, #0.0
        b.le deny
        b.vs deny
    accept:
        b 0x1b473f8
    deny:
        b 0x1b47474
    """)

    # 房客用房主传来的坐标和刚体状态，避免本地地形再次挪动副本。
    ensure_seated = text_end + 0x7c0
    emit(0x19821AC, f"b {ensure_seated:#x}")
    add(ensure_seated, """
        stp x0, x30, [sp, #-16]!
        mov x1, xzr
        bl 0x1b477c8
        mov w8, w0
        ldp x0, x30, [sp], #16
        tbnz w8, #0, skip
        sub sp, sp, #0x90
        b 0x19821b0
    skip:
        mov w8, #1
        strb w8, [x0, #0x8d]
        ret
    """)
    building_support = text_end + 0x7f0
    emit(0x19810F0, f"b {building_support:#x}")
    add(building_support, """
        mov x0, x19
        mov x1, xzr
        bl 0x1b477c8
        adrp x23, #0x39b5000
        tbnz w0, #0, proxy
        b 0x19810f4
    proxy:
        ldr x23, [x23, #0x418]
        b 0x1981274
    """)
    elder_ceiling = text_end + 0x820
    emit(0x1C4905C, f"b {elder_ceiling:#x}")
    add(elder_ceiling, """
        mov x0, x19
        mov x1, xzr
        bl 0x1b477c8
        tbnz w0, #0, proxy
        mov x0, x19
        b 0x1c49060
    proxy:
        b 0x1c4917c
    """)

    # 持有和容器内的物品不参与远距离冻结、唤醒和地面坐标校正。
    skip_carried = text_end + 0x850
    emit(0x1B4571C, f"b {skip_carried:#x}")
    add(skip_carried, """
        ldrb w8, [x21, #0x60]
        cbnz w8, next
        ldr w8, [x21, #0x6c]
        cbnz w8, next
        ldrb w8, [x21, #0x38]
        b 0x1b45720
    next:
        b 0x1b456e0
    """)
    pickup_position = text_end + 0x880
    emit(0x1B08778, f"b {pickup_position:#x}")
    add(pickup_position, """
        strb w0, [x19, #0x60]
        strb wzr, [x19, #0x80]
        b 0x1b0877c
    """)

    # 长老的关节由 AI 转向。多人打在不同位置时，房主给长老施加平移冲力。
    elder_impulse = text_end + 0x8a0
    emit(0x1B47C84, f"bl {elder_impulse:#x}")
    name_checks = []
    for index in range(0, len("thornbackelder"), 4):
        chunk = "thornbackelder"[index:index + 4]
        long = len(chunk) == 4
        reg = "x" if long else "w"
        name_checks.extend([
            f"ldur {reg}9, [x8, #{0x14 + index * 2}]",
            f"mov {reg}10, #{ord(chunk[0])}",
            *(f"movk {reg}10, #{ord(char)}, lsl #{shift * 16}" for shift, char in enumerate(chunk[1:], 1)),
            f"cmp {reg}9, {reg}10",
            "b.ne original",
        ])
    compare_name = "\n".join(name_checks)
    add(elder_impulse, f"""
        ldr x8, [sp, #0x28]
        cbz x8, original
        ldr x8, [x8, #0x28]
        cbz x8, original
        ldr w9, [x8, #0x10]
        cmp w9, #14
        b.ne original
        {compare_name}
        b 0x360452c
    original:
        b 0x36045d8
    """)

    # 移动中的箱子可沿用原有的小幅偏差修正，较远的差异仍接受房主坐标。
    steer_building = text_end + 0x940
    emit(0x1B4AE34, f"b {steer_building:#x}")
    add(steer_building, """
        tbnz w0, #0, steer
        adrp x0, #0x39b6000
        ldr x0, [x0, #0x848]
        bl 0x17acde0
        ldr x0, [sp, #0x78]
        adrp x8, #0x39b6000
        ldr x8, [x8, #0x848]
        ldr x1, [x8]
        cbz x1, snap
        bl 0x1db74c4
        cbz x0, snap
        ldrb w8, [x0, #0x83]
        cbnz w8, snap
    steer:
        b 0x1b4ae38
    snap:
        b 0x1b4af0c
    """)

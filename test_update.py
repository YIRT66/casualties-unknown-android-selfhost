"""在 Unicorn 中执行实际 ARM64 分支，在 Unity 对象、网络和物品接口处替换为测试桩。"""
import struct
import sys
import unicodedata
from zipfile import ZipFile

from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM, UC_HOOK_CODE
from unicorn.arm64_const import (UC_ARM64_REG_SP as SP, UC_ARM64_REG_X0 as X0, UC_ARM64_REG_X1 as X1,
                                 UC_ARM64_REG_S0 as S0, UC_ARM64_REG_S1 as S1, UC_ARM64_REG_S8 as S8,
                                 UC_ARM64_REG_S10 as S10, UC_ARM64_REG_S11 as S11, UC_ARM64_REG_S12 as S12,
                                 UC_ARM64_REG_X8 as X8, UC_ARM64_REG_X9 as X9, UC_ARM64_REG_X21 as X21,
                                 UC_ARM64_REG_X26 as X26,
                                 UC_ARM64_REG_X19 as X19, UC_ARM64_REG_X22 as X22, UC_ARM64_REG_X23 as X23,
                                 UC_ARM64_REG_X25 as X25,
                                 UC_ARM64_REG_X29 as X29, UC_ARM64_REG_LR as LR, UC_ARM64_REG_PC as PC)
from game_fixes import fix_game
from multiplayer_fixes import TEXT_END, PLAYBACK_POINTER


def execute(code, count, fail=None, tick=False):
    cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
    for start, size in [(0x10000, 0x20000), (0x9a0000, 0x1000), (0x39b5000, 0x10000),
                        (0x1984000, 0x1000), (0x1acc000, 0x2000)]:
        cpu.mem_map(start, size)
        if start in (0x1984000, 0x1acc000):
            cpu.mem_write(start, code[start-0x4000:start-0x4000+size])

    def pointer(where, target):
        cpu.mem_write(where, struct.pack("<Q", target))

    cpu.reg_write(SP, 0x2f000)
    cpu.reg_write(X19, 0x18000)
    cpu.reg_write(X22, 0x19000)
    cpu.reg_write(X25, 0x1a000)
    cpu.reg_write(X29, 0x11000)
    for addr in [0x39bcA68, 0x39bb210, 0x39c41e0, 0x39c4230, 0x39b6468, 0x39b57f8]:
        pointer(addr, 0x11000)
    pointer(0x11000, 0x12000)
    pointer(0x120e0, 1)
    pointer(0x2f028, count)
    pointer(0x1a018, 2)
    pointer(0x19020, 0x14000)
    events = []
    created = 0

    def hook(vm, pc, size, _):
        nonlocal created
        x0, x1 = vm.reg_read(X0), vm.reg_read(X1)
        result = 0
        if pc == 0x1acd880:
            created += 1
            events.append(("make", created))
            if fail != created:
                result = 0x20000 + created * 0x40
                pointer(result + 0x20, 1000 + created)
        elif pc == 0x26649b8:
            result = 0x15000 + x1 * 0x100
            pointer(result + 0x20, 10 + x1)
        elif pc == 0x1b4509c:
            events.append(("remove", x0))
        elif pc == 0x1b09ee0:
            assert x0 == 0x18000
            events.append(("give", (x1 - 0x20000) // 0x40))
        elif pc == 0x35b2b60:
            result = 0x13000
        elif pc == 0x1b4066c:
            events.append(("register", x0, x1))
        vm.reg_write(X0, result)
        vm.reg_write(PC, vm.reg_read(LR))

    mapped = set()
    for target in (0x1acd880, 0x26649b8, 0x1db74c4, 0x35af050, 0x2ac2530, 0x1b4509c, 0x1b09ee0,
                   0x35b2b60, 0x1b4066c):
        page = target & ~4095
        if page not in mapped and page != 0x1acd000:
            cpu.mem_map(page, 4096)
            mapped.add(page)
        cpu.hook_add(UC_HOOK_CODE, hook, begin=target, end=target)
    start, stop = (0x19845ac, 0x19845b0) if tick else (0x1acd248, 0x1accc40)
    cpu.emu_start(start, stop, count=30000)
    assert cpu.reg_read(PC) == stop and cpu.reg_read(SP) == 0x2f000
    return events


def check_name_character(code, start, accept, reject, character, expected):
    cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
    target = 0x2bc3a60
    for page in {start & ~4095, 0x1acd000, target & ~4095}:
        cpu.mem_map(page, 4096)
        cpu.mem_write(page, code[page-0x4000:page-0x3000])
    cpu.mem_map(0x10000, 4096)
    cpu.reg_write(SP, 0x10800)
    cpu.reg_write(X0, ord(character))
    cpu.reg_write(X22, 1)
    cpu.reg_write(X23, 0x1000000004000563 if start == 0x1b6d7f4 else 0x8000000020002B19)

    def category(vm, pc, size, _):
        value = chr(vm.reg_read(X0))
        vm.reg_write(X0, int(unicodedata.category(value) in ("Lu", "Ll", "Lt", "Lm", "Lo", "Nd")))
        vm.reg_write(PC, vm.reg_read(LR))

    def stop(vm, pc, size, _):
        vm.emu_stop()

    cpu.hook_add(UC_HOOK_CODE, category, begin=target, end=target)
    for stop_address in (accept, reject):
        cpu.hook_add(UC_HOOK_CODE, stop, begin=stop_address, end=stop_address)
    cpu.emu_start(start, 0, count=50)
    assert cpu.reg_read(PC) == (accept if expected else reject), repr(character)
    assert cpu.reg_read(X1) == ord(character) and cpu.reg_read(SP) == 0x10800


def check_display_name(code, name, expected):
    cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
    for page in (0x1ab7000, 0x1acd000, 0x178d000):
        cpu.mem_map(page, 4096)
        cpu.mem_write(page, code[page-0x4000:page-0x3000])
    cpu.mem_map(0x10000, 4096)
    text_object = 0x10000
    frame = 0x10800
    end = 0x10e00
    text = name.encode("utf-16le")
    cpu.mem_write(text_object + 0x10, struct.pack("<I", len(text) // 2) + text)
    cpu.reg_write(SP, frame)
    cpu.reg_write(LR, end)
    cpu.reg_write(X0, text_object)

    def fallback(vm, pc, size, _):
        assert vm.mem_read(vm.reg_read(X0), 7) == b"Player\x00"
        vm.reg_write(X0, 0)
        vm.reg_write(PC, vm.reg_read(LR))

    cpu.hook_add(UC_HOOK_CODE, fallback, begin=0x178da80, end=0x178da80)
    cpu.emu_start(0x1ab7b60, end, count=500)
    assert cpu.reg_read(PC) == end and cpu.reg_read(SP) == frame
    assert cpu.reg_read(X0) == (text_object if expected else 0), repr(name)


def check_multiplayer(code):
    def fixture(*addresses):
        cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        for page in {address & ~4095 for address in addresses}:
            cpu.mem_map(page, 4096)
            cpu.mem_write(page, code[page - 0x4000:page - 0x3000])
        cpu.mem_map(0x10000, 0x4000)
        cpu.reg_write(SP, 0x13100)
        cpu.reg_write(LR, 0x13400)
        return cpu

    def put(cpu, address, fmt, value):
        cpu.mem_write(address, struct.pack("<" + fmt, value))

    for health, stock, expected in ((700, 1, "tick"), (200, 1, "tick"), (199, 1, "drop"), (0, 0, "done")):
        cpu = fixture(TEXT_END, 0x19d2ecc, 0x19d16a0)
        cpu.reg_write(X0, 0x10000)
        put(cpu, 0x10020, "Q", 0x10100)
        put(cpu, 0x10128, "f", health)
        put(cpu, 0x10050, "Q", 0x10200)
        put(cpu, 0x10218, "I", stock)
        calls = []

        def trader(vm, pc, size, _):
            calls.append("drop" if pc == 0x19d2ecc else "tick")
            assert vm.reg_read(X0) == 0x10000
            vm.reg_write(PC, vm.reg_read(LR))

        for target in (0x19d2ecc, 0x19d16a0):
            cpu.hook_add(UC_HOOK_CODE, trader, begin=target, end=target)
        cpu.emu_start(TEXT_END, 0x13400, count=100)
        assert calls == ([] if expected == "done" else [expected])
        assert cpu.reg_read(SP) == 0x13100

    for name, battery_type, safe in (("gravbag", "", True), ("gravbag", "mediumbattery", False), ("lamp", "", False)):
        cpu = fixture(TEXT_END, 0x189c520, 0x189caa4)
        cpu.reg_write(X19, 0x10000)
        put(cpu, 0x10020, "Q", 0x10100)
        put(cpu, 0x10050, "Q", 0x10200)
        put(cpu, 0x10228, "Q", 0x10300)
        for text, address in ((name, 0x10100), (battery_type, 0x10300)):
            put(cpu, address + 0x10, "I", len(text))
            cpu.mem_write(address + 0x14, text.encode("utf-16le"))
        finish = 0x189caa4 if safe else 0x189c524
        cpu.emu_start(0x189c520, finish, count=100)
        assert cpu.reg_read(PC) == finish

    for charge, expected in ((0.75, 0.75), (0.0, 0.0), (-1.0, 0.25), (1.1, 0.25), (float("nan"), 0.25)):
        cpu = fixture(TEXT_END, 0x1a8372c)
        cpu.reg_write(X21, 0x10228)
        cpu.reg_write(S0, struct.unpack("<I", struct.pack("<f", charge))[0])
        put(cpu, 0x13118, "f", charge)
        put(cpu, 0x10238, "Q", 0x10100)
        put(cpu, 0x10128, "f", 0.25)
        cpu.emu_start(0x1a8372c, 0x1a83730, count=100)
        assert cpu.reg_read(PC) == 0x1a83730
        assert struct.unpack("<f", cpu.mem_read(0x10128, 4))[0] == expected

    programs = struct.unpack_from("<Q", code, 32)[0]
    size, count = struct.unpack_from("<2H", code, 54)
    segments = [struct.unpack_from("<II6Q", code, row) for row in range(programs, programs + size * count, size)]
    assert any(kind == 1 and flags == 5 and va <= TEXT_END < va + file_size
               for kind, flags, _, va, _, file_size, _, _ in segments)
    assert any(kind == 1 and flags == 6 and va + memory == PLAYBACK_POINTER + 8
               for kind, flags, _, va, _, _, memory, _ in segments)

    def float_bits(value):
        return struct.unpack("<I", struct.pack("<f", value))[0]

    for animal in (False, True):
        for remote in (False, True):
            start = 0x19fbc08 if animal else 0x19fbe24
            stop = (0x19fbc54 if remote else 0x19fbc0c) if animal else 0x19fbe28
            cpu = fixture(start, TEXT_END, 0x1b47350)
            cpu.reg_write(X19, 0x10000)
            cpu.reg_write(X9 if animal else X8, 0x10100)
            cpu.reg_write(X26, 0x10200)
            cpu.reg_write(S0, float_bits(50))
            cpu.reg_write(S1, float_bits(60))
            cpu.reg_write(S8, float_bits(0.5))
            put(cpu, 0x10030, "f", 120)
            put(cpu, 0x10128, "f", 110)
            reported = []

            def damage(vm, pc, size, _):
                assert vm.reg_read(X0) == 0x10100
                reported.append(vm.reg_read(S0))
                vm.reg_write(X0, int(remote))
                vm.reg_write(PC, vm.reg_read(LR))

            cpu.hook_add(UC_HOOK_CODE, damage, begin=0x1b47350, end=0x1b47350)
            cpu.emu_start(start, stop, count=100)
            assert reported == [float_bits(60)]
            assert struct.unpack("<f", cpu.mem_read(0x10128, 4))[0] == (110 if remote else 50)
            assert cpu.reg_read(PC) == stop and cpu.reg_read(SP) == 0x13100

    for damage, impulse, accepted in ((5, 0, True), (0, 1, True), (0, 0, False), (-1, 1, False)):
        start = 0x1b473ec
        stop = 0x1b473f8 if accepted else 0x1b47474
        cpu = fixture(start, stop, TEXT_END)
        cpu.reg_write(S12, float_bits(damage))
        cpu.reg_write(S10, float_bits(impulse))
        cpu.reg_write(S11, 0)
        cpu.emu_start(start, stop, count=40)
        assert cpu.reg_read(PC) == stop

    for name, expected in (("thornbackelder", 0x360452c), ("supplycrate", 0x36045d8)):
        cpu = fixture(0x1b47c84, TEXT_END, 0x360452c, 0x36045d8)
        cpu.reg_write(X0, 0x11000)
        cpu.reg_write(X1, 1)
        put(cpu, 0x13128, "Q", 0x10100)
        put(cpu, 0x10128, "Q", 0x10200)
        put(cpu, 0x10210, "I", len(name))
        cpu.mem_write(0x10214, name.encode("utf-16le"))
        cpu.emu_start(0x1b47c84, expected, count=85)
        assert cpu.reg_read(PC) == expected
        assert cpu.reg_read(X0) == 0x11000 and cpu.reg_read(X1) == 1

    for holder, container in ((0, 0), (2, 0), (0, 15)):
        start = 0x1b4571c
        stop = 0x1b456e0 if holder or container else 0x1b45720
        cpu = fixture(start, stop, TEXT_END)
        cpu.reg_write(X21, 0x10100)
        put(cpu, 0x10160, "B", holder)
        put(cpu, 0x1016c, "I", container)
        cpu.emu_start(start, stop, count=40)
        assert cpu.reg_read(PC) == stop

    for remote in (False, True):
        start = 0x19821ac
        stop = 0x13400 if remote else 0x19821b0
        cpu = fixture(start, TEXT_END, 0x1b477c8)
        cpu.reg_write(X0, 0x10000)

        def owner(vm, pc, size, _):
            assert vm.reg_read(X0) == 0x10000
            vm.reg_write(X0, int(remote))
            vm.reg_write(PC, vm.reg_read(LR))

        cpu.hook_add(UC_HOOK_CODE, owner, begin=0x1b477c8, end=0x1b477c8)
        cpu.emu_start(start, stop, count=40)
        assert cpu.reg_read(PC) == stop
        assert cpu.mem_read(0x1008d, 1) == bytes([int(remote)])

    for build, static, expected in ((0x10400, 0, 0x1b4ae38), (0x10400, 1, 0x1b4af0c), (0, 0, 0x1b4af0c)):
        cpu = fixture(0x1b4ae34, TEXT_END, 0x17acde0, 0x1db74c4)
        cpu.mem_map(0x39b6000, 4096)
        put(cpu, 0x39b6848, "Q", 0x10100)
        put(cpu, 0x10100, "Q", 0x10200)
        put(cpu, 0x13178, "Q", 0x10300)
        if build:
            put(cpu, build + 0x83, "B", static)
        cpu.reg_write(X0, 0)

        def component(vm, pc, size, _):
            if pc == 0x17acde0:
                assert vm.reg_read(X0) == 0x10100
            else:
                assert vm.reg_read(X0) == 0x10300 and vm.reg_read(X1) == 0x10200
                vm.reg_write(X0, build)
            vm.reg_write(PC, vm.reg_read(LR))

        for target in (0x17acde0, 0x1db74c4):
            cpu.hook_add(UC_HOOK_CODE, component, begin=target, end=target)
        cpu.emu_start(0x1b4ae34, expected, count=40)
        assert cpu.reg_read(PC) == expected

    for path, saved_lr, frame, result in (
        (0x189d1f8, 0x10, 0x40, None),
        (0x1c48f88, 0x70, 0x90, 0),
        (0x1c4967c, 0, 0x20, None),
    ):
        cpu = fixture(path, TEXT_END)
        put(cpu, 0x13100 + saved_lr, "Q", 0x13400)
        cpu.reg_write(X0, 7)
        cpu.emu_start(path, 0x13400, count=30)
        assert cpu.reg_read(PC) == 0x13400
        assert cpu.reg_read(SP) == 0x13100 + frame
        if result is not None:
            assert cpu.reg_read(X0) == result


if __name__ == "__main__":
    with ZipFile(sys.argv[1]) as apk:
        code = fix_game(apk.read("lib/arm64-v8a/libil2cpp.so"))
    assert execute(code, 0) == []
    assert execute(code, 1, 1) == [("make", 1)]
    assert execute(code, 3, 3) == [("make", 1), ("make", 2), ("make", 3),
                                   ("remove", 1002), ("remove", 1001)]
    for n in (1, 3, 255):
        assert execute(code, n) == ([("make", i+1) for i in range(n)] +
                                    [("remove", 10), ("remove", 11)] +
                                    [("give", i+1) for i in range(n)])
    assert execute(code, 0, tick=True) == [("register", 0x13000, 0x12000)]
    print("7 项 ARM64 分支测试通过")
    for start, accept, reject in ((0x1b6d7f4, 0x1b6d838, 0x1b6d844),
                                  (0x1b7b8bc, 0x1b7b900, 0x1b7b910)):
        for c, valid in [("棍", True), ("母", True), ("A", True), ("9", True), ("_", True),
                         ("<", False), (">", False), ("\n", False), ("\u200f", False)]:
            check_name_character(code, start, accept, reject, c, valid)
    print("18 项 Unicode 名称校验测试通过")
    for name, valid in [("棍母", True), ("棍母的房间", True), ("Alice", True), ("小明 A", True),
                        ("𠀀𠮷", True), ("", True), ("x\t", False), ("x\x7f", False), ("x\x85", False)]:
        check_display_name(code, name, valid)
    print("9 项房间标题和玩家名单显示测试通过")
    check_multiplayer(code)
    print("商人掉落、重力袋电量、房客枪击和长老冲力分支通过")
    print("联网物件的元数据指针和渲染空引用回退通过")

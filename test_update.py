"""在 Unicorn 中执行实际 ARM64 分支，在 Unity 对象、网络和物品接口处替换为测试桩。"""
import struct
import sys
from zipfile import ZipFile

from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM, UC_HOOK_CODE
from unicorn.arm64_const import (UC_ARM64_REG_SP as SP, UC_ARM64_REG_X0 as X0, UC_ARM64_REG_X1 as X1,
                                 UC_ARM64_REG_X19 as X19, UC_ARM64_REG_X22 as X22, UC_ARM64_REG_X25 as X25,
                                 UC_ARM64_REG_X29 as X29, UC_ARM64_REG_LR as LR, UC_ARM64_REG_PC as PC)
from game_fixes import fix_game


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

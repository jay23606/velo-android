"""Bounded interpreter for the Swift value initializers described in EXTRACTION.md."""

from collections import Counter
import math
import struct
import subprocess

import lief
from capstone import Cs, CS_ARCH_ARM64, CS_MODE_ARM
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM, UC_HOOK_CODE
from unicorn.arm64_const import (
    UC_ARM64_REG_D0,
    UC_ARM64_REG_LR,
    UC_ARM64_REG_PC,
    UC_ARM64_REG_SP,
    UC_ARM64_REG_X0,
    UC_ARM64_REG_X8,
)


def require(condition, diagnostic):
    if not condition:
        raise ValueError(diagnostic)


def pack(word):
    return struct.pack("<Q", word)


def signed(word, bits):
    sign = 1 << (bits - 1)
    return (word & (2 * sign - 1)) - (2 * sign if word & sign else 0)


def check_array(count, flags, stride, limit, exact=False):
    capacity = flags >> 1
    require(
        not flags & 1 and count == capacity and count <= 4096,
        "invalid Swift array count or capacity",
    )
    size = 32 + capacity * stride
    require(size <= limit and (not exact or size == limit), "array outside allocation")
    return size


class Machine:
    """No host ABI. Only the initializer's known library calls have local implementations."""

    stack = 0x201000000
    empty = 0x300000000
    heap_start = empty + 0x10000
    heap_end = empty + 0xE00000
    output = empty + 0xFF0000
    end = 0x400000000

    def __init__(self, path, poison=False):
        self.poison = poison
        self.fat = lief.MachO.parse(str(path))
        require(
            self.fat is not None and len(self.fat) == 1, "expected a thin arm64 Mach-O"
        )
        image = self.image = self.fat.at(0)
        require(
            image.header.cpu_type.name == "ARM64"
            and image.header.file_type.name == "EXECUTE",
            "unsupported executable",
        )
        self.base = image.imagebase
        self.functions = [self.base + x for x in image.function_starts.functions]
        self.calls = Counter()
        self.heap = {}
        self.next = self.heap_start
        self.once = None
        self.colors = {}
        self.uc = uc = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
        self.reg = uc.reg_read
        self.write = uc.reg_write
        uc.mem_map(self.stack - 0x1000000, 0x1000000)
        uc.mem_map(self.empty, 0x1000000)
        uc.mem_map(self.end, 0x1000)
        if poison:
            uc.mem_write(self.stack - 0x20000, b"\xa5" * 0x20000)
            uc.mem_write(self.heap_start, b"\x5a" * 0x40000)

        # Only file-backed bytes and the zero tails are mapped. Keep a separate file view
        # for descriptors. In particular, file offsets need not be virtual offsets.
        self.file_ranges = []
        raw = path.read_bytes()
        for segment in image.segments:
            if segment.name in ("__PAGEZERO", "__LINKEDIT"):
                continue
            addr, size = segment.virtual_address, segment.virtual_size
            start, end = segment.file_offset, segment.file_offset + segment.file_size
            require(
                self.base <= addr < addr + size <= self.base + (256 << 20)
                and end <= len(raw)
                and end - start <= size,
                "invalid Mach-O segment bounds",
            )
            uc.mem_map(addr, size)
            uc.mem_write(addr, raw[start:end])
            self.file_ranges.append((addr, addr + end - start, start))
        self.raw = raw
        for fixup in image.relocations:
            require(
                isinstance(fixup, lief.MachO.RelocationFixup), "unsupported relocation"
            )
            self.offset(fixup.address, 8)
            uc.mem_write(fixup.address, pack(fixup.target))

        # Return from the stack probe on a pre-mapped stack. Empty storage is all zero.
        uc.mem_write(self.end + 16, bytes.fromhex("c0035fd6"))
        bindings = {
            "___chkstk_darwin": self.end + 16,
            "__swiftEmptyArrayStorage": self.empty,
        }
        for binding in image.bindings:
            if binding.symbol.name in bindings:
                uc.mem_write(binding.address, pack(bindings[binding.symbol.name]))
        self.stubs = {}
        imports = subprocess.check_output(
            ["llvm-objdump-21", "--macho", "--indirect-symbols", str(path)],
            text=True,
            timeout=30,
        )
        for line in imports.splitlines():
            if line.startswith("0x") and len(line.split()) >= 3:
                address, _, symbol = line.split()[:3]
                self.stubs[int(address, 16)] = symbol
        for name in ("__stubs", "__objc_stubs"):
            section = image.get_section(name)
            uc.hook_add(
                UC_HOOK_CODE,
                self.external,
                begin=section.virtual_address,
                end=section.virtual_address + section.size - 1,
            )
        self.objc = image.get_section("__objc_stubs")
        self.initializer, finish = self.locate_initializer()
        # The first call resolves a Swift generic type descriptor. The catalog needs only
        # opaque identity for allocation. The optional-gradient witnesses are handled below.
        calls = [
            pc
            for pc in range(self.initializer, finish, 4)
            if self.u32(pc) >> 26 == 0b100101
        ]
        require(calls, "no metadata accessor")
        first = calls[0]
        metadata = first + 4 * signed(self.u32(first), 26)
        require(metadata in self.functions, "unexpected metadata call")
        self.hook(metadata, "metadata")

    def hook(self, address, name):
        self.stubs[address] = name
        self.uc.hook_add(UC_HOOK_CODE, self.external, begin=address, end=address)

    def offset(self, addr, size):
        for low, high, offset in self.file_ranges:
            if low <= addr and addr + size <= high:
                return addr - low + offset
        raise ValueError(f"address outside file-backed segments: {addr:#x}")

    def u32(self, addr):
        return struct.unpack_from("<I", self.raw, self.offset(addr, 4))[0]

    def cstring(self, addr):
        pos = self.offset(addr, 1)
        end = self.raw.index(0, pos, pos + 4096)
        self.offset(addr, end - pos + 1)
        return self.raw[pos:end].decode()

    def read(self, addr, size):
        return bytes(self.uc.mem_read(addr, size))

    def byte(self, addr):
        return self.read(addr, 1)[0]

    def word(self, addr):
        return struct.unpack("<Q", self.read(addr, 8))[0]

    def double(self, addr):
        return struct.unpack("<d", self.read(addr, 8))[0]

    def boolean(self, addr):
        value = self.byte(addr)
        require(value in (0, 1), f"invalid boolean at {addr:#x}")
        return bool(value)

    def string(self, addr):
        data = self.read(addr, 16)
        if data[15] & 0x20:  # Inline Swift small string.
            return data[: data[15] & 15].decode()
        count, tagged = struct.unpack("<QQ", data)
        count &= (1 << 48) - 1
        require(count <= 4096, "unsupported string length")
        start = (tagged & 0x0FFF_FFFF_FFFF_FFFF) + 32
        self.offset(start, count)
        return self.read(start, count).decode()

    def array(self, address, stride, decode):
        if address == self.empty:
            require(self.read(address + 16, 16) == bytes(16), "invalid empty array")
            return []
        allocated = address in self.heap
        if allocated:
            limit = self.heap[address]
        else:
            section = self.image.section_from_virtual_address(address)
            require(
                section is not None and section.name == "__const",
                "unexpected static Swift array",
            )
            limit = section.virtual_address + section.size - address
        require(limit >= 32, "truncated array header")
        count, flags = self.word(address + 16), self.word(address + 24)
        check_array(count, flags, stride, limit, allocated)
        return [decode(address + 32 + i * stride) for i in range(count)]

    def locate_initializer(self):
        # Repeated MOV W2, #280 at the copy sites independently of type metadata.
        opcode = struct.pack("<I", 0x52800002 | (280 << 5))
        candidates = []
        for start, end in zip(self.functions, self.functions[1:]):
            if 20000 < end - start < 100000:
                offset = self.offset(start, end - start)
                if self.raw.count(opcode, offset, offset + end - start) > 50:
                    candidates.append((start, end))
        require(len(candidates) == 1, "ambiguous or missing definition initializer")
        return candidates[0]

    def run(self, address, limit=1_000_000, *, output=False):
        self.write(UC_ARM64_REG_LR, self.end)
        self.write(UC_ARM64_REG_SP, self.stack - 0x1000)
        if output:
            self.uc.mem_write(self.output, bytes([0x5A if self.poison else 0]) * 1024)
            self.write(UC_ARM64_REG_X8, self.output)
        self.uc.emu_start(address, self.end, timeout=10_000_000, count=limit)
        require(
            self.reg(UC_ARM64_REG_PC) == self.end,
            "incomplete emulation or instruction limit",
        )
        return self.reg(UC_ARM64_REG_X0)

    def selector(self, address):
        # The stub loads the selector from a page-relative pointer.
        asm = Cs(CS_ARCH_ARM64, CS_MODE_ARM)
        asm.detail = True
        page, load = asm.disasm(self.read(address, 8), address)
        require(
            (page.mnemonic, load.mnemonic) == ("adrp", "ldr"),
            "unsupported selector stub",
        )
        return self.cstring(self.word(page.operands[1].imm + load.operands[1].mem.disp))

    def float_arg(self, i):
        return struct.unpack("<d", pack(self.reg(UC_ARM64_REG_D0 + i)))[0]

    def external(self, uc, address, size, data):
        if (
            self.objc.virtual_address
            <= address
            < self.objc.virtual_address + self.objc.size
        ):
            self.stubs[address] = "@" + self.selector(address)
        name = self.stubs.get(address)
        self.calls[name] += 1
        x, y, z = (self.reg(UC_ARM64_REG_X0 + i) for i in range(3))
        if name in (
            "_swift_release",
            "_swift_bridgeObjectRelease",
            "_swift_retain",
            "_swift_bridgeObjectRetain",
            "_objc_opt_self",
            "_objc_release",
            "_objc_retain",
            "_objc_retainAutoreleasedReturnValue",
            "_swift_beginAccess",
            "_swift_endAccess",
            "_swift_bridgeObjectRelease_n",
        ):
            pass  # Only retain counts and access tracking would change.
        elif name == "metadata":
            if getattr(self, "fallback", False):
                self.write(UC_ARM64_REG_X0, self.optional)
        elif name in ("@colorWithRed:green:blue:alpha:", "@whiteColor"):
            color = (
                (1.0,) * 4
                if name == "@whiteColor"
                else tuple(self.float_arg(i) for i in range(4))
            )
            tag = self.heap_end + 16 * len(self.colors)
            self.colors[tag] = color
            self.write(UC_ARM64_REG_X0, tag)
        elif name == "drop-nil":
            require(self.word(x) == 0, "unexpected optional payload")
        elif name == "copy-nil":
            require(
                z == self.optional and self.word(y) == 0, "unexpected gradient payload"
            )
            uc.mem_write(x, self.read(y, 89))
        elif name == "_swift_once":
            require(
                self.word(x) == 0 and y in self.functions, "unexpected once initializer"
            )
            self.once = y
            uc.mem_write(x, pack((1 << 64) - 1))
            self.write(UC_ARM64_REG_PC, y)
            return
        elif name == "_swift_allocObject":
            require(0 < y < (1 << 20), "unsupported allocation")
            ptr = self.next
            self.next += (y + 15) & ~15
            require(self.next < self.heap_end, "emulator heap exhausted")
            self.heap[ptr] = y
            uc.mem_write(ptr, pack(x))
            self.write(UC_ARM64_REG_X0, ptr)
        elif name and "minimumMergeRunLength" in name:
            require(x < 64, "unsupported sort run")
        elif name == "_malloc_size":
            self.write(UC_ARM64_REG_X0, self.heap[x])
        elif name == "_swift_isUniquelyReferenced_nonNull_native":
            self.write(UC_ARM64_REG_X0, int(not self.poison and x in self.heap))
        elif name in ("_memcpy", "_memmove"):
            require(z < (1 << 20), "unsupported copy")
            if z:
                uc.mem_write(x, self.read(y, z))
        elif name in ("_fmod", "_pow"):
            value = {"_fmod": math.fmod, "_pow": math.pow}[name](
                self.float_arg(0), self.float_arg(1)
            )
            self.write(
                UC_ARM64_REG_D0, struct.unpack("<Q", struct.pack("<d", value))[0]
            )
        else:
            raise ValueError(f"unsupported call {name} at {address:#x}")
        self.write(UC_ARM64_REG_PC, self.reg(UC_ARM64_REG_LR))

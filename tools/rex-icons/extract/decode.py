"""Resolve Swift metadata, compare the complete ABI, then decode the two initializers."""

import struct
from unicorn.arm64_const import UC_ARM64_REG_X1

from layout import ENUMS, STRUCTS
from machine import Machine, pack, require, signed


def check_layout(name, size, stride, fields):
    require(
        (size, stride, fields) == STRUCTS[name], f"unreviewed Swift layout for {name}"
    )


def check_storage(storage, copy):
    require(
        len(storage) == 1008 and storage == copy,
        "default configuration copy disagrees with storage",
    )


class Catalog(Machine):
    def relative(self, address):
        offset = signed(self.u32(address), 32)
        return address + offset if offset else 0

    def descriptors(self):
        section = self.image.get_section("__swift5_types")
        for index in range(
            section.virtual_address, section.virtual_address + section.size, 4
        ):
            p = self.relative(index)
            if p & 3 or self.u32(p) & 31 not in (16, 17, 18):
                continue
            name = self.cstring(self.relative(p + 8))
            if name in STRUCTS or name in ENUMS or name == "BlockGroupIconDefaults":
                yield name, (p, self.relative(p + 12), self.relative(p + 16))

    def type_name(self, p):
        if not p:
            return ""
        prefix = ""
        if self.read(p, 3) == b"Say" and self.byte(p + 3) in (1, 2):
            p += 3
            prefix = "Say"
        if self.byte(p) not in (1, 2):
            return self.cstring(p)
        descriptor = self.relative(p + 1)
        if self.byte(p) == 2:
            descriptor = self.word(descriptor)
        if not any(lo <= descriptor < hi for lo, hi, _ in self.file_ranges):
            return "<external>"
        return (
            prefix + self.cstring(self.relative(descriptor + 8)) + self.cstring(p + 5)
        )

    def fields(self, desc):
        width, count = struct.unpack("<HI", self.read(desc + 10, 6))
        require(width == 12 and 0 < count < 256, "unsupported field descriptor")
        result = []
        for i in range(count):
            item = desc + 16 + 12 * i
            result.append(
                (
                    self.cstring(self.relative(item + 8)),
                    self.type_name(self.relative(item + 4)),
                )
            )
        return result

    def check_metadata(self):
        descriptors = list(self.descriptors())
        self.types = dict(descriptors)
        required = set(STRUCTS) | set(ENUMS) | {"BlockGroupIconDefaults"}
        require(
            set(self.types) == required and len(descriptors) == len(required),
            "missing or duplicate Swift descriptors",
        )
        for name, cases in ENUMS.items():
            require(
                self.fields(self.types[name][2]) == [(key, "") for key in cases],
                f"unsupported enum {name}",
            )
        for name in STRUCTS:
            descriptor, accessor, fields = self.types[name]
            pairs = self.fields(fields)
            require(
                self.u32(descriptor + 20) == len(pairs), "Swift field count mismatch"
            )
            data = self.run(accessor, limit=100)
            require(
                self.word(data) == 0x200 and self.word(data + 8) == descriptor,
                f"unexpected metadata for {name}",
            )
            witness = self.word(data - 8)
            offsets = data + 8 * self.u32(descriptor + 24)
            check_layout(
                name,
                self.word(witness + 64),
                self.word(witness + 72),
                [
                    (key, kind, self.u32(offsets + 4 * i))
                    for i, (key, kind) in enumerate(pairs)
                ],
            )
        index = self.functions.index(self.types["BlockIconDefinition"][1])
        require(
            self.functions[index + 1] == self.initializer,
            "definition initializer anchors disagree",
        )

    def value(self, kind, p):
        if kind in ("Si", "Sd", "Sb", "SS"):
            return {
                "Si": self.word,
                "Sd": self.double,
                "Sb": self.boolean,
                "SS": self.string,
            }[kind](p)
        if kind in ("SiSg", "SdSg"):
            return None if self.boolean(p + 8) else self.value(kind[:-2], p)
        if kind == "BlockIconGradientSg" and not self.word(p):
            return None
        if kind.endswith("Sg") and kind[:-2] in STRUCTS:
            # Both appearance records must be present in the supported layout.
            return self.value(kind[:-2], p)
        if kind in STRUCTS:
            return {
                name: self.value(field, p + offset)
                for name, field, offset in STRUCTS[kind][2]
            }
        if kind in ENUMS:
            tag = self.byte(p)
            require(tag < len(ENUMS[kind]), f"unknown {kind} tag")
            return ENUMS[kind][tag]
        if kind.startswith("Say") and kind.endswith("G"):
            item = kind[3:-1]
            stride = 16 if item == "SS" else STRUCTS[item][1]
            return self.array(self.word(p), stride, lambda addr: self.value(item, addr))
        raise ValueError(f"unsupported type {kind}")

    def defaults(self):
        index = self.functions.index(self.types["BlockGroupIconDefaults"][1])
        require(index > 0, "missing default getter")
        self.run(self.functions[index - 1], output=True)
        require(self.once is not None, "missing defaults once initializer")
        check_storage(
            self.read(self.reg(UC_ARM64_REG_X1), 1008), self.read(self.output, 1008)
        )
        return self.value("BlockGroupIconConfiguration", self.output)

    def definitions(self):
        previous = set(self.heap)
        self.run(self.initializer)
        common = self.image.get_section("__common")
        roots = self.read(common.virtual_address, common.size)
        # An explicit final global pointer must identify exactly one allocation. Never guess
        # from the number of memcpy sites, or assume the first allocation is the result.
        candidates = [
            ptr for ptr in self.heap.keys() - previous if roots.count(pack(ptr)) == 1
        ]
        require(len(candidates) == 1, "missing or ambiguous catalog store")
        (root,) = candidates
        require(roots.index(pack(root)) % 8 == 0, "unaligned catalog store")
        return self.array(
            root,
            STRUCTS["BlockIconDefinition"][1],
            lambda p: self.value("BlockIconDefinition", p),
        )

    def check_fallback(self):
        # Search function boundaries for the Swift small string "Block" and three
        # 344-byte BlockIconInfo copies. The following getter must invoke this initializer.
        literal = struct.pack("<III", 0xD28D8848, 0xF2AC6DE8, 0xF2C00D68)
        copy = struct.pack("<I", 0x52800002 | (344 << 5))
        candidates = []
        for start, end in zip(self.functions, self.functions[1:]):
            if 256 <= end - start <= 1024:
                data = self.read(start, end - start)
                if literal in data and data.count(copy) == 3:
                    candidates.append((start, end))
        require(len(candidates) == 1, "missing or ambiguous Block fallback initializer")
        ((initializer, getter),) = candidates
        # Value witnesses only for copying and dropping the nil optional gradients.
        self.fallback = True
        self.once = None
        self.optional = self.empty + 0x8000
        table = self.optional + 0x100
        self.uc.mem_write(self.optional - 8, pack(table))
        self.hook(self.end + 32, "drop-nil")
        self.hook(self.end + 48, "copy-nil")
        for offset, value in [
            (8, self.end + 32),
            (16, self.end + 48),
            (40, self.end + 48),
            (64, 89),
            (72, 96),
        ]:
            self.uc.mem_write(table + offset, pack(value))
        self.run(getter, output=True)
        require(self.once == initializer, "fallback getter changed")
        out = self.output
        expected = (107 / 255, 114 / 255, 128 / 255, 1.0)
        require(
            self.string(out + 40) == "placeholder"
            and self.string(out + 280) == "Block"
            and self.boolean(out + 296)
            and self.double(out + 32) == 1
            and self.colors.get(self.word(out + 56)) == expected
            and self.colors.get(self.word(out + 64)) == (1.0,) * 4
            and not any(self.word(out + k) for k in (72, 168, 264, 272, 304)),
            "Block fallback has changed",
        )

    def read_catalog(self):
        self.check_metadata()
        configuration = self.defaults()
        definitions = self.definitions()
        self.check_fallback()
        return definitions, configuration


def decode(path):
    normal = Catalog(path).read_catalog()
    repeated = Catalog(path, poison=True).read_catalog()
    require(
        normal == repeated,
        "inconsistent result with poisoned scratch memory and forced copies",
    )
    return normal

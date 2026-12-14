"""Check compiled product references against an unpacked host APK.

Usage: python -I tests/hostlink/check_host_linkage.py --classes PATH --decoded PATH
Reads only .class files and .smali host files; writes nothing. This checks binary
method/field existence, not hook installation, override dispatch or semantics.
"""
import argparse
import re
import struct
from pathlib import Path


class ClassFile:
    def __init__(self, path):
        data = path.read_bytes()
        if data[:4] != b"\xca\xfe\xba\xbe":
            raise ValueError(f"Not a class file: {path}")
        self.data = data
        self.pos = 8
        count = self.u2()
        self.pool = [None] * count
        i = 1
        while i < count:
            tag = self.u1()
            if tag == 1:
                n = self.u2()
                self.pool[i] = (tag, self.take(n).decode("utf-8", errors="replace"))
            elif tag in (3, 4):
                self.take(4)
            elif tag in (5, 6):
                self.take(8)
                i += 1
            elif tag in (7, 8, 16, 19, 20):
                self.pool[i] = (tag, self.u2())
            elif tag in (9, 10, 11, 12, 17, 18):
                self.pool[i] = (tag, self.u2(), self.u2())
            elif tag == 15:
                self.take(3)
            else:
                raise ValueError(f"Unknown constant-pool tag {tag}: {path}")
            i += 1

    def take(self, n):
        out = self.data[self.pos:self.pos + n]
        if len(out) != n:
            raise ValueError("Truncated class file")
        self.pos += n
        return out

    def u1(self):
        return self.take(1)[0]

    def u2(self):
        return struct.unpack(">H", self.take(2))[0]

    def text(self, index):
        value = self.pool[index]
        if not value or value[0] != 1:
            raise ValueError("Invalid UTF8 constant-pool reference")
        return value[1]

    def references(self):
        for entry in self.pool:
            if not entry or entry[0] not in (9, 10, 11):
                continue
            owner = self.pool[entry[1]]
            pair = self.pool[entry[2]]
            yield ("field" if entry[0] == 9 else "method",
                   self.text(owner[1]), self.text(pair[1]), self.text(pair[2]))


class Host:
    def __init__(self, decoded):
        self.roots = sorted(p for p in decoded.glob("smali*") if p.is_dir())
        if not self.roots:
            raise ValueError(f"No smali directories in {decoded}")
        self.cache = {}

    def read(self, name):
        if name in self.cache:
            return self.cache[name]
        for root in self.roots:
            path = root / (name + ".smali")
            if path.is_file():
                text = path.read_text(encoding="utf-8")
                # Windows paths are case-insensitive, but JVM binary names are not.
                declarations = re.findall(r"^\.class[^\r\n]*\sL([^;\s]+);\s*$", text, re.M)
                if declarations != [name]:
                    continue
                parents = re.findall(r"^\.(?:super|implements) L([^;]+);", text, re.M)
                methods = set(re.findall(r"^\.method[^\n]* ([^\s(]+)(\([^\n]+)", text, re.M))
                fields = set(re.findall(r"^\.field[^\n]* ([^\s:]+):([^\s=]+)", text, re.M))
                result = (parents, methods, fields)
                self.cache[name] = result
                return result
        self.cache[name] = None
        return None

    def exists(self, kind, owner, name, descriptor, seen=None):
        seen = set() if seen is None else seen
        if owner in seen:
            return False
        seen.add(owner)
        cls = self.read(owner)
        if cls is None:
            return False
        parents, methods, fields = cls
        if (name, descriptor) in (fields if kind == "field" else methods):
            return True
        if name == "<init>":
            return False
        return any(self.exists(kind, parent, name, descriptor, seen) for parent in parents)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classes", type=Path, required=True)
    parser.add_argument("--decoded", type=Path, required=True)
    args = parser.parse_args()
    if not args.classes.is_dir():
        parser.error("--classes must be the compiled product output directory")
    host = Host(args.decoded)
    checked = set()
    failures = {}
    count = 0
    for path in sorted(args.classes.rglob("*.class")):
        # Do not mistake host compilation stubs for product classes.
        relative = path.relative_to(args.classes).as_posix()
        if not relative.startswith("io/github/"):
            continue
        count += 1
        for ref in ClassFile(path).references():
            kind, owner, name, descriptor = ref
            if not owner.startswith("com/miui/autotask/"):
                continue
            checked.add(ref)
            if not host.exists(*ref):
                failures.setdefault(ref, []).append(relative)
    if not count:
        parser.error("No compiled product classes under io/github/; refusing a vacuous pass")
    if not checked:
        parser.error("No host references under com/miui/autotask/; refusing a vacuous pass")
    for (kind, owner, name, descriptor), callers in sorted(failures.items()):
        print(f"MISSING {kind} {owner}->{name}{descriptor}")
        for caller in sorted(set(callers)):
            print(f"  from {caller}")
    print(f"PRODUCT_CLASSES={count} HOST_REFERENCES={len(checked)} MISSING={len(failures)}")
    print("Limitations: string-based reflection, override dispatch and method meaning require separate tests.")
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main())

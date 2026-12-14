"""Validate module APK entries and DEX class definitions without installing it.

Usage: python -I tests/hostlink/check_apk_content.py PATH_TO_UNSIGNED_APK
No files are extracted or written. Referenced host types may appear in type_ids,
but their definitions must not be packaged; this checks class_defs instead.
"""
import argparse
import struct
import zipfile
from pathlib import Path

PACKAGE = "Lio/github/codecodegogogo/HyperosAutoTaskPlus/"


def class_names(data):
    if not data.startswith(b"dex\n"):
        raise ValueError("Invalid DEX header")
    def u32(offset):
        return struct.unpack_from("<I", data, offset)[0]
    strings_size, strings_off = u32(56), u32(60)
    types_size, types_off = u32(64), u32(68)
    classes_size, classes_off = u32(96), u32(100)
    def string(index):
        if index >= strings_size:
            raise ValueError("Invalid DEX string index")
        offset = u32(strings_off + 4 * index)
        for _ in range(5):
            value = data[offset]
            offset += 1
            if value < 128:
                break
        else:
            raise ValueError("Invalid DEX string length")
        return data[offset:data.index(b"\0", offset)].decode("utf-8", errors="replace")
    for i in range(classes_size):
        index = u32(classes_off + 32 * i)
        if index >= types_size:
            raise ValueError("Invalid DEX class type index")
        yield string(u32(types_off + 4 * index))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    with zipfile.ZipFile(args.apk) as archive:
        entries = archive.namelist()
        if len(entries) != len(set(entries)):
            raise AssertionError("Duplicate APK entries")
        for required in ("AndroidManifest.xml", "assets/xposed_init", "classes.dex"):
            if required not in entries:
                raise AssertionError(f"Missing APK entry: {required}")
        init = archive.read("assets/xposed_init").decode("utf-8-sig").strip()
        if init != "io.github.codecodegogogo.HyperosAutoTaskPlus.MainHook":
            raise AssertionError("Unexpected Xposed entry point")
        names = []
        for entry in entries:
            if entry.endswith(".dex"):
                names.extend(class_names(archive.read(entry)))
            if entry.lower().endswith((".java", ".class", ".p12", ".pfx", ".keystore", ".pem", ".key")):
                raise AssertionError(f"Non-product or sensitive-file extension in APK: {entry}")
            if entry.upper().startswith("META-INF/") and entry.upper().endswith((".RSA", ".DSA", ".EC", ".SF")):
                raise AssertionError("Expected an unsigned artifact, found a signing entry")
        if not names or len(names) != len(set(names)):
            raise AssertionError("No DEX classes or duplicate class definitions")
        for name in names:
            if not name.startswith(PACKAGE):
                raise AssertionError(f"Host stub/library unexpectedly defined in module DEX: {name}")
            leaf = name.rsplit("/", 1)[-1]
            if leaf.endswith("Test;") or "Test$" in leaf:
                raise AssertionError(f"Test class packaged in module DEX: {name}")
        for required in ("MainHook;", "ModelCompat;", "MacroForegroundHook;", "inject/ThenRuntime;"):
            if PACKAGE + required not in names:
                raise AssertionError(f"Missing product class: {required}")
    print(f"UNSIGNED_APK_CONTENT_PASS: {len(entries)} entries, {len(names)} product class definitions; no host stub/test definitions")
    print("Not a signature verification or on-device compatibility result.")


if __name__ == "__main__":
    main()

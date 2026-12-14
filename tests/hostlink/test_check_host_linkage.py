"""Targeted self-tests. Pass a NEW batch directory inside project 草稿.
All fixtures are retained; no cleanup or external dependencies.
"""
import importlib.util
from pathlib import Path
import struct
import subprocess
import sys
import unittest

sys.dont_write_bytecode = True
SCRIPT = Path(__file__).with_name('check_host_linkage.py')
spec = importlib.util.spec_from_file_location('hostlink', SCRIPT)
linkage = importlib.util.module_from_spec(spec)
spec.loader.exec_module(linkage)
BATCH = None


def class_bytes(owner=None):
    def utf(value):
        data = value.encode('utf-8')
        return b'\x01' + struct.pack('>H', len(data)) + data
    pool = [utf('io/github/Probe'), b'\x07\x00\x01']
    if owner:
        pool += [utf(owner), b'\x07\x00\x03', utf('run'), utf('()V'),
                 b'\x0c\x00\x05\x00\x06', b'\x0a\x00\x04\x00\x07']
    # Minimal class structure; references live in the constant pool.
    return (b'\xca\xfe\xba\xbe\x00\x00\x00\x34' + struct.pack('>H', len(pool) + 1)
            + b''.join(pool) + struct.pack('>7H', 0x21, 2, 0, 0, 0, 0, 0))


class HostLinkageTest(unittest.TestCase):
    def setUp(self):
        self.folder = BATCH / self._testMethodName
        self.folder.mkdir()
        self.decoded = self.folder / 'decoded'
        self.smali = self.decoded / 'smali'
        self.smali.mkdir(parents=True)

    def host_file(self, name, text):
        path = self.smali / (name + '.smali')
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')

    def test_exact_declaration_and_inheritance(self):
        self.host_file('com/miui/autotask/Child', '.class public Lcom/miui/autotask/Child;\n.super Lcom/miui/autotask/Parent;\n')
        self.host_file('com/miui/autotask/Parent', '.class public Lcom/miui/autotask/Parent;\n.method public run()V\n.method public <init>()V\n.field public state:I\n')
        host = linkage.Host(self.decoded)
        self.assertTrue(host.exists('method', 'com/miui/autotask/Child', 'run', '()V'))
        self.assertTrue(host.exists('field', 'com/miui/autotask/Child', 'state', 'I'))
        self.assertFalse(host.exists('method', 'com/miui/autotask/Child', '<init>', '()V'))

    def test_mismatched_declaration_is_not_a_class_match(self):
        # Same candidate filename reproduces Windows' case-insensitive lookup
        # even when this test runs on a case-sensitive filesystem.
        self.host_file('com/miui/autotask/Target', '.class public Lcom/miui/autotask/target;\n.method public run()V\n')
        self.assertFalse(linkage.Host(self.decoded).exists('method', 'com/miui/autotask/Target', 'run', '()V'))

    def test_missing_declaration_is_not_a_class_match(self):
        self.host_file('com/miui/autotask/Target', '.method public run()V\n')
        self.assertIsNone(linkage.Host(self.decoded).read('com/miui/autotask/Target'))

    def test_windows_case_insensitive_lookup(self):
        self.host_file('com/miui/autotask/Target', '.class public Lcom/miui/autotask/Target;\n.method public run()V\n')
        if not (self.smali / 'com/miui/autotask/target.smali').is_file():
            self.skipTest('Filesystem is case-sensitive; declaration mismatch tested separately')
        self.assertFalse(linkage.Host(self.decoded).exists('method', 'com/miui/autotask/target', 'run', '()V'))

    def invoke(self, owner):
        classes = self.folder / 'classes'
        path = classes / 'io/github/Probe.class'
        path.parent.mkdir(parents=True)
        path.write_bytes(class_bytes(owner))
        return subprocess.run([sys.executable, '-I', str(SCRIPT), '--classes', str(classes),
                               '--decoded', str(self.decoded)], capture_output=True, text=True)

    def test_zero_host_references_fails(self):
        result = self.invoke('java/lang/Object')
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('No host references', result.stderr)

    def test_valid_reference_passes(self):
        self.host_file('com/miui/autotask/Target', '.class public Lcom/miui/autotask/Target;\n.method public run()V\n')
        result = self.invoke('com/miui/autotask/Target')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn('HOST_REFERENCES=1 MISSING=0', result.stdout)

    def test_wrong_case_reference_fails(self):
        self.host_file('com/miui/autotask/Target', '.class public Lcom/miui/autotask/target;\n.method public run()V\n')
        result = self.invoke('com/miui/autotask/Target')
        self.assertEqual(result.returncode, 1, result.stderr)
        self.assertIn('MISSING method', result.stdout)


if __name__ == '__main__':
    BATCH = Path(sys.argv.pop(1)).absolute()
    draft = SCRIPT.parents[2] / '草稿'
    if not BATCH.is_relative_to(draft) or BATCH == draft or '..' in BATCH.parts:
        raise SystemExit('A fresh project 草稿 batch is required')
    if any(p.is_symlink() or p.is_junction() for p in (BATCH, *BATCH.parents)):
        raise SystemExit('Linked paths are forbidden')
    BATCH.mkdir(parents=True, exist_ok=False)
    unittest.main()

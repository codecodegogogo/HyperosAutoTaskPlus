"""Runner boundary self-tests; all fixture directories are retained in a new draft batch."""
import importlib.util
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import patch

sys.dont_write_bytecode = True
SCRIPT = Path(__file__).with_name('run.py')
spec = importlib.util.spec_from_file_location('modelcompat_runner', SCRIPT)
runner = importlib.util.module_from_spec(spec)
spec.loader.exec_module(runner)
BATCH = None


class RunnerBoundaryTest(unittest.TestCase):
    def test_outside_draft_rejected_without_creation(self):
        candidate = runner.ROOT / 'not-a-draft-output'
        with self.assertRaises(ValueError):
            runner.create_output(candidate)
        self.assertFalse(candidate.exists())

    def test_draft_root_rejected(self):
        with self.assertRaises(ValueError):
            runner.create_output(runner.ROOT / '草稿')

    def test_parent_traversal_rejected(self):
        with self.assertRaises(ValueError):
            runner.create_output(BATCH / 'child' / '..' / 'escape')

    def test_existing_directory_retained(self):
        target = BATCH / 'existing'
        target.mkdir()
        sentinel = target / 'keep.txt'
        sentinel.write_text('keep', encoding='utf-8')
        with self.assertRaises(ValueError):
            runner.create_output(target)
        self.assertEqual(sentinel.read_text(encoding='utf-8'), 'keep')

    def test_existing_file_retained(self):
        target = BATCH / 'existing-file'
        target.write_text('keep', encoding='utf-8')
        with self.assertRaises(ValueError):
            runner.create_output(target)
        self.assertEqual(target.read_text(encoding='utf-8'), 'keep')

    def test_symlink_ancestor_rejected_before_creation(self):
        target = BATCH / 'simulated-linked-parent' / 'output'
        ancestor = target.parent
        with patch.object(Path, 'is_symlink', lambda p: p == ancestor):
            with self.assertRaisesRegex(ValueError, 'Linked'):
                runner.create_output(target)
        self.assertFalse(ancestor.exists())

    def test_junction_ancestor_rejected_before_creation(self):
        target = BATCH / 'simulated-junction-parent' / 'output'
        ancestor = target.parent
        with patch.object(Path, 'is_junction', lambda p: p == ancestor):
            with self.assertRaisesRegex(ValueError, 'Linked'):
                runner.create_output(target)
        self.assertFalse(ancestor.exists())

    def test_fresh_output_and_java_process_isolation(self):
        runner.OUT = runner.create_output(BATCH / 'isolated')
        self.assertTrue((runner.OUT / 'java-tmp').is_dir())
        self.assertTrue((runner.OUT / 'java-home').is_dir())
        result = subprocess.CompletedProcess([], 0, stdout='')
        with patch.object(runner.subprocess, 'run', return_value=result) as execute:
            with patch.dict(runner.os.environ, {'JAVA_TOOL_OPTIONS': 'unsafe', '_JAVA_OPTIONS': 'unsafe',
                                              'JDK_JAVA_OPTIONS': 'unsafe'}):
                for name, prefix in [('java', ''), ('javac', '-J')]:
                    runner.run(runner.JAVA / name, '-version')
                    args, kwargs = execute.call_args
                    self.assertIn(prefix + '-Djava.io.tmpdir=' + str(runner.OUT / 'java-tmp'), args[0])
                    self.assertIn(prefix + '-Duser.home=' + str(runner.OUT / 'java-home'), args[0])
                    self.assertEqual(kwargs['cwd'], runner.OUT)
                    env = kwargs['env']
                    self.assertEqual(env['TEMP'], str(runner.OUT / 'java-tmp'))
                    self.assertEqual(env['HOME'], str(runner.OUT / 'java-home'))
                    self.assertEqual(env['USERPROFILE'], str(runner.OUT / 'java-home'))
                    for key in ('JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS'):
                        self.assertNotIn(key, env)

    def test_cli_rejects_existing_output(self):
        result = subprocess.run([sys.executable, '-I', str(SCRIPT), str(BATCH)],
                                capture_output=True, text=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('must not already exist', result.stderr)


if __name__ == '__main__':
    BATCH = runner.create_output(sys.argv.pop(1))
    unittest.main()

from pathlib import Path
import unittest
import subprocess
from datetime import datetime

JDK = Path("D:/Environment/java/bin")
BATCH = Path(__file__).resolve().parents[1] / "草稿/2026-12-14_审阅缺口修复_InvisibleMode"

ROOT = Path(__file__).resolve().parents[1]
SOURCE = (ROOT / "module/src/io/github/codecodegogogo/HyperosAutoTaskPlus/inject/InvisibleModeRuntime.java").read_text(encoding="utf-8")


class InvisibleModeGateTest(unittest.TestCase):
    def test_writer_and_support_field_are_exactly_paired(self):
        self.assertIn('{"com.miui.permcenter.w$a", "com.miui.permcenter.w", "l"}', SOURCE)
        self.assertNotIn('{"com.miui.permcenter.v$a",', SOURCE)
        self.assertNotIn('new String[]{"n", "l"}', SOURCE)

    def test_unknown_or_disabled_support_never_falls_back_to_direct_writes(self):
        apply = SOURCE.split("static void apply(boolean on)", 1)[1].split("/** 只有字段存在", 1)[0]
        self.assertIn('if (!writeState(ctx, on))', apply)
        self.assertIn('return;', apply)
        self.assertNotIn("Settings.Secure.putInt", SOURCE)
        self.assertNotIn("setProp(", SOURCE)
        self.assertNotIn("private static void setProp", SOURCE)
        self.assertLess(apply.index('if (!writeState(ctx, on))'), apply.index("ctx.startService"))

    def test_reflection_requires_boolean_true_gate_before_writer(self):
        writer = SOURCE.split("private static boolean writeState", 1)[1].split("private static Context context", 1)[0]
        self.assertIn('gate.getType() != boolean.class || !gate.getBoolean(null)', writer)
        self.assertLess(writer.index("gate.getBoolean(null)"), writer.index('getMethod("d"'))
        self.assertIn("return false;", writer)


class InvisibleModeBehaviorTest(unittest.TestCase):
    """Compile the actual production class against isolated Android/host doubles."""
    def test_real_runtime_gate_and_failure_paths(self):
        output = BATCH / ("behavior_" + datetime.now().strftime("%Y%m%d_%H%M%S_%f"))
        output.mkdir(parents=True)
        stubs = {
            "android/content/ContentResolver.java": "package android.content; public class ContentResolver {}",
            "android/content/Context.java": """package android.content;
public class Context {
 public int starts, broadcasts;
 public Context getApplicationContext(){return this;}
 public ContentResolver getContentResolver(){return new ContentResolver();}
 public String getPackageName(){return "com.miui.securitycenter";}
 public android.content.res.Resources getResources(){return new android.content.res.Resources();}
 public Object startService(Intent i){starts++;return null;}
 public void sendBroadcast(Intent i){broadcasts++;}
}""",
            "android/content/Intent.java": """package android.content; public class Intent {
 public Intent(){} public Intent(String action){} public Intent setClassName(String p,String c){return this;}
 public Intent setPackage(String p){return this;}
}""",
            "android/content/DialogInterface.java": "package android.content; public interface DialogInterface { interface OnClickListener {void onClick(DialogInterface d,int w);} }",
            "android/content/res/Resources.java": "package android.content.res; public class Resources {public int getIdentifier(String n,String t,String p){return 0;} public String getString(int i){return null;}}",
            "android/provider/Settings.java": """package android.provider; public class Settings { public static class Secure {
 public static int writes; public static int value;
 public static int getInt(android.content.ContentResolver c,String k,int d){return value;}
 public static boolean putInt(android.content.ContentResolver c,String k,int v){writes++;value=v;return true;}
}}""",
            "android/os/SystemProperties.java": "package android.os; public class SystemProperties {public static int writes; public static void set(String k,String v){writes++;}}",
            "android/util/Log.java": "package android.util; public class Log {public static int e(String t,String m){return 0;} public static int e(String t,String m,Throwable x){return 0;} public static int w(String t,String m){return 0;} public static int w(String t,String m,Throwable x){return 0;} public static int i(String t,String m){return 0;}}",
            "android/R.java": "package android; public class R {public static class string {public static int ok=1,cancel=2;} public static class drawable {public static int ic_secure=1;}}",
            "miuix/appcompat/app/AlertDialog.java": """package miuix.appcompat.app; public class AlertDialog { public static class Builder {
 public Builder(android.content.Context c){} public Builder setTitle(String s){return this;}
 public Builder setSingleChoiceItems(CharSequence[] s,int n,android.content.DialogInterface.OnClickListener l){return this;}
 public Builder setPositiveButton(int i,android.content.DialogInterface.OnClickListener l){return this;}
 public Builder setNegativeButton(int i,android.content.DialogInterface.OnClickListener l){return this;}
 public void show(){}
}}""",
            "io/github/codecodegogogo/HyperosAutoTaskPlus/ModelCompat.java": "package io.github.codecodegogogo.HyperosAutoTaskPlus; public class ModelCompat {public static int switchIndex(Object o){return 0;} public static void switchValue(Object o,boolean b){}}",
            "io/github/codecodegogogo/HyperosAutoTaskPlus/inject/InvisibleModeResultItem.java": "package io.github.codecodegogogo.HyperosAutoTaskPlus.inject; public class InvisibleModeResultItem {}",
        }
        cases = [
            ("l_true_n_false_on", "public static boolean l=true,n=false;", "", 1, True),
            ("l_true_n_true_off", "public static boolean l=true,n=true;", "", 1, False),
            ("l_false_n_true", "public static boolean l=false,n=true;", "", 0, True),
            ("l_false_n_false", "public static boolean l=false,n=false;", "", 0, False),
            ("l_missing_n_true", "public static boolean n=true;", "", 0, True),
            ("l_wrong_type", "public static String l=\"true\";", "", 0, True),
            ("writer_throws", "public static boolean l=true;", "throw", 0, True),
            ("writer_missing", "public static boolean l=true;", "missing", 0, True),
            ("feature_missing", None, "", 0, True),
            ("host_missing", None, "absent", 0, True),
            ("feature_init_fails", "public static boolean l=fail(); static boolean fail(){throw new RuntimeException();}", "", 0, True),
        ]
        package = "io/github/codecodegogogo/HyperosAutoTaskPlus/inject/"
        for name, fields, mode, expected, on in cases:
            with self.subTest(name=name):
                case = output / name
                sources = dict(stubs)
                if fields is not None:
                    sources["com/miui/permcenter/w.java"] = "package com.miui.permcenter; public class w {" + fields + "}"
                # Deliberately misleading v.n must never authorize w$a.
                sources["com/miui/permcenter/v.java"] = "package com.miui.permcenter; public class v {public static boolean n=true;}"
                sources["com/miui/permcenter/v$a.java"] = "package com.miui.permcenter; public class v$a {public static int calls; public static void d(android.content.Context c,boolean on){calls++;}}"
                if mode != "absent":
                    body = "throw new RuntimeException(\"host rejected\");" if mode == "throw" else "android.provider.Settings.Secure.putInt(c.getContentResolver(),\"key_invisible_mode_state\",on?1:0); android.os.SystemProperties.set(\"persist.sys.invisible_mode\",on?\"1\":\"0\");"
                    method = "" if mode == "missing" else "public static void d(android.content.Context c,boolean on){" + body + "}"
                    sources["com/miui/permcenter/w$a.java"] = "package com.miui.permcenter; public class w$a {" + method + "}"
                sources[package + "InvisibleModeRuntime.java"] = SOURCE
                sources[package + "GateHarness.java"] = """package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;
public class GateHarness {public static void main(String[] args){
 android.content.Context ctx=new android.content.Context();
 InvisibleModeRuntime.init(ctx); InvisibleModeRuntime.apply(ON);
 if(ctx.starts!=EXPECTED || ctx.broadcasts!=EXPECTED || android.provider.Settings.Secure.writes!=EXPECTED || android.os.SystemProperties.writes!=EXPECTED)
 throw new AssertionError("side effects: "+ctx.starts+","+ctx.broadcasts+","+android.provider.Settings.Secure.writes+","+android.os.SystemProperties.writes);
 if(com.miui.permcenter.v$a.calls!=0) throw new AssertionError("unverified legacy writer invoked");
 if(EXPECTED==1 && InvisibleModeRuntime.isOn()!=ON) throw new AssertionError("wrong state");
 System.out.println("PASS CASE");
}}""".replace("EXPECTED", str(expected)).replace("ON", str(on).lower()).replace("CASE", name)
                files = []
                for relative, content in sources.items():
                    path = case / "src" / relative
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_text(content, encoding="utf-8")
                    files.append(str(path))
                classes = case / "classes"
                classes.mkdir()
                compiled = subprocess.run([str(JDK / "javac.exe"), "-encoding", "UTF-8", "-d", str(classes)] + files, capture_output=True, text=True)
                (case / "compile.log").write_text(compiled.stdout + compiled.stderr, encoding="utf-8")
                self.assertEqual(compiled.returncode, 0, compiled.stderr)
                run = subprocess.run([str(JDK / "java.exe"), "-cp", str(classes), "io.github.codecodegogogo.HyperosAutoTaskPlus.inject.GateHarness"], capture_output=True, text=True)
                (case / "result.log").write_text(run.stdout + run.stderr, encoding="utf-8")
                self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
                print(run.stdout.strip())
        print("Artifacts:", output)


if __name__ == "__main__":
    unittest.main()

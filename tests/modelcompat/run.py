"""Compile injected models once against legacy signatures, run unchanged against both hosts.
Usage: python -I tests/modelcompat/run.py <new-empty-draft-output-directory>
No downloads, signing, devices, removal or overwriting of prior outputs.
Hosts, Android APIs and runtime collaborators are synthetic test doubles. The codec
uses Java object serialization, NOT Gson: this does not test Gson/JSON compatibility,
real host APK behavior, Android integration or actual runtime side effects.
"""
from pathlib import Path
import argparse
import os
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
OUT = None
JAVA = Path('D:/Environment/java/bin')


def create_output(value):
    """Reserve a fresh batch strictly inside this project's draft directory."""
    candidate = Path(value)
    if '..' in candidate.parts:
        raise ValueError('Output must not contain parent traversal (..)')
    candidate = Path(os.path.abspath(candidate))
    draft = ROOT / '草稿'
    if not candidate.is_relative_to(draft) or candidate == draft:
        raise ValueError('Output must be a new directory inside project 草稿')
    # Check before resolve(): resolving first would hide links and junctions.
    for path in (candidate, *candidate.parents):
        if path.is_symlink() or path.is_junction():
            raise ValueError(f'Linked output paths are forbidden: {path}')
    if candidate.exists():
        raise ValueError('Output directory must not already exist')
    candidate.parent.mkdir(parents=True, exist_ok=True)
    candidate.mkdir(exist_ok=False)
    (candidate / 'java-tmp').mkdir()
    (candidate / 'java-home').mkdir()
    return candidate

PKG = 'io.github.codecodegogogo.HyperosAutoTaskPlus'
SRC = ROOT / 'module/src' / PKG.replace('.', '/')


def write(folder, name, text):
    path = folder / (name.replace('.', '/') + '.java')
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('x', encoding='utf-8') as stream:
        stream.write(text)
    return path


def run(tool, *args):
    tmp = str(OUT / 'java-tmp')
    home = str(OUT / 'java-home')
    prefix = '-J' if tool.name == 'javac' else ''
    options = [prefix + option for option in ('-Djava.io.tmpdir=' + tmp, '-Duser.home=' + home,
                                               '-XX:-UsePerfData')]
    env = {'TEMP': tmp, 'TMP': tmp, 'TMPDIR': tmp, 'HOME': home, 'USERPROFILE': home}
    if 'SystemRoot' in os.environ:
        env['SystemRoot'] = os.environ['SystemRoot']
    command = [str(tool), *options, *map(str, args)]
    result = subprocess.run(command, cwd=OUT, env=env, text=True,
                            encoding='utf-8', errors='replace', stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    log = OUT / f'command-{len(list(OUT.glob("command-*.log"))) + 1:02d}.log'
    with log.open('x', encoding='utf-8') as stream:
        stream.write(f'COMMAND={command!r}\nRETURN_CODE={result.returncode}\n' + result.stdout)
    sys.stdout.buffer.write(result.stdout.encode(sys.stdout.encoding or 'utf-8', errors='replace'))
    sys.stdout.buffer.flush()
    if result.returncode:
        raise SystemExit(result.returncode)


def fixtures(modern):
    folder = OUT / ('new-host' if modern else 'old-host')
    folder.mkdir()
    task = 'com.miui.autotask.taskitem.'
    methods = ('public void p() { restores++; } public void q(boolean b) { code=b?4:0; } '
               'public void r(String v) { instanceId=v; } public void s(String v) { taskChannel=v; } '
               'public void t(String v) { uuid=v; }' if modern else
               'public void o() { restores++; } public void p(boolean b) { code=b?4:0; } '
               'public void q(String v) { instanceId=v; } public void r(String v) { taskChannel=v; } '
               'public void s(String v) { uuid=v; }')
    restore_name = 'p' if modern else 'o'
    write(folder, task+'HostDispatch', 'package com.miui.autotask.taskitem; public class HostDispatch {'
          +f'public static void restore(TaskItem item){{item.{restore_name}();}}'+'}')
    write(folder, task+'TaskItem', '''package com.miui.autotask.taskitem;
public class TaskItem implements java.io.Serializable {
 public int code, restores; public String uuid, instanceId="initial",taskChannel="sc";
 public boolean a(){return true;} public int b(){return 1;} public int c(){return 2;}
 public String d(){return instanceId;} public String e(){return "native";} public String g(){return "";}
 public String h(){return "";} public int i(){return 3;} public String j(){return uuid;}
 public boolean k(){return code==4;} public boolean l(){return true;} public boolean m(){return false;}
 public void n(){} '''+methods+'}')
    offset = 1 if modern else 0
    def name(letter):
        return 'A' if modern and letter == 'z' else chr(ord(letter)+offset)
    app = '''package com.miui.autotask.taskitem;
public class LunchAppItem extends TaskItem {
 public String appName="One",pkgName="one";
 public java.util.List<String> appNames=new java.util.ArrayList<>(java.util.Arrays.asList("Two"));
 public java.util.List<String> pkgNames=new java.util.ArrayList<>(java.util.Arrays.asList("two"));
'''
    for letter, result, field in [('u','String','appName'),('v','java.util.List','appNames'),
                                  ('y','String','pkgName'),('z','java.util.List','pkgNames')]:
        app += f'public {result} {name(letter)}(){{return {field};}}\n'
    app += f'protected String {name("x")}(){{return "native-hint";}}'+'}'
    write(folder, task+'LunchAppItem', app)
    write(folder, task+'SwitchTypeItem', 'package com.miui.autotask.taskitem; public class SwitchTypeItem extends TaskItem {'
          'public boolean value;'+f'public boolean {name("t")}(){{return value;}}'
          +f'public int {name("u")}(){{return value?0:1;}}public void {name("v")}(boolean v){{value=v;}}'+'}')
    write(folder, task+'AddressTaskItem', 'package com.miui.autotask.taskitem; public class AddressTaskItem extends TaskItem {'
          +f'public String {name("t")}(){{return "address";}}'+'}')
    write(folder, task+'DefaultTaskItem', 'package com.miui.autotask.taskitem; public class DefaultTaskItem extends TaskItem {'
          +f'public boolean empty; public void {name("u")}(boolean v){{empty=v;}}'+'}')
    time = '''package com.miui.autotask.taskitem; public class CustomTimeConditionItem extends TaskItem {
public int endTime=1080, excludeTime=3,startTime=540,timeType=2;
public com.miui.powercenter.bootshutdown.DaysOfWeek repeat=new com.miui.powercenter.bootshutdown.DaysOfWeek();
'''
    for letter, result, field in [('u','int','endTime'),('v','int','excludeTime'),
                                  ('x','com.miui.powercenter.bootshutdown.DaysOfWeek','repeat'),
                                  ('y','int','startTime'),('z','int','timeType')]:
        time += f'public {result} {name(letter)}(){{return {field};}}\n'
    for letter, arg, field in [('A','int','endTime'),('B','int','excludeTime'),
                               ('C','com.miui.powercenter.bootshutdown.DaysOfWeek','repeat'),
                               ('D','int','startTime'),('E','int','timeType')]:
        time += f'public void {name(letter)}({arg} v){{{field}=v;}}\n'
    write(folder, task+'CustomTimeConditionItem', time+'}')
    write(folder, 'com.miui.powercenter.bootshutdown.DaysOfWeek',
          'package com.miui.powercenter.bootshutdown; public class DaysOfWeek implements java.io.Serializable {}')
    bean = '''package com.miui.autotask.bean; public class r {
public boolean enabled, explicit, executed; public int state;
public java.util.List actions, conditions, exits;
public java.util.List a(){return actions;} public java.util.List b(){return conditions;}
public java.util.List e(){return exits;}
'''
    for letter, field in [('o','enabled'),('p','explicit'),('q','executed')]:
        bean += f'public boolean {name(letter)}(){{return {field};}}\n'
    # Deliberately keep overlapping names: old r()/new s() is a different boolean.
    bean += f'public boolean {name("r")}(){{return !enabled;}}\n'
    for letter, field in [('s','actions'),('t','conditions'),('y','exits')]:
        bean += f'public void {name(letter)}(java.util.List v){{{field}=v;}}\n'
    bean += f'public void {name("D")}(int v){{state=v;}}'+'}'
    write(folder, 'com.miui.autotask.bean.r', bean)
    classes = folder/'classes'
    run(JAVA/'javac', '--release', '8', '-encoding','UTF-8','-d',classes,*folder.rglob('*.java'))
    return classes


def main(argv=None):
    global OUT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output")
    args = parser.parse_args(argv)
    for tool in ("java.exe", "javac.exe"):
        if not (JAVA / tool).is_file():
            parser.error("Missing required Java tool: " + str(JAVA / tool))
    try:
        OUT = create_output(args.output)
    except (ValueError, OSError) as exc:
        parser.error(str(exc))
    print("Scope: synthetic hosts/runtime doubles; Java serialization codec, NOT Gson/JSON or device validation.")
    old = fixtures(False)
    new = fixtures(True)
    deps = OUT/'dependencies'
    write(deps,'android.text.TextUtils','''package android.text; public class TextUtils {
    public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}
    public static boolean equals(CharSequence a,CharSequence b){return java.util.Objects.equals(a,b);}}''')
    write(deps,'android.R','package android; public final class R {public static class drawable {public static int ic_menu_recent_history=1;}}')
    write(deps,PKG+'.inject.InjectUi','package '+PKG+'.inject; public class InjectUi { public static int[] icons(String s,int n){return new int[]{1,2,3};}}')
    write(deps,PKG+'.inject.FirstAppRuntime','package '+PKG+'.inject; public class FirstAppRuntime {public static boolean evaluate(FirstAppConditionItem i){return true;}}')
    write(deps,PKG+'.inject.AppUsageRuntime','package '+PKG+'.inject; public class AppUsageRuntime {public static String title(){return "";} public static String summary(AppUsageConditionItem i){return "";} public static boolean evaluate(AppUsageConditionItem i){return true;}}')
    write(deps,PKG+'.inject.ActionChainRuntime','package '+PKG+'.inject; public class ActionChainRuntime {public static String title(){return "";} public static String summary(ActionChainResultItem i){return "";} public static int icon(int i){return i;} public static void play(ActionChainResultItem i){}}')
    write(deps,PKG+'.inject.ThenRuntime','package '+PKG+'.inject; public class ThenRuntime {public static int restored;public static String title(){return "";} public static String summary(ThenResultItem i){return "";} public static int icon(int i){return i;} public static void execute(ThenResultItem i){} public static void restore(ThenResultItem i){restored++;}}')
    write(deps,PKG+'.inject.InvisibleModeRuntime','package '+PKG+'.inject; public class InvisibleModeRuntime {public static boolean applied; public static String title(){return "";} public static String summary(boolean v){return "";} public static int icon(){return 0;} public static void apply(boolean v){applied=v;}}')
    write(deps,PKG+'.inject.DeviceActionRuntime','package '+PKG+'.inject; public class DeviceActionRuntime {public static boolean restored; public static String title(String s){return s;} public static String summary(DeviceActionResultItem i){return "";} public static int icon(String s,int i){return i;} public static void execute(DeviceActionResultItem i, boolean b){restored=b;}}')
    write(deps,PKG+'.inject.ThenActionCodec','''package '''+PKG+'''.inject; public class ThenActionCodec {
    public static String writeValue(Object value){try{java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();new java.io.ObjectOutputStream(b).writeObject(value);return java.util.Base64.getEncoder().encodeToString(b.toByteArray());}catch(Exception e){throw new RuntimeException(e);}}
    public static <T> T readValue(String value,Class<T> cls){try{Object src=new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(value))).readObject();if(cls.isInstance(src))return cls.cast(src);T dst=cls.newInstance();for(Class<?> c=src.getClass();c!=null;c=c.getSuperclass())for(java.lang.reflect.Field f:c.getDeclaredFields()){if(java.lang.reflect.Modifier.isStatic(f.getModifiers()))continue;f.setAccessible(true);f.set(dst,f.get(src));}return dst;}catch(Exception e){throw new RuntimeException(e);}}}''')
    production = ['ModelCompat.java','FirstAppKeys.java'] + ['inject/'+n+'.java' for n in [
        'ActionChainResultItem','AppUsageConditionItem','FirstAppConditionItem',
        'FirstStartAppConditionItem','FirstLeaveAppConditionItem','InvisibleModeResultItem',
        'ThenResultItem','ThenGroup','ThenAction','DeviceActionResultItem','EmailConfig',
        'TimePeriodExitConditionItem','ManagedTimeConditionItem','TimeExitRuntime']]
    classes = OUT/'production-compiled-against-old'
    run(JAVA/'javac','--release','8','-encoding','UTF-8','-cp',old,'-d',classes,
        *deps.rglob('*.java'),*(SRC/n for n in production))
    probe = write(OUT/'probe','ModelCompatTest','''
    import java.util.*;
    import com.miui.autotask.taskitem.*;
    import com.miui.autotask.bean.r;
    import io.github.codecodegogogo.HyperosAutoTaskPlus.*;
    import io.github.codecodegogogo.HyperosAutoTaskPlus.inject.*;
    public class ModelCompatTest {
     static int checks;
     static void ok(boolean b){if(!b)throw new AssertionError("check "+checks); checks++;}
     public static void main(String[] args) throws Exception {
      TaskItem t=new TaskItem(); ModelCompat.uuid(t,"owner"); ModelCompat.channel(t,"other-channel");
      ModelCompat.instanceId(t,"instance"); ModelCompat.checked(t,true);
      ok("owner".equals(t.j()));ok("other-channel".equals(t.taskChannel));ok("instance".equals(t.d()));ok(t.k());
      ModelCompat.restore(t);ok(t.restores==1);ok(!ModelCompat.overridesRestore(t));
      for(int mask=0;mask<8;mask++) { r bean=new r();bean.enabled=(mask&1)!=0;bean.explicit=(mask&2)!=0;bean.executed=(mask&4)!=0;
       ok(ModelCompat.enabled(bean)==bean.enabled);ok(ModelCompat.explicitExit(bean)==bean.explicit);ok(ModelCompat.executed(bean)==bean.executed);
       List a=new ArrayList(),b=new ArrayList(),e=new ArrayList();ModelCompat.actions(bean,a);ModelCompat.conditions(bean,b);ModelCompat.exits(bean,e);
       ok(bean.a()==a&&bean.b()==b&&bean.e()==e);ModelCompat.state(bean,2);ok(bean.state==2);
      }
      CustomTimeConditionItem time=new CustomTimeConditionItem();
      ok(ModelCompat.timeType(time)==2);ok(ModelCompat.startTime(time)==540);ok(ModelCompat.endTime(time)==1080);ok(ModelCompat.excludeTime(time)==3);
      ModelCompat.timeType(time,1);ModelCompat.startTime(time,600);ModelCompat.endTime(time,900);ModelCompat.excludeTime(time,7);
      Object repeat=ModelCompat.repeat(time);ModelCompat.repeat(time,repeat);
      ok(time.timeType==1&&time.startTime==600&&time.endTime==900&&time.excludeTime==7&&time.repeat==repeat);
      AppUsageConditionItem app=new AppUsageConditionItem();ok(app.matches("one")&&app.matches("two"));ok(app.l());
      ok(app.selectedPackages().equals(Arrays.asList("one","two")));ok(app.appNamesSummary().contains("One"));
      FirstAppConditionItem first=new FirstStartAppConditionItem();ok(first.matches("one")&&first.matches("two"));ok(first.g().contains("One"));
      ok(ModelCompat.address(new AddressTaskItem()).equals("address"));
      DefaultTaskItem row=new DefaultTaskItem();ModelCompat.defaultRow(row,true);ok(row.empty);
      InvisibleModeResultItem sw=new InvisibleModeResultItem();ModelCompat.switchValue(sw,true);ok(ModelCompat.switchValue(sw)&&ModelCompat.switchIndex(sw)==0);
      sw.n();ok(InvisibleModeRuntime.applied);ModelCompat.restore(sw);ok(!InvisibleModeRuntime.applied);
      ok(ModelCompat.overridesRestore(sw));
      ThenResultItem then=new ThenResultItem();ModelCompat.uuid(then,"clone-owner");ModelCompat.channel(then,"channel");ModelCompat.checked(then,true);
      ThenResultItem copy=then.copy();ok(copy.j().equals("clone-owner")&&copy.k()&&copy.taskChannel.equals("channel"));
      TaskItem asNative=then;HostDispatch.restore(asNative);ok(ThenRuntime.restored==1);
      DeviceActionResultItem audio=new DeviceActionResultItem(FirstAppKeys.KEY_AUDIO_RECORD_RESULT);ModelCompat.restore(audio);ok(DeviceActionRuntime.restored);
      ModelCompat.restore(new ActionChainResultItem());
      time.timeType=2;time.startTime=540;time.endTime=1080;ModelCompat.uuid(time,"time-owner");
      List<TaskItem> cond=new ArrayList<>(),exits=new ArrayList<>();cond.add(time);
      ok(TimeExitRuntime.reconcile(cond,exits,false)==3);ok(TimeExitRuntime.hasManagedPeriod(cond));
      ok(exits.size()==1&&exits.get(0).k()&&"time-owner".equals(exits.get(0).j()));
      ok(TimeExitRuntime.allowsTimeExit(cond,exits,true));ModelCompat.checked(exits.get(0),false);
      ok(!TimeExitRuntime.allowsTimeExit(cond,exits,true));exits.clear();ok(TimeExitRuntime.reconcile(cond,exits,true)==0);
      ModelCompat.timeType(cond.get(0),1);ok(TimeExitRuntime.reconcile(cond,exits,true)==1);ok(!TimeExitRuntime.hasTimeRange(cond));
      System.out.println("Model compatibility checks passed: "+checks+" modern="+ModelCompat.modernItem(t));
     }
    }''')
    probe_classes = OUT/'probe-classes'
    run(JAVA/'javac','--release','8','-encoding','UTF-8','-cp',str(classes)+';'+str(old),'-d',probe_classes,probe)
    for host in (old,new):
        run(JAVA/'java','-Xverify:all','-cp',';'.join(map(str,[probe_classes,classes,host])),'ModelCompatTest')


if __name__ == "__main__":
    main()

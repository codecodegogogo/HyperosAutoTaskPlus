"""13.8.1 只读离线契约检查；运行方法和限制见同目录 USAGE.txt。

只用标准库；不导入 decoded 目录中的 Python，不调用 Java/构建/设备/网络。
"""
import sys
sys.dont_write_bytecode = True
import argparse
from dataclasses import dataclass
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'module/src/io/github/codecodegogogo/HyperosAutoTaskPlus'
TIME = 'Lcom/miui/autotask/taskitem/CustomTimeConditionItem;'
ITEM = 'Lcom/miui/autotask/taskitem/TaskItem;'
BEAN = 'Lcom/miui/autotask/bean/r;'
CONTEXT = 'Landroid/content/Context;'
STRING = 'Ljava/lang/String;'
LIST = 'Ljava/util/List;'
MAP = 'Ljava/util/Map;'
CHM = 'Ljava/util/concurrent/ConcurrentHashMap;'
SERVICE = 'Lcom/miui/gamebooster/service/GameBoosterService;'
INFO = 'Lmiui/process/ForegroundInfo;'
INTENT = 'Landroid/content/Intent;'


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def descriptor(name):
    return 'L' + name.replace('.', '/') + ';'


def source(name):
    return (SOURCE / (name + '.java')).read_text(encoding='utf-8-sig')


def strings(text):
    return re.findall(r'"([^"\\]*)"', text)


def candidates(text, name):
    match = re.search(r'\b' + re.escape(name) + r'\s*=\s*\{([^}]+)\}', text)
    require(match, '无法解析候选数组 ' + name)
    return strings(match[1])


@dataclass
class Method:
    name: str
    signature: str
    flags: frozenset
    body: str

    @property
    def ref(self):
        return self.name + self.signature


class Smali:
    def __init__(self, text):
        header = re.search(r'^\.class (?:(.*?) )?(L[^;]+;)$', text, re.M)
        require(header, 'smali 缺少 class 声明')
        self.name = header[2]
        self.flags = frozenset((header[1] or '').split())
        parent = re.search(r'^\.super (L[^;]+;)$', text, re.M)
        self.parent = parent[1] if parent else None
        self.methods = []
        for match in re.finditer(r'^\.method ([^\n]+)\n(.*?)^\.end method', text, re.M | re.S):
            declaration = match[1].split()
            signature = re.fullmatch(r'([^()]+)(\([^)]*\).+)', declaration[-1])
            require(signature, '不能解析 method ' + match[1])
            self.methods.append(Method(signature[1], signature[2], frozenset(declaration[:-1]), match[2]))
        self.fields = {}
        for match in re.finditer(r'^\.field ([^\n]+)', text, re.M):
            declaration = match[1].split(' = ')[0].split()
            name, kind = declaration[-1].split(':', 1)
            self.fields[name] = (kind, frozenset(declaration[:-1]))

    def exact(self, name, signature):
        return next((m for m in self.methods if m.name == name and m.signature == signature), None)


class Host:
    """只按明确类名访问 smali 根目录，不递归扫描无关文件或凭据。"""
    def __init__(self, directory):
        self.directory = Path(directory).resolve()
        self.roots = sorted(p for p in self.directory.glob('smali*') if p.is_dir())
        require(self.roots, 'decoded 目录内没有 smali* 子目录')
        self.cache = {}

    def get(self, name):
        if name not in self.cache:
            require(re.fullmatch(r'L[\w/$]+;', name), '非法类描述符 ' + name)
            paths = [root / (name[1:-1] + '.smali') for root in self.roots]
            paths = [p for p in paths if p.is_file()]
            require(len(paths) <= 1, '重复定义 ' + name)
            cls = Smali(paths[0].read_text(encoding='utf-8-sig')) if paths else None
            # Windows 文件系统不区分大小写；Z1/I0 不得误认为 z1/i0。
            if cls and cls.name != name:
                cls = None
            self.cache[name] = cls
        return self.cache[name]

    def need(self, name):
        cls = self.get(name)
        require(cls, '缺少类 ' + name)
        return cls

    def chain(self, cls):
        seen = set()
        while cls and cls.name not in seen:
            seen.add(cls.name)
            yield cls
            cls = self.get(cls.parent) if cls.parent else None

    def field(self, cls, name, kind):
        return any(c.fields.get(name, (None,))[0] == kind for c in self.chain(cls))

    def resolve(self, cls, names, signature):
        # 对齐 HookUtils：先按名称+参数找声明（含父类），再校验返回值；
        # 所有名称失配后，每层独立唯一兜底；歧义时立即返回 None。
        params = signature.split(')')[0] + ')'
        for name in names:
            for current in self.chain(cls):
                found = next((m for m in current.methods if m.name == name
                              and m.signature.startswith(params)), None)
                if found:
                    if found.signature == signature:
                        return found
                    break
        for current in self.chain(cls):
            found = [m for m in current.methods if m.signature == signature
                     and not m.flags.intersection({'synthetic', 'bridge'})]
            if len(found) > 1:
                return None
            if found:
                return found[0]
        return None


def must_method(cls, name, signature, static=None):
    method = cls.exact(name, signature)
    require(method, cls.name + ' 缺少 ' + name + signature)
    if static is not None:
        require(('static' in method.flags) == static, cls.name + ' 静态性错误 ' + method.ref)
    return method


def has(cls, name, signature):
    return cls.exact(name, signature) is not None


class Compat(unittest.TestCase):
    host = None

    def test_version(self):
        # 只读 apktool 元数据；未执行 YAML 中任何内容。
        metadata = self.host.directory / 'apktool.yml'
        text = metadata.read_text(encoding='utf-8-sig')
        self.assertRegex(text, r'versionName:\s*[\'\"]?13\.8\.1-261023\.0\.1[\'\"]?\s*(?:\n|$)')

    def test_target_candidates_and_validators(self):
        text = source('TargetResolver')
        expected = {'FACTORY': 'l6.h2', 'EDITOR': 'l6.f2', 'ENGINE': 'g6.n', 'ADAPTER': 'd6.v'}
        for group, proven in expected.items():
            with self.subTest(group=group):
                names = candidates(text, group)
                self.assertIn(proven, names)
                cls = self.host.need(descriptor(proven))
                self.assertTrue(self.valid_target(group, cls), group + ' 已证实类未通过签名约束')
                selected = next((name for name in names if self.host.get(descriptor(name))
                                 and self.valid_target(group, self.host.get(descriptor(name)))), None)
                self.assertEqual(selected, proven, '更早候选误命中其它职责类')

    def valid_target(self, group, cls):
        # 纯静态镜像 TargetResolver 的签名谓词，不执行 Java 反射。
        if group == 'FACTORY':
            return all(has(cls, n, s) for n, s in [('h', '(' + STRING + ')Ljava/lang/Class;'),
                       ('B', '(' + STRING + ')' + ITEM), ('j', '()' + MAP)])
        if group == 'ENGINE':
            if cls.name == 'Lg6/n;':
                return all(has(cls, n, s) for n, s in [('u', '(' + ITEM + ')V'),
                           ('q1', '(' + STRING + LIST + ')V'), ('P', '(' + CHM + ')V')])
            return all(any(has(cls, n, s) for n in names) for names, s in [
                (['p', 't'], '(' + ITEM + ')V'), (['b1', 'd1', 'o1'], '(' + STRING + LIST + ')V'),
                (['K', 'O'], '(' + CHM + ')V')])
        if group == 'EDITOR':
            for name in ['F0', 'G0']:
                valid = False
                for method in cls.methods:
                    match = re.fullmatch(r'\(' + re.escape(CONTEXT + ITEM) + r'(L[^;]+;)I\)V', method.signature)
                    if method.name != name or not match or 'static' not in method.flags or method.flags.intersection({'synthetic', 'bridge'}):
                        continue
                    callback = self.host.need(match[1])
                    if name == 'F0':
                        valid |= 'interface' in callback.flags and has(callback, 'a', '(I)V')
                    else:
                        valid |= has(callback, 'notifyItemChanged', '(I)V')
                if not valid:
                    return False
            return True
        holder = self.host.get(cls.name[:-1] + '$c;')
        return bool(holder and self.host.field(cls, 'a', LIST) and self.host.field(cls, 'e', 'Z')
                    and any(has(cls, n, '(' + holder.name + 'I)V') for n in ['o', 'm', 'onBindViewHolder']))

    def test_macro_explicit_version_and_exact_targets(self):
        text = source('MacroForegroundHook')
        self.assertRegex(text, r'VERSION_13_8_1\s*=\s*"13\.8\.1-261023\.0\.1"')
        self.assertIn('VERSION_13_8_1.equals(version)', text)
        self.assertIn('if (!version136 && !version138)', text)
        self.assertIn('process, version138)', text)
        self.assertIn('cls.getDeclaredMethod(name, args)', text)  # 此路径有意禁止跨名称兜底
        env = {'BASE': 'com.miui.gamebooster.service.'}
        # 仅解释本路径中的字符串表达式，绝不 eval Java 或输入文件。
        def expression(value):
            value = value.strip()
            match = re.fullmatch(r'BASE\s*\+\s*\((.*)\)', value)
            if match:
                return env['BASE'] + expression(match[1])
            match = re.fullmatch(r'version138\s*\?\s*"([^"]+)"\s*:\s*"[^"]+"', value)
            if match:
                return match[1]
            if re.fullmatch(r'"[^"]+"', value):
                return value[1:-1]
            if value.startswith('BASE + '):
                return env['BASE'] + expression(value[7:])
            require(value in env, '不支持的 Java 表达式 ' + value)
            return env[value]
        for name, value in re.findall(r'String (\w+) = ([^;]+);', text):
            if 'version138 ?' in value:
                env[name] = expression(value)
        classes = {}
        for name, value in re.findall(r'Class<\?> (\w+) = loader.loadClass\((.*?)\);', text):
            desc = descriptor(expression(value))
            # 外部框架类型只保留描述符，不能要求 APK 自带框架声明。
            classes[name] = desc if desc == INFO else self.host.need(desc)
        # loader.loadClass(...) 内联使用以及所有 exact(...) 调用均从正式源码读取。
        types = {'boolean': 'Z', 'void': 'V', 'int': 'I', 'String': STRING,
                 'Context': CONTEXT, 'Intent': INTENT}
        def kind(token):
            token = token.strip()
            if token.endswith('.class'):
                require(token[:-6] in types, '未建模 Java 类型 ' + token)
                return types[token[:-6]]
            require(token in classes, '未建模类变量 ' + token)
            cls = classes[token]
            return cls if isinstance(cls, str) else cls.name
        calls = re.findall(r'\b(\w+)\s*= exact\((.*)\);', text)
        expected = {
            'platform': ('Lda/b;', 'f', '(Z)Z'),
            'folded': ('Lcom/miui/gamebooster/utils/c0;', 'd', '()Z'),
            'foldBlocked': ('Lcom/miui/gamebooster/utils/c0;', 'c', '(' + CONTEXT + ')Z'),
            'ready': ('Ll8/b;', 'e', '(' + CONTEXT + ')Z'),
            'noUsingMacro': ('Lda/b;', 'd', '(' + CONTEXT + STRING + ')Z'),
            'foreground': (descriptor(env['BASE'] + 'a1'), 'e', '()' + INFO),
            'eligibility': ('Lda/b;', 'h', '(' + CONTEXT + STRING + 'Z)Z'),
            'start': ('Lda/b;', 'k', '(' + CONTEXT + STRING + 'IZ)V'),
            'stop': ('Lda/b;', 'l', '(' + CONTEXT + ')V'),
            'changed': (descriptor(env['BASE'] + 'GameBoosterService$c'), 'onForegroundInfoChanged', '(' + INFO + ')Z'),
            'exit': (SERVICE, 'v0', '()V'),
            'destroy': (SERVICE, 'onDestroy', '()V'),
            'receive': (descriptor(env['BASE'] + 'GameBoosterService$j'), 'onReceive', '(' + CONTEXT + INTENT + ')V'),
            'dockCleanup': (descriptor(env['BASE'] + 'DockWindowManagerService'), 'd2', '()V'),
            'dockExit': (descriptor(env['BASE'] + 'DockWindowManagerService'), 'J0', '(I)V'),
            'dockPackage': (descriptor(env['BASE'] + 'DockWindowManagerService'), 'L0', '()' + STRING),
        }
        self.assertCountEqual([target for target, _ in calls], expected,
                              'exact 必检目标集合不完整或重复')
        for target, call in calls:
            with self.subTest(target=target, call=call):
                match = re.match(r'loader.loadClass\((.*?)\),\s*(.*)', call)
                if match:
                    owner = self.host.need(descriptor(expression(match[1])))
                    tokens = match[2].split(',')
                else:
                    tokens = call.split(',')
                    owner = classes[tokens.pop(0).strip()]
                name = expression(tokens.pop(0))
                result = kind(tokens.pop(0))
                signature = '(' + ''.join(kind(t) for t in tokens) + ')' + result
                self.assertEqual((owner.name, name, signature), expected[target])
                method = must_method(owner, name, signature)
                if target == 'exit':
                    # 验证所选退出方法把 0x74 交给消息发送链，而非刷新游戏列表的 s0。
                    self.assertRegex(method.body, r'const/16\s+(\w+), 0x74\s+invoke-direct \{p0, \1\}, ' + re.escape(SERVICE) + r'->L0\(I\)V')
                    send = must_method(owner, 'L0', '(I)V')
                    self.assertIn('invoke-direct {p0, p1, v0, v1}, ' + SERVICE + '->M0(IJ)V', send.body)
                    enqueue = must_method(owner, 'M0', '(IJ)V')
                    self.assertIn('invoke-virtual {v0, p1}, Landroid/os/Handler;->sendEmptyMessage(I)Z', enqueue.body)
                if name in [env['platformName'], env['eligibilityName'], env['startName'], env['stopName'], 'd'] or owner.name in [descriptor('com.miui.gamebooster.utils.c0'), descriptor(env['macroGateClass']), descriptor(env['BASE'] + 'a1')]:
                    self.assertIn('static', method.flags)
        callback = classes['callback']
        self.assertEqual(callback.fields['a'][0], SERVICE)
        receive = must_method(classes['receiver'], 'onReceive', '(' + CONTEXT + INTENT + ')V')
        self.assertIn('android.intent.action.SCREEN_OFF', receive.body)
        # ForegroundInfo 属于厂商 framework，decoded 不一定包含，存在时才校验。
        info = self.host.get(INFO)
        if info:
            self.assertEqual(info.fields['mForegroundPackageName'][0], STRING)
            self.assertEqual(info.fields['mForegroundUid'][0], 'I')
        else:
            print('框架待验：decoded 未提供 miui.process.ForegroundInfo；包名与 UID 字段需设备/框架验证。')

    def test_static_model_source_guards(self):
        # 静态镜像不是 Java 执行。正式代码关键谓词变化时必须显式复核镜像。
        compact = lambda text: re.sub(r'\s+', '', text)
        resolver = compact(source('TargetResolver'))
        for fragment in [
            'hasMethod(cls, "h", Class.class, String.class)',
            'hasMethod(cls, "B", taskItem, String.class)', 'hasMethod(cls, "j", Map.class)',
            '"g6.n".equals(cls.getName()) ? hasMethod(cls, "u", void.class, taskItem)',
            'hasMethod(cls, "q1", void.class, String.class, List.class)',
            'hasMethod(cls, "P", void.class, ConcurrentHashMap.class)',
            'p.length == 4 && p[0] == Context.class && p[1] == taskItem && p[3] == int.class',
            'p[2].isInterface() && hasMethod(p[2], "a", void.class, int.class)',
            'hasMethod(p[2], "notifyItemChanged", void.class, int.class)',
            '!hasField(cls, "a", List.class)', '!hasField(cls, "e", boolean.class)',
            'hasMethod(cls, "onBindViewHolder", void.class, holder, int.class)',
            'method.getReturnType() == returnType',
        ]:
            self.assertIn(compact(fragment), resolver, 'TargetResolver 谓词变化，请复核静态模型')
        utils = compact(source('HookUtils'))
        for fragment in ['for (String name : names)', 'findDeclaredMethod(cls, name, params)',
                         'm.getReturnType() == returnType', 'm.isSynthetic() || m.isBridge()',
                         '!java.util.Arrays.equals(m.getParameterTypes(), params)',
                         'if (found != null)', 'return null;', 'current = current.getSuperclass()']:
            self.assertIn(compact(fragment), utils, 'HookUtils 变化，请复核兜底模型')

    def test_cta_signatures(self):
        text = source('CtaBypassHook')
        self.assertIn('for (String name : CLASSES)', text)
        self.assertIn('!Modifier.isStatic(check.getModifiers())', text)
        self.assertIn('check.getReturnType() != boolean.class', text)
        self.assertIn('write.getReturnType() != void.class', text)
        # 对齐生产顺序：D 要求静态；W 生产只检查参数与返回值，不要求静态。
        selected = None
        trace = []
        for name in candidates(text, 'CLASSES'):
            cls = self.host.get(descriptor(name))
            check = cls.exact('D', '()Z') if cls else None
            write = cls.exact('W', '(Z)V') if cls else None
            matches = check is not None and 'static' in check.flags and write is not None
            trace.append((name, bool(matches)))
            if matches:
                selected = name
                break
        self.assertEqual(selected, 'zi.z', 'CTA 首个有效候选错误，实际顺序/命中：' + repr(trace))
        self.assertIn('getDeclaredMethod("D")', text)
        self.assertIn('getDeclaredMethod("W", boolean.class)', text)
        self.assertIn('isTaskManagerConsentCaller(Thread.currentThread().getStackTrace())', text)
        self.assertIn('com.miui.securityscan.MainFragment', text)
        self.assertIn('"N1".equals(method)', text)
        self.assertIn('com.miui.autotask.activity.AddBaseActivity', text)
        self.assertIn('"acquireCTAPermissionsForResult".equals(method)', text)
        self.assertIn('return autoTaskActivity && baseCta;', text)

    def time_selection(self, variable):
        text = source('TimeExitEngineHook')
        self.assertRegex(text, r'(?m)^\s*boolean\s+version138\s*=\s*"g6\.n"\.equals\(engine\.getName\(\)\);')
        # 只捕获新版数组；旧版数组只能参与语法匹配，不进入候选列表。
        match = re.search(r'Method\s+' + re.escape(variable) +
                          r'\s*=\s*HookUtils\.findMethod\(engine,\s*version138\s*\?\s*'
                          r'new String\[\]\{([^}]+)\}\s*:\s*new String\[\]\{[^}]+\},'
                          r'\s*(\w+)\.class,\s*([^;]+)\);', text)
        require(match, '无法解析 TimeExitEngineHook.' + variable)
        kinds = {'void': 'V', 'boolean': 'Z', 'time': TIME, 'bean': BEAN, 'item': ITEM,
                 'address': 'Lcom/miui/autotask/taskitem/AddressTaskItem;', 'String.class': STRING, 'List.class': LIST, 'boolean.class': 'Z'}
        signature = '(' + ''.join(kinds[t.strip()] for t in match[3].split(',')) + ')' + kinds[match[2]]
        cls = self.host.need('Lg6/n;')
        return self.host.resolve(cls, strings(match[1]), signature)

    def test_time_all_selected_signatures(self):
        for name in ['schedule', 'nextStart', 'expired', 'dispatch', 'load', 'register', 'registerAddress', 'unregister']:
            with self.subTest(target=name):
                self.assertIsNotNone(self.time_selection(name), name + ' 无法按名称或唯一签名解析')

    def test_time_schedule_role_and_call_chain(self):
        cls = self.host.need('Lg6/n;')
        signature = '(' + TIME + ')V'
        reset = must_method(cls, 'y', signature)
        start = must_method(cls, 'x', signature)
        self.assertIn('addNextResetAlarm endTime', reset.body)
        self.assertIn('addNextAlarm day', start.body)
        # 日志文本不是唯一证据：检查 end-time getter、PendingIntent 工厂和实际闹钟调用链。
        self.assertIn(TIME + '->v()I', reset.body)
        self.assertIn('Lg6/n;->E0(' + STRING + ')Landroid/app/PendingIntent;', reset.body)
        self.assertIn('Lg6/n;->t(JLandroid/app/PendingIntent;)V', reset.body)
        factory = must_method(cls, 'E0', '(' + STRING + ')Landroid/app/PendingIntent;')
        self.assertIn('OperationListCollectService;->J(', factory.body)
        alarm = must_method(cls, 't', '(JLandroid/app/PendingIntent;)V')
        self.assertIn('Landroid/app/AlarmManager;->', alarm.body)
        recovery = must_method(cls, 'z', '(' + BEAN + 'Z)V')
        self.assertIn('find executed time condition task', recovery.body)
        self.assertIn('Lg6/n;->y' + signature, recovery.body)
        selected = self.time_selection('schedule')
        self.assertIsNotNone(selected)
        self.assertEqual(selected.ref, reset.ref,
                         '同签名不同职责误接：schedule 实际选中 ' + selected.ref + '，应为重置闹钟 ' + reset.ref)

    def test_time_dispatch_role(self):
        service = self.host.need('Lcom/miui/ai/service/OperationListCollectService;')
        command = must_method(service, 'onStartCommand', '(' + INTENT + 'II)I')
        # 限定同一个 switch 分支，而非在整份 smali 中各搜一个字符串。
        blocks = re.split(r'^\s*:[^\s]+\s*$', command.body, flags=re.M)
        blocks = [block for block in blocks if 'TYPE_MEET_EXIT_TIME_CONDITION' in block]
        self.assertEqual(len(blocks), 1)
        refs = re.findall(r'Lg6/n;->(\w+)\(Ljava/lang/String;\)V', blocks[0])
        self.assertEqual(refs, ['q0'])
        selected = self.time_selection('dispatch')
        self.assertIsNotNone(selected)
        self.assertEqual(selected.name, refs[0], 'dispatch 命中同签名但非时间退出分发的方法')

    def test_time_other_roles(self):
        expectations = {'nextStart': ('x', '(' + TIME + ')V'), 'expired': ('a1', '(' + TIME + ')Z'),
                        'load': ('z', '(' + BEAN + 'Z)V'), 'register': ('u', '(' + ITEM + ')V'),
                        'registerAddress': ('v', '(Lcom/miui/autotask/taskitem/AddressTaskItem;)V'),
                        'unregister': ('q1', '(' + STRING + LIST + ')V')}
        for target, (name, signature) in expectations.items():
            with self.subTest(target=target):
                expected = must_method(self.host.need('Lg6/n;'), name, signature)
                selected = self.time_selection(target)
                self.assertIsNotNone(selected, target + ' 不可解析')
                self.assertEqual(selected.ref, expected.ref, target + ' 职责误接')


class ResolverSelfTests(unittest.TestCase):
    def test_unique_renaming_and_ambiguity(self):
        host = object.__new__(Host)
        host.cache = {}
        cls = Smali('.class public Ltest/A;\n.method private renamed(I)V\n return-void\n.end method\n')
        self.assertEqual(host.resolve(cls, ['old'], '(I)V').name, 'renamed')
        cls.methods.append(Method('another', '(I)V', frozenset(), ''))
        self.assertIsNone(host.resolve(cls, ['old'], '(I)V'))
        self.assertEqual(host.resolve(cls, ['another'], '(I)V').name, 'another')
        cls.methods[0].flags = frozenset({'synthetic'})
        self.assertEqual(host.resolve(cls, ['old'], '(I)V').name, 'another')

    def test_inheritance_and_wrong_return_shadow(self):
        host = object.__new__(Host)
        parent = Smali('.class public Ltest/P;\n.method public old(I)V\n return-void\n.end method\n')
        child = Smali('.class public Ltest/C;\n.super Ltest/P;\n.method public old(I)Z\n return v0\n.end method\n')
        host.cache = {parent.name: parent}
        # named pass sees wrong return in child; signature fallback reaches parent.
        self.assertEqual(host.resolve(child, ['old'], '(I)V').ref, 'old(I)V')

    def test_same_name_wrong_role_is_not_fixed_by_signature(self):
        host = object.__new__(Host)
        cls = Smali('.class public Ltest/A;\n.method private x(I)V\n const-string v0, "start"\n.end method\n.method private y(I)V\n const-string v0, "reset"\n.end method\n')
        selected = host.resolve(cls, ['t', 'x'], '(I)V')
        self.assertEqual(selected.name, 'x')
        self.assertNotIn('reset', selected.body)


def main():
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, 'reconfigure'):
            stream.reconfigure(encoding='utf-8')
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--decoded', type=Path, help='用户提供的 13.8.1 apktool decoded 根目录（只读）')
    parser.add_argument('--self-test', action='store_true', help='仅运行内存解析器/兜底回归，无需宿主文件')
    args = parser.parse_args()
    require(sys.flags.isolated, '必须使用 python -I 执行以隔离外部导入路径')
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(ResolverSelfTests)
    if not args.self_test:
        if not args.decoded:
            parser.error('必须指定 --decoded，或使用 --self-test')
        Compat.host = Host(args.decoded)
        suite.addTests(unittest.defaultTestLoader.loadTestsFromTestCase(Compat))
    return 0 if unittest.TextTestRunner(verbosity=2).run(suite).wasSuccessful() else 1


if __name__ == '__main__':
    sys.exit(main())

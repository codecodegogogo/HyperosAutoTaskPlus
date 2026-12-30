param([string]$BatchName = ('{0}_信号与网络切换_{1}' -f (Get-Date -Format 'yyyy-MM-dd_HHmmss'), [Guid]::NewGuid().ToString('N').Substring(0,6)))
$ErrorActionPreference = 'Stop'
$OutputEncoding = [Text.UTF8Encoding]::new($false)
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
$projectRoot = Split-Path $PSScriptRoot -Parent
if ($BatchName -notmatch '^[\p{L}\p{N}_.-]+$' -or $BatchName -in @('.', '..')) { throw '批次名必须是普通目录名' }
$batch = Join-Path (Join-Path $projectRoot '草稿') $BatchName
if (Test-Path -LiteralPath $batch) { throw '批次已存在，请使用新批次名；保留旧产物' }
$jdk = 'D:\Environment\java\bin'
$jadx = 'D:\Environment\jadx\lib\jadx-1.5.6-all.jar'
$android = Join-Path $projectRoot 'build\libs\android-4.1.1.4.jar'
$xposed = Join-Path $projectRoot 'build\libs\xposed-api-82.jar'
$aapt = Join-Path $projectRoot 'build\tools\aapt2.exe'
$python = 'D:\Environment\python\python.exe'
foreach ($tool in @($jadx,$android,$xposed,$aapt,$python,"$jdk\javac.exe","$jdk\java.exe")) {
    if (-not (Test-Path -LiteralPath $tool -PathType Leaf)) { throw "缺少现有构建工具：$tool" }
}
New-Item -ItemType Directory -Path $batch | Out-Null
foreach ($name in @('stubs','product','tests','signal-host','shadows','ui','time','mute','dex','apk','logs','tmp','home')) {
    New-Item -ItemType Directory -Path (Join-Path $batch $name) | Out-Null
}
$started = [DateTimeOffset]::Now
$steps = [Collections.Generic.List[object]]::new()
$originalTemp = $env:TEMP; $originalTmp = $env:TMP
$env:TEMP = Join-Path $batch 'tmp'; $env:TMP = $env:TEMP
$javaOptions = @("-Djava.io.tmpdir=$env:TEMP", "-Duser.home=$(Join-Path $batch 'home')", '-XX:-UsePerfData',
    '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8')
$javacOptions = @($javaOptions | ForEach-Object { '-J' + $_ })
function Invoke-Checked([string]$Name, [string]$Tool, [string[]]$ToolArguments) {
    $log = Join-Path $batch "logs\$Name.log"
    if (Test-Path -LiteralPath $log) { throw "日志已存在：$log" }
    $begin = [DateTimeOffset]::Now
    & $Tool @ToolArguments 2>&1 | Tee-Object -FilePath $log | Out-Host
    $code = $LASTEXITCODE
    $steps.Add([pscustomobject]@{name=$Name;started=$begin.ToString('o');exitCode=$code;log=$log})
    if ($code -ne 0) { throw "$Name 失败，退出码 $code" }
}
$failure = $null
try {
    $stubs = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'module\stubs') -Recurse -Filter '*.java' | ForEach-Object FullName)
    $sources = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'module\src') -Recurse -Filter '*.java' | ForEach-Object FullName)
    $product = Join-Path $batch 'product'
    $stubPath = Join-Path $batch 'stubs'
    Invoke-Checked 'compile-stubs' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8','-cp',$android,'-d',$stubPath) + $stubs)
    Invoke-Checked 'compile-product' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8','-cp',"$android;$xposed;$stubPath",'-d',$product) + $sources)
    $classPath = "$product;$stubPath;$android;$jadx"
    $testPath = Join-Path $batch 'tests'
    $signalHost = Join-Path $batch 'signal-host'
    Invoke-Checked 'compile-sim-fixture' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8',
            '-d',$signalHost,(Join-Path $PSScriptRoot 'sim\SubscriptionManager.java')))
    $testSources = @(Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' | Where-Object Name -ne 'SmtpClientTest.java' | ForEach-Object FullName)
    Invoke-Checked 'compile-tests' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8','-cp',"$signalHost;$classPath",'-d',$testPath) + $testSources)
    $testPackage = 'io.github.codecodegogogo.HyperosAutoTaskPlus.inject.'
    foreach ($test in @('DeviceActionTest','SmsMessageTest','SmsSentHistoryTest','MmsPduTest','EmailConfigTest',
            'UnlockFailureTest','AppUsageConditionTest','ActionChainTest','ThenExecutionTest','MobileNetworkAccessTest','ModuleUpdatePolicyTest')) {
        $runtimeClasspath = if ($test -eq 'MobileNetworkAccessTest') { "$signalHost;$testPath;$classPath" } else { "$testPath;$classPath" }
        Invoke-Checked $test "$jdk\java.exe" ($javaOptions + @('-cp',$runtimeClasspath,($testPackage + $test)))
    }
    $shadows = Join-Path $batch 'shadows'
    $shadowSources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'shadows') -Recurse -Filter '*.java' | ForEach-Object FullName)
    Invoke-Checked 'compile-shadows' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8','-cp',$classPath,'-d',$shadows) + $shadowSources)
    Invoke-Checked 'AppUsageRuntimeTest' "$jdk\java.exe" ($javaOptions + @('-cp',"$shadows;$testPath;$classPath",($testPackage + 'AppUsageRuntimeTest')))
    $signalHost = Join-Path $batch 'signal-host'
    Invoke-Checked 'compile-signal-host' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8','-cp',$classPath,
            '-d',$signalHost,(Join-Path $PSScriptRoot 'time\TaskItem.java')))
    Invoke-Checked 'SignalConditionTest' "$jdk\java.exe" ($javaOptions + @('-cp',"$signalHost;$shadows;$testPath;$classPath",($testPackage + 'SignalConditionTest')))
    $ui = Join-Path $batch 'ui'
    $uiClassPath = "$classPath;$xposed"
    $uiSources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'ui') -Filter '*.java' | ForEach-Object FullName)
    Invoke-Checked 'compile-ui' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8','-cp',$uiClassPath,'-d',$ui) + $uiSources)
    Invoke-Checked 'TaskSectionCardTest' "$jdk\java.exe" ($javaOptions + @('-cp',"$ui;$testPath;$uiClassPath",'io.github.codecodegogogo.HyperosAutoTaskPlus.TaskSectionCardTest'))
    $time = Join-Path $batch 'time'
    $timeSources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'time') -Filter '*.java' | ForEach-Object FullName)
    Invoke-Checked 'compile-time' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8','-cp',$uiClassPath,
            '-d',$time) + $timeSources + @((Join-Path $PSScriptRoot 'ui\XposedHelpers.java')))
    Invoke-Checked 'TimeExitTest' "$jdk\java.exe" ($javaOptions + @('-cp',"$time;$classPath",($testPackage + 'TimeExitTest')))
    Invoke-Checked 'TimeExitEngineTest' "$jdk\java.exe" ($javaOptions + @('-cp',"$time;$uiClassPath",'io.github.codecodegogogo.HyperosAutoTaskPlus.TimeExitEngineTest'))
    $mute = Join-Path $batch 'mute'
    $muteSources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'mute') -Filter '*.java' | ForEach-Object FullName)
    Invoke-Checked 'compile-mute' "$jdk\javac.exe" ($javacOptions + @('--release','11','-encoding','UTF-8',
            '-cp',$classPath,'-d',$mute) + $muteSources)
    Invoke-Checked 'MuteStateTest' "$jdk\java.exe" ($javaOptions + @('-cp',"$mute;$classPath",($testPackage+'MuteStateTest')))
    $classes = @(Get-ChildItem -LiteralPath $product -Recurse -Filter '*.class' | ForEach-Object { $_.FullName.Replace('\','/') })
    $inputs = Join-Path $batch 'd8-inputs.txt'
    [IO.File]::WriteAllLines($inputs, [string[]]$classes, [Text.UTF8Encoding]::new($false))
    Invoke-Checked 'd8' "$jdk\java.exe" ($javaOptions + @('-cp',$jadx,'com.android.tools.r8.D8','--release','--min-api','29',
            '--lib',$android,'--output',(Join-Path $batch 'dex'),"@$inputs"))
    $resources = Join-Path $batch 'resources.zip'
    Invoke-Checked 'aapt-compile' $aapt @('compile','--dir',(Join-Path $projectRoot 'module\res'),'-o',$resources)
    $apk = Join-Path $batch 'apk\HyperAutoTaskEnhance-signal-unsigned.apk'
    Invoke-Checked 'aapt-link' $aapt @('link','-I',$android,'--manifest',(Join-Path $projectRoot 'module\AndroidManifest.xml'),
            '-A',(Join-Path $projectRoot 'module\assets'),'--min-sdk-version','29','--target-sdk-version','29','-o',$apk,$resources)
    Add-Type -AssemblyName System.IO.Compression
    $archive = [IO.Compression.ZipFile]::Open($apk, [IO.Compression.ZipArchiveMode]::Update)
    try {
        foreach ($dex in @(Get-ChildItem -LiteralPath (Join-Path $batch 'dex') -Filter 'classes*.dex')) {
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $dex.FullName, $dex.Name) | Out-Null
        }
    } finally { $archive.Dispose() }
    Invoke-Checked 'apk-content' $python @('-I','-B',(Join-Path $PSScriptRoot 'hostlink\check_apk_content.py'),$apk)
    Invoke-Checked 'apk-manifest' $aapt @('dump','badging',$apk)
    Get-FileHash -LiteralPath $apk -Algorithm SHA256 | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $batch 'apk-sha256.json') -Encoding utf8
} catch { $failure = $_.Exception.Message; throw }
finally {
    [pscustomobject]@{started=$started.ToString('o');ended=[DateTimeOffset]::Now.ToString('o');failure=$failure;
        signing='UNSIGNED';deviceOperations='NONE';steps=$steps.ToArray()} | ConvertTo-Json -Depth 6 |
        Set-Content -LiteralPath (Join-Path $batch 'result.json') -Encoding utf8
    $env:TEMP = $originalTemp; $env:TMP = $originalTmp
    Write-Host "批次目录：$batch"
}

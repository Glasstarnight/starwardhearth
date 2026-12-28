<#
  一键自检入口（只读，不改任何文件）

  用法：
      powershell -NoProfile -ExecutionPolicy Bypass -File tools\check_all.ps1
      powershell -NoProfile -ExecutionPolicy Bypass -File tools\check_all.ps1 -Full
      powershell -NoProfile -ExecutionPolicy Bypass -File tools\check_all.ps1 -Report

  Fast（默认）：文档一致性 + 代码/数据不变式 + 脚本编码，约 3 秒。
  -Test：Fast + 纯逻辑自测（tools\selftest.ps1）；加 -Overlay 允许临时编译改动文件。
  -Full：Fast + compileJava（唯一能抓类型错误的门；耗时取决于 Gradle 缓存）。

  !! 本文件必须保存为 UTF-8 with BOM !!

  退出码：0 = PASS；1 = 至少一步 FAIL。

  agent 注意：沙箱里 gradlew 会因 GRADLE_USER_HOME（默认在项目外）不可写而失败，
  那是环境限制不是代码问题——此时只跑 Fast，编译交给作者在 IDEA 或获批终端里做。
#>
param([string]$Root, [switch]$Full, [switch]$Test, [switch]$Overlay, [switch]$Report)

$ErrorActionPreference = 'Stop'
if (-not $Root) { $Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path }
$Root = (Resolve-Path $Root).Path

$failed = New-Object 'System.Collections.Generic.List[string]'
$counts = @{}
$total = [Diagnostics.Stopwatch]::StartNew()
$mode = 'Fast'
if ($Test) { $mode = $mode + '+Test' }
if ($Full) { $mode = 'Full'; if ($Test) { $mode = $mode + '+Test' } }

Write-Host ''
Write-Host ('== 星引遥乡自检 ' + $mode + ' ==') -ForegroundColor Cyan

foreach ($step in @(
        @{ Name = '文档一致性'; File = 'check_docs.ps1' },
        @{ Name = '代码 / 数据不变式'; File = 'check_invariants.ps1' })) {

    $path = Join-Path $PSScriptRoot $step.File
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $cli = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $path, '-Root', $Root)
    if ($Report) { $cli += '-Report' }

    $out = & powershell @cli 2>&1
    $out | Out-Host
    $text = @($out) -join "`n"
    $counts[$step.Name] = ([regex]::Matches($text, '\[ ok \]')).Count
    $code = $LASTEXITCODE
    $sw.Stop()

    if ($code -eq 0) {
        Write-Host ('[' + $step.Name + '] ok（' + [math]::Round($sw.Elapsed.TotalSeconds, 1) + 's）') -ForegroundColor DarkGreen
    } else {
        Write-Host ('[' + $step.Name + '] FAIL（' + [math]::Round($sw.Elapsed.TotalSeconds, 1) + 's）') -ForegroundColor Red
        $failed.Add($step.Name)
    }
}

# 脚本编码：5.1 会把无 BOM 的 UTF-8 当 ANSI，中文注释会让整个脚本报假语法错
$badBom = New-Object 'System.Collections.Generic.List[string]'
foreach ($f in @(Get-ChildItem -Path $PSScriptRoot -Filter *.ps1)) {
    $b = [IO.File]::ReadAllBytes($f.FullName)
    if (-not ($b.Length -ge 3 -and $b[0] -eq 0xEF -and $b[1] -eq 0xBB -and $b[2] -eq 0xBF)) { $badBom.Add($f.Name) }
}
if ($badBom.Count -eq 0) {
    Write-Host '[脚本编码] ok（全部 UTF-8 BOM）' -ForegroundColor DarkGreen
} else {
    Write-Host ('[脚本编码] FAIL：' + ($badBom -join ', ') + ' 不是 UTF-8 BOM') -ForegroundColor Red
    $failed.Add('脚本编码')
}

if ($Test) {
    $selftest = Join-Path $PSScriptRoot 'selftest.ps1'
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $cli = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $selftest)
    if ($Overlay) { $cli += '-Overlay' }
    # javac 会把「使用或覆盖了已过时的 API」这类注记写到 stderr。本文件全局是 Stop，
    # 直接把 stderr 并进 2>&1 会让 PowerShell 5.1 抛出 NativeCommandError——编译其实
    # 成功、测试也在跑，整步却被判成脚本崩溃。这里临时放宽，结果仍以退出码为准。
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $out = & powershell @cli 2>&1
    $ErrorActionPreference = $prevEap
    $out | Out-Host
    $m = [regex]::Match((@($out) -join "`n"), 'RESULT: (?:PASS|FAIL) \((\d+) ok')
    if ($m.Success) { $counts['纯逻辑自测'] = [int]$m.Groups[1].Value }
    $code = $LASTEXITCODE
    $sw.Stop()
    if ($code -eq 0) {
        Write-Host ('[纯逻辑自测] ok（' + [math]::Round($sw.Elapsed.TotalSeconds, 1) + 's）') -ForegroundColor DarkGreen
    } else {
        Write-Host ('[纯逻辑自测] FAIL（' + [math]::Round($sw.Elapsed.TotalSeconds, 1) + 's）') -ForegroundColor Red
        $failed.Add('纯逻辑自测')
    }
}

if ($Full) {
    $gradlew = Join-Path $Root 'gradlew.bat'
    if (-not (Test-Path $gradlew)) {
        Write-Host '[编译] FAIL：找不到 gradlew.bat' -ForegroundColor Red
        $failed.Add('编译')
    } else {
        $sw = [Diagnostics.Stopwatch]::StartNew()
        $out = & cmd /c "`"$gradlew`" compileJava --console=plain -q 2>&1"
        $code = $LASTEXITCODE
        $sw.Stop()
        if ($code -eq 0) {
            Write-Host ('[编译] ok（' + [math]::Round($sw.Elapsed.TotalSeconds, 1) + 's）') -ForegroundColor DarkGreen
        } else {
            $out | Select-Object -Last 30 | Out-Host
            Write-Host ('[编译] FAIL（' + [math]::Round($sw.Elapsed.TotalSeconds, 1) + 's）') -ForegroundColor Red
            if (($out -join "`n") -match '拒绝访问|Access is denied|FileNotFoundException') {
                Write-Host '  提示：这是沙箱 / 权限问题（Gradle 用户目录在工作区外），不是代码问题。' -ForegroundColor Yellow
            }
            $failed.Add('编译')
        }
    }
}

$total.Stop()
$detail = @()
if ($counts.ContainsKey('文档一致性')) { $detail += ('文档 ' + $counts['文档一致性']) }
if ($counts.ContainsKey('代码 / 数据不变式')) { $detail += ('不变式 ' + $counts['代码 / 数据不变式']) }
if ($counts.ContainsKey('纯逻辑自测')) { $detail += ('自测 ' + $counts['纯逻辑自测']) }
$detailText = ''
if ($detail.Count -gt 0) { $detailText = '；' + ($detail -join '；') }
Write-Host ''
if ($failed.Count -eq 0) {
    Write-Host ('RESULT: PASS（' + $mode + $detailText + '；' + [math]::Round($total.Elapsed.TotalSeconds, 1) + 's）') -ForegroundColor Green
    exit 0
}
Write-Host ('RESULT: FAIL（' + ($failed -join ' / ') + $detailText + '；' + [math]::Round($total.Elapsed.TotalSeconds, 1) + 's）') -ForegroundColor Red
exit 1

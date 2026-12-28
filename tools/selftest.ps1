<#
  纯逻辑自测：javac 编译 tools/selftest 下的测试类并用 JVM 跑，不经过 Gradle。

  用法：
      powershell -NoProfile -ExecutionPolicy Bypass -File tools\selftest.ps1
      powershell -NoProfile -ExecutionPolicy Bypass -File tools\selftest.ps1 -Overlay

  前提：build\classes\java\main 已由作者（IDEA / Gradle）编译。
  -Overlay：源码比 class 新时，把改动文件临时编译到 build\selftest\overlay 再跑，仅供 agent 自测；
  最终仍以作者的编译为准。退出码：0 = PASS，1 = FAIL / 前置条件不满足。
#>
param([switch]$Overlay)

$ErrorActionPreference = 'Stop'
$Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$mainClasses = Join-Path $Root 'build\classes\java\main'
$srcDir = Join-Path $Root 'src\main\java'
$testSrc = Join-Path $Root 'tools\selftest'
$testClasses = Join-Path $Root 'build\selftest\classes'
$overlayDir = Join-Path $Root 'build\selftest\overlay'

if (-not (Test-Path $mainClasses)) {
    Write-Host 'FAIL：找不到 build\classes\java\main，请先编译（IDEA Build 或 gradlew compileJava）' -ForegroundColor Red
    exit 1
}
$classFiles = @(Get-ChildItem $mainClasses -Recurse -Filter *.class)
if ($classFiles.Count -eq 0) {
    Write-Host 'FAIL：build\classes\java\main 里没有 .class，请先编译' -ForegroundColor Red
    exit 1
}

$newestSrc = (Get-ChildItem $srcDir -Recurse -Filter *.java | Sort-Object LastWriteTime -Descending | Select-Object -First 1).LastWriteTime
$newestClass = ($classFiles | Sort-Object LastWriteTime -Descending | Select-Object -First 1).LastWriteTime
$stale = $newestSrc -gt $newestClass

if ($stale -and -not $Overlay) {
    Write-Host ('FAIL：源码（' + $newestSrc + '）比 class（' + $newestClass + '）新，请先编译') -ForegroundColor Red
    Write-Host '  临时自测可加 -Overlay：把改动文件编译到 build\selftest\overlay 再跑' -ForegroundColor Yellow
    exit 1
}

# MC 依赖：BlockPos / ResourceLocation / CompoundTag / FriendlyByteBuf 这类值类型不需要游戏启动，
# 但编译期必须能找到类。这些清单由 Gradle 的 run 任务生成；clean 会把它们一起删掉，
# 所以按 runClient → runGameTestServer → runServer → runData 的顺序取第一份存在的——
# 四份同源（同一套映射 jar + 依赖），用哪份都能编译；全缺时下面的编译会直接报 FAIL。
$mcCpFile = $null
foreach ($name in @('runClient_minecraftClasspath.txt', 'runGameTestServer_minecraftClasspath.txt',
        'runServer_minecraftClasspath.txt', 'runData_minecraftClasspath.txt')) {
    $candidate = Join-Path $Root ('build\classpath\' + $name)
    if (Test-Path $candidate) { $mcCpFile = $candidate; break }
}
$mcCp = ''
if ($mcCpFile) { $mcCp = (@(Get-Content $mcCpFile -Encoding UTF8) -join ';') }
$classpath = $mainClasses
if ($mcCp -ne '') { $classpath = $classpath + ';' + $mcCp }
if ($stale) {
    $changed = New-Object 'System.Collections.Generic.List[string]'
    foreach ($f in @(Get-ChildItem $srcDir -Recurse -Filter *.java)) {
        $rel = $f.FullName.Substring($srcDir.Length + 1)
        $cls = Join-Path $mainClasses ($rel -replace '\.java$', '.class')
        if (-not (Test-Path $cls)) { $changed.Add($f.FullName); continue }
        if ($f.LastWriteTime -gt (Get-Item $cls).LastWriteTime) { $changed.Add($f.FullName) }
    }
    if ($changed.Count -eq 0) {
        Write-Host 'FAIL：判定源码过期但找不到改动文件（删过文件？），请先完整编译' -ForegroundColor Red
        exit 1
    }
    if ($mcCp -eq '') {
        Write-Host 'FAIL：缺少 build\classpath\*_minecraftClasspath.txt（先跑一次 runClient / gameTestServer 生成），无法自编译覆盖层' -ForegroundColor Red
        exit 1
    }
    if (Test-Path $overlayDir) { [IO.Directory]::Delete($overlayDir, $true) }
    New-Item -ItemType Directory -Force $overlayDir | Out-Null
    Write-Host ('覆盖层：编译 ' + $changed.Count + ' 个改动文件') -ForegroundColor Cyan
    # 整仓同步会把全部源码的时间戳一起刷新，改动文件数可达数百个；直接展开成 javac 命令行参数
    # 会超过 Windows 的命令行长度上限（The filename or extension is too long）。写进 @argfile 让
    # javac 自己读，命令行长度就与文件数无关。
    $overlayArgs = Join-Path $overlayDir 'sources.args'
    $changed | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' } | Set-Content -Encoding ASCII $overlayArgs
    & javac -nowarn -proc:none -encoding UTF-8 -cp ($mainClasses + ';' + $mcCp) -d $overlayDir ('@' + $overlayArgs)
    if ($LASTEXITCODE -ne 0) {
        Write-Host 'FAIL：覆盖层编译失败（先看上面的 javac 报错）' -ForegroundColor Red
        exit 1
    }
    $classpath = $overlayDir + ';' + $mainClasses
    if ($mcCp -ne '') { $classpath = $classpath + ';' + $mcCp }
}

New-Item -ItemType Directory -Force $testClasses | Out-Null
$testFiles = @(Get-ChildItem $testSrc -Filter *.java | ForEach-Object { $_.FullName })
& javac -nowarn -proc:none -encoding UTF-8 -cp $classpath -d $testClasses @testFiles
if ($LASTEXITCODE -ne 0) {
    Write-Host 'FAIL：测试类编译失败' -ForegroundColor Red
    exit 1
}

& java -cp ($classpath + ';' + $testClasses) SelftestMain
exit $LASTEXITCODE

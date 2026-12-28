<#
  代码 / 数据不变式自检（只读，不编译、不改文件）

  用法：
      powershell -NoProfile -ExecutionPolicy Bypass -File tools\check_invariants.ps1 [-Report]

  !! 本文件必须保存为 UTF-8 with BOM !!
  Windows PowerShell 5.1 会把「无 BOM 的 UTF-8」当 ANSI 解析，中文注释会让脚本报假语法错。

  退出码：0 = 通过（可能有 warn）；1 = 至少一条 FAIL。

  两类检查：
    1. 代码不变式——ProjectNote 的「禁止 / 必须 / 不能用」逐条变成断言，并剥掉注释再匹配
       （文档的 javadoc 本身会提到这些 API 名，不剥注释会把「解释为什么不能用」误判成「又在用」）。
    2. 数据包交叉引用——JSON 与 Java 注册表之间靠字符串约定，写错只会静默失效。

  限制：只做「剥注释 + 正则 / JSON 遍历」，不做完整语法分析；宁可漏报，不制造假红灯。
#>
param([string]$Root, [switch]$Report)

$ErrorActionPreference = 'Stop'
if (-not $Root) { $Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path }
$Root = (Resolve-Path $Root).Path

$script:fails = 0
$script:warns = 0
$script:oks = 0

function Ok { param([string]$m) $script:oks++; Write-Host ("  [ ok ] " + $m) -ForegroundColor DarkGreen }
function Warn { param([string]$m) $script:warns++; Write-Host ("  [warn] " + $m) -ForegroundColor Yellow }
function Fail { param([string]$m) $script:fails++; Write-Host ("  [FAIL] " + $m) -ForegroundColor Red }

$javaDir = Join-Path $Root 'src\main\java'
$resDir = Join-Path $Root 'src\main\resources'
$pkgDir = Join-Path $javaDir 'com\glasstarnight\starwardhearth'

# ---------- 剥注释（保留行号，带缓存） ----------
$script:codeCache = @{}
function Get-CodeLines {
    param([string]$Path)
    if ($script:codeCache.ContainsKey($Path)) { return , $script:codeCache[$Path] }
    $lines = @(Get-Content -Path $Path -Encoding UTF8)
    $out = New-Object 'System.Collections.Generic.List[string]'
    $inBlock = $false
    foreach ($line in $lines) {
        $t = $line
        if ($inBlock) {
            $i = $t.IndexOf('*/')
            if ($i -ge 0) { $inBlock = $false; $t = $t.Substring($i + 2) }
            else { $out.Add(''); continue }
        }
        while ($true) {
            $s = $t.IndexOf('/*')
            if ($s -lt 0) { break }
            $e = $t.IndexOf('*/', $s + 2)
            if ($e -lt 0) { $t = $t.Substring(0, $s); $inBlock = $true; break }
            $t = $t.Substring(0, $s) + ' ' + $t.Substring($e + 2)
        }
        $c = $t.IndexOf('//')
        if ($c -ge 0) {
            # 引号数为偶数才当注释剥，避免 "http://" 被误剥
            if ((([regex]::Matches($t.Substring(0, $c), '"')).Count % 2) -eq 0) { $t = $t.Substring(0, $c) }
        }
        $out.Add($t)
    }
    $script:codeCache[$Path] = $out
    return , $out
}

$script:javaFiles = @(Get-ChildItem -Path $javaDir -Recurse -Filter *.java)

function Find-InCode {
    param([string]$Pattern)
    $hits = New-Object 'System.Collections.Generic.List[string]'
    foreach ($f in $script:javaFiles) {
        $lines = Get-CodeLines $f.FullName
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -match $Pattern) { $hits.Add($f.Name + ':' + ($i + 1)) }
        }
    }
    return , $hits
}

function Find-InCodeFile {
    param([string]$Path, [string]$Pattern)
    $hits = New-Object 'System.Collections.Generic.List[string]'
    if (-not (Test-Path $Path)) { return , $hits }
    $lines = Get-CodeLines $Path
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match $Pattern) { $hits.Add((Split-Path $Path -Leaf) + ':' + ($i + 1)) }
    }
    return , $hits
}

function Report-Guard {
    param([string]$Title, [object[]]$Hits, [string]$Why)
    if ($Hits.Count -eq 0) { Ok ($Title + '（0 处）'); return }
    Fail ($Title + '：' + $Hits.Count + ' 处 —— ' + $Why)
    $Hits | Select-Object -First 5 | ForEach-Object { Warn ('  ' + $_) }
}

# 与 Report-Guard 相反：要求「必须存在」。用于「两条路径都要保留」这类规则——
# Report-Guard 只能表达「不许出现」，而「不许少一条」要反过来写。
# 参数类型与 Report-Guard 一致用 [object[]]，命中数由参数绑定摊平后统计。
#
# 反向验证时的坑：注入违规要让**待匹配的字符串真的消失**，不能只加个后缀——
# 正则是子串匹配，「getPositionTexColorShaderX」照样能命中
# 「getPositionTexColorShader」，会让人以为断言没生效。
function Report-Require {
    param([string]$Title, [object[]]$Hits, [string]$Why)
    if ($Hits.Count -gt 0) { Ok ($Title + '（' + $Hits.Count + ' 处）'); return }
    Fail ($Title + '：未找到 —— ' + $Why)
}

# ---------- 1. 代码不变式 ----------
Write-Host ''
Write-Host '== 1. 代码不变式 ==' -ForegroundColor Cyan

Report-Guard '主类不直接使用 DeferredRegister' `
    (Find-InCodeFile (Join-Path $pkgDir 'StarwardHearth.java') 'DeferredRegister') `
    '注册必须封装在各自的 ModXXX.java（绝对红线）'

Report-Guard '不使用 canOcclude()' `
    (Find-InCode 'canOcclude\s*\(') `
    '空气也返回 true，判遮挡用 getLightBlock >= 15'

Report-Guard '不使用 Map.copyOf()' `
    (Find-InCode 'Map\.copyOf\s*\(') `
    '会打乱迭代顺序，保序映射用 unmodifiableMap(new LinkedHashMap<>(...))'

# 星点有方块与精灵两种版式，玩家在配置界面切换——两条路径都要保留
$starRenderer = Join-Path $pkgDir 'client\StarRenderer.java'
Report-Require '星点方块版式在' `
    (Find-InCodeFile $starRenderer 'getPositionColorShader') `
    '方块星星（上一版）玩家仍要能选：纯色着色器这一路不能删'

Report-Require '星点精灵版式在' `
    (Find-InCodeFile $starRenderer 'getPositionTexColorShader') `
    '精灵光斑这一路不能删'

# 星点版式这一项的按钮要写版式名（方块星星 / 精灵星星），不能退回抽象的「开 / 关」
Report-Require '星点版式开关写版式名' `
    (Find-InCodeFile (Join-Path $pkgDir 'client\config\StarwardConfigSchema.java') 'config\.starfield_sprite') `
    '这一项的两个状态有名字，按钮上要直接写出来（ConfigOption.toggle 的五参重载）'

Report-Guard 'StructurePreviewService 不用 getTickCount()' `
    (Find-InCodeFile (Join-Path $pkgDir 'multiblock\StructurePreviewService.java') 'getTickCount\s*\(') `
    '时间基准统一 level.getGameTime()'

Report-Guard '不使用 instanceof LevelReader 兜底' `
    (Find-InCode 'instanceof\s+LevelReader') `
    '碰撞路径传 LevelChunk（BlockGetter 但不是 LevelReader），改用 getBlockEntity'

# 方法体定位：按大括号配对，返回 @{Start;End}（下标与原始行号一致）
function Get-MethodBody {
    param([System.Collections.IList]$Lines, [string]$MethodName)
    $pattern = '\b' + $MethodName + '\s*\('
    for ($i = 0; $i -lt $Lines.Count; $i++) {
        if ($Lines[$i] -notmatch $pattern) { continue }
        if ($Lines[$i] -notmatch '^\s*(?:public|private|protected|static|final|synchronized|default)\b') { continue }
        if ($Lines[$i] -match ';\s*$') { continue }
        $depth = 0
        $started = $false
        for ($j = $i; $j -lt $Lines.Count; $j++) {
            foreach ($ch in $Lines[$j].ToCharArray()) {
                if ($ch -eq '{') { $depth++; $started = $true }
                elseif ($ch -eq '}') {
                    $depth--
                    if ($started -and $depth -le 0) { return @{ Start = $i; End = $j } }
                }
            }
        }
        return $null
    }
    return $null
}

# 1.6 每秒重算不得动滚轮节流基准，否则切换永远在冷却
$previewPath = Join-Path $pkgDir 'multiblock\StructurePreviewService.java'
$previewLines = Get-CodeLines $previewPath
$previewBody = Get-MethodBody $previewLines 'onServerTick'
if ($null -eq $previewBody) {
    Fail 'StructurePreviewService 里找不到 onServerTick（方法改名就更新本脚本）'
} else {
    $badTick = New-Object 'System.Collections.Generic.List[string]'
    for ($i = $previewBody.Start; $i -le $previewBody.End; $i++) {
        if ($previewLines[$i] -match 'lastShowTick\s*=\s*[^=]') { $badTick.Add('StructurePreviewService.java:' + ($i + 1)) }
    }
    Report-Guard 'onServerTick 不动 lastShowTick' $badTick '它是滚轮切换的节流基准，每秒重算会把切换打成永远在冷却'
}

# 1.7 悬停框的 drawing 必须「先落 false、画完置 true」，材料 HUD 靠它让位
$hudPath = Join-Path $pkgDir 'client\StarCoreHoverHud.java'
$hudLines = Get-CodeLines $hudPath
$hudBody = Get-MethodBody $hudLines 'onRenderGui'
if ($null -eq $hudBody) {
    Fail 'StarCoreHoverHud 里找不到 onRenderGui（方法改名就更新本脚本）'
} else {
    $falseLine = -1
    $trueLine = -1
    for ($i = $hudBody.Start; $i -le $hudBody.End; $i++) {
        if ($falseLine -lt 0 -and $hudLines[$i] -match '\bdrawing\s*=\s*false') { $falseLine = $i }
        if ($trueLine -lt 0 -and $hudLines[$i] -match '\bdrawing\s*=\s*true') { $trueLine = $i }
    }
    if ($falseLine -lt 0) {
        Fail 'onRenderGui 没有先落 drawing = false（材料 HUD 会永远给悬停框让位）'
    } elseif ($trueLine -lt 0) {
        Fail 'onRenderGui 没有置 drawing = true（材料 HUD 永远拿不到位置）'
    } elseif ($falseLine -gt $trueLine) {
        Fail ('drawing 赋值顺序反了：false 在第 ' + ($falseLine + 1) + ' 行、true 在第 ' + ($trueLine + 1) + ' 行')
    } else {
        Ok ('onRenderGui 先落 false 再置 true（第 ' + ($falseLine + 1) + ' / ' + ($trueLine + 1) + ' 行）')
    }
}

# 1.8 读档补算快照时严禁 setChanged，否则专用服务端自锁在 Preparing spawn area
$lockedPath = Join-Path $pkgDir 'block\LockedMemberBlockEntity.java'
$lockedLines = Get-CodeLines $lockedPath
$setLevelBody = Get-MethodBody $lockedLines 'setLevel'
if ($null -eq $setLevelBody) {
    Fail 'LockedMemberBlockEntity 里找不到 setLevel（方法改名就更新本脚本）'
} else {
    $badChanged = New-Object 'System.Collections.Generic.List[string]'
    for ($i = $setLevelBody.Start; $i -le $setLevelBody.End; $i++) {
        if ($lockedLines[$i] -match '\bsetChanged\s*\(') { $badChanged.Add('LockedMemberBlockEntity.java:' + ($i + 1)) }
    }
    Report-Guard 'setLevel 不调 setChanged' $badChanged '区块反序列化阶段会反向请求本区块，专用服务端永久自锁'
}

# 1.9 净结果字段与展示表必须一一对应（两边缺一边：玩家看不见 / 死条目）
$nfsPath = Join-Path $pkgDir 'network\NetFlavorSummary.java'
$nfsLines = Get-CodeLines $nfsPath
$filled = @()
$filledBody = Get-MethodBody $nfsLines 'filledFields'
if ($null -eq $filledBody) {
    Fail 'NetFlavorSummary 里找不到 filledFields（方法改名就更新本脚本）'
} else {
    for ($i = $filledBody.Start; $i -le $filledBody.End; $i++) {
        foreach ($m in [regex]::Matches($nfsLines[$i], 'fields\.add\("([A-Za-z]+)"\)')) { $filled += $m.Groups[1].Value }
    }
}
$entries = @()
$hoverContentPath = Join-Path $pkgDir 'client\StarCoreHoverContent.java'
$hoverNetPath = Join-Path $pkgDir 'client\StarCoreHoverNet.java'
$entryLines = @($hudLines)
if (Test-Path $hoverContentPath) { $entryLines += @(Get-CodeLines $hoverContentPath) }
if (Test-Path $hoverNetPath) { $entryLines += @(Get-CodeLines $hoverNetPath) }
foreach ($line in $entryLines) {
    foreach ($m in [regex]::Matches($line, 'new NetEntry\("([A-Za-z]+)"')) { $entries += $m.Groups[1].Value }
}
if ($filled.Count -eq 0 -or $entries.Count -eq 0) {
    Fail '无法解析 filledFields 或 NET_ENTRIES（格式变了就更新本脚本）'
} else {
    $onlyFilled = @($filled | Where-Object { $entries -notcontains $_ } | Sort-Object -Unique)
    $onlyEntries = @($entries | Where-Object { $filled -notcontains $_ } | Sort-Object -Unique)
    if ($onlyFilled.Count -eq 0 -and $onlyEntries.Count -eq 0) {
        Ok ('净结果字段与 NET_ENTRIES 一一对应（' + $entries.Count + ' 项）')
    } else {
        Fail '净结果字段与 NET_ENTRIES 不一致（两处要一起改）：'
        if ($onlyFilled.Count -gt 0) { Warn ('  下发了但没画：' + ($onlyFilled -join ', ')) }
        if ($onlyEntries.Count -gt 0) { Warn ('  画了但不会下发：' + ($onlyEntries -join ', ')) }
    }
}

# 1.10-1.13 Config 结构自检：加配置项要同时动域类里的 define / 静态字段 / onLoad / setter，
#     漏任何一处都不会编译报错，只会表现成“改了配置没效果 / 重启后回默认”。
#     spec 定义与默认常量已按域拆到 config/Config*.java，1.10 要连域类一起扫。
$cfgPath = Join-Path $pkgDir 'Config.java'
$cfgLines = Get-CodeLines $cfgPath

# 1.10 每个 spec 值（Config.java 与 config/Config*.java 里的声明）都必须在 onLoad 里 .get() 同步到静态字段
$specNames = @()
$specFiles = @($cfgPath) + @(Get-ChildItem (Join-Path $pkgDir 'config') -Filter 'Config*.java' -File | ForEach-Object { $_.FullName })
foreach ($specFile in $specFiles) {
    foreach ($line in (Get-CodeLines $specFile)) {
        $m = [regex]::Match($line, '^\s*(?:private|public) static(?: final)? ForgeConfigSpec\.(?!Builder\b)[\w.<>? ]+\s+([A-Z0-9_]+)\s*[=;]')
        if ($m.Success) { $specNames += $m.Groups[1].Value }
    }
}
$cfgOnLoad = Get-MethodBody $cfgLines 'onLoad'
if ($null -eq $cfgOnLoad) {
    Fail 'Config 里找不到 onLoad（方法改名就更新本脚本）'
} elseif ($specNames.Count -eq 0) {
    Fail '无法从 Config / config/Config*.java 解析 spec 字段（格式变了就更新本脚本）'
} else {
    $loadedSpec = @()
    for ($i = $cfgOnLoad.Start; $i -le $cfgOnLoad.End; $i++) {
        foreach ($m in [regex]::Matches($cfgLines[$i], '([A-Z0-9_]+)\.get\(\)')) { $loadedSpec += $m.Groups[1].Value }
    }
    $missingSpec = @($specNames | Where-Object { $loadedSpec -notcontains $_ } | Sort-Object -Unique)
    if ($missingSpec.Count -eq 0) {
        Ok ('Config 与 config/Config*.java 的 spec 值全部在 onLoad 同步（' + (@($specNames | Sort-Object -Unique).Count) + ' 项）')
    } else {
        Fail ('有 spec 值没在 onLoad 同步（改配置后不生效）：' + ($missingSpec -join ', '))
    }
}

# 1.11 每个 public static 运行时字段都必须在 onLoad 被赋值（否则永远是默认值）
$runtimeNames = @()
foreach ($line in $cfgLines) {
    if ($line -match '\(') { continue }
    $m = [regex]::Match($line, '^\s*public static (?!final\b)[A-Za-z_<>\[\], .?]+\s+(\w+)\s*(?:=|;)')
    if ($m.Success) { $runtimeNames += $m.Groups[1].Value }
}
if ($runtimeNames.Count -eq 0) {
    Fail '无法从 Config 解析 public static 运行时字段（格式变了就更新本脚本）'
} elseif ($null -ne $cfgOnLoad) {
    $assignedNames = @()
    for ($i = $cfgOnLoad.Start; $i -le $cfgOnLoad.End; $i++) {
        $a = [regex]::Match($cfgLines[$i], '^\s*(\w+)\s*=\s*')
        if ($a.Success -and $a.Groups[1].Value -ne 'return') { $assignedNames += $a.Groups[1].Value }
    }
    $missingField = @($runtimeNames | Where-Object { $assignedNames -notcontains $_ } | Sort-Object -Unique)
    if ($missingField.Count -eq 0) {
        Ok ('Config 的运行时字段全部在 onLoad 赋值（' + (@($runtimeNames | Sort-Object -Unique).Count) + ' 项）')
    } else {
        Fail ('有运行时字段没在 onLoad 赋值（永远停在默认值）：' + ($missingField -join ', '))
    }
}

# 1.12 外部类不得直接写 Config 静态字段：绕开 setter 会让界面 / 落盘不同步
$externalWrites = New-Object 'System.Collections.Generic.List[string]'
foreach ($f in $script:javaFiles) {
    if ($f.Name -eq 'Config.java') { continue }
    $lines = Get-CodeLines $f.FullName
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match 'Config\.[a-z][A-Za-z0-9_]*\s*=[^=]') { $externalWrites.Add($f.Name + ':' + ($i + 1)) }
    }
}
Report-Guard '外部不直接写 Config 静态字段' $externalWrites '写入口统一走 Config.setXxx（写 spec + 静态字段），绕过会让界面 / 落盘不同步'

# 1.13 每个 setXxx 都要「写 spec + 写静态字段」，或显式转发给另一个 setXxx
$setterCount = 0
$suspiciousSetters = New-Object 'System.Collections.Generic.List[string]'
for ($i = 0; $i -lt $cfgLines.Count; $i++) {
    $m = [regex]::Match($cfgLines[$i], '^\s*public static void (set\w+)\s*\(')
    if (-not $m.Success) { continue }
    $setterCount++
    $name = $m.Groups[1].Value
    $depth = 0
    $started = $false
    $bodyEnd = $i
    for ($j = $i; $j -lt $cfgLines.Count; $j++) {
        foreach ($ch in $cfgLines[$j].ToCharArray()) {
            if ($ch -eq '{') { $depth++; $started = $true }
            elseif ($ch -eq '}') { $depth-- }
        }
        if ($started -and $depth -le 0) { $bodyEnd = $j; break }
    }
    # 跳过声明行本身：否则「方法名 setXxx(」会被误判成“转发给另一个 setter”
    $body = @()
    if ($bodyEnd -gt $i) { $body = @($cfgLines[($i + 1)..$bodyEnd]) }
    $text = $body -join "`n"
    $hasStore = $text -match 'store\s*\('
    $hasForward = $text -match '\bset[A-Z]\w*\s*\('
    $hasState = ($text -match '(?m)^\s*[a-zA-Z_]\w*\s*=') -or ($text -match 'ConfigQueries\.\w+\s*\(') -or $hasForward
    if (-not (($hasStore -and $hasState) -or ($hasForward -and -not $hasStore))) {
        $suspiciousSetters.Add($name)
    }
}
if ($setterCount -eq 0) {
    Fail '无法从 Config 解析 setter（格式变了就更新本脚本）'
} elseif ($suspiciousSetters.Count -eq 0) {
    Ok ('Config 的 setter 都同时写 spec 与静态字段（' + $setterCount + ' 个）')
} else {
    Fail ('有 setter 没同时写 spec 与静态字段：' + ($suspiciousSetters -join ', '))
}

$rootAllowed = @('Config.java', 'StarwardHearth.java')
$rootExtra = @(Get-ChildItem -Path $pkgDir -Filter *.java -File | ForEach-Object { $_.Name } |
    Where-Object { $rootAllowed -notcontains $_ })
if ($rootExtra.Count -eq 0) { Ok '根包只有 Config.java / StarwardHearth.java' }
else { Fail ('根包出现新类：' + ($rootExtra -join ', ') + ' —— 严禁所有类堆在根目录') }

function Get-RegisteredNames {
    param([string]$Path, [string]$Call)
    if (-not (Test-Path $Path)) { return @() }
    $text = Get-Content -Path $Path -Raw -Encoding UTF8
    return @([regex]::Matches($text, $Call + '\("([a-z0-9_]+)"') | ForEach-Object { $_.Groups[1].Value })
}
$itemReg = @(Get-RegisteredNames (Join-Path $pkgDir 'item\ModItems.java') 'ITEMS\.register')
$blockReg = @(Get-RegisteredNames (Join-Path $pkgDir 'block\ModBlocks.java') 'BLOCKS\.register')
if ($itemReg.Count -gt 0 -and $blockReg.Count -gt 0) {
    Ok ('注册表可解析：物品 ' + $itemReg.Count + ' / 方块 ' + $blockReg.Count)
} else {
    Fail '注册表解析失败（ModItems / ModBlocks 的 register 调用没匹配到，脚本需要更新）'
}

$netPath = Join-Path $pkgDir 'network\ModNetwork.java'
if (Test-Path $netPath) {
    $netText = Get-Content -Path $netPath -Raw -Encoding UTF8
    if ($netText -match 'PROTOCOL_VERSION\s*=\s*"(\d+)"') {
        Ok ('PROTOCOL_VERSION 是字符串字面量（"' + $Matches[1] + '"）')
    } else {
        Fail 'ModNetwork.PROTOCOL_VERSION 不是字符串字面量（文档的计数断言靠它）'
    }
}

# 1.14 对外 API 包不得 import 主模组其它包：签名里一旦引用内部类型，内部重构就会破坏附属
$apiDir = Join-Path $pkgDir 'api'
$apiLeaks = New-Object 'System.Collections.Generic.List[string]'
if (Test-Path $apiDir) {
    foreach ($f in Get-ChildItem -Path $apiDir -Recurse -Filter *.java) {
        $lines = Get-CodeLines $f.FullName
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -match '^\s*package\s') { continue }
            if ($lines[$i] -match 'com\.glasstarnight\.starwardhearth\.(?!api\.)') {
                $apiLeaks.Add($f.Name + ':' + ($i + 1))
            }
        }
    }
}
Report-Guard 'api 包不依赖内部包' @($apiLeaks) '公开 API 只依赖 api 包、MC / Forge 与标准库；内部类型不得出现在公开签名里'

# 1.15 静态集合台账（Projectdocx\StaticState.md）：按玩家 / 世界键控的静态 Map/List/Set 是可变全局状态，
# 必须登记生命周期与清理挂点。双向比对：源码新增字段没登记、或台账条目已失效，都会 FAIL。
# 只扫单行字段声明（跨行泛型声明会漏报，宁可漏报）；注释先经 Get-CodeLines 剥掉。
$staticFieldRx = '^\s*(?:(?:private|public|protected)\s+)?static\s+(?:(?:final|volatile)\s+)*(?:[A-Za-z_][\w.$]*\.)?(?:Map|List|Set)<[^;=]*>\s+(\w+)\s*[=;]'
$staticFields = New-Object 'System.Collections.Generic.List[string]'
foreach ($f in $script:javaFiles) {
    if (-not $f.FullName.StartsWith($pkgDir, [System.StringComparison]::OrdinalIgnoreCase)) { continue }
    $rel = $f.FullName.Substring($pkgDir.Length + 1).Replace('\', '/')
    $lines = Get-CodeLines $f.FullName
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match $staticFieldRx) { $staticFields.Add($rel + '|' + $Matches[1]) }
    }
}
$staticLedger = New-Object 'System.Collections.Generic.List[string]'
$staticLedgerOk = $false
$staticLedgerPath = Join-Path $Root 'Projectdocx\StaticState.md'
if (Test-Path $staticLedgerPath) {
    foreach ($line in (Get-Content -Path $staticLedgerPath -Encoding UTF8)) {
        if ($line -match '^\|\s*`([^`]+)`\s*\|\s*`([^`]+)`\s*\|') {
            $staticLedger.Add($Matches[1].Trim() + '|' + $Matches[2].Trim())
        }
    }
    $staticLedgerOk = $true
} else {
    # 公开快照按 PublishExclude 不带 StaticState.md；缺台账时跳过双向比对，
    # 否则会把「文档被排除」误报成「字段没登记」而让公开仓库自检 FAIL。
    Warn '缺少 Projectdocx\StaticState.md（静态集合台账），跳过 1.15 静态集合登记检查'
}
if ($staticLedgerOk) {
    $staticMissing = @($staticFields | Where-Object { $staticLedger -notcontains $_ })
    $staticStale = @($staticLedger | Where-Object { $staticFields -notcontains $_ })
    if ($staticMissing.Count -eq 0) {
        Ok ('静态集合字段全部已登记台账（' + $staticFields.Count + ' 项）')
    } else {
        Fail ('源码里的静态集合字段未登记台账：' + $staticMissing.Count + ' 项 —— 评估生命周期与清理挂点后补进 Projectdocx\StaticState.md')
        $staticMissing | Select-Object -First 8 | ForEach-Object { Warn ('  ' + $_) }
    }
    if ($staticStale.Count -eq 0) {
        Ok ('静态集合台账无过期条目（' + $staticLedger.Count + ' 项）')
    } else {
        Fail ('静态集合台账有已不存在的字段：' + $staticStale.Count + ' 项 —— 字段改名 / 删除后同步 Projectdocx\StaticState.md')
        $staticStale | Select-Object -First 8 | ForEach-Object { Warn ('  ' + $_) }
    }
}

# 1.16 GameTest 结构与隔离守卫：
#   - 每个 @GameTest(template=...) 必须存在对应结构模板
#     src/gametest/resources/data/<命名空间>/structures/<类名小写>.<template>.nbt
#     （Forge 隐式约定；漏了编译期不报错，只在运行时报 Could not find structure file）
#   - 改动全局 Config 的 GameTest 必须声明 batch，且该 batch 在全库只服务于它一条 @GameTest
#     （同一批测试在同一 tick 内并行推进，改全局静态配置会互相污染）
$gtJavaDir = Join-Path $Root 'src\gametest\java'
$gtResDir = Join-Path $Root 'src\gametest\resources'
$gtFiles = @()
if (Test-Path $gtJavaDir) {
    $gtFiles = @(Get-ChildItem -Path $gtJavaDir -Recurse -Filter *.java -ErrorAction SilentlyContinue)
}
if ($gtFiles.Count -eq 0) {
    Warn '未找到 src\gametest\java 下的 GameTest 源码，跳过 1.16 守卫'
} else {
    $gtMissingTemplates = New-Object 'System.Collections.Generic.List[string]'
    $gtBatchProblems = New-Object 'System.Collections.Generic.List[string]'
    $gtBatchTests = @{}
    $gtBatchUsesConfig = @{}
    $gtTestCount = 0
    $gtClassCount = 0
    foreach ($f in $gtFiles) {
        $lines = Get-CodeLines $f.FullName
        $joined = ($lines -join "`n")
        $tests = [regex]::Matches($joined, '@GameTest\s*\(([^)]*)\)')
        if ($tests.Count -eq 0) { continue }
        $gtClassCount++
        $ns = 'starwardhearth'
        $holder = [regex]::Match($joined, '@GameTestHolder\s*\(\s*"([^"]+)"\s*\)')
        if ($holder.Success) { $ns = $holder.Groups[1].Value }
        $classLower = $f.BaseName.ToLowerInvariant()
        $usesConfig = $joined -match 'Config\.(?:set[A-Za-z0-9_]*\s*\(|resetToDefaults\s*\(|saveToDisk\s*\()'
        foreach ($test in $tests) {
            $gtTestCount++
            $argsText = $test.Groups[1].Value
            $templateMatch = [regex]::Match($argsText, 'template\s*=\s*"([^"]+)"')
            if ($templateMatch.Success) {
                $template = $templateMatch.Groups[1].Value
                $tplRel = 'data\' + $ns + '\structures\' + $classLower + '.' + $template + '.nbt'
                if (-not (Test-Path (Join-Path $gtResDir $tplRel))) {
                    $gtMissingTemplates.Add($f.Name + ' -> src/gametest/resources/' + $tplRel.Replace('\', '/'))
                }
            } else {
                $gtMissingTemplates.Add($f.Name + '：@GameTest 没写 template')
            }
            $batchMatch = [regex]::Match($argsText, 'batch\s*=\s*"([^"]+)"')
            if ($batchMatch.Success) {
                $batch = $batchMatch.Groups[1].Value
                if (-not $gtBatchTests.ContainsKey($batch)) {
                    $gtBatchTests[$batch] = New-Object 'System.Collections.Generic.List[string]'
                    $gtBatchUsesConfig[$batch] = $false
                }
                $gtBatchTests[$batch].Add($f.Name)
                if ($usesConfig) { $gtBatchUsesConfig[$batch] = $true }
            } elseif ($usesConfig) {
                $gtBatchProblems.Add($f.Name + '：含 Config 写入但 @GameTest 没声明 batch')
            }
        }
    }
    if ($gtMissingTemplates.Count -eq 0) {
        Ok ('GameTest 模板全部存在（' + $gtClassCount + ' 类 / ' + $gtTestCount + ' 条 @GameTest）')
    } else {
        Fail ('GameTest 模板缺失：' + $gtMissingTemplates.Count + ' 处 —— 文件名必须 = 类名小写 + "." + template + ".nbt"')
        $gtMissingTemplates | Select-Object -First 8 | ForEach-Object { Warn ('  ' + $_) }
    }
    foreach ($batch in $gtBatchTests.Keys) {
        if ($gtBatchUsesConfig[$batch] -and $gtBatchTests[$batch].Count -gt 1) {
            $gtBatchProblems.Add('batch "' + $batch + '" 被 ' + $gtBatchTests[$batch].Count + ' 条 @GameTest 共用，其中含改 Config 的测试（必须独占批次）')
        }
    }
    if ($gtBatchProblems.Count -eq 0) {
        Ok ('改配置的 GameTest 全部声明独占 batch（' + $gtBatchTests.Count + ' 个自定义批次）')
    } else {
        Fail ('GameTest 批次隔离违规 ' + $gtBatchProblems.Count + ' 处：')
        $gtBatchProblems | Select-Object -First 8 | ForEach-Object { Warn ('  ' + $_) }
    }
}

# 1.17 JECh（通用拼音搜索）数据驱动兼容声明守卫：声明的目标方法必须真在源码里，
#      且 contains 区块指向的方法体里确实有 .contains( 调用——JECh 按「类名:方法描述符」
#      重写 String.contains，类 / 方法改名没同步时声明会静默失效（不报编译错，也不报启动错）。
function Get-JechTargets {
    param($Value)
    $list = New-Object 'System.Collections.Generic.List[string]'
    if ($null -eq $Value) { return , $list }
    if ($Value -is [string]) { $list.Add($Value); return , $list }
    if ($Value -is [System.Collections.IList]) {
        foreach ($v in $Value) { if ($v -is [string]) { $list.Add($v) } }
        return , $list
    }
    # JECh 允许 { "default": [...], "additional": [...] } 这种分段写法
    foreach ($sub in @('default', 'additional')) {
        $p = $Value.PSObject.Properties[$sub]
        if ($null -eq $p) { continue }
        foreach ($v in @($p.Value)) { if ($v -is [string]) { $list.Add($v) } }
    }
    return , $list
}
$jechPath = Join-Path $resDir 'META-INF\jecharacters.json'
if (Test-Path $jechPath) {
    $jechProblems = New-Object 'System.Collections.Generic.List[string]'
    $jechTargets = 0
    $jechJson = $null
    try { $jechJson = Get-Content -Path $jechPath -Raw -Encoding UTF8 | ConvertFrom-Json }
    catch { Fail ('JECh 兼容声明 JSON 解析失败：' + $_.Exception.Message) }
    if ($null -ne $jechJson) {
        foreach ($section in @('contains', 'startsWith', 'equals', 'regExp', 'suffix')) {
            $prop = $jechJson.PSObject.Properties[$section]
            if ($null -eq $prop) { continue }
            $targets = Get-JechTargets $prop.Value
            foreach ($target in $targets) {
                $jechTargets++
                $m = [regex]::Match($target, '^([A-Za-z0-9_.$]+):([A-Za-z0-9_$]+)\(')
                if (-not $m.Success) { $jechProblems.Add($target + ' -> 格式无法解析'); continue }
                $className = $m.Groups[1].Value -replace '\$.*$', ''
                $methodName = $m.Groups[2].Value
                $classPath = Join-Path $javaDir (($className -replace '\.', '\') + '.java')
                if (-not (Test-Path $classPath)) { $jechProblems.Add($target + ' -> 找不到源码 ' + $className); continue }
                $classLines = Get-CodeLines $classPath
                if ($section -eq 'contains') {
                    $body = Get-MethodBody $classLines $methodName
                    if ($null -eq $body) { $jechProblems.Add($target + ' -> 源码里找不到方法 ' + $methodName); continue }
                    $foundContains = $false
                    for ($i = $body.Start; $i -le $body.End; $i++) {
                        if ($classLines[$i] -match '\.contains\s*\(') { $foundContains = $true; break }
                    }
                    if (-not $foundContains) { $jechProblems.Add($target + ' -> 方法体里没有 .contains( 调用，JECh 重写无效') }
                } else {
                    $hasMethod = $false
                    foreach ($line in $classLines) {
                        if ($line -match ('\b' + $methodName + '\s*\(')) { $hasMethod = $true; break }
                    }
                    if (-not $hasMethod) { $jechProblems.Add($target + ' -> 源码里找不到方法 ' + $methodName) }
                }
            }
        }
    }
    if ($jechProblems.Count -eq 0) { Ok ('JECh 兼容声明全部命中源码（' + $jechTargets + ' 个目标）') }
    else {
        Fail ('JECh 兼容声明与源码不一致 ' + $jechProblems.Count + ' 处（声明会静默失效）：')
        $jechProblems | ForEach-Object { Warn ('  ' + $_) }
    }
} else {
    Warn '缺少 META-INF/jecharacters.json（JECh 拼音搜索兼容声明），跳过 1.17 守卫'
}
# ---------- 2. 数据包交叉引用 ----------
Write-Host ''
Write-Host '== 2. 数据包交叉引用 ==' -ForegroundColor Cyan

$dataDir = Join-Path $resDir 'data\starwardhearth'

# 2.1 原语台账（从枚举的 "id", FlavorFace. 解析，跳过注释）
$kindIds = @()
$kindPath = Join-Path $pkgDir 'flavor\effect\FlavorEffectKind.java'
if (Test-Path $kindPath) {
    foreach ($line in (Get-CodeLines $kindPath)) {
        foreach ($m in [regex]::Matches($line, '"([a-z][a-z0-9_]*)"\s*,\s*FlavorFace\.')) { $kindIds += $m.Groups[1].Value }
    }
}
if ($kindIds.Count -gt 0) { Ok ('原语台账可解析：' + $kindIds.Count + ' 种') }
else { Fail '无法从 FlavorEffectKind 解析原语台账（格式变了就更新本脚本）' }

# 2.2 flavors/*.json（主资源 + testpack）的 effect type 必须已登记
$flavorFiles = @()
$flavorFiles += @(Get-ChildItem -Path (Join-Path $dataDir 'flavors') -Filter *.json -ErrorAction SilentlyContinue)
$flavorFiles += @(Get-ChildItem -Path (Join-Path $Root 'testpack\data\starwardhearth\flavors') -Filter *.json -ErrorAction SilentlyContinue)
$badTypes = New-Object 'System.Collections.Generic.List[string]'
$flavorCount = 0
foreach ($f in $flavorFiles) {
    $json = $null
    try { $json = Get-Content -Path $f.FullName -Raw -Encoding UTF8 | ConvertFrom-Json }
    catch { Fail ('风味 JSON 解析失败：' + $f.Name + ' —— ' + $_.Exception.Message); continue }
    $flavorCount++
    if ($null -eq $json.effects) { Warn ($f.Name + '：没有 effects 字段（空风味）'); continue }
    foreach ($eff in @($json.effects)) {
        $t = [string]$eff.type
        if ($t -eq '') { $badTypes.Add($f.Name + ' -> （缺少 type）') }
        # 附属模组的外部原语（modid:type）不在主模组枚举台账里：这里放行，由运行期注册表解析校验
        elseif ($t.Contains(':')) { continue }
        elseif ($kindIds -notcontains $t) { $badTypes.Add($f.Name + ' -> ' + $t) }
    }
}
if ($badTypes.Count -eq 0) { Ok ('风味原语 type 全部已登记（' + $flavorCount + ' 个风味文件）') }
else {
    Fail ('风味用了未登记的原语 type ' + $badTypes.Count + ' 处（运行时静默失效）：')
    $badTypes | Select-Object -First 8 | ForEach-Object { Warn ('  ' + $_) }
}

# 2.3 资源 JSON 里的模组 ID 引用必须已注册（按 JSON 结构遍历，跳过 type / parent / tag 等非 ID 位置）
function Walk-Json {
    param($Node, [string]$Path, [scriptblock]$Visit)
    if ($null -eq $Node) { return }
    if ($Node -is [string]) { & $Visit $Node $Path; return }
    if ($Node -is [bool] -or $Node -is [int] -or $Node -is [long] -or $Node -is [double]) { return }
    if ($Node -is [System.Object[]]) {
        for ($i = 0; $i -lt $Node.Count; $i++) { Walk-Json $Node[$i] ($Path + '[' + $i + ']') $Visit }
        return
    }
    foreach ($p in $Node.PSObject.Properties) { Walk-Json $p.Value ($Path + '.' + $p.Name) $Visit }
}

$known = @($itemReg + $blockReg | Select-Object -Unique)
$deadRefs = New-Object 'System.Collections.Generic.List[string]'
$skipLeaf = @('type', 'parent', 'function', 'trigger', 'tag')
$refDirs = @('recipes', 'loot_tables', 'advancements', 'flavors', 'multiblock')
foreach ($d in $refDirs) {
    $dir = Join-Path $dataDir $d
    if (-not (Test-Path $dir)) { continue }
    foreach ($f in @(Get-ChildItem -Path $dir -Recurse -Filter *.json)) {
        $json = $null
        try { $json = Get-Content -Path $f.FullName -Raw -Encoding UTF8 | ConvertFrom-Json }
        catch { Fail ('JSON 解析失败：' + $d + '/' + $f.Name); continue }
        Walk-Json $json '' {
            param($value, $path)
            if (-not $value.StartsWith('starwardhearth:')) { return }
            if ($skipLeaf -contains (($path -split '\.')[-1])) { return }
            $id = $value.Substring('starwardhearth:'.Length)
            if ($id.Contains('/')) { return }
            if ($known -notcontains $id) { $deadRefs.Add($d + '/' + (Split-Path $f -Leaf) + ' -> ' + $value) }
        }
    }
}
if ($deadRefs.Count -eq 0) { Ok '数据包引用的模组物品 / 方块 ID 全部已注册' }
else {
    Fail ('数据包引用了未注册的 ID ' + $deadRefs.Count + ' 处：')
    $deadRefs | Select-Object -First 8 | ForEach-Object { Warn ('  ' + $_) }
}

# 2.4 结构配方的标签引用必须有对应标签文件（原版标签放行）
$tagDir = Join-Path $dataDir 'tags\blocks'
$badTags = New-Object 'System.Collections.Generic.List[string]'
$mbDir = Join-Path $dataDir 'multiblock'
if (Test-Path $mbDir) {
    foreach ($f in @(Get-ChildItem -Path $mbDir -Filter *.json)) {
        $json = Get-Content -Path $f.FullName -Raw -Encoding UTF8 | ConvertFrom-Json
        foreach ($part in @($json.parts)) {
            $tag = [string]$part.tag
            if ($tag -eq '' -or $tag.StartsWith('#')) { continue }
            if ($tag.StartsWith('starwardhearth:')) {
                $name = $tag.Substring('starwardhearth:'.Length)
                if (-not (Test-Path (Join-Path $tagDir ($name + '.json')))) { $badTags.Add($f.Name + ' -> ' + $tag) }
            }
        }
    }
}
if ($badTags.Count -eq 0) { Ok '结构配方的标签引用全部存在' }
else {
    Fail ('结构配方引用了不存在的标签 ' + $badTags.Count + ' 处：')
    $badTags | ForEach-Object { Warn ('  ' + $_) }
}

# 2.5 进度的 parent 链必须闭合（minecraft: 放行）
$advDir = Join-Path $dataDir 'advancements'
$badParents = New-Object 'System.Collections.Generic.List[string]'
$advCount = 0
if (Test-Path $advDir) {
    foreach ($f in @(Get-ChildItem -Path $advDir -Recurse -Filter *.json)) {
        $advCount++
        $json = Get-Content -Path $f.FullName -Raw -Encoding UTF8 | ConvertFrom-Json
        $parent = [string]$json.parent
        if ($parent -eq '' -or -not $parent.StartsWith('starwardhearth:')) { continue }
        $rel = $parent.Substring('starwardhearth:'.Length) -replace '/', '\'
        if (-not (Test-Path (Join-Path $advDir ($rel + '.json')))) { $badParents.Add($f.Name + ' -> ' + $parent) }
    }
}
if ($badParents.Count -eq 0) { Ok ('进度 parent 链全部存在（' + $advCount + ' 个进度）') }
else {
    Fail ('进度 parent 指向不存在的进度 ' + $badParents.Count + ' 处：')
    $badParents | ForEach-Object { Warn ('  ' + $_) }
}

# 2.6 手记外置章节存在；disabledBy 只认三种条件键
$guideRoot = Join-Path $resDir 'assets\starwardhearth\guide'
$badChapters = New-Object 'System.Collections.Generic.List[string]'
$badDisabled = New-Object 'System.Collections.Generic.List[string]'
$allowedDisabled = @('meteor', 'flavor', 'domain')
if (Test-Path $guideRoot) {
    foreach ($lang in @('zh_cn', 'en_us')) {
        $book = Join-Path $guideRoot ($lang + '\book.json')
        if (-not (Test-Path $book)) { continue }
        $text = Get-Content -Path $book -Raw -Encoding UTF8
        foreach ($m in [regex]::Matches($text, '"file"\s*:\s*"([A-Za-z0-9_\-]+)"')) {
            $name = $m.Groups[1].Value
            if (-not (Test-Path (Join-Path $guideRoot ('chapters\' + $name + '.json')))) {
                $badChapters.Add($lang + '/book.json -> chapters/' + $name + '.json')
            }
        }
    }
    foreach ($f in @(Get-ChildItem -Path (Join-Path $guideRoot 'chapters') -Filter *.json -ErrorAction SilentlyContinue)) {
        $text = Get-Content -Path $f.FullName -Raw -Encoding UTF8
        foreach ($m in [regex]::Matches($text, '"disabledBy"\s*:\s*"([a-z_]*)"')) {
            if ($allowedDisabled -notcontains $m.Groups[1].Value) { $badDisabled.Add($f.Name + ' -> ' + $m.Groups[1].Value) }
        }
    }
}
if ($badChapters.Count -eq 0) { Ok '手记外置章节引用全部存在' }
else {
    Fail ('手记引用了不存在的外置章节 ' + $badChapters.Count + ' 处：')
    $badChapters | ForEach-Object { Warn ('  ' + $_) }
}
if ($badDisabled.Count -eq 0) { Ok '手记 disabledBy 只用 meteor / flavor / domain' }
else {
    Fail ('手记 disabledBy 出现未知条件键 ' + $badDisabled.Count + ' 处：')
    $badDisabled | ForEach-Object { Warn ('  ' + $_) }
}

# 2.7 每条被 effect 调用的槽位，必须在对应累加器里被 override 且方法体非空
#   2026-12-12 把槽位全改成 default 空实现后，漏 override 不再报编译错——这一条是唯一的机器兜底。
#   判据反过来做：从「effect 实际调用了什么」出发，而不是从「接口声明了什么」，
#   这样兼容重载（heal(int) / bleed(int) 没人调用）不会变成误报。
$slotDir = Join-Path $pkgDir 'flavor\effect\slot'
$effectDir = Join-Path $pkgDir 'flavor\effect'
# 槽位接口 -> 唯一实现它的累加器文件。这是设计事实（一份资源一个接口、一个接口只归一个面），
# 不是行号；拆接口或换累加器时这里必须同步。
$slotOwner = @{
    'DomainRuleSlots'      = 'DomainRules.java'
    'DomainRateSlots'      = 'DomainRules.java'
    'DomainExtraSlots'     = 'DomainRules.java'
    'DomainPulseSlots'     = 'DomainRules.java'
    'DomainWindowSlots'    = 'DomainRules.java'
    'DomainAttributeSlots' = 'DomainRules.java'
    'DomainGateSlots'      = 'DomainRules.java'
    'StarSlots'            = 'StarStats.java'
    'GeometrySlots'        = 'DomainGeometryRules.java'
}
# 守卫的守卫：新加一个槽位接口却忘了登记上面的映射，2.7 会静默跳过它（不报错 = 悄悄不查），
# 所以先把「目录里的接口」与「映射表」对一遍。
$unmappedSlots = New-Object 'System.Collections.Generic.List[string]'
if (Test-Path $slotDir) {
    foreach ($f in @(Get-ChildItem -Path $slotDir -Filter *.java -ErrorAction SilentlyContinue)) {
        if ($f.BaseName -eq 'package-info') { continue }
        if (-not $slotOwner.ContainsKey($f.BaseName)) { $unmappedSlots.Add($f.Name) }
    }
}
if ($unmappedSlots.Count -eq 0) { Ok ('槽位接口全部已登记累加器（' + $slotOwner.Count + ' 个）') }
else {
    Fail ('槽位接口没登记累加器 ' + $unmappedSlots.Count + ' 个（2.7 会漏查这些接口的效果）：')
    $unmappedSlots | ForEach-Object { Warn ('  ' + $_) }
}
# 方法名 -> 槽位接口：解析接口里的 default void 声明
$slotOf = @{}
foreach ($f in @(Get-ChildItem -Path $slotDir -Filter *.java -ErrorAction SilentlyContinue)) {
    $iface = [System.IO.Path]::GetFileNameWithoutExtension($f.Name)
    if (-not $slotOwner.ContainsKey($iface)) { continue }
    foreach ($line in (Get-CodeLines $f.FullName)) {
        foreach ($m in [regex]::Matches($line, '^\s*default\s+void\s+([a-zA-Z]\w*)\s*\(')) {
            $slotOf[$m.Groups[1].Value] = $iface
        }
    }
}
if ($slotOf.Count -eq 0) {
    Fail '无法从 flavor/effect/slot/ 解析槽位方法（目录或格式变了就更新本脚本）'
} else {
    $slotProblems = New-Object 'System.Collections.Generic.List[string]'
    $slotCalls = 0
    foreach ($f in @(Get-ChildItem -Path $effectDir -Filter *.java -ErrorAction SilentlyContinue)) {
        $lines = Get-CodeLines $f.FullName
        for ($i = 0; $i -lt $lines.Count; $i++) {
            foreach ($m in [regex]::Matches($lines[$i], 'merger\.([a-zA-Z]\w*)\s*\(')) {
                $name = $m.Groups[1].Value
                $slotCalls++
                if (-not $slotOf.ContainsKey($name)) {
                    $slotProblems.Add($f.Name + ':' + ($i + 1) + ' -> ' + $name + '（不是任何槽位接口的方法）')
                    continue
                }
                $owner = $slotOwner[$slotOf[$name]]
                $ownerLines = Get-CodeLines (Join-Path $pkgDir ('flavor\' + $owner))
                $body = Get-MethodBody $ownerLines $name
                if ($null -eq $body) {
                    $slotProblems.Add($f.Name + ':' + ($i + 1) + ' -> ' + $name + '（' + $owner + ' 没 override，效果永不生效）')
                    continue
                }
                # 判空：把方法体拼成一行，去掉签名与所有大括号后看还剩什么
                $text = ($ownerLines[$body.Start..$body.End] -join ' ')
                $text = $text -replace 'public\s+void\s+' + $name + '\s*\([^)]*\)', ''
                $text = $text -replace '[{}]', ''
                if ($text.Trim() -eq '') {
                    $slotProblems.Add($f.Name + ':' + ($i + 1) + ' -> ' + $name + '（' + $owner + ' 里是空实现）')
                }
            }
        }
    }
    if ($slotProblems.Count -eq 0) {
        Ok ('原语槽位全部有非空实现（' + $slotOf.Count + ' 个槽位方法，' + $slotCalls + ' 处调用）')
    } else {
        Fail ('槽位未实现 / 空实现 ' + $slotProblems.Count + ' 处（编译不报错，效果永不生效）：')
        $slotProblems | Select-Object -First 8 | ForEach-Object { Warn ('  ' + $_) }
    }
}

# ---------- 汇总 ----------
Write-Host ''
Write-Host ('== 汇总：' + $script:oks + ' ok / ' + $script:warns + ' warn / ' + $script:fails + ' fail ==') -ForegroundColor Cyan

if ($Report) {
    Write-Host ''
    Write-Host '== 现状快照 ==' -ForegroundColor Cyan
    Write-Host ('物品注册: ' + ($itemReg -join ', '))
    Write-Host ('方块注册: ' + ($blockReg -join ', '))
    Write-Host ('原语台账: ' + ($kindIds -join ', '))
    Write-Host ('风味文件: ' + $flavorCount + '（含 testpack）')
    $pkgInfo = @(Get-ChildItem -Path $javaDir -Recurse -Filter package-info.java |
        ForEach-Object { $_.Directory.FullName.Replace($pkgDir + '\', '') })
    Write-Host ('package-info 覆盖: ' + ($pkgInfo -join ' / '))
}

if ($script:fails -gt 0) { exit 1 }
exit 0

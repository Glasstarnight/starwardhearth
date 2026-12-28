<#
  文档一致性自检（只读，不改任何文件、不编译）

  用法：
      pwsh -File tools/check_docs.ps1
      powershell -ExecutionPolicy Bypass -File tools\check_docs.ps1

  !! 本文件必须保存为 UTF-8 with BOM !!
  Windows PowerShell 5.1 会把「无 BOM 的 UTF-8」当 ANSI 解析，中文注释会让整个脚本报
  “Missing closing '}'” 之类的假语法错（实测过）。任何编辑器改完都要确认编码仍是 UTF-8 BOM。

  退出码：0 = 全部通过（可能有 warn）；1 = 至少一条 FAIL。

  检查项：
    1. lang 规范（LangSpec 第 9 章的 1~5 条）
    2. 文档锚点（文档引用的 .java / lang 键 / 配置键是否真实存在）
    3. 计数断言（协议号、网络包数量与代码是否一致）

  误报口径（重要）：
    - 只检查“项目自己的类”，原版 / 第三方类名请加进 $javaIgnore。
    - 文档里写成 `Domain*Effect.java` 这种通配形式不当作文件引用（lookbehind 排除 * 前缀）。
    - lang 键若只是某个真实键的前缀（族引用，如 `book.starwardhearth.ui`），不算失效。
    - 含 `starwardhearth` 的串按 lang 键处理，不参与配置键检查。
#>
param([string]$Root, [switch]$Report)

$ErrorActionPreference = 'Stop'
if (-not $Root) { $Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path }
$Root = (Resolve-Path $Root).Path

$script:fails = 0
$script:warns = 0
$script:oks = 0

function Ok {
    param([string]$m)
    $script:oks++
    Write-Host ("  [ ok ] " + $m) -ForegroundColor DarkGreen
}
function Warn {
    param([string]$m)
    $script:warns++
    Write-Host ("  [warn] " + $m) -ForegroundColor Yellow
}
function Fail {
    param([string]$m)
    $script:fails++
    Write-Host ("  [FAIL] " + $m) -ForegroundColor Red
}
function New-StrSet {
    param([string[]]$items)
    $s = New-Object 'System.Collections.Generic.HashSet[string]'
    foreach ($i in $items) { if ($null -ne $i) { [void]$s.Add($i) } }
    return ,$s
}

$langDir = Join-Path $Root 'src\main\resources\assets\starwardhearth\lang'
$zhPath = Join-Path $langDir 'zh_cn.json'
$enPath = Join-Path $langDir 'en_us.json'
$cfgPath = Join-Path $Root 'src\main\java\com\glasstarnight\starwardhearth\Config.java'

$zhKeys = @()
$zhSet = $null
$enSet = $null

# ---------- 1. lang 规范 ----------
Write-Host ''
Write-Host '== 1. lang 规范 ==' -ForegroundColor Cyan

if (-not (Test-Path $zhPath) -or -not (Test-Path $enPath)) {
    Fail '找不到 lang 文件（zh_cn.json / en_us.json）'
} else {
    $zh = Get-Content $zhPath -Raw -Encoding UTF8 | ConvertFrom-Json
    $en = Get-Content $enPath -Raw -Encoding UTF8 | ConvertFrom-Json
    $zhKeys = @($zh.PSObject.Properties.Name)
    $enKeys = @($en.PSObject.Properties.Name)
    $zhSet = New-StrSet $zhKeys
    $enSet = New-StrSet $enKeys

    $onlyZh = @($zhKeys | Where-Object { -not $enSet.Contains($_) })
    $onlyEn = @($enKeys | Where-Object { -not $zhSet.Contains($_) })
    if ($onlyZh.Count -eq 0 -and $onlyEn.Count -eq 0) {
        Ok ("中英键集合一致（" + $zhKeys.Count + " : " + $enKeys.Count + "）")
    } else {
        Fail ("中英键集合不一致：只在 zh " + $onlyZh.Count + " 条、只在 en " + $onlyEn.Count + " 条")
        $onlyZh | Select-Object -First 5 | ForEach-Object { Warn ("  只在 zh: " + $_) }
        $onlyEn | Select-Object -First 5 | ForEach-Object { Warn ("  只在 en: " + $_) }
    }

    $white = @('item','block','entity','effect','enchantment','potion','biome','key','death','itemGroup','tag','container','advancements','screen','message','config','commands','guide','hud','book','structure_set','stat')
    $whiteSet = New-StrSet $white
    $badDomain = @($zhKeys | Where-Object { -not $whiteSet.Contains((($_ -split '\.')[0])) })
    if ($badDomain.Count -eq 0) {
        Ok 'domain 全部合规（无裸根键）'
    } else {
        Fail ("domain 不在白名单：" + $badDomain.Count + " 条")
        $badDomain | Select-Object -First 8 | ForEach-Object { Warn ("  " + $_) }
    }

    # 段数：去掉末尾 sub 后再数；config / commands / 配置栏目名另有例外
    $subKeys = @('title','desc','hint','tooltip','label')
    $longKeys = @()
    $longCfgGroup = @()
    foreach ($k in $zhKeys) {
        $p = $k -split '\.'
        if ($p[0] -eq 'config' -or $p[0] -eq 'commands') { continue }
        if ($k.StartsWith('screen.starwardhearth.config.group.')) { $longCfgGroup += $k; continue }
        $n = $p.Count
        if ($subKeys -contains $p[$n - 1]) { $n-- }
        if ($n -gt 5) { $longKeys += $k }
    }
    if ($longKeys.Count -eq 0) {
        Ok '段数 ≤ 5（含末尾 sub；config / commands / 配置栏目名除外）'
    } else {
        Fail ("段数 > 5 且不在例外内：" + $longKeys.Count + " 条")
        $longKeys | Select-Object -First 5 | ForEach-Object { Warn ("  " + $_) }
    }
    if ($longCfgGroup.Count -gt 0) {
        Warn ('配置界面栏目名 ' + $longCfgGroup.Count + ' 条层级较深（跟随配置树，已知例外）')
    }

    # 大小写：config 为 camelCase；unit.* 是单位后缀表，不受限
    $caseBad = @()
    foreach ($k in $zhKeys) {
        $p = $k -split '\.'
        if ($p[0] -ne 'config' -or $p.Count -lt 4) { continue }
        if ($k.StartsWith('config.starwardhearth.unit.')) { continue }
        for ($i = 2; $i -lt $p.Count; $i++) {
            if ($p[$i] -match '_') { $caseBad += $k; break }
        }
    }
    if ($caseBad.Count -eq 0) {
        Ok 'config domain 全部 camelCase（unit.* 除外）'
    } else {
        Warn ("config domain 出现下划线：" + $caseBad.Count + " 条")
        $caseBad | Select-Object -First 5 | ForEach-Object { Warn ("  " + $_) }
    }

    $phBad = @()
    foreach ($k in $zhKeys) {
        if (-not $enSet.Contains($k)) { continue }
        $zv = [string]($zh.PSObject.Properties[$k].Value)
        $ev = [string]($en.PSObject.Properties[$k].Value)
        $a = @([regex]::Matches($zv, '%(\d+)\$s') | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique)
        $b = @([regex]::Matches($ev, '%(\d+)\$s') | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique)
        if (($a -join ',') -ne ($b -join ',')) { $phBad += $k }
    }
    if ($phBad.Count -eq 0) {
        Ok '占位符索引中英一致'
    } else {
        Fail ("占位符索引不一致：" + $phBad.Count + " 条")
        $phBad | Select-Object -First 5 | ForEach-Object { Warn ("  " + $_) }
    }
}

# ---------- 1b. 代码 → lang 引用 ----------
Write-Host ''
Write-Host '== 1b. 代码引用的 lang 键 ==' -ForegroundColor Cyan

if ($null -ne $zhSet) {
    $javaFiles = Get-ChildItem (Join-Path $Root 'src\main\java') -Recurse -Filter *.java
    $refCount = 0
    $deadKeys = @()
    foreach ($f in $javaFiles) {
        $t = Get-Content $f.FullName -Raw -Encoding UTF8
        $m = [regex]::Matches($t, '"((?:[a-z][a-z0-9_]*\.)+starwardhearth\.[a-z0-9_.]+)"')
        foreach ($x in $m) {
            $k = $x.Groups[1].Value
            if ($k.EndsWith('.')) { continue }   # 动态拼接的前缀，跳过
            $refCount++
            if ($zhSet.Contains($k)) { continue }
            $isPrefix = $false
            foreach ($kk in $zhKeys) { if ($kk.StartsWith($k + '.')) { $isPrefix = $true; break } }
            if (-not $isPrefix) { $deadKeys += ($f.BaseName + ': ' + $k) }
        }
    }
    if ($deadKeys.Count -eq 0) {
        Ok ('代码引用的 lang 键全部存在（' + $refCount + ' 处字面量）')
    } else {
        Fail ('代码引用了不存在的 lang 键 ' + $deadKeys.Count + ' 处')
        $deadKeys | Select-Object -First 8 | ForEach-Object { Warn ('  ' + $_) }
    }
}

# ---------- 2. 文档锚点 ----------
Write-Host ''
Write-Host '== 2. 文档锚点 ==' -ForegroundColor Cyan

$javaDir = Join-Path $Root 'src\main\java'
$javaFilesForCheck = @(Get-ChildItem $javaDir -Recurse -Filter *.java)
$testJavaDir = Join-Path $Root 'tools\selftest'
if (Test-Path $testJavaDir) { $javaFilesForCheck += @(Get-ChildItem $testJavaDir -Filter *.java) }
# GameTest 类在独立 source set（src/gametest/java）里，文档同样会引用它们
$gametestJavaDir = Join-Path $Root 'src\gametest\java'
if (Test-Path $gametestJavaDir) { $javaFilesForCheck += @(Get-ChildItem $gametestJavaDir -Recurse -Filter *.java) }
$javaSet = New-StrSet @($javaFilesForCheck | ForEach-Object { $_.BaseName })

$docs = @()
$docDir = Join-Path $Root 'Projectdocx'
if (Test-Path $docDir) { $docs += @(Get-ChildItem $docDir -Filter *.md | ForEach-Object { $_.FullName }) }
# 归档日志（Projectdocx/changelog/）跳过锚点检查：它记录的是“当时的类”，文件后来被删是正常的。
$archDir = Join-Path $docDir 'changelog'
$archCount = 0
if (Test-Path $archDir) { $archCount = @(Get-ChildItem $archDir -Filter *.md).Count }
if ($archCount -gt 0) {
    Write-Host ('  （归档日志 ' + $archCount + ' 个文件跳过锚点检查：历史记录允许引用已删除的类）') -ForegroundColor DarkGray
}
foreach ($extra in @('README.md', 'THIRD-PARTY.md', 'AGENTS.md')) {
    $p = Join-Path $Root $extra
    if (Test-Path $p) { $docs += $p }
}

# 文档里作为“占位示例”或“原版类”出现的名字，不当作项目文件引用
$javaIgnore = @('info', 'ModXXX', 'Effect')

# spec 定义与默认常量已按域拆到 config/Config*.java，配置键可能在域类里（注释里也写键名）
$cfgText = ''
$cfgFiles = @($cfgPath) + @(Get-ChildItem (Join-Path $Root 'src\main\java\com\glasstarnight\starwardhearth\config') -Filter 'Config*.java' -File | ForEach-Object { $_.FullName })
foreach ($cf in $cfgFiles) {
    if (Test-Path $cf) { $cfgText += (Get-Content $cf -Raw -Encoding UTF8) + "`n" }
}
$cfgRoots = 'stargazing|meteor|search|flavor|guidingStar|preview|mirror|starfield|guide'

foreach ($d in $docs) {
    $name = Split-Path $d -Leaf
    $text = Get-Content $d -Raw -Encoding UTF8

    # 前面不允许是单词字符或 *（排除 Domain*Effect.java 这类通配写法）
    $refs = @([regex]::Matches($text, '(?<![\w*])[A-Za-z][A-Za-z0-9_]*\.java') |
        ForEach-Object { $_.Value -replace '\.java$', '' } | Sort-Object -Unique)
    $miss = @($refs | Where-Object { $javaIgnore -notcontains $_ -and -not $javaSet.Contains($_) })
    if ($miss.Count -eq 0) {
        Ok ($name + "：.java 引用全部存在（" + $refs.Count + " 个）")
    } else {
        Fail ($name + "：引用了不存在的 .java -> " + ($miss -join ', '))
    }

    if ($null -ne $zhSet) {
        $keyRefs = @([regex]::Matches($text, '(?:[a-z][a-z0-9_]*\.)+starwardhearth\.[a-z0-9_]+') |
            ForEach-Object { $_.Value } | Sort-Object -Unique)
        $dead = @()
        foreach ($k in $keyRefs) {
            if ($zhSet.Contains($k)) { continue }
            $isPrefix = $false
            foreach ($kk in $zhKeys) {
                if ($kk.StartsWith($k + '.')) { $isPrefix = $true; break }
            }
            if (-not $isPrefix) { $dead += $k }
        }
        if ($dead.Count -eq 0) {
            if ($keyRefs.Count -gt 0) { Ok ($name + "：lang 键引用全部存在（" + $keyRefs.Count + " 个）") }
        } else {
            Warn ($name + "：可能失效的 lang 键 " + $dead.Count + " 个 -> " + (($dead | Select-Object -First 4) -join ', '))
        }
    }

    if ($cfgText -ne '') {
        $cfgRefs = @([regex]::Matches($text, '(?<![\w.])(?:' + $cfgRoots + ')\.[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+') |
            ForEach-Object { $_.Value } |
            Where-Object { $_.IndexOf('starwardhearth') -lt 0 -and -not $_.EndsWith('.tooltip') } |
            Sort-Object -Unique)
        $cfgMissing = @($cfgRefs | Where-Object { $cfgText.IndexOf($_) -lt 0 })
        if ($cfgMissing.Count -eq 0) {
            if ($cfgRefs.Count -gt 0) { Ok ($name + "：配置键引用全部存在（" + $cfgRefs.Count + " 个）") }
        } else {
            Warn ($name + "：代码里找不到的配置键 " + $cfgMissing.Count + " 个 -> " + (($cfgMissing | Select-Object -First 4) -join ', '))
        }
    }
}

# ---------- 3. 计数断言 ----------
Write-Host ''
Write-Host '== 3. 计数断言 ==' -ForegroundColor Cyan

$netPath = Join-Path $Root 'src\main\java\com\glasstarnight\starwardhearth\network\ModNetwork.java'
$notePath = Join-Path $Root 'Projectdocx\ProjectNote.md'

if ((Test-Path $netPath) -and (Test-Path $notePath)) {
    $net = Get-Content $netPath -Raw -Encoding UTF8
    $note = Get-Content $notePath -Raw -Encoding UTF8

    $proto = [regex]::Match($net, 'PROTOCOL_VERSION\s*=\s*"(\d+)"').Groups[1].Value
    $pktCount = ([regex]::Matches($net, 'messageBuilder\(')).Count

    $noteProto = [regex]::Match($note, '协议\s*`"(\d+)"`').Groups[1].Value
    if ($noteProto -eq '') {
        Warn 'ProjectNote 里没找到「协议 `"NN"`」的写法，跳过协议号比对'
    } elseif ($noteProto -eq $proto) {
        Ok ('协议号一致（"' + $proto + '"）')
    } else {
        Fail ('协议号不一致：代码 "' + $proto + '"，ProjectNote "' + $noteProto + '"')
    }

    $notePkt = [regex]::Match($note, '（(\d+) 个，协议').Groups[1].Value
    if ($notePkt -eq '') {
        Warn 'ProjectNote 里没找到「（NN 个，协议」的写法，跳过包数量比对'
    } elseif ($notePkt -eq [string]$pktCount) {
        Ok ('网络包数量一致（' + $pktCount + ' 个）')
    } else {
        Fail ('网络包数量不一致：代码注册 ' + $pktCount + ' 个，ProjectNote 写 ' + $notePkt + ' 个')
    }

    Ok ('当前 lang 键数（zh）= ' + $zhKeys.Count + '；若与 LangSpec 第 8 章合计不一致，改文档别改脚本')
} else {
    Warn '缺少 ModNetwork.java 或 ProjectNote.md，跳过计数断言'
}

# ---------- 汇总 ----------
Write-Host ''
Write-Host ('== 汇总：' + $script:oks + ' ok / ' + $script:warns + ' warn / ' + $script:fails + ' fail ==') -ForegroundColor Cyan

# ---------- 现状快照（-Report 才输出） ----------
if ($Report) {
    Write-Host ''
    Write-Host '== 现状快照（文档里的表格应由这里生成，别手抄） ==' -ForegroundColor Cyan

    if ($null -ne $zhSet) {
        Write-Host ('lang 键数（zh / en）: ' + $zhKeys.Count + ' / ' + $enKeys.Count)
        $dist = @($zhKeys | ForEach-Object { ($_ -split '\.')[0] } | Group-Object | Sort-Object Count -Descending)
        $parts = @()
        foreach ($g in $dist) { $parts += ($g.Name + ' ' + $g.Count) }
        Write-Host ('domain 分布: ' + ($parts -join ' / '))
    }

    if (Test-Path $netPath) {
        $netText = Get-Content $netPath -Raw -Encoding UTF8
        $proto = [regex]::Match($netText, 'PROTOCOL_VERSION\s*=\s*"(\d+)"').Groups[1].Value
        $pkts = ([regex]::Matches($netText, 'messageBuilder\(')).Count
        Write-Host ('协议号: "' + $proto + '"；注册网络包: ' + $pkts + ' 个')
    }

    $regs = @(
        @{ 名 = '物品'; 文件 = 'item\ModItems.java' },
        @{ 名 = '方块'; 文件 = 'block\ModBlocks.java' },
        @{ 名 = '效果'; 文件 = 'effect\ModEffects.java' }
    )
    $regParts = @()
    foreach ($r in $regs) {
        $p = Join-Path $Root ('src\main\java\com\glasstarnight\starwardhearth\' + $r.文件)
        if (Test-Path $p) {
            $c = ([regex]::Matches((Get-Content $p -Raw -Encoding UTF8), '\.register\("')).Count
            $regParts += ($r.名 + ' ' + $c)
        }
    }
    Write-Host ('注册: ' + ($regParts -join ' / '))

    $packs = @(
        @{ 名 = 'flavors'; 路径 = 'data\starwardhearth\flavors' },
        @{ 名 = 'multiblock'; 路径 = 'data\starwardhearth\multiblock' },
        @{ 名 = 'advancements'; 路径 = 'data\starwardhearth\advancements' },
        @{ 名 = 'recipes'; 路径 = 'data\starwardhearth\recipes' }
    )
    $packParts = @()
    foreach ($k in $packs) {
        $d = Join-Path $Root ('src\main\resources\' + $k.路径)
        if (Test-Path $d) { $packParts += ($k.名 + ' ' + @(Get-ChildItem $d -Recurse -Filter *.json).Count) }
    }
    Write-Host ('数据包: ' + ($packParts -join ' / '))

    Write-Host ''
    Write-Host '文档核对日期:'
    foreach ($d in $docs) {
        $t = Get-Content $d -Raw -Encoding UTF8
        $m = [regex]::Match($t, '最后核对[^\d]{0,12}(\d{4}-\d{2}-\d{2})[^\n]*?@\s*([0-9a-fA-F]{7})')
        if ($m.Success) { $stamp = ($m.Groups[1].Value + ' @ ' + $m.Groups[2].Value) } else { $stamp = '（未标）' }
        Write-Host ('  ' + (Split-Path $d -Leaf) + ': ' + $stamp)
    }

    $jf = @(Get-ChildItem (Join-Path $Root 'src\main\java') -Recurse -Filter *.java)
    $sum = 0
    foreach ($f in $jf) { $sum += @(Get-Content $f.FullName -Encoding UTF8).Count }
    Write-Host ''
    Write-Host ('代码体量: ' + $jf.Count + ' 个 .java / ' + $sum + ' 行（未编译，行数含注释与空行）')
}

if ($script:fails -gt 0) { exit 1 }
exit 0

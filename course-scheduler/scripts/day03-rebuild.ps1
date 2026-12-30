# =====================================================================
# day03-rebuild.ps1：一键重建 Day3 验收所用的真实 MySQL 8 变体库
# 用法（密码只从环境变量 MYSQL_PWD 读取，不写入任何文件）：
#   $env:MYSQL_PWD = '<数据库密码>'
#   .\scripts\day03-rebuild.ps1                 # 重建全部 day03 库
#   .\scripts\day03-rebuild.ps1 -Only four       # 只重建原始四班库（40 座、已冻结）
#   .\scripts\day03-rebuild.ps1 -Only lab39      # 只重建 39 座机房变体
#
# 造数脚本统一位于 src/test/resources/day03/（冻结前副本 01_four_sections.sql），
# 每个变体都从冻结前副本开始：执行变体 SQL -> 执行 02_freeze.sql（或手工调用 freeze 接口）得到冻结快照。
#   scheduler_day03_four       原始四班库：普通 E101 40 座 + 机房 E201 40 座，8 条候选，已冻结
#   scheduler_day03_lab39      只把机房改成 39 座：B、C 无可用位置（ROOM_CAPACITY 39/40）
#   scheduler_day03_infeasible C 只留 P2、D 只留 P3：6 条候选，A 三个位置分别被 B/C/D 挡住
#   scheduler_day03_travel     机房移到西区、A 只能选 P2：张老师跨区换场 20 分钟 -> TRAVEL_GAP
#   scheduler_day03_boundary   在通勤变体上只把机房移回东区：同校区不查通勤 -> OPTIMAL 7 分
#   scheduler_day03_reordered  用 01_four_sections_reordered.sql 倒序插入的等价四班库：D3-01 输入顺序稳定性
# =====================================================================
param(
    [ValidateSet('all', 'four', 'lab39', 'infeasible', 'travel', 'boundary', 'reordered')]
    [string]$Only = 'all',
    [string]$HostName = '127.0.0.1',
    [int]$Port = 3306,
    [string]$User = 'root'
)

$ErrorActionPreference = 'Stop'
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
if (-not (Test-Path -LiteralPath $mysql)) {
    $mysql = (Get-Command mysql -ErrorAction Stop).Source
}
if (-not $env:MYSQL_PWD) {
    throw '请先设置环境变量 MYSQL_PWD（数据库密码）；凭据不保存在工程文件中。'
}

$projectRoot = Split-Path -Parent $PSScriptRoot
$migrationDir = Join-Path $projectRoot 'src\main\resources\db\migration'
$migrationFiles = @(Get-ChildItem -LiteralPath $migrationDir -Filter 'V*.sql' | Sort-Object Name | ForEach-Object { $_.FullName })
$day03Dir = Join-Path $projectRoot 'src\test\resources\day03'
$baseSql = Join-Path $day03Dir '01_four_sections.sql'
$reorderedSql = Join-Path $day03Dir '01_four_sections_reordered.sql'
$freezeSql = Join-Path $day03Dir '02_freeze.sql'
$variantDir = Join-Path $day03Dir 'variants'
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)

$variants = [ordered]@{
    four       = @{ Database = 'scheduler_day03_four';       Steps = @() }
    lab39      = @{ Database = 'scheduler_day03_lab39';      Steps = @('01_lab39.sql') }
    infeasible = @{ Database = 'scheduler_day03_infeasible'; Steps = @('02_infeasible_fixed_cd.sql') }
    travel     = @{ Database = 'scheduler_day03_travel';     Steps = @('03_travel_campus.sql') }
    boundary   = @{ Database = 'scheduler_day03_boundary';   Steps = @('04_boundary_same_campus.sql') }
    reordered  = @{ Database = 'scheduler_day03_reordered';  Steps = @(); BaseSql = $reorderedSql }
}

function Invoke-MySqlText {
    param([string]$DbName, [string]$Sql)
    $Sql | & $mysql -h $HostName -P $Port -u $User --default-character-set=utf8mb4 --batch $DbName
    if ($LASTEXITCODE -ne 0) {
        throw "mysql 执行失败（exit $LASTEXITCODE），db=$DbName"
    }
}

function Invoke-SqlFile {
    param([string]$DbName, [string]$File)
    if (-not (Test-Path -LiteralPath $File)) {
        throw "SQL 文件不存在：$File"
    }
    $content = Get-Content -LiteralPath $File -Raw -Encoding UTF8
    $content | & $mysql -h $HostName -P $Port -u $User --default-character-set=utf8mb4 --batch $DbName
    if ($LASTEXITCODE -ne 0) {
        throw "SQL 执行失败：$File（exit $LASTEXITCODE）"
    }
}

$selected = if ($Only -eq 'all') { @($variants.Keys) } else { @($Only) }

foreach ($key in $selected) {
    $variant = $variants[$key]
    $db = $variant.Database
    Write-Host "==== 重建 $key -> $db ===="
    Invoke-MySqlText -DbName 'mysql' -Sql "DROP DATABASE IF EXISTS ``$db``; CREATE DATABASE ``$db`` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
    Invoke-MySqlText -DbName $db -Sql 'SELECT DATABASE() AS current_database, VERSION() AS server_version;'
    foreach ($m in $migrationFiles) {
        Invoke-SqlFile -DbName $db -File $m
    }
    $variantBase = if ($variant.ContainsKey('BaseSql')) { $variant.BaseSql } else { $baseSql }
    Invoke-SqlFile -DbName $db -File $variantBase
    foreach ($step in $variant.Steps) {
        Invoke-SqlFile -DbName $db -File (Join-Path $variantDir $step)
    }
    Invoke-SqlFile -DbName $db -File $freezeSql

    $checkSql = @"
SELECT t.term_code, t.phase, t.frozen,
       (SELECT COUNT(*) FROM section s WHERE s.term_id = t.id) AS section_count,
       (SELECT COUNT(*) FROM section_slot ss JOIN section s2 ON s2.id = ss.section_id WHERE s2.term_id = t.id) AS candidate_count,
       (SELECT GROUP_CONCAT(CONCAT(s3.code, ':', cnt) ORDER BY s3.code SEPARATOR ',')
          FROM section s3
          JOIN (SELECT section_id, COUNT(*) AS cnt FROM section_slot GROUP BY section_id) x ON x.section_id = s3.id
         WHERE s3.term_id = t.id) AS candidates_per_section,
       (SELECT GROUP_CONCAT(CONCAT(r.room_no, ':', r.campus, '/', r.room_type, '/', r.capacity) ORDER BY r.room_no SEPARATOR ',') FROM room r) AS rooms
FROM term t
WHERE t.term_code = 'T26F';
"@
    Invoke-MySqlText -DbName $db -Sql $checkSql
}

Write-Host '==== Day3 变体库重建完成 ===='
# =====================================================================
# day02-rebuild.ps1：一键重建 Day2 验收所用的真实 MySQL 8 变体库
# 用法（密码只从环境变量 MYSQL_PWD 读取，不写入任何文件）：
#   $env:MYSQL_PWD = '<数据库密码>'
#   .\scripts\day02-rebuild.ps1                 # 重建全部 7 个 day02 库
#   .\scripts\day02-rebuild.ps1 -Only main       # 只重建主线库
#   .\scripts\day02-rebuild.ps1 -Only t09_29     # 只重建 29 分钟变体
#
# 变体库（均为 V1 迁移 + Day1 主线夹具 + 冻结前变体 SQL + 冻结）：
#   scheduler_day02_main        T26F 冻结后 12 班主线（无临时 E05，E04=T12）
#   scheduler_day02_single      主线 + 临时 29 座机房 TEMP29（D2-04 ROOM_CAPACITY；其余数据同主线）
#   scheduler_day02_t09_20      E04 教师改为 T09，TUE-P1 结束 09:40（20 分钟，TRAVEL_GAP）
#   scheduler_day02_t09_29      E04=T09，TUE-P1 结束 09:31（29 分钟，TRAVEL_GAP 差 1 分钟）
#   scheduler_day02_t09_30      E04=T09，TUE-P1 结束 09:30（30 分钟，通过）
#   scheduler_day02_overlap_0930  T09 变体 + 新增 M09/MON-P1B 09:30–11:00（重叠 10 分钟，三类冲突）
#   scheduler_day02_overlap_0940  T09 变体 + 新增 M09/MON-P1B 09:40–11:00（端点相接，通过）
# =====================================================================
param(
    [ValidateSet('all', 'main', 'single', 't09_20', 't09_29', 't09_30', 'overlap_0930', 'overlap_0940')]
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
$migrationFile = Join-Path $projectRoot 'src\main\resources\db\migration\V1__init_schema.sql'
$fixtureFiles = @(
    (Join-Path $projectRoot 'src\test\resources\fixtures\01_master.sql'),
    (Join-Path $projectRoot 'src\test\resources\fixtures\02_main_t26f.sql')
)
$day02Sql = Join-Path $PSScriptRoot 'sql\day02'
$freezeFile = Join-Path $PSScriptRoot 'sql\freeze_t26f.sql'
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)

$variants = [ordered]@{
    main         = @{ Database = 'scheduler_day02_main';         Steps = @() }
    single       = @{ Database = 'scheduler_day02_single';       Steps = @('06_temp29_room.sql') }
    t09_20       = @{ Database = 'scheduler_day02_t09_20';       Steps = @('01_t09_e04.sql') }
    t09_29       = @{ Database = 'scheduler_day02_t09_29';       Steps = @('01_t09_e04.sql', '02_tue_p1_end_09_31.sql') }
    t09_30       = @{ Database = 'scheduler_day02_t09_30';       Steps = @('01_t09_e04.sql', '03_tue_p1_end_09_30.sql') }
    overlap_0930 = @{ Database = 'scheduler_day02_overlap_0930'; Steps = @('04_overlap_m09_0930.sql') }
    overlap_0940 = @{ Database = 'scheduler_day02_overlap_0940'; Steps = @('05_overlap_edge_m09_0940.sql') }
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
    Invoke-SqlFile -DbName $db -File $migrationFile
    foreach ($f in $fixtureFiles) {
        Invoke-SqlFile -DbName $db -File $f
    }
    foreach ($step in $variant.Steps) {
        Invoke-SqlFile -DbName $db -File (Join-Path $day02Sql $step)
    }
    Invoke-SqlFile -DbName $db -File $freezeFile

    $checkSql = @"
SELECT t.term_code, t.frozen,
       (SELECT COUNT(*) FROM section s WHERE s.term_id = t.id) AS section_count,
       (SELECT COUNT(*) FROM section_slot ss JOIN section s2 ON s2.id = ss.section_id WHERE s2.term_id = t.id) AS candidate_count,
       (SELECT te.teacher_no FROM section s3 JOIN teacher te ON te.id = s3.teacher_id WHERE s3.term_id = t.id AND s3.code = 'E04') AS e04_teacher,
       (SELECT TIME_FORMAT(sl.end_time, '%H:%i') FROM slot sl WHERE sl.term_id = t.id AND sl.slot_code = 'TUE-P1') AS tue_p1_end,
       (SELECT CONCAT(TIME_FORMAT(sl.start_time, '%H:%i'), '-', TIME_FORMAT(sl.end_time, '%H:%i')) FROM slot sl WHERE sl.term_id = t.id AND sl.slot_code = 'MON-P1B') AS mon_p1b
FROM term t
WHERE t.term_code = 'T26F';
"@
    Invoke-MySqlText -DbName $db -Sql $checkSql
}

Write-Host '==== Day2 变体库重建完成 ===='
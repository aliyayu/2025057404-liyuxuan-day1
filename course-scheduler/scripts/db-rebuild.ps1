# =====================================================================
# db-rebuild.ps1：一键重建数据库（先 SELECT DATABASE() 核对，再迁移、造数）
# 用法示例：
#   $env:MYSQL_PWD = '<数据库密码>'
#   .\scripts\db-rebuild.ps1 -Database scheduler_test_a
#   .\scripts\db-rebuild.ps1 -Database scheduler_test_b
#   .\scripts\db-rebuild.ps1 -Database scheduler_dev
# 说明：
#   - 密码只从环境变量 MYSQL_PWD 读取，不写入任何文件；
#   - scheduler_test_a / scheduler_test_b：删除重建 -> 迁移 V1 -> 造数（12 班未冻结）；
#   - scheduler_dev：只创建空库，供任务 1 只读核对 SELECT DATABASE()。
# =====================================================================
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('scheduler_dev', 'scheduler_test_a', 'scheduler_test_b')]
    [string]$Database,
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
# 按版本号顺序执行 db/migration 下全部 V*.sql（Day1: V1__init_schema.sql；Day3: V2__solve_plan.sql）
$migrationFiles = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src\main\resources\db\migration') -Filter 'V*.sql' |
    Sort-Object Name | ForEach-Object { $_.FullName })
$fixtureFiles = @(
    (Join-Path $projectRoot 'src\test\resources\fixtures\01_master.sql'),
    (Join-Path $projectRoot 'src\test\resources\fixtures\02_main_t26f.sql')
)
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)

function Invoke-MySqlCommand {
    param([string[]]$MySqlArgs)
    & $mysql -h $HostName -P $Port -u $User --default-character-set=utf8mb4 @MySqlArgs
    if ($LASTEXITCODE -ne 0) {
        throw "mysql 命令失败（exit $LASTEXITCODE）：$($MySqlArgs -join ' ')"
    }
}

function Invoke-SqlFile {
    param([string]$DbName, [string]$File)
    Write-Host ">> 执行 $File -> $DbName"
    $content = Get-Content -LiteralPath $File -Raw -Encoding UTF8
    $content | & $mysql -h $HostName -P $Port -u $User --default-character-set=utf8mb4 --batch $DbName
    if ($LASTEXITCODE -ne 0) {
        throw "SQL 执行失败：$File（exit $LASTEXITCODE）"
    }
}

Write-Host "==== 1. 重建数据库 $Database ===="
Invoke-MySqlCommand -MySqlArgs @('-e', "DROP DATABASE IF EXISTS ``$Database``; CREATE DATABASE ``$Database`` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;")

Write-Host "==== 2. 核对当前连接的库名与版本 ===="
Invoke-MySqlCommand -MySqlArgs @('--table', '-e', 'SELECT DATABASE() AS current_database, VERSION() AS server_version;', $Database)

if ($Database -eq 'scheduler_dev') {
    Write-Host '==== scheduler_dev 保持为空库（仅提供只读核对），跳过迁移与造数 ===='
    exit 0
}

Write-Host '==== 3. 执行版本化迁移 ===='
foreach ($m in $migrationFiles) {
    Invoke-SqlFile -DbName $Database -File $m
}

Write-Host '==== 4. 导入测试夹具（主线数据） ===='
foreach ($f in $fixtureFiles) {
    Invoke-SqlFile -DbName $Database -File $f
}

Write-Host '==== 5. 行数概览 ===='
Invoke-MySqlCommand -MySqlArgs @('--table', '-e', @"
SELECT 'term' AS table_name, COUNT(*) AS row_count FROM term
UNION ALL SELECT 'room', COUNT(*) FROM room
UNION ALL SELECT 'slot', COUNT(*) FROM slot
UNION ALL SELECT 'teacher', COUNT(*) FROM teacher
UNION ALL SELECT 'course', COUNT(*) FROM course
UNION ALL SELECT 'cohort', COUNT(*) FROM cohort
UNION ALL SELECT 'student', COUNT(*) FROM student
UNION ALL SELECT 'student_term', COUNT(*) FROM student_term
UNION ALL SELECT 'grade', COUNT(*) FROM grade
UNION ALL SELECT 'section', COUNT(*) FROM section
UNION ALL SELECT 'section_slot', COUNT(*) FROM section_slot;
"@, $Database)

Write-Host "==== 6. 核对主线数据 ===="
Invoke-SqlFile -DbName $Database -File (Join-Path $PSScriptRoot 'sql\verify_main.sql')

Write-Host "==== 完成：$Database 已按 V1 迁移 + 夹具重建 ===="
# =====================================================================
# env.example.ps1 —— 环境变量示例（仅占位值，不含真实凭据）
# 用法：
#   1. 复制本文件为本机私有文件（例如 env.local.ps1），填入真实值；
#   2. 在当前 PowerShell 会话中执行： . .\env.local.ps1
#   3. 同一个会话内再运行 mvn / mysql / db-rebuild.ps1 / newman。
# 注意：填好真实值的文件只保留在本机，不要复制进提交目录或版本库。
# =====================================================================

# ---- 开发库（scheduler_dev，保持空库，供 DevDatabaseProbeTest 只读核对） ----
$env:DEV_DB_URL      = 'jdbc:mysql://127.0.0.1:3306/scheduler_dev?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:DEV_DB_USER     = 'root'
$env:DEV_DB_PASSWORD = 'CHANGE_ME'
$env:DEV_DB_NAME     = 'scheduler_dev'

# ---- 测试库（默认 scheduler_test_a；切到 B 库时把 URL 与 TEST_DB_NAME 同步改为 scheduler_test_b） ----
$env:TEST_DB_URL      = 'jdbc:mysql://127.0.0.1:3306/scheduler_test_a?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:TEST_DB_USER     = 'root'
$env:TEST_DB_PASSWORD = 'CHANGE_ME'
$env:TEST_DB_NAME     = 'scheduler_test_a'

# ---- 三个本地测试账号密码（HTTP Basic；服务启动与测试必需，缺失则启动失败） ----
$env:ADMIN_PASSWORD   = 'CHANGE_ME'
$env:TEACHER_PASSWORD = 'CHANGE_ME'
$env:STUDENT_PASSWORD = 'CHANGE_ME'

# ---- 仅重建脚本与 mysql 客户端命令行临时使用 ----
$env:MYSQL_PWD = 'CHANGE_ME'

# ---- 可选：让 Maven 控制台按 UTF-8 输出（避免 Windows 控制台中文乱码） ----
$env:MAVEN_OPTS = '-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'

Write-Host '[env.example] 请确认已把 CHANGE_ME 替换为本机真实值；本文件不应带着真实值提交。' -ForegroundColor Yellow
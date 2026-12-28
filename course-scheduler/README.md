# 高校智能排课系统后端 · Day1（2025057404 李雨轩）

Spring Boot 3 + MyBatis-Plus + Spring Security + MySQL 8 的 Day1 实训工程：完成任务 1（工程启动与角色边界）、任务 2（教务 ER 建模与 T26F 主线造数）、任务 3（教学班创建、详情、冻结与并发/回滚控制）。所有真实凭据仅通过环境变量注入，工程中不保存密码。

## 1. 技术栈与环境

| 项 | 版本/说明 |
| --- | --- |
| JDK | 17（`pom.xml` 中 `<java.version>17</java.version>`；本机编译/测试可用 JDK 17 或 21） |
| 构建工具 | Maven 3.9+（本机 3.9.16） |
| 框架 | Spring Boot 3.5.16；mybatis-plus-spring-boot3-starter 3.5.17；spring-boot-starter-web / validation / security / test / security-test；mysql-connector-j |
| 数据库 | MySQL 8.0.46，字符集 utf8mb4；三个本地库：`scheduler_dev`（开发只读核对库，保持空库）、`scheduler_test_a`、`scheduler_test_b`（两个独立测试库） |
| 辅助脚本 | PowerShell 7（`scripts/db-rebuild.ps1`）、`mysql` 客户端；Postman / Newman（可选，用于接口复现；本机 Newman 6.2.3） |
| 日志 | Logback 输出到控制台与 `logs/scheduler.log`（UTF-8，含请求编号 `[req-...]`） |

## 2. 目录结构

```text
course-scheduler/
├── pom.xml
├── README.md
├── docs/
│   ├── er.md                 # ER 图（Mermaid）、课程/教学班/行政班关系、唯一键说明
│   ├── data-dictionary.md    # 12 张表字段字典、约束、主线数据与规则核对
│   └── api.md                # 接口、请求/响应示例、错误码、E05 流程
├── scripts/
│   ├── db-rebuild.ps1        # 重建指定数据库（建库→迁移→夹具→核对）
│   ├── env.example.ps1       # 环境变量示例（占位值 CHANGE_ME）
│   └── sql/
│       ├── verify_main.sql              # T26F 主线数据 26 项只读核对
│       ├── query_main_t26f.sql          # C201 三个候选 + S001→M01 查询
│       ├── duplicate_precheck.sql       # 唯一键/CHECK 预检（mysql --force）
│       ├── remove_e01_candidates.sql    # 生成“缺少候选”的冻结前副本
│       ├── restore_e01_candidates.sql   # 恢复 E01 两条候选
│       └── freeze_t26f.sql              # 冻结 T26F（生成“冻结后”副本）
├── src/main/java/com/example/scheduler/
│   ├── SchedulerApplication.java
│   ├── common/               # RequestIdFilter、统一错误体、异常处理、401/403 处理器
│   ├── config/               # SecurityConfig、CsrfController
│   ├── term/                 # 学期实体、Mapper、冻结服务与接口
│   ├── section/              # 教学班创建/详情（Controller/Service/Mapper/DTO/VO）
│   ├── course/ teacher/ cohort/ slot/ student/   # 基础数据 Mapper
│   └── ...
├── src/main/resources/
│   ├── application.yml       # 默认 profile=dev；账号密码引用环境变量
│   ├── application-dev.yml   # 引用 DEV_DB_URL / DEV_DB_USER / DEV_DB_PASSWORD
│   ├── logback-spring.xml
│   └── db/migration/V1__init_schema.sql   # 12 张表迁移脚本
├── src/test/
│   ├── java/...              # 8 个测试类（25 个测试方法）
│   └── resources/
│       ├── application-test.yml           # 引用 TEST_DB_URL / TEST_DB_USER / TEST_DB_PASSWORD
│       └── fixtures/
│           ├── 01_master.sql              # 学期、5 教室、5 课程、先修、12 教师、20 时段
│           └── 02_main_t26f.sql           # 8 行政班、200 学生/学籍/成绩、12 教学班、13 候选
└── evidence/day01/           # 题 1/2/3 脱敏证据、Postman 集合与断言、自动化测试报告、日志
    ├── 任务1.md  任务2.md  任务3.md
    ├── logs/                 # 库重建/核对/唯一键预检/实时服务日志/任务1 HTTP 证据
    ├── postman/              # 集合 JSON、脱敏环境、A/B 断言结果
    └── test-reports/         # A/B 两库 surefire 输出、D1-01 第 2 轮预期失败输出
```

## 3. 环境变量与配置示例

所有数据库连接串、账号与三个测试账号密码均无默认值，缺失时启动或测试直接失败（不会回退连接到其他数据库）。可参考 `scripts/env.example.ps1`（复制为本地文件填入真实值后 `dot-source`，**不要提交填好的真实值文件**）：

```powershell
. .\scripts\env.example.ps1   # 先修改其中的 CHANGE_ME 占位值
```

| 变量 | 用途 | 示例（占位） |
| --- | --- | --- |
| `DEV_DB_URL` | dev profile 数据源 URL（只连 `scheduler_dev`，库保持为空） | `jdbc:mysql://127.0.0.1:3306/scheduler_dev?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true` |
| `DEV_DB_USER` / `DEV_DB_PASSWORD` | dev 数据库账号/密码 | `root` / `CHANGE_ME` |
| `DEV_DB_NAME` | `DevDatabaseProbeTest` 期望的当前库名 | `scheduler_dev` |
| `TEST_DB_URL` | test profile 与 Maven 测试数据源 URL（测试库 A 或 B） | 同上，库名换成 `scheduler_test_a`（或 `scheduler_test_b`） |
| `TEST_DB_USER` / `TEST_DB_PASSWORD` | 测试库账号/密码 | `root` / `CHANGE_ME` |
| `TEST_DB_NAME` | `DatabaseConnectionTest` 期望的当前库名（必须与 URL 中的库名一致） | `scheduler_test_a` 或 `scheduler_test_b` |
| `ADMIN_PASSWORD` | 教务员 `admin`（角色 `ADMIN`）密码 | `CHANGE_ME` |
| `TEACHER_PASSWORD` | 教师 `T09`（角色 `TEACHER`）密码 | `CHANGE_ME` |
| `STUDENT_PASSWORD` | 学生 `S001`（角色 `STUDENT`）密码 | `CHANGE_ME` |
| `MYSQL_PWD` | 仅重建脚本/SQL 客户端命令行临时使用（不要写入工程） | `CHANGE_ME` |

当前生效配置开关：`spring.profiles.default=dev`；dev 使用 `application-dev.yml`；测试通过 `@ActiveProfiles("test")` 加载 `src/test/resources/application-test.yml`；服务以 test profile 启动时用 `--spring.config.additional-location=file:./src/test/resources/` 引入该文件。切换数据库只允许通过环境变量 URL，不在 YAML/代码中写死连接串。

> 额外提示：不希望命令行出现中文乱码时，设置 `$env:MAVEN_OPTS='-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'`；`pom.xml` 已为 surefire 与 `spring-boot:run` 配置 UTF-8。

## 4. 准备数据库（一次性）

先准备三个空库（或直接使用下面的重建脚本，它会 drop/create 指定库）：

```sql
CREATE DATABASE scheduler_dev CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE scheduler_test_a CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE scheduler_test_b CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
```

### 4.1 一键重建（推荐）

在工程根目录（`course-scheduler`）执行；`MYSQL_PWD` 来自本机环境变量，脚本本身不保存密码（可通过 `-User` / `-Mysql` 参数覆盖默认的 `root` / `mysql`）：

```powershell
$env:MYSQL_PWD = '<你的 MySQL root 密码>'
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_dev       # 仅建空库并核对库名/版本
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_a    # V1 迁移 + 两份夹具 + 26 项核对
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_b
```

脚本流程：drop/create 指定库 → `SELECT DATABASE(), VERSION()` → 执行 `V1__init_schema.sql` → 依次执行 `fixtures/01_master.sql`、`fixtures/02_main_t26f.sql` → 输出 11 张表行数概览 → 执行 `scripts/sql/verify_main.sql`（26 项，`passed=1` 为通过）。`scheduler_dev` 只建空库，不迁移不造数。

### 4.2 手工执行等价命令

```powershell
$env:MYSQL_PWD = '<你的 MySQL root 密码>'
mysql --default-character-set=utf8mb4 -u root -e "SELECT DATABASE(), VERSION();" scheduler_test_a
Get-Content .\src\main\resources\db\migration\V1__init_schema.sql -Raw -Encoding UTF8 | mysql --default-character-set=utf8mb4 -u root scheduler_test_a
Get-Content .\src\test\resources\fixtures\01_master.sql -Raw -Encoding UTF8 | mysql --default-character-set=utf8mb4 -u root scheduler_test_a
Get-Content .\src\test\resources\fixtures\02_main_t26f.sql -Raw -Encoding UTF8 | mysql --default-character-set=utf8mb4 -u root scheduler_test_a
Get-Content .\scripts\sql\verify_main.sql -Raw -Encoding UTF8 | mysql --default-character-set=utf8mb4 -u root scheduler_test_a
```

## 5. 构建与启动

以下命令均在工程根目录 `course-scheduler` 执行，并先设置第 3 节环境变量。

```powershell
# 编译 / 打包（跳过测试）
mvn -q -DskipTests package

# 以 dev profile 启动（只连 DEV_DB_URL，库名 scheduler_dev）
mvn spring-boot:run -Dspring-boot.run.profiles=dev

# 以 test profile 启动（连 TEST_DB_URL，需要额外引入 src/test/resources/application-test.yml）
mvn spring-boot:run -Dspring-boot.run.profiles=test -Dspring-boot.run.arguments="--spring.config.additional-location=file:./src/test/resources/"
# 或直接运行打包后的 jar
java -jar target\course-scheduler-0.0.1-SNAPSHOT.jar --spring.profiles.active=test --spring.config.additional-location=file:./src/test/resources/ --server.port=8080
```

启动后用 `GET http://127.0.0.1:8080/api/csrf` 验证：匿名返回 401 说明服务已就绪；带测试账号返回 200 与 CSRF 令牌。接口清单与调用方式见 `docs/api.md`。

## 6. 自动化测试

测试全部为真实 MySQL 集成测试（无 H2/Mock 数据库）。**重要：测试会清空并重导测试库中的业务表（`support/TestDataReset` 在用例前 TRUNCATE 并重放夹具），请只对 `scheduler_test_a` / `scheduler_test_b` 运行，严禁指向开发库。** 每个测试在独立事务/重置数据后执行，不依赖前一个测试的结果。

```powershell
# 测试库 A（B 库只需把 TEST_DB_URL / TEST_DB_NAME 中的 a 改为 b，然后换一个干净的 B 库依次运行）
$env:TEST_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_test_a?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:TEST_DB_USER='root'
$env:TEST_DB_PASSWORD='<你的 MySQL root 密码>'
$env:TEST_DB_NAME='scheduler_test_a'
$env:DEV_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_dev?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:DEV_DB_USER='root'
$env:DEV_DB_PASSWORD='<你的 MySQL root 密码>'
$env:DEV_DB_NAME='scheduler_dev'
$env:ADMIN_PASSWORD='<测试账号密码>'
$env:TEACHER_PASSWORD='<测试账号密码>'
$env:STUDENT_PASSWORD='<测试账号密码>'

# 1) 两库分别执行全量 25 个测试（先用 db-rebuild.ps1 保证该库为未冻结基线）
mvn test

# 2) 任务 1 的切库验证单测（DatabaseConnectionTest 期望 TEST_DB_NAME；可通过改 URL/NAME 切到 scheduler_test_b 或 scheduler_dev）
mvn -Dtest=DatabaseConnectionTest test
mvn -Dtest=DevDatabaseProbeTest test   # dev 只读探针，核对当前库为 scheduler_dev
```

测试类与覆盖点（共 8 个类、25 个测试方法）：

| 测试类 | 方法数 | 覆盖内容 |
| --- | --- | --- |
| `DatabaseConnectionTest` | 1 | 核对当前连接库名 `TEST_DB_NAME` 与 MySQL 版本；第 2 轮“期望 B 实际 A”预期失败留证 |
| `DevDatabaseProbeTest` | 1 | dev 只读 `SELECT DATABASE()/VERSION()`，核对 `DEV_DB_NAME` |
| `SectionSecurityTest` | 5 | 匿名 401、三账号 CSRF、admin 缺令牌 403 CSRF、admin 负容量 400 `field=capacity`、教师/学生 403（含学生伪造 `role=ADMIN`）、禁用 Basic 错误密码走统一 401 |
| `SectionCreateIntegrationTest` | 3 | E01 基线详情结构（课程/教师/两条候选及罚分/排序）；创建 E05 后回查详情；重复编码返回 409 `DUPLICATE_SECTION_CODE` |
| `SectionValidationTest` | 10 | 必修缺行政班、选修绑行政班、容量边界 24 拒/25 成、重复候选、未知时段、负罚分、空候选、未知学期 404、教师/学生越权 403 等 |
| `SectionRollbackTest` | 1 | 故障注入第二条候选写入失败 → 500，独立 JDBC 连接核对 `section=12/section_slot=13/E05=0`；关闭故障后重试 201 |
| `SectionConcurrencyTest` | 1 | `CyclicBarrier` 两线程并发同码 E05：恰好一个 201、一个 409，净增 1 个教学班 + 2 条候选 |
| `SectionFreezeTest` | 3 | 缺候选 409 清单→补齐→冻结 200→E06 被拒 409、重复冻结 409；学分上限超限 409；E01 详情读取等 |

A/B 两库归档的 surefire 结果位于 `evidence/day01/test-reports/scheduler_test_a/` 与 `scheduler_test_b/`（25/25 通过）；关键输出同时打印到 `*-output.txt`（UTF-8）。

## 7. 数据库层核对、唯一键预检与冻结前后副本

```powershell
$env:MYSQL_PWD = '<你的 MySQL root 密码>'
# 主线 26 项核对与对象查询
mysql --default-character-set=utf8mb4 -u root scheduler_test_a < .\scripts\sql\verify_main.sql
mysql --default-character-set=utf8mb4 -u root scheduler_test_a < .\scripts\sql\query_main_t26f.sql

# 唯一键 / CHECK 预检（必须加 --force，让两条错误都打印后回滚；事务内 ROLLBACK 不改变数据）
Get-Content .\scripts\sql\duplicate_precheck.sql -Raw -Encoding UTF8 | mysql --force --default-character-set=utf8mb4 -u root scheduler_test_a
```

`duplicate_precheck.sql` 在 `START TRANSACTION` 中依次验证：同一学期重复 `E01` 命中 `section.uk_section_term_code`（`Duplicate entry '2-E01'`）；同一教学班重复候选命中 `section_slot.uk_section_slot`（`Duplicate entry '16-6'`）；负数罚分命中 `chk_ss_penalty`；自指先修课命中 `chk_prereq_not_self`；最后 `ROLLBACK`。

三种可重建数据状态（任选 `scheduler_test_a` 或 `scheduler_test_b`）：

| 状态 | 重建方法 | 关键结果 |
| --- | --- | --- |
| 冻结前基线（原始主线，可写） | `pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_a` | T26F `frozen=0`、`phase=PREPARING`，12 教学班、13 候选，E01 id=16 |
| 缺少候选的冻结反例副本（E01 无候选） | 先重建，再执行 `scripts/sql/remove_e01_candidates.sql`（恢复：`restore_e01_candidates.sql`） | `section_slot=11`，冻结接口返回 409 `FREEZE_CHECK_FAILED` + `MISSING_CANDIDATE`，`frozen` 仍 0 |
| 冻结后副本（只读） | 先重建，再执行 `scripts/sql/freeze_t26f.sql`（或调用 `POST /api/terms/T26F/freeze`） | T26F `phase=PREPARING`、`frozen=1`，12/13 不变；新增教学班 409 `TERM_FROZEN` |
| 冻结且已建 E05（Postman 流程后的状态） | 先重建，再按 Postman 集合顺序执行（或 `npx newman`） | 13 教学班、15 候选、E05 id=21、T26F `frozen=1` |

## 8. Postman / Newman 接口复现

`evidence/day01/postman/day01-course-scheduler.postman_collection.json` 为自建集合（3 个文件夹、18 个请求、18 条断言）；`day01-local-sanitized.postman_environment.json` 为脱敏环境（密码字段为 `CHANGE_ME`，运行时用 CLI 注入；无 Cookie/令牌/真实密码）。集合为写流程：先针对**未冻结的基线库**运行，会实际创建 E05（id 21）并冻结 T26F；需要重跑时先用 `db-rebuild.ps1` 重建目标库。

```powershell
# 启动连接 scheduler_test_a 的服务后，运行完整集合（18 请求）
npx --yes newman run .\evidence\day01\postman\day01-course-scheduler.postman_collection.json `
  -e .\evidence\day01\postman\day01-local-sanitized.postman_environment.json `
  --env-var adminPassword='<admin 密码>' `
  --env-var teacherPassword='<T09 密码>' `
  --env-var studentPassword='<S001 密码>' `
  --color off

# 运行在 scheduler_test_b 上只做 E01 联调回查（1 请求）
npx --yes newman run .\evidence\day01\postman\day01-course-scheduler.postman_collection.json `
  -e .\evidence\day01\postman\day01-local-sanitized.postman_environment.json `
  --env-var adminPassword='<admin 密码>' `
  --env-var teacherPassword='<T09 密码>' `
  --env-var studentPassword='<S001 密码>' `
  --folder "02 任务2 · 联调回查基线 E01" --color off
```

集合结构：

1. `01 任务1 · 认证、CSRF 与角色边界`：匿名 401、三角色取 CSRF 200、admin 缺令牌 403 CSRF、admin 负容量 400 `field=capacity`、教师 403、学生伪造 `role=ADMIN` 403。
2. `02 任务2 · 联调回查基线 E01`：教务员查询 T26F/E01 详情 200（两条候选 TUE-P2 罚 0、WED-P2 罚 1）。
3. `03 任务3 · 创建 E05、回查、边界反例、冻结与 E06 拒绝`：创建 E05 201 → 回查 200 → 选修绑 G01 400 → 必修容量 24 400 → 重复 E05 409 → 跨学期 T26S 查 E05 404 → 冻结 200 → 冻结后 E06 409 → 冻结后回查 E05 200。

已归档实测断言：A 库 18 请求 / 18 断言 / 0 失败（`断言结果-测试库A.txt`）；B 库 E01 联调 1 请求 / 1 断言 / 0 失败（`断言结果-测试库B-E01联调.txt`）。

## 9. 日志、请求编号与证据索引

- 每个请求由 `RequestIdFilter` 生成 `req-<8hex>-<4位序号>`，写入响应头 `X-Request-Id`、错误体 `requestId`、日志 MDC `[req-...]` 与响应体（仅错误体包含 `requestId`）。日志文件 `logs/scheduler.log`。
- 用请求编号检索日志：`Select-String -Path .\logs\scheduler.log -Pattern 'req-d7c64247-0007'`。

`evidence/day01/` 索引：

| 路径 | 内容 |
| --- | --- |
| `任务1.md` | 任务 1 全过程记录（切库、权限 400/403/401、两次 403 解释、个人边界用例、日志编号对照） |
| `任务2.md` | 任务 2 记录（ER/字典索引、A/B 造数与 26 项核对、C201 三行两课解释、唯一键预检、E01 联调） |
| `任务3.md` | 任务 3 记录（并发、回滚、字段/权限、冻结与 E06 拒绝、个人边界、Postman/Newman、复现步骤） |
| `logs/d1-01-rebuild-*.txt`、`d1-02-query-main-*.txt`、`d1-02-unique-key-precheck.txt` | 数据库重建、主线查询与唯一键预检原始输出 |
| `logs/task1-live-http-evidence.txt` | 任务 1 独立会话 HTTP 证据（B 库任务 1 对照 + 容量 0/缺失 capacity 边界） |
| `logs/live-server-a-*.log`、`live-server-b-*.log` | 服务端日志（请求编号对照）与控制台日志 |
| `logs/postman-db-state-a.txt`、`postman-db-state-b.txt` | Postman 运行后的数据库状态（A 冻结且含 E05；B 保持基线） |
| `postman/` | 集合、脱敏环境、A 断言结果、B E01 联调断言结果 |
| `test-reports/scheduler_test_a/`、`scheduler_test_b/` | 两库全量 `mvn test`（25/25）surefire 报告、`*-output.txt`、`scheduler-test-*.log` |
| `test-reports/D1-01-round2-expected-failure/` | 第 2 轮切库测试“期望 B 实际 A”的预期失败记录 |

## 10. 设计要点

- **数据源隔离**：`application-dev.yml` 只引用 `DEV_DB_*`，`application-test.yml` 只引用 `TEST_DB_*`；无默认值、无兜底库。`DatabaseConnectionTest` 与 `DevDatabaseProbeTest` 均执行真实 `SELECT DATABASE(), VERSION()` 并断言与期望库名一致。
- **认证与授权**：HTTP Basic + 内存三账号（`ADMIN`/`TEACHER`/`STUDENT`），角色只来自认证上下文；会话（`JSESSIONID`）仅用于承载 CSRF 令牌；写接口需 `X-CSRF-TOKEN`；`/api/terms/*/sections` 与 `/api/terms/*/freeze` 仅 `ADMIN`，其余请求 `denyAll`。
- **统一错误体与请求编号**：`{code,message,requestId,field?,issues?}`；400 校验错误、401、403（CSRF/角色）、404、409、500 全部带 `requestId` 并写 `X-Request-Id`；Bean Validation 多字段错误时固定优先 `capacity`。
- **事务与并发**：创建教学班在单个 `@Transactional` 中锁 `term` 行（`SELECT ... FOR UPDATE`）后校验并写 `section` + 逐条 `section_slot`；同码并发由行锁串行化 + `uk_section_term_code` 兜底，恰好 1 成功 1 返回 409；第二条候选写入异常触发整体回滚。冻结同样锁同一 `term` 行，与创建互斥。
- **冻结校验清单**：`MISSING_CANDIDATE`、`SLOT_TERM_MISMATCH`、`MISSING_COHORT`、`CAPACITY_BELOW_COHORT_SIZE`、`ELECTIVE_COHORT_FORBIDDEN`、`CREDIT_LIMIT_EXCEEDED`；失败返回 409 + `issues[]` 且不修改冻结状态；通过后置 `frozen=1`（`phase` 保持 `PREPARING`）。
- **任务 1 占位调整**：任务 1 阶段“合法容量请求返回 501 占位”已随任务 3 实现移除；相同请求体现在会进入业务校验（如缺字段/编码重复/冻结等返回对应 400/409 或 201）。任务 1 记录中的 501 为当时阶段结果，并在 `任务1.md` 与 `任务3.md` 中注明变更。

## 11. 已知边界与说明

- E01 的主键 id 在 A/B 两库均为 16，这是相同夹具与固定插入顺序带来的巧合；自增主键不是业务键，创建 E05 后主键可能为 20（自动化测试重置后）或 21（Postman 在 A 库基线后创建），接口调用请以响应 `id`/`Location` 或业务编码 `code` 为准。
- 测试会改写所连接的测试库（重置回原始基线并执行用例）；运行 Postman 写流程后 A 库处于“已创建 E05 + 已冻结”状态，B 库归档时为原始基线（12 班/13 候选/未冻结）。可用第 7 节命令随时重建。
- `scheduler_dev` 按要求保持空库，只用于 `DevDatabaseProbeTest` 的只读库名/版本核对，不执行迁移造数。
- 教室表 `room` 已建模并造数（5 间），当前任务阶段只校验教学班 `roomType`，具体教室分配留待后续排课任务。
- 日志中的 `req-...` 为一次性请求编号，重建数据库或重启服务后序号从 0001 重新开始；文档引用时均同时给出库/场景与归档文件，避免歧义。
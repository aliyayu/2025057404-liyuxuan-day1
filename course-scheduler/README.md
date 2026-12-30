# 高校智能排课系统后端 · Day1 + Day2 + Day3（2025057404 李雨轩）

Spring Boot 3 + MyBatis-Plus + Spring Security + MySQL 8 实训工程。Day1 完成工程启动/权限边界、教务 ER 建模与 T26F 主线数据、教学班创建/详情/冻结与并发回滚；Day2 新增纯 Java 时间与资源冲突校验器（任务 1）、教务试排接口 `POST /api/terms/{termId}/schedule/check`（任务 2）、教学班联表分页与筛选 `GET /api/terms/{termId}/sections`（任务 3）；**Day3** 新增冻结输入批量加载与位置建模（任务 1，`SolveInputLoader`）、纯内存回溯最优搜索与无解诊断（任务 2，`ScheduleSolver`）、求解接口与草稿落库 `POST /api/terms/{termId}/solve`（任务 3，`SolveService` + `DraftWriter` + `plan/plan_item`）。所有真实凭据只从环境变量读取，工程中不保存密码。

## 1. 技术栈与环境

| 项 | 版本/说明 |
| --- | --- |
| JDK | 17（`pom.xml` 中 `<java.version>17</java.version>`；实测 OpenJDK 17.0.12） |
| 构建工具 | Maven 3.9+（实测 3.9.16） |
| 框架 | Spring Boot 3.5.16；mybatis-plus-spring-boot3-starter 3.5.17 + mybatis-plus-jsqlparser；spring-boot-starter-web / validation / security / test / security-test；mysql-connector-j |
| 数据库 | MySQL 8.0.46，字符集 utf8mb4；`scheduler_dev`（开发核对库，保持空库）、`scheduler_test_a` / `scheduler_test_b`（两个独立测试库）、7 个 `scheduler_day02_*` 变体库（Day2 验收）、**6 个 `scheduler_day03_*` 变体库（Day3 验收）** |
| 辅助脚本 | PowerShell 7（`scripts/db-rebuild.ps1`、`scripts/day02-rebuild.ps1`、`scripts/day03-rebuild.ps1`）、`mysql` CLI；Node 22 / npm 10（Newman 6.2.3，可选） |
| 日志 | Logback 输出控制台与 `logs/scheduler.log`（UTF-8，含请求编号 `[req-...]`；Java 包日志级别在 `application.yml` 中对 `com.example.scheduler` 设为 DEBUG 以观察 SQL；Day3 真实联调另开启 `JdbcTransactionManager` DEBUG 观察只读/写事务边界） |

## 2. 目录结构

```text
course-scheduler/
├── pom.xml
├── README.md
├── docs/
│   ├── er.md                    # ER 图（Mermaid）、课程/教学班/行政班关系、唯一键说明、Day3 plan/plan_item
│   ├── data-dictionary.md       # V1 12 张表 + V2 plan/plan_item 字段字典、约束与主线数据
│   └── api.md                   # 接口说明（Day1 + Day2 + Day3：试排、分页筛选、solve、草稿与错误码）
├── scripts/
│   ├── db-rebuild.ps1           # 重建指定测试库（建库→按版本执行 V*.sql（V1+V2）→夹具→核对）
│   ├── day02-rebuild.ps1        # 重建 7 个 Day2 变体库（密码只读 MYSQL_PWD）
│   ├── day03-rebuild.ps1        # 重建 6 个 Day3 变体库（four/lab39/infeasible/travel/boundary/reordered）
│   ├── env.example.ps1          # 环境变量占位模板（CHANGE_ME）
│   └── sql/
│       ├── verify_main.sql 等 Day1 校验/冻结脚本
│       └── day02/01…06_*.sql    # E04=T09、09:31/09:30、M09 重叠 09:30/09:40、TEMP29 机房
├── src/main/java/com/example/scheduler/
│   ├── SchedulerApplication.java
│   ├── common/                  # RequestIdFilter、统一错误体 ApiError、GlobalExceptionHandler、401/403 处理器
│   ├── config/                  # SecurityConfig、CsrfController、MybatisPlusConfig（分页拦截器）
│   ├── term/                    # 学期实体、Mapper（含 Day3 selectByIdForUpdate）、冻结服务与接口
│   ├── section/                 # 教学班实体/创建/详情/分页：SectionQuery、SectionPageVO、SectionMapper、SectionService、SectionController
│   ├── schedule/                # Assignment、Conflict、ScheduleContext、ScheduleContextLoader、ScheduleValidator、试排请求/服务/控制器
│   ├── solve/                   # Day3：SolveInputLoader、SolveInput、Placement、ExcludedPlacement、ScheduleSolver、SearchState、SolveResult、ConflictReport、SolveController/Service/Request/Response
│   ├── plan/                    # Day3：Plan、PlanItem、PlanMapper、PlanItemMapper（insertBatch）、DraftWriter（@Transactional 写草稿）
│   ├── room/ slot/ teacher/ cohort/   # 资源实体与 Mapper（Day2/Day3 批量加载使用）
│   └── ...
├── src/main/resources/
│   ├── application.yml          # dev/test profile、数据源环境变量、MyBatis-Plus 配置、Mapper DEBUG 日志
│   ├── mapper/SectionMapper.xml # 教学班分页主查询 + 当前页候选批量查询
│   └── db/migration/V1__init_schema.sql、V2__solve_plan.sql
├── src/test/java/com/example/scheduler/
│   ├── DatabaseConnectionTest / DevDatabaseProbeTest
│   ├── schedule/ScheduleValidatorTest.java          # Day2 任务1：22 个纯内存单测
│   ├── schedule/ScheduleCheckIntegrationTest.java   # Day2 任务2：7 个真实 MySQL 集成测试
│   ├── section/SectionPageTest.java                 # Day2 任务3：7 个分页/筛选/权限集成测试
│   ├── section/...                                  # Day1 创建/并发/回滚/冻结/校验/安全测试（25 个）
│   ├── solve/ExhaustiveCheckTest.java               # Day3 任务2：12 份完整课表独立枚举（无 Spring/无 DB）
│   ├── solve/ScheduleSolverTest.java                # Day3 任务2：11 个纯内存搜索/剪枝/预算/无解/变体测试
│   ├── solve/SolveInputLoaderTest.java              # Day3 任务1：8 个真实 MySQL 加载/变体/SQL 测试
│   ├── solve/SolveApiTest.java                      # Day3 任务3：11 个真实 MySQL 接口/权限/两轮事务回滚测试
│   └── solve/Day03Fixtures.java                     # 四班等价内存夹具
├── src/test/resources/
│   ├── fixtures/01_master.sql、02_main_t26f.sql     # Day1/Day2 主线夹具
│   └── day03/01_four_sections.sql、01_four_sections_reordered.sql、02_freeze.sql、variants/01_lab39.sql～04_boundary_same_campus.sql
└── evidence/
    ├── day01/                   # Day1 测试报告、日志、Postman 断言与任务说明
    ├── day02/                   # Day2 任务1/2/3.md、logs、postman、test-reports
    └── day03/                   # Day3 任务1/2/3.md、logs、postman、test-reports
```

## 3. 真实数据库与 Day2 / Day3 变体

所有脚本密码只读 `$env:MYSQL_PWD`，不落盘；Day2 变体由 `scripts/day02-rebuild.ps1` 从 V1 迁移 + Day1 主线夹具 + 冻结前变体 SQL + `freeze_t26f.sql` 重建并全部冻结（`frozen=1`）：

| 库名 | 冻结前变体 | 冻结后关键数据 | 用途 |
| --- | --- | --- | --- |
| `scheduler_day02_main` | 无（Day1 主线冻结状态） | 12 班 / 13 候选；E04 教师 T12，`TUE-P1` 09:40 结束；无 E05/M09/TEMP29 | D2-01、D2-04、D2-05、D2-06、权限 |
| `scheduler_day02_single` | 新增 `TEMP29`（东区 LAB 29 座） | 其余同主线 | D2-04 `ROOM_CAPACITY` |
| `scheduler_day02_t09_20` | E04 教师改 T09 | `TUE-P1` 结束 09:40；E04 西区 W101，E01 东区 E201 | D2-03 20 分钟 `TRAVEL_GAP` |
| `scheduler_day02_t09_29` | E04=T09；`TUE-P1.end_time=09:31` | 可用 29 分钟 | D2-03 边界差 1 分钟 |
| `scheduler_day02_t09_30` | E04=T09；`TUE-P1.end_time=09:30` | 可用 30 分钟 | D2-03 恰好通过 |
| `scheduler_day02_overlap_0930` | E04=T09 + 新增 `M09` 与 `MON-P1B 09:30–11:00` | 13 班 / 14 候选 | D2-02 三类冲突、倒序 |
| `scheduler_day02_overlap_0940` | 同上，`MON-P1B` 为 09:40–11:00 | M01 与 M09 首尾相接 | D2-02 端点相等通过 |

**Day3 变体**由 `scripts/day03-rebuild.ps1` 从 V2 迁移 + `src/test/resources/day03/01_four_sections.sql`（冻结前四班副本）构造，每个变体先执行变体 SQL 再执行 `02_freeze.sql` 冻结；重建输出见 `evidence/day03/logs/day03-rebuild-output.txt`：

| 库名 | 冻结前变体 | 冻结后关键数据 | 用途 |
| --- | --- | --- | --- |
| `scheduler_day03_four` | 无 | 4 班（A/B/C/D）8 候选；E101 东区 NORMAL 40，E201 东区 LAB 40 | 03A 两次最优、预算耗尽、自建边界、权限 |
| `scheduler_day03_lab39` | `E201.capacity 40→39` | E201 东区 LAB 39；候选仍 8 条 | D3-04 容量不足：B、C 无机房可用 |
| `scheduler_day03_infeasible` | 删 C 的 P3、D 的 P2 候选 | 6 候选：`A:3,B:1,C:1,D:1` | D3-02 03B 无解证据 |
| `scheduler_day03_travel` | `E201.campus=西区`，删 A 的 P1/P3 | 6 候选：`A:1,B:1,C:2,D:2` | D3-04 跨区 20 分钟 `TRAVEL_GAP` |
| `scheduler_day03_boundary` | 同通勤变体但 `E201.campus=东区` | 6 候选：`A:1,B:1,C:2,D:2` | D3-04 自选边界：同校区 20 分钟通过，OPTIMAL 7 分 |
| `scheduler_day03_reordered` | 用 `01_four_sections_reordered.sql` 整体倒序插入（主键顺序 D,C,B,A） | 4 班 8 候选，数据等价 | D3-01 输入顺序稳定性与独立草稿 |

> `day03-rebuild.ps1` 支持 `-Only all|four|lab39|infeasible|travel|boundary|reordered` 单独重建。

## 4. 环境变量与构建测试

### 4.1 环境变量（仅当前 PowerShell 会话有效；模板见 `scripts/env.example.ps1`）

```powershell
$env:MYSQL_PWD='CHANGE_ME'
$env:DEV_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_dev?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:DEV_DB_USER='root'; $env:DEV_DB_PASSWORD='CHANGE_ME'; $env:DEV_DB_NAME='scheduler_dev'
$env:TEST_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_test_a?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:TEST_DB_USER='root'; $env:TEST_DB_PASSWORD='CHANGE_ME'; $env:TEST_DB_NAME='scheduler_test_a'
$env:ADMIN_PASSWORD='CHANGE_ME'; $env:TEACHER_PASSWORD='CHANGE_ME'; $env:STUDENT_PASSWORD='CHANGE_ME'
$env:MAVEN_OPTS='-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
```

测试账号固定为 `admin`（ADMIN，教务员）、`T09`（TEACHER）、`S001`（STUDENT），密码只由上面对应环境变量注入；数据库连接由 `DEV_DB_*` / `TEST_DB_*` 注入，没有默认兜底库。

### 4.2 重建数据库

```powershell
cd course-scheduler
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_a   # V1 + V2 迁移 + Day1 主线夹具
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_b
pwsh -NoProfile -File .\scripts\day03-rebuild.ps1                         # 6 个 Day3 变体库（输出重定向到 evidence/day03/logs/day03-rebuild-output.txt）
pwsh -NoProfile -File .\scripts\day02-rebuild.ps1                         # 可选：Day2 历史变体库（7 个）
```

### 4.3 运行自动化测试

```powershell
# Day3 任务2 纯内存单测：不需要任何数据库环境变量（清空 TEST_DB_*/DEV_DB_* 也能过）
mvn "-Dtest=ScheduleSolverTest,ExhaustiveCheckTest" test     # 预期 12/12（11 + 1）

# Day3 任务1 加载器真实库测试
mvn -Dtest=SolveInputLoaderTest test                         # 预期 8/8

# Day3 任务3 接口/事务/权限测试（真实 MySQL 测试库）
mvn -Dtest=SolveApiTest test                                 # 预期 11/11

# Day2 任务1 纯内存单测（历史保留）
mvn -q -Dtest=ScheduleValidatorTest test                     # 预期 22/22

# 全量测试（需真实 MySQL 测试库；测试类会重置夹具，建议先重建对应库）
mvn -q test                                                  # 预期 92/92（15 个测试类）
# 双库验证：把 TEST_DB_URL/TEST_DB_NAME 指向 scheduler_test_b 后再跑一次全量
```

测试分布：Day1 `DatabaseConnectionTest`(1) + `DevDatabaseProbeTest`(1) + `SectionConcurrencyTest`(1) + `SectionCreateIntegrationTest`(3) + `SectionFreezeTest`(3) + `SectionRollbackTest`(1) + `SectionSecurityTest`(5) + `SectionValidationTest`(10) = 25；Day2 `ScheduleValidatorTest` 22 + `ScheduleCheckIntegrationTest` 7 + `SectionPageTest` 7 = 36；Day3 `ExhaustiveCheckTest` 1 + `ScheduleSolverTest` 11 + `SolveInputLoaderTest` 8 + `SolveApiTest` 11 = 31；合计 **92**。本工程已在 `scheduler_test_a`、`scheduler_test_b` 两库分别验证 92/92，报告见 `evidence/day03/test-reports/`。

### 4.4 构建与启动

```powershell
mvn -q -DskipTests package
# jar 启动使用 dev profile（application-test.yml 不会打进 jar），通过 DEV_DB_URL 切换数据库
$env:DEV_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_day03_four?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:DEV_DB_USER='root'; $env:DEV_DB_PASSWORD='CHANGE_ME'; $env:DEV_DB_NAME='scheduler_day03_four'
java -jar target\course-scheduler-0.0.1-SNAPSHOT.jar --server.port=18083
# 观察 Day3 事务边界可追加：
#   --logging.level.org.springframework.jdbc.support.JdbcTransactionManager=DEBUG --logging.level.org.springframework.transaction.interceptor=TRACE
```

启动前需保证 `ADMIN_PASSWORD` / `TEACHER_PASSWORD` / `STUDENT_PASSWORD` 与 `DEV_DB_*` 已设置；若缺少任一密码，Spring 启动会因无法解析占位符而失败。

## 5. Postman / Newman 复现

### 5.1 Day3 集合（`evidence/day03/postman/`）

- 集合：`day03-course-scheduler.postman_collection.json`（9 文件夹 / 32 请求 / 57 断言）；环境模板：`day03-local-sanitized.postman_environment.json`（baseUrl `http://127.0.0.1:18083`，密码 `CHANGE_ME`，运行时 `--env-var` 注入）。
- **不同文件夹对应不同变体库，必须切换 `DEV_DB_URL` 重启服务后运行对应文件夹**；同一数据库的分组按 01 → 03 → 04 → 05 顺序运行可复现 `day03-live-db-counts.txt` 中的行数：

| # | 文件夹（`--folder` 精确名称） | 请求/断言 | 目标库 | 场景编号 |
| --- | --- | ---: | --- | --- |
| 01 | `01 四班原始库 · 03A 两次最优 / 预算耗尽 / 恢复默认（scheduler_day03_four）` | 5 / 14 | `scheduler_day03_four` | 03A：`{}`×2、`{"maxNodes":1}`、恢复 `{}` |
| 02 | `02 四班无解快照 · 03B D3-02 无解证据与预算对照（scheduler_day03_infeasible）` | 3 / 9 | `scheduler_day03_infeasible` | 03B：无解 422 + 同快照 `maxNodes=1` 对照 |
| 03 | `03 自建反例与边界 · maxNodes=0/1.0/6/7（scheduler_day03_four）` | 5 / 8 | `scheduler_day03_four` | 自建反例 0；自选边界 1.0/6/7 |
| 04 | `04 权限自测 · 教师 / 学生 / 匿名 / 缺 CSRF / 伪造 role（scheduler_day03_four）` | 8 / 9 | `scheduler_day03_four` | 教师/学生 403、缺 CSRF 403、伪造 role、admin 201 |
| 05 | `05 匿名访问（独立运行，全新 Cookie 会话；scheduler_day03_four）` | 2 / 2 | `scheduler_day03_four` | 匿名 GET /api/csrf 401、匿名 POST 被过滤链拒绝 |
| 06 | `06 容量不足 39 座 · D3-04 ROOM_CAPACITY（scheduler_day03_lab39）` | 2 / 4 | `scheduler_day03_lab39` | 39 座 422、`ROOM_CAPACITY(39/40)` |
| 07 | `07 跨区通勤 20 分钟 · D3-04 TRAVEL_GAP（scheduler_day03_travel）` | 2 / 3 | `scheduler_day03_travel` | 跨区 20 分钟 422、`TRAVEL_GAP(20/30)` |
| 08 | `08 同校区边界 · D3-04 20 分钟不跨区（scheduler_day03_boundary）` | 2 / 3 | `scheduler_day03_boundary` | 同校区边界 201、OPTIMAL 7 分 |
| 09 | `09 调换输入顺序 · D3-01 倒序插入等价库（scheduler_day03_reordered）` | 3 / 5 | `scheduler_day03_reordered` | 倒序库两次 201、4 分、独立 planId |

```powershell
cd evidence\day03\postman
# 以 01 所在库（scheduler_day03_four）为例；其余文件夹把 --folder 换成表中精确名称并把服务 DEV_DB_URL 切到对应库
npx --yes newman run .\day03-course-scheduler.postman_collection.json `
  -e .\day03-local-sanitized.postman_environment.json `
  --folder "01 四班原始库 · 03A 两次最优 / 预算耗尽 / 恢复默认（scheduler_day03_four）" `
  --env-var baseUrl=http://127.0.0.1:18083 `
  --env-var adminPassword='CHANGE_ME' --env-var teacherPassword='CHANGE_ME' --env-var studentPassword='CHANGE_ME'
```

> 运行结果：9 次分组全部通过，**32 请求 / 57 断言 / 0 失败**；脱敏结果 `断言结果-Day03.md`、CLI 输出 `newman-01-03A-four.txt`～`newman-09-reordered.txt`、每轮 `plan/plan_item` 行数 `evidence/day03/logs/day03-live-db-counts.txt`。05 匿名文件夹必须独立 Newman 进程运行（避免复用 04 的 Cookie）。原始 raw JSON（含环境变量/认证头/Cookie）均已删除，不要提交回仓库。

### 5.2 Day2 集合（历史保留，`evidence/day02/postman/`）

Day2 集合 9 文件夹 50 请求/50 断言；文件夹 01～09 对应 `scheduler_day02_*` 变体库，运行命令与完整文件夹名见 `evidence/day02/任务2.md`、`任务3.md`，结果 `断言结果-Day02.md` 与 `newman-01-main.txt`～`newman-09-anonymous.txt`（9 次运行 50/50，0 失败；匿名独立进程）。DAY02 集合示例：

```powershell
cd evidence\day02\postman
npx --yes newman run .\day02-course-scheduler.postman_collection.json `
  -e .\day02-local-sanitized.postman_environment.json `
  --folder "01 主线 · D2-01 合法试排 / D2-04 单条与反例 / 权限（scheduler_day02_main）" `
  --env-var baseUrl=http://127.0.0.1:18081 `
  --env-var adminPassword='CHANGE_ME' --env-var teacherPassword='CHANGE_ME' --env-var studentPassword='CHANGE_ME'
```

## 6. 接口与实现要点

### 6.1 Day3（详见 `docs/api.md` 第 6 节与 `evidence/day03/任务1.md`～`任务3.md`）

- **任务 1**：`SolveInputLoader.load(termCode)` 只读事务固定 7 条 SELECT（term/section/teacher/cohort/section_slot/slot/room，IN 批量），校验 `PREPARING && frozen=1`；每个 `教学班×候选×教室` 组合在空课表上调用 Day2 `ScheduleValidator.checkAdd`；位置按 `罚分→星期→开始时间→教室编码→主键` 排序；排除组合 `ExcludedPlacement` 保留 `code/actual/required`；位置生成与校验阶段零 SQL。
- **任务 2**：`ScheduleSolver` 每次新建 `SearchState`，默认位置最少优先（并列编码升序），`checkAdd` 增量校验 + 排满后 `checkAll` 全量复核 + 每班恰好一次；分支限界 `lowerBound = 当前罚分 + 剩余班最低候选罚分之和`，`>= bestPenalty` 剪枝；节点：空课表=1，成功加入一班子节点 +1，被拒候选不计；`maxNodes` 正整数默认 100000，创建子节点前检查预算；`INFEASIBLE` 返回 `ConflictReport`（受阻班/时段/教室/对方班/资源/错误码/actual/required）；输入阶段有班零位置时立即 `INFEASIBLE visitedNodes=1`。
- **任务 3**：`POST /api/terms/{termId}/solve` 仅 ADMIN + CSRF；`JsonNode maxNodes` 拒绝 0/负/小数（含 1.0）/字符串/布尔/溢出并返回 400 `INVALID_FIELD field=maxNodes`（零 SQL）；`SolveService` 不加 `@Transactional`，搜索/复核不占写事务；`verifyOptimal` 复核班集合/条数/三段主键/`checkAll`/重算总罚分；独立 Bean `DraftWriter.writeDraft`（`@Transactional`）内 `selectByIdForUpdate` 复核 `phase/frozen` → `INSERT plan(DRAFT,total_penalty)` → `PlanItemMapper.insertBatch` 一条多值 `INSERT INTO plan_item` → 提交；`OPTIMAL→201`、`BUDGET_EXHAUSTED→200`、`INFEASIBLE→422`；预算耗尽/无解不写库；每次成功独立 `planId`，旧明细不变；正式代码无故障开关，测试用 `@Primary FaultyDraftWriter` 仅在 `SolveApiTest` 上下文注入两轮故障验证回滚。

### 6.2 Day2（历史保留）

- **任务 1**：`ScheduleValidator.checkAll(context, items)` 与 `checkAdd(context, existing, next)` 共用 `validateSingle`/`comparePair`；`Conflict.normalize` 去重并按 `sections → code → resource` 稳定排序；规则包含 `INVALID_ASSIGNMENT`、`ROOM_TYPE`、`ROOM_CAPACITY`、`TEACHER_OVERLAP`、`ROOM_OVERLAP`、`COHORT_OVERLAP`、`TRAVEL_GAP`（30 分钟、仅跨校区同日不重叠共享教师/非空行政班），左闭右开区间与端点相接通过。
- **任务 2**：`ScheduleCheckService` 保留输入顺序与重复条目，按路径 `termId` 解析学期并批量加载上下文；加载问题与校验冲突合并后 `normalize`；只读事务、不写库。`ScheduleContextLoader` 在无行政班时跳过 cohort 查询（合法组与 T09 冲突组均为 6 条 SELECT），校验器阶段 0 条 SQL。
- **任务 3**：`MybatisPlusConfig` 注册 `PaginationInnerInterceptor(DbType.MYSQL)` 且 `overflow=false`；`SectionMapper.xml` 的 `selectSectionPage` 只从 `section` 出发一教学班一行，`weekday` 用 `EXISTS` 半连接；`selectCandidatesBySectionIds` 对当前页主键一次 `IN` 批量查询且不带 `weekday`，保证按周二筛选时 E01 仍返回周二、周三两条候选；参数 `weekday` 1–5、`page≥1`、`pageSize` 1–100。

## 7. 证据与文档索引

- `evidence/day03/任务1.md`：加载器实现、7 条 SQL、四班 8 位置/主线 E01 4 位置推导、6 候选无解样例、39 座与通勤变体、30 分钟/同校区边界、容量接口联调。
- `evidence/day03/任务2.md`：手算两份课表、12 份穷举、完整搜索 trace、下界剪枝证明、罚分变体与反序、预算 1/6/7 与无解/未判定对比、无解诊断三处受阻证据、纯内存回归。
- `evidence/day03/任务3.md`：V2 表结构、参数/权限、真实 HTTP 三方结论与每次新增草稿数、事务日志顺序、独立版本落库、两轮故障回滚、独立连接复查。
- `evidence/day03/logs/`：`day03-rebuild-output.txt`、`scheduler_day03_{four,reordered,infeasible,lab39,travel,boundary}.log`、`day03-live-db-counts.txt`、`mvn-test-scheduler_test_a|b.txt`、`mvn-day03-pure-tests-no-db.txt`、`d3-01-exhaustive-output.txt`、`d3-01-02-03-solver-trace.txt`、`d3-01-04-loader-output-excerpt.txt`、`d3-01-02-03-04-api-output-excerpt.txt`。
- `evidence/day03/postman/`：Day03 集合、空密码环境模板、`断言结果-Day03.md`（32 请求 / 57 断言 / 0 失败、脱敏）、9 份 Newman CLI 输出。
- `evidence/day03/test-reports/scheduler_test_a|b/`：两库各 15 个测试类 92/92 报告文本。
- `evidence/day02/`、`evidence/day01/`：Day2/Day1 原始证据（保留）。
- `docs/api.md`、`docs/er.md`、`docs/data-dictionary.md`：接口、ER 与数据字典（含 Day3 V2）。

## 8. 常见问题与注意

1. **jar 启动不要用 `test` profile**：`application-test.yml` 仅用于 Maven 测试类路径，不打包进 jar；用默认 `dev` profile + `DEV_DB_URL` 指向目标 `scheduler_day03_*`（或 Day2 变体库）即可正常启动并读取日志。
2. **全量测试与测试库夹具**：集成测试会重置/插入自己的夹具数据（`TestDataReset` 会清空并重建 `plan_item/plan` 等 14 张表），跑前先用 `db-rebuild.ps1` 重建对应测试库；A、B 两库分别跑全量时切换 `TEST_DB_URL` 与 `TEST_DB_NAME`。
3. **Day3 变体切换**：`day03-rebuild.ps1` 每次重建 6 个 `scheduler_day03_*`；运行 Newman 前务必确认服务 `DEV_DB_URL` 指向该 folder 对应库，跑完 `scheduler_day03_four` 的 03A 后再切换其他变体，避免脏数据影响断言。
4. **Postman 会话 Cookie**：Newman 同一进程共享 Cookie；每个角色先 `GET /api/csrf` 立刻用于自己的请求；匿名文件夹必须独立进程，否则会复用已登录会话。
5. **日志与凭据**：`logs/scheduler.log` 为运行期文件（被 `.gitignore` 排除）；仓库内证据均为脱敏副本，不含真实密码、Basic 认证头、Cookie 或 CSRF 令牌；原始 Newman JSON 已在脱敏后删除。
6. **提交排除**：`target/`、`.idea/`、`logs/`、`env.local.ps1`、`*.local.ps1`、`*.pid`、临时 raw JSON 不进入提交副本；提交目录为仓库根 `2025057404-李雨轩-day3/`。
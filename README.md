# 高校智能排课系统后端 · Day1 + Day2 + Day3 实训（2025057404 李雨轩）

> 学生：李雨轩　学号：`2025057404`　班级：软件2513  
> 提交目录：`2025057404-李雨轩-day3/`（本目录）  
> 主题：Spring Boot 3 + MyBatis-Plus + Spring Security + MySQL 8 高校排课系统后端实训

## 项目概览

本目录在 Day1 冻结主线与 Day2 冲突校验/试排/分页工程基础上完成 **Day3 求解与草稿落库**，完整保留 Day1、Day2 的功能、测试、证据与 Git 提交历史。Day3 三个任务与关键结果：

| Day3 任务 | 主要内容 | 关键结果 |
| --- | --- | --- |
| 任务 1 · 候选加载与排课建模 | `SolveInputLoader` 只读事务批量加载冻结学期的 term/section/teacher/cohort/section_slot/slot/room（固定 7 条 SQL）；逐班生成 `教学班 × 候选时段 × 教室` 可用位置，复用第 2 天 `ScheduleValidator.checkAdd/checkAll`；类型/容量不符的组合保留为 `ExcludedPlacement` 证据 | 四班库 `A:3,B:1,C:2,D:2` 共 8 候选 → 8 个可用位置；主线 12 班 / 13 候选，E01 = 2 时段 × E201/W201 = 4 个位置；加载后校验/搜索 SQL 增量 0；39 座容量不足、20 分钟跨区通勤、30 分钟/同校区边界均按预期；`SolveInputLoaderTest` 8/8 |
| 任务 2 · 最优搜索与无解诊断 | `ScheduleSolver` + `SearchState` 纯内存回溯搜索：每次求解独立状态，稳定“可用位置最少优先（并列编码升序）”顺序；`checkAdd` 增量校验 + 排满后 `checkAll` 全量复核 + 每班恰好一次；分支限界下界剪枝；节点预算 `maxNodes` 默认 100000；无解返回受阻教学班/时段/教室/对方班/资源证据 | 原始四班 `OPTIMAL 4` 分（B=P1/E201, C=P2/E201, D=P2/E101, A=P3/E101），visited=7 pruned=1；独立穷举 12 份组合恰 2 份可行（4、7 分）；`maxNodes=1` → `BUDGET_EXHAUSTED visited=1 bestPenalty=null`；`maxNodes=6` 找到 4 分但未证明最优；`maxNodes=7` 恰好仍 `OPTIMAL`；无解快照 `INFEASIBLE visited=4 conflicts=3`（A 三处分别撞 B 教师 T01、C 行政班 G01、D 教室 E101）；`ExhaustiveCheckTest` 1/1 + `ScheduleSolverTest` 11/11（无数据库） |
| 任务 3 · 求解接口与草稿落库 | `POST /api/terms/{termId}/solve` 仅 ADMIN + CSRF；`maxNodes` 用 `JsonNode` 保留原始类型（拒绝 0、负数、小数 1.0、字符串、布尔、溢出 int）；`OPTIMAL` 经写前复核（班集合/条数/三段主键/`checkAll`/重算总罚分）后才由独立 Bean `DraftWriter` 开启写事务，`SELECT ... FOR UPDATE` 复核 `PREPARING && frozen=1` 后插 `plan` + 一条批量 `INSERT INTO plan_item`；`BUDGET_EXHAUSTED`→200 不写库；`INFEASIBLE`→422 不写库 | `V2__solve_plan.sql` 新增 `plan` / `plan_item`；连续两次 `{}` 生成独立 `planId=1、2`（均为 DRAFT / 4 分 / 4 明细），旧明细不变；搜索期间 SQL 不增加、写事务才锁定学期；明细写 2 条后抛异常与写前学期 `CLOSED`/`frozen=0` 两轮故障均完整回滚且旧版本不变；`SolveApiTest` 11/11 |

**全量自动化测试**：15 个测试类共 **92/92 通过**（Day1 25 + Day2 36 + Day3 31），在 `scheduler_test_a`、`scheduler_test_b` 两个独立测试库均验证通过，报告归档 `course-scheduler/evidence/day03/test-reports/`。  
**真实 HTTP 接口联调（Newman）**：9 次分组运行覆盖 6 个 Day3 变体库，**32 请求 / 57 断言 / 0 失败**，脱敏结果 `course-scheduler/evidence/day03/postman/断言结果-Day03.md`。

## Day1 / Day2 已有功能（已保留）

- **Day1**：Spring Boot 3.5.16 工程、dev/test 双数据源隔离、HTTP Basic 三角色认证（admin/T09/S001）、CSRF 防护、统一错误体与 `X-Request-Id`；教务 ER 建模 12 张 V1 表、T26F 主线夹具（8 行政班 / 200 学生 / 12 教学班 / 13 候选）；教学班创建/详情/冻结、并发与事务回滚；证据 `course-scheduler/evidence/day01/`。
- **Day2**：纯 Java 时间与资源冲突校验器 `ScheduleValidator`（`checkAdd`/`checkAll` 共用规则，`TEACHER_OVERLAP`/`ROOM_OVERLAP`/`COHORT_OVERLAP`/`ROOM_TYPE`/`ROOM_CAPACITY`/`TRAVEL_GAP` 等）；试排接口 `POST /api/terms/{termId}/schedule/check`；教学班联表分页与筛选 `GET /api/terms/{termId}/sections`；证据 `course-scheduler/evidence/day02/`。

## 仓库结构

```text
2025057404-李雨轩-day3/
├── README.md                       # 本文件：提交目录总览
├── 任务验收清单.md                  # Day3 验收清单（已逐项填写实测结果、请求编号与断言汇总 57/0/0）
└── course-scheduler/
    ├── pom.xml
    ├── README.md                   # 工程详细说明：环境、V1+V2 迁移、Day3 变体库、构建、测试、Newman 复现
    ├── docs/
    │   ├── api.md                  # 接口说明（Day1 + Day2 + Day3：新增 POST /api/terms/{termId}/solve 与错误码）
    │   ├── er.md                   # 教务 ER 图 + Day3 plan/plan_item 草稿关系
    │   └── data-dictionary.md      # V1 12 张表 + V2 plan/plan_item 数据字典
    ├── scripts/
    │   ├── db-rebuild.ps1          # 重建指定库（按版本顺序执行 V*.sql 迁移）
    │   ├── day02-rebuild.ps1       # 重建 7 个 Day2 变体库
    │   ├── day03-rebuild.ps1       # 重建 6 个 Day3 变体库（four/lab39/infeasible/travel/boundary/reordered）
    │   ├── env.example.ps1         # 环境变量占位模板（CHANGE_ME）
    │   └── sql/                    # Day1 校验/冻结脚本 + day02 变体 SQL
    ├── src/main/java/com/example/scheduler/
    │   ├── solve/                  # Day3 任务1/2/3：SolveInputLoader、SolveInput、Placement、ExcludedPlacement、ScheduleSolver、SearchState、SolveResult、ConflictReport、SolveController/Service/Request/Response
    │   ├── plan/                   # Day3 任务3：Plan、PlanItem、PlanMapper、PlanItemMapper、DraftWriter
    │   ├── schedule/ section/ room/ slot/ teacher/ cohort/ term/ common/ config/   # Day1/Day2 既有模块
    │   └── SchedulerApplication.java
    ├── src/main/resources/
    │   ├── application.yml / application-dev.yml / logback-spring.xml
    │   ├── db/migration/V1__init_schema.sql、V2__solve_plan.sql
    │   └── mapper/SectionMapper.xml
    ├── src/test/java/com/example/scheduler/
    │   ├── solve/ExhaustiveCheckTest.java     # Day3 任务2：12 份完整课表独立枚举（无 Spring/无 DB）
    │   ├── solve/ScheduleSolverTest.java      # Day3 任务2：11 个纯内存搜索/剪枝/预算/无解/变体测试
    │   ├── solve/SolveInputLoaderTest.java    # Day3 任务1：8 个真实 MySQL 加载/变体/SQL 测试
    │   ├── solve/SolveApiTest.java            # Day3 任务3：11 个真实 MySQL 接口/权限/事务回滚测试
    │   ├── solve/Day03Fixtures.java           # 四班等价内存夹具
    │   └── 其他 Day1/Day2 测试类（共 15 个测试类 92 个测试）
    ├── src/test/resources/
    │   ├── day03/01_four_sections.sql、01_four_sections_reordered.sql、02_freeze.sql
    │   ├── day03/variants/01_lab39.sql、02_infeasible_fixed_cd.sql、03_travel_campus.sql、04_boundary_same_campus.sql
    │   └── fixtures/01_master.sql、02_main_t26f.sql（Day1/2 主线）
    └── evidence/
        ├── day01/                  # Day1 测试报告、日志、Postman 断言与任务说明
        ├── day02/                  # Day2 任务1/2/3.md、logs、postman、test-reports
        └── day03/
            ├── 任务1.md 任务2.md 任务3.md   # Day3 验收记录（输入/预期/实际/原因/请求编号/复现命令）
            ├── logs/               # 重建输出、6 个变体库真实服务日志、两库全量/纯内存测试日志、D3 输出摘录、DB 行数
            ├── postman/            # Day03 集合（9 文件夹 32 请求 57 断言）、密码留空环境模板、脱敏断言结果、9 份 Newman CLI 输出
            └── test-reports/       # scheduler_test_a / scheduler_test_b 各 15 个测试类 92 测试报告文本
```

## 快速开始

> 所有密码/连接串仅通过环境变量注入，工程中不保存真实凭据；模板见 `course-scheduler/scripts/env.example.ps1`。

```powershell
cd course-scheduler

# 0) 准备环境变量（PowerShell 当前会话；把 CHANGE_ME 换成本机真实值）
$env:MYSQL_PWD='CHANGE_ME'                 # MySQL CLI 用
$env:DEV_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_day03_four?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:DEV_DB_USER='root'; $env:DEV_DB_PASSWORD='CHANGE_ME'; $env:DEV_DB_NAME='scheduler_day03_four'
$env:TEST_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_test_a?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:TEST_DB_USER='root'; $env:TEST_DB_PASSWORD='CHANGE_ME'; $env:TEST_DB_NAME='scheduler_test_a'
$env:ADMIN_PASSWORD='CHANGE_ME'; $env:TEACHER_PASSWORD='CHANGE_ME'; $env:STUDENT_PASSWORD='CHANGE_ME'
$env:MAVEN_OPTS='-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'

# 1) 重建测试库（会自动执行 V1 + V2 迁移）与 6 个 Day3 变体库
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_a
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_b
pwsh -NoProfile -File .\scripts\day03-rebuild.ps1
# 输出核对记录见 evidence/day03/logs/day03-rebuild-output.txt

# 2) 纯内存任务2测试（无需数据库环境变量）
mvn "-Dtest=ScheduleSolverTest,ExhaustiveCheckTest" test     # 预期 12/12

# 3) 全量测试（真实 MySQL 测试库；测试类会重置夹具）
mvn test                                                     # 预期 92/92

# 4) 构建 jar，以 dev profile 启动服务（端口可自定，Day3 证据使用 18083）
mvn -q -DskipTests package
java -jar target\course-scheduler-0.0.1-SNAPSHOT.jar --server.port=18083
```

Newman 复现（先按 `course-scheduler/README.md` 第 5 节把 `DEV_DB_URL` 指向对应 `scheduler_day03_*` 变体库并启动服务，每次 `--folder` 独立 Newman 进程；匿名文件夹必须独立运行）：

```powershell
cd evidence\day03\postman
npx --yes newman run .\day03-course-scheduler.postman_collection.json `
  -e .\day03-local-sanitized.postman_environment.json `
  --folder "01 四班原始库 · 03A 两次最优 / 预算耗尽 / 恢复默认（scheduler_day03_four）" `
  --env-var baseUrl=http://127.0.0.1:18083 `
  --env-var adminPassword='CHANGE_ME' --env-var teacherPassword='CHANGE_ME' --env-var studentPassword='CHANGE_ME'
```

集合共 9 个文件夹（6 个变体库分组运行：01/03/04/05 在 `scheduler_day03_four`，02 在 `scheduler_day03_infeasible`，06 在 `scheduler_day03_lab39`，07 在 `scheduler_day03_travel`，08 在 `scheduler_day03_boundary`，09 在 `scheduler_day03_reordered`），完整文件夹名、运行顺序与结果见 `course-scheduler/README.md` 第 5 节和 `evidence/day03/任务1.md`～`任务3.md`。

## 证据索引

- **任务 1**：`course-scheduler/evidence/day03/任务1.md`；加载器输出 `logs/d3-01-04-loader-output-excerpt.txt`；39 座/通勤/边界服务日志 `logs/scheduler_day03_{lab39,travel,boundary}.log`；Postman 06/07/08。
- **任务 2**：`course-scheduler/evidence/day03/任务2.md`；枚举与求解 trace `logs/d3-01-exhaustive-output.txt`、`logs/d3-01-02-03-solver-trace.txt`；无数据库回归 `logs/mvn-day03-pure-tests-no-db.txt`；Postman 01（03A）/02（03B）/03（maxNodes 边界）/09（倒序库）。
- **任务 3**：`course-scheduler/evidence/day03/任务3.md`；API 测试输出 `logs/d3-01-02-03-04-api-output-excerpt.txt`；真实服务日志 `logs/scheduler_day03_four.log` 等 6 个；DB 行数 `logs/day03-live-db-counts.txt`；Postman 01/04/05 与全部变体。
- **Postman/Newman**：`course-scheduler/evidence/day03/postman/`（`day03-course-scheduler.postman_collection.json`、`day03-local-sanitized.postman_environment.json`、`断言结果-Day03.md`、`newman-01-03A-four.txt`～`newman-09-reordered.txt`）。
- **测试报告**：`course-scheduler/evidence/day03/test-reports/scheduler_test_a|b/`（两库各 15 个测试类 92/92）。
- **历史证据**：`course-scheduler/evidence/day01/`、`day02/`；文档 `docs/api.md`、`docs/er.md`、`docs/data-dictionary.md`。

## Git 版本管理

- 仓库根为本目录 `2025057404-李雨轩-day3/`（`main` 分支），保留 Day1 → Day2 → Day3 的完整提交历史；Day3 改动按“迁移与候选加载/求解器/接口与落库/测试/证据与文档”分层提交，详见 `git log --oneline`。
- 提交身份（仅本仓库本地配置）：`user.name=2025057404`（本人学号），`user.email=3270319782@qq.com`（本人可正常接收邮件的邮箱）。
- 提交前核查：`target/`、`logs/`、`.idea/`、`env.local.ps1`、`*.local.ps1`、`*.pid`、`*.tmp` 不入库；不提交真实凭据、Authorization 头、Cookie、CSRF 令牌或含环境变量的原始 Newman JSON。`git status` 干净，`git ls-files` 可核对提交文件清单。

## 提交前自查与排除项

- 提交目录仅包含 `course-scheduler/`、同级填写好的 `任务验收清单.md`、本 `README.md` 与本 `.gitignore`（以及 `.git/`）；不含 `target/`、运行期 `course-scheduler/logs/`、本机临时文件与真实凭据。
- 所有 `evidence/day03/` 证据已扫描不含数据库密码、三个测试账号密码、Authorization/Basic 头、Cookie 或真实 CSRF 令牌；CSRF 响应 token 已替换为 `<redacted-csrf-token>`，环境模板密码为 `CHANGE_ME`。
- 换台设备可按本 README 与 `course-scheduler/README.md` 从空库重建并运行测试与接口联调；`db-rebuild.ps1` 与 `day03-rebuild.ps1` 都会按版本号顺序执行 `V*.sql`。
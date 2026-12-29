# 高校智能排课系统后端 · Day1 + Day2（2025057404 李雨轩）

Spring Boot 3 + MyBatis-Plus + Spring Security + MySQL 8 实训工程。Day1 完成工程启动/权限边界、教务 ER 建模与 T26F 主线数据、教学班创建/详情/冻结与并发回滚；Day2 新增纯 Java 时间与资源冲突校验器（任务 1）、教务试排接口 `POST /api/terms/{termId}/schedule/check`（任务 2）、教学班联表分页与筛选 `GET /api/terms/{termId}/sections`（任务 3）。所有真实凭据只从环境变量读取，工程中不保存密码。

## 1. 技术栈与环境

| 项 | 版本/说明 |
| --- | --- |
| JDK | 17（`pom.xml` 中 `<java.version>17</java.version>`；实测 OpenJDK 17.0.12） |
| 构建工具 | Maven 3.9+（实测 3.9.16） |
| 框架 | Spring Boot 3.5.16；mybatis-plus-spring-boot3-starter 3.5.17 + mybatis-plus-jsqlparser；spring-boot-starter-web / validation / security / test / security-test；mysql-connector-j |
| 数据库 | MySQL 8.0.46，字符集 utf8mb4；`scheduler_dev`（开发核对库，保持空库）、`scheduler_test_a` / `scheduler_test_b`（两个独立测试库）、7 个 `scheduler_day02_*` 变体库（Day2 验收） |
| 辅助脚本 | PowerShell 7（`scripts/db-rebuild.ps1`、`scripts/day02-rebuild.ps1`）、`mysql` CLI；Node 22 / npm 10（Newman 6.2.3，可选） |
| 日志 | Logback 输出控制台与 `logs/scheduler.log`（UTF-8，含请求编号 `[req-...]`；Java 包日志级别在 `application.yml` 中对 `com.example.scheduler` 设为 DEBUG 以观察 SQL） |

## 2. 目录结构

```text
course-scheduler/
├── pom.xml
├── README.md
├── docs/
│   ├── er.md                    # ER 图（Mermaid）、课程/教学班/行政班关系、唯一键说明
│   ├── data-dictionary.md       # 12 张表字段字典、约束、主线数据与规则核对
│   └── api.md                   # 接口说明（Day1 + Day2：试排、分页筛选、错误码与示例）
├── scripts/
│   ├── db-rebuild.ps1           # 重建指定测试库（建库→V1 迁移→夹具→核对）
│   ├── day02-rebuild.ps1        # 重建 7 个 Day2 变体库（密码只读 MYSQL_PWD）
│   ├── env.example.ps1          # 环境变量占位模板（CHANGE_ME）
│   └── sql/
│       ├── verify_main.sql 等 Day1 校验/冻结脚本
│       └── day02/
│           ├── 01_t09_e04.sql              # E04 教师改 T09（跨区 20 分钟基础）
│           ├── 02_tue_p1_end_09_31.sql     # TUE-P1 结束 09:31（29 分钟）
│           ├── 03_tue_p1_end_09_30.sql     # TUE-P1 结束 09:30（恰好 30 分钟）
│           ├── 04_overlap_m09_0930.sql     # 新增 M09 与 MON-P1B 09:30–11:00（与 M01 重叠 10 分钟）
│           ├── 05_overlap_edge_m09_0940.sql# M09/MON-P1B 09:40–11:00（端点相接）
│           └── 06_temp29_room.sql          # 临时机房 TEMP29（东区 LAB 29 座）
├── src/main/java/com/example/scheduler/
│   ├── SchedulerApplication.java
│   ├── common/                  # RequestIdFilter、统一错误体 ApiError、GlobalExceptionHandler、401/403 处理器
│   ├── config/                  # SecurityConfig、CsrfController、MybatisPlusConfig（分页拦截器）
│   ├── term/                    # 学期实体、Mapper、冻结服务与接口
│   ├── section/                 # 教学班实体/创建/详情/分页：SectionQuery、SectionPageVO、SectionMapper、SectionService、SectionController
│   ├── schedule/                # Assignment、Conflict、ScheduleContext、ScheduleContextLoader、ScheduleValidator、试排请求/服务/控制器
│   ├── room/ slot/ teacher/ cohort/   # 资源实体与 Mapper（Day2 批量加载使用）
│   └── ...
├── src/main/resources/
│   ├── application.yml          # dev/test profile、数据源环境变量、MyBatis-Plus 配置
│   ├── mapper/SectionMapper.xml # 教学班分页主查询 + 当前页候选批量查询
│   └── db/migration/V1__init_schema.sql
├── src/test/java/com/example/scheduler/
│   ├── DatabaseConnectionTest / DevDatabaseProbeTest
│   ├── schedule/ScheduleValidatorTest.java          # 任务 1：22 个纯内存单测
│   ├── schedule/ScheduleCheckIntegrationTest.java   # 任务 2：7 个真实 MySQL 集成测试
│   ├── section/SectionPageTest.java                 # 任务 3：7 个分页/筛选/权限集成测试
│   └── section/...                                  # Day1 创建/并发/回滚/冻结/校验/安全测试
└── evidence/
    ├── day01/                   # Day1 测试报告、日志、Postman 断言与任务说明
    └── day02/                   # Day2 任务1/2/3.md、logs、postman、test-reports
```

## 3. 真实数据库与 Day2 变体

所有脚本密码只读 `$env:MYSQL_PWD`，不落盘；Day2 变体由 `scripts/day02-rebuild.ps1` 从 V1 迁移 + Day1 主线夹具 + 冻结前变体 SQL + `freeze_t26f.sql` 重建并全部冻结（`frozen=1`）：

| 库名 | 冻结前变体 | 冻结后关键数据 | 用途 |
| --- | --- | --- | --- |
| `scheduler_day02_main` | 无（Day1 主线冻结状态） | 12 班 / 13 候选；E04 教师 T12，`TUE-P1` 09:40 结束；无 E05/M09/TEMP29 | D2-01、D2-04 类型/重复/非候选/容量刚好、D2-05 分页筛选、D2-06 回归、权限 |
| `scheduler_day02_single` | 新增 `TEMP29`（东区 LAB 29 座） | 其余同主线 | D2-04 `ROOM_CAPACITY`：E01 上限 30 > 29 |
| `scheduler_day02_t09_20` | E04 教师改 T09 | `TUE-P1` 结束 09:40；E04 西区 W101，E01 东区 E201 | D2-03 20 分钟 `TRAVEL_GAP`、倒序、跨日 |
| `scheduler_day02_t09_29` | E04=T09；`TUE-P1.end_time=09:31` | 可用 29 分钟 | D2-03 边界差 1 分钟 |
| `scheduler_day02_t09_30` | E04=T09；`TUE-P1.end_time=09:30` | 可用 30 分钟 | D2-03 恰好通过 |
| `scheduler_day02_overlap_0930` | E04=T09 + 新增 `M09` 与时段 `MON-P1B 09:30–11:00` | 13 班 / 14 候选；M01 08:00–09:40 与 M09 09:30–11:00 共用 T01/E101/G01，重叠 10 分钟 | D2-02 三类资源冲突、原序/倒序稳定 |
| `scheduler_day02_overlap_0940` | 同 0930，但 `MON-P1B` 为 09:40–11:00 | M01 与 M09 首尾相接 | D2-02 端点相等通过 |

> `day02-rebuild.ps1 -Only main` 可只重建单个库；`-Only` 支持 `all|main|single|t09_20|t09_29|t09_30|overlap_0930|overlap_0940`。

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
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_a
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_b
pwsh -NoProfile -File .\scripts\day02-rebuild.ps1
# 输出核对记录：evidence/day02/logs/day02-rebuild-output.txt（重建时自行重定向保存）
```

### 4.3 运行自动化测试

```powershell
# 任务1 纯内存单测：不需要任何数据库环境变量（清空 TEST_DB_*/DEV_DB_* 也能过）
mvn -q -Dtest=ScheduleValidatorTest test           # 预期 22/22

# 全量测试（需真实 MySQL 测试库；测试类会重置夹具，建议先重建对应库）
mvn -q test                                       # 预期 61/61（11 个测试类）

# 双库验证：把 TEST_DB_URL/TEST_DB_NAME 指向 scheduler_test_b 后再跑一次全量
# 本工程已分别在 scheduler_test_a、scheduler_test_b 验证 61/61，报告见 evidence/day02/test-reports/
```

测试分布：`DatabaseConnectionTest`(1) + `DevDatabaseProbeTest`(1) + `SectionConcurrencyTest`(1) + `SectionCreateIntegrationTest`(3) + `SectionFreezeTest`(3) + `SectionRollbackTest`(1) + `SectionSecurityTest`(5) + `SectionValidationTest`(10) = Day1 25；`ScheduleValidatorTest` 22；`ScheduleCheckIntegrationTest` 7；`SectionPageTest` 7；合计 61。

### 4.4 构建与启动

```powershell
mvn -q -DskipTests package
# jar 启动使用 dev profile（application-test.yml 不会打进 jar），通过 DEV_DB_URL 切换数据库
$env:DEV_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_day02_main?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:DEV_DB_USER='root'; $env:DEV_DB_PASSWORD='CHANGE_ME'; $env:DEV_DB_NAME='scheduler_day02_main'
java -jar target\course-scheduler-0.0.1-SNAPSHOT.jar --server.port=18081
```

启动前需保证 `ADMIN_PASSWORD` / `TEACHER_PASSWORD` / `STUDENT_PASSWORD` 与 `DEV_DB_*` 已设置；若缺少任一密码，Spring 启动会因无法解析占位符而失败。

## 5. Postman / Newman 复现（Day2）

集合：`evidence/day02/postman/day02-course-scheduler.postman_collection.json`（9 文件夹 / 50 请求 / 每请求 1 断言）；环境模板：`day02-local-sanitized.postman_environment.json`（密码 `CHANGE_ME`，运行时用 `--env-var` 注入）。**不同文件夹对应不同变体库，必须切换 `DEV_DB_URL` 重启服务后运行对应文件夹**：

| # | 文件夹（`--folder` 精确名称） | 请求数 | 目标库 |
| --- | --- | ---: | --- |
| 01 | `01 主线 · D2-01 合法试排 / D2-04 单条与反例 / 权限（scheduler_day02_main）` | 16 | `scheduler_day02_main` |
| 02 | `02 单条容量 · D2-04 ROOM_CAPACITY（scheduler_day02_single）` | 2 | `scheduler_day02_single` |
| 03 | `03 T09 20分钟 · D2-03 正序/倒序/跨日（scheduler_day02_t09_20）` | 4 | `scheduler_day02_t09_20` |
| 04 | `04 T09 29分钟 · D2-03 边界差 1 分钟（scheduler_day02_t09_29）` | 2 | `scheduler_day02_t09_29` |
| 05 | `05 T09 30分钟 · D2-03 恰好通过（scheduler_day02_t09_30）` | 2 | `scheduler_day02_t09_30` |
| 06 | `06 重叠时段 09:30 · D2-02 三类资源冲突与倒序（scheduler_day02_overlap_0930）` | 3 | `scheduler_day02_overlap_0930` |
| 07 | `07 端点相接 09:40 · D2-02 边界通过（scheduler_day02_overlap_0940）` | 2 | `scheduler_day02_overlap_0940` |
| 08 | `08 教学班分页与筛选 · D2-05（scheduler_day02_main）` | 18 | `scheduler_day02_main` |
| 09 | `09 匿名访问（独立运行，全新 Cookie 会话；scheduler_day02_main）` | 1 | `scheduler_day02_main`（必须独立进程，避免复用 08 的 Cookie） |

```powershell
cd evidence\day02\postman
npx --yes newman run .\day02-course-scheduler.postman_collection.json `
  -e .\day02-local-sanitized.postman_environment.json `
  --folder "01 主线 · D2-01 合法试排 / D2-04 单条与反例 / 权限（scheduler_day02_main）" `
  --env-var baseUrl=http://127.0.0.1:18081 `
  --env-var adminPassword='CHANGE_ME' --env-var teacherPassword='CHANGE_ME' --env-var studentPassword='CHANGE_ME'
```

> 其他文件夹同理，只需把 `--folder` 换成表中名称，并把服务 `DEV_DB_URL` 切到对应库；`09` 匿名文件夹不要与 08 放在同一个 Newman 进程内。运行结果 CLI 输出已归档为 `newman-01-main.txt` … `newman-09-anonymous.txt`，脱敏断言结果见 `断言结果-Day02.md`；所有原始 raw JSON（含认证头/Cookie）均已删除，不要把它们提交回仓库。

## 6. Day2 接口与实现要点

详见 `docs/api.md` 第 3.5、3.6 节与 `evidence/day02/任务1.md`、`任务2.md`、`任务3.md`。

- **任务 1**：`ScheduleValidator.checkAll(context, items)` 与 `checkAdd(context, existing, next)` 共用 `validateSingle`/`comparePair`；`Conflict.normalize` 去重并按 `sections → code → resource` 稳定排序；规则包含 `INVALID_ASSIGNMENT`、`ROOM_TYPE`、`ROOM_CAPACITY`、`TEACHER_OVERLAP`、`ROOM_OVERLAP`、`COHORT_OVERLAP`、`TRAVEL_GAP`（30 分钟、仅跨校区同日不重叠共享教师/非空行政班），左闭右开区间与端点相接通过。
- **任务 2**：`ScheduleCheckService` 保留输入顺序与重复条目，按路径 `termId` 解析学期并批量加载上下文；加载问题与校验冲突合并后 `normalize`；只读事务、不写库。`ScheduleContextLoader` 在无行政班时跳过 cohort 查询（合法组与 T09 冲突组均为 6 条 SELECT），校验器阶段 0 条 SQL。
- **任务 3**：`MybatisPlusConfig` 注册 `PaginationInnerInterceptor(DbType.MYSQL)` 且 `overflow=false`；`SectionMapper.xml` 的 `selectSectionPage` 只从 `section` 出发一教学班一行，`weekday` 用 `EXISTS` 半连接；`selectCandidatesBySectionIds` 对当前页主键一次 `IN` 批量查询且不带 `weekday`，保证按周二筛选时 E01 仍返回周二、周三两条候选；参数 `weekday` 1–5、`page≥1`、`pageSize` 1–100。

## 7. 证据与文档索引

- `evidence/day02/任务1.md`：规则矩阵、复杂度说明、D2-01～D2-04 单测对照、无数据库复现命令（22/22）。
- `evidence/day02/任务2.md`：试排接口、变体库数据版本、真实 HTTP 请求编号/响应对照、D2-06 分段 SQL/数据库前后快照、自选反例与 Postman 汇总（50/50）。
- `evidence/day02/任务3.md`：为什么直接联表第一页只有 4 个班、三页主键与周二筛选、SQL 参数绑定、边界/错误/权限表、pageSize=1 翻 12 页候选完整性、复杂度口径。
- `evidence/day02/logs/`：`main-scheduler.log`（主线请求 SQL）、各变体库日志、`day02-rebuild-output.txt`、`d2-06-integration-output-excerpt.txt`、`d2-05-section-page-output-excerpt.txt`、`mvn-ScheduleValidatorTest-no-db.txt`、`task3-join-probe.txt`、`main-d2-03-http.txt`。
- `evidence/day02/postman/`：集合、密码留空环境模板、脱敏断言结果与 9 份 Newman CLI 输出。
- `evidence/day02/test-reports/scheduler_test_a|b/`：两库各 11 个测试类 61/61 报告文本。
- `evidence/day01/`：Day1 原始测试、日志、Postman 断言与任务文档。
- `docs/api.md`、`docs/er.md`、`docs/data-dictionary.md`：接口、ER 与数据字典。

## 8. 常见问题与注意

1. **jar 启动不要用 `test` profile**：`application-test.yml` 仅用于 Maven 测试类路径，不打包进 jar；用默认 `dev` profile + `DEV_DB_URL` 指向目标 `scheduler_day02_*` 可正常启动并读取日志。
2. **全量测试与测试库夹具**：集成测试会重置/插入自己的夹具数据，跑前先用 `db-rebuild.ps1` 重建对应测试库；A、B 两库分别跑全量时切换 `TEST_DB_URL` 与 `TEST_DB_NAME`。
3. **Postman 会话 Cookie**：Newman 同一进程共享 Cookie；匿名请求必须放在独立文件夹/独立 Newman 进程，否则会复用已登录教务员的会话返回 200 而不是 401。
4. **日志与凭据**：`logs/scheduler.log` 为运行期文件（被 `.gitignore` 排除）；仓库内证据均为脱敏副本，不含真实密码、Basic 认证头、Cookie 或 CSRF 令牌。
5. **提交排除**：`target/`、`.idea/`、`logs/`、`env.local.ps1`、`*.pid`、临时 raw JSON 不进入提交副本；提交目录为仓库根 `2025057404-李雨轩-day2/`。
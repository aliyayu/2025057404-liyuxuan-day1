# 高校智能排课系统后端 · Day1 + Day2 实训（2025057404 李雨轩）

> 学生：李雨轩　学号：`2025057404`　班级：软件2513  
> 提交目录：`2025057404-李雨轩-day2/`（本目录）  
> 主题：Spring Boot 3 + MyBatis-Plus + Spring Security + MySQL 8 高校排课系统后端实训

## 项目概览

本目录是在 Day1 冻结主线工程基础上完成的 Day2 实训交付，保留 Day1 的全部功能、测试、证据与 Git 提交历史，新增：

| Day2 任务 | 主要内容 | 关键结果 |
| --- | --- | --- |
| 任务 1 · 时间与资源冲突校验 | 纯 Java 内存校验器 `ScheduleValidator`：单条安排校验（引用/候选/重复/教室类型/容量）+ 成对校验（教师、教室、非空行政班时间重叠；跨校区 30 分钟通勤间隔），`checkAdd` 与 `checkAll` 共用规则，`Conflict.normalize` 去重稳定排序 | `ScheduleValidatorTest` 22/22 通过；清空全部数据库环境变量仍可独立运行（`mvn -q -Dtest=ScheduleValidatorTest test`） |
| 任务 2 · 试排接口与冲突明细 | `POST /api/terms/{termId}/schedule/check`：试排请求解析与字段定位、按学期批量加载上下文（term/section/teacher/可选 cohort/section_slot/slot/room）、冲突明细合并去重与稳定排序、只读不写库、权限与 CSRF | `ScheduleCheckIntegrationTest` 7/7 通过；真实 MySQL 变体库 + Postman/Newman 9 组 **50 请求 / 50 断言 / 0 失败** |
| 任务 3 · 教学班联表分页 | `GET /api/terms/{termId}/sections`：MyBatis-Plus 分页插件 + Mapper XML，课程名/教师/行政班/星期筛选与组合，`weekday` 用 `EXISTS` 半连接避免一对多放大；当前页候选一次批量查询且不带 `weekday`；参数校验与越界页处理 | `SectionPageTest` 7/7 通过；主线全量 12 班分 3 页（5/5/2）、周二筛 4 班、E01 仍完整返回周二与周三两条候选 |

**全量自动化测试**：11 个测试类共 **61/61 通过**（Day1 25 + Day2 任务1 22 + 任务2 7 + 任务3 7），在 `scheduler_test_a`、`scheduler_test_b` 两个独立测试库均验证通过，报告归档 `course-scheduler/evidence/day02/test-reports/`。

## Day1 已有功能（已保留）

- Spring Boot 3.5.16 工程、dev/test 双数据源隔离、HTTP Basic 三角色认证（admin/T09/S001）、CSRF 防护、统一错误体与 `X-Request-Id`。
- 教务领域 ER 建模、12 张表迁移、T26F 主线夹具（8 行政班 / 200 学生 / 12 教学班 / 13 候选）；冻结后 `section.code` 唯一、`term.frozen=1`。
- 教学班创建/详情、候选时段与罚分、必修/选修规则、事务回滚、并发同码保护、学期冻结校验。
- Day1 证据在 `course-scheduler/evidence/day01/`，本次未改动其冻结主线语义。

## 仓库结构

```text
2025057404-李雨轩-day2/
├── README.md                       # 本文件：提交目录总览
├── 任务验收清单.md                  # Day2 验收清单（已逐项填写实测结果与断言汇总）
└── course-scheduler/
    ├── pom.xml
    ├── README.md                   # 工程详细说明：环境、数据版本、构建、测试、Newman 复现
    ├── docs/
    │   ├── api.md                  # 接口说明（Day1 + Day2：试排、教学班分页筛选、错误码）
    │   ├── er.md                   # 教务 ER 图与关系
    │   └── data-dictionary.md      # 12 张表数据字典与约束
    ├── scripts/
    │   ├── db-rebuild.ps1          # 重建 scheduler_dev / scheduler_test_a / scheduler_test_b
    │   ├── day02-rebuild.ps1       # 重建 7 个 Day2 变体库（主线 + 跨区 20/29/30 + 重叠 09:30/09:40 + 单条容量）
    │   ├── env.example.ps1         # 环境变量占位模板（CHANGE_ME）
    │   └── sql/
    │       ├── verify_main.sql 等 Day1 校验/冻结脚本
    │       └── day02/01…06_*.sql   # E04=T09、09:31/09:30、M09 重叠 09:30/09:40、TEMP29 机房
    ├── src/main/java/com/example/scheduler/
    │   ├── schedule/               # Assignment、Conflict、ScheduleContext、ScheduleContextLoader、ScheduleValidator、试排接口/服务
    │   ├── section/                # 教学班实体/创建/详情/分页 SectionQuery、SectionPageVO、SectionMapper + XML
    │   ├── room/ slot/ teacher/ cohort/ term/ common/ config/
    │   └── SchedulerApplication.java
    ├── src/test/java/...           # 11 个测试类（61 个测试）
    └── evidence/
        ├── day01/                  # Day1 测试报告、日志、Postman 断言与任务说明
        └── day02/
            ├── 任务1.md 任务2.md 任务3.md   # Day2 三任务验收记录（输入/预期/实际/复现命令/规则矩阵/复杂度）
            ├── logs/               # 7 变体库服务日志（按 req-* 可对照）、D2-05/D2-06 摘录、重建输出、无库单测输出
            ├── postman/            # Day02 集合（9 文件夹 50 请求）、密码留空环境模板、脱敏断言结果、Newman CLI 输出
            └── test-reports/       # scheduler_test_a / scheduler_test_b 各 11 类 61 测试报告
```

## 快速开始

> 所有密码/连接串仅通过环境变量注入，工程中不保存真实凭据；模板见 `course-scheduler/scripts/env.example.ps1`。

```powershell
cd course-scheduler

# 0) 准备环境变量（PowerShell 当前会话；请把 CHANGE_ME 换成本机真实值）
$env:MYSQL_PWD='CHANGE_ME'                 # MySQL CLI 用
$env:DEV_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_dev?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:DEV_DB_USER='root'; $env:DEV_DB_PASSWORD='CHANGE_ME'; $env:DEV_DB_NAME='scheduler_dev'
$env:TEST_DB_URL='jdbc:mysql://127.0.0.1:3306/scheduler_test_a?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:TEST_DB_USER='root'; $env:TEST_DB_PASSWORD='CHANGE_ME'; $env:TEST_DB_NAME='scheduler_test_a'
$env:ADMIN_PASSWORD='CHANGE_ME'; $env:TEACHER_PASSWORD='CHANGE_ME'; $env:STUDENT_PASSWORD='CHANGE_ME'

# 1) 重建测试库（scheduler_test_a / scheduler_test_b）与 Day2 7 个变体库
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_a
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_b
pwsh -NoProfile -File .\scripts\day02-rebuild.ps1

# 2) 构建并运行全量测试（预期 61/61；也可只跑纯内存任务1：mvn -q -Dtest=ScheduleValidatorTest test）
mvn -q test

# 3) 构建 jar，以 dev profile 启动服务（端口可自定，Day2 证据使用 18081）
mvn -q -DskipTests package
java -jar target\course-scheduler-0.0.1-SNAPSHOT.jar --server.port=18081
```

Newman 复现（先按 `course-scheduler/README.md` 第 5 节把 `DEV_DB_URL` 指向对应 `scheduler_day02_*` 变体库并启动服务）：

```powershell
cd evidence\day02\postman
npx --yes newman run .\day02-course-scheduler.postman_collection.json `
  -e .\day02-local-sanitized.postman_environment.json `
  --folder "01 主线 · D2-01 合法试排 / D2-04 单条与反例 / 权限（scheduler_day02_main）" `
  --env-var baseUrl=http://127.0.0.1:18081 `
  --env-var adminPassword='CHANGE_ME' --env-var teacherPassword='CHANGE_ME' --env-var studentPassword='CHANGE_ME'
```

集合共 9 个文件夹（按 7 个变体库分组运行，匿名访问为独立 folder/独立 Newman 进程），完整文件夹名与命令见 `course-scheduler/README.md` 与 `course-scheduler/evidence/day02/任务2.md`、`任务3.md`。

## 证据索引

- 任务 1：`course-scheduler/evidence/day02/任务1.md`；无数据库单测日志 `evidence/day02/logs/mvn-ScheduleValidatorTest-no-db.txt`。
- 任务 2：`course-scheduler/evidence/day02/任务2.md`；D2-06 集成测试摘录 `logs/d2-06-integration-output-excerpt.txt`；主线 D2-03 补充 HTTP `logs/main-d2-03-http.txt`；各变体库日志 `logs/<variant>-scheduler.log`。
- 任务 3：`course-scheduler/evidence/day02/任务3.md`；原始联表探针 `logs/task3-join-probe.txt`；分页测试摘录 `logs/d2-05-section-page-output-excerpt.txt`；主线服务日志 `logs/main-scheduler.log`（含第 1/2/3 页、weekday=2、空结果、越界页、参数校验与权限 SQL）。
- Postman/Newman：`course-scheduler/evidence/day02/postman/`（集合、`CHANGE_ME` 环境模板、`断言结果-Day02.md`、`newman-*.txt`）。
- 测试报告：`course-scheduler/evidence/day02/test-reports/scheduler_test_a|b/`（各 11 个测试类，61/61）。

## 提交前自查与排除项

- 提交目录仅包含 `course-scheduler/` 与同级填写好的 `任务验收清单.md`；`target/`、`.idea/`、`logs/`（运行期日志）、`env.local.ps1`、原始 Newman JSON（含认证头/Cookie/CSRF 令牌）等已被 `.gitignore` 排除或已删除，不进入提交副本。
- 所有证据中不包含管理员/教师/学生密码、HTTP Basic 认证头、Cookie 与真实 CSRF 令牌；Postman 环境模板密码为 `CHANGE_ME`。
- Git 版本管理：本目录为独立仓库 `main` 分支，本地提交历史保留完整开发过程（基线、任务1、任务2、任务3、变体与断言修复、Day2 证据与文档），未配置 remote、未推送任何远端。

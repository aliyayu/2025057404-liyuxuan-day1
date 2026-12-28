# 高校智能排课系统后端 · Day1 实训

> 学生：李雨轩（学号 `2025057404`，班级 软件2513）  
> 主题：Spring Boot 3 + MyBatis-Plus + Spring Security + MySQL 8 教务排课系统 Day1 实训交付

## 项目概览

本项目是高校智能排课系统的后端基础工程，完成 Day1 的三个递进任务：搭建可运行的 Spring Boot 3 工程并验证数据库连接与认证/CSRF/角色边界；完成教务领域 ER 建模、12 张表迁移与 T26F 学期主线造数；实现教学班创建、详情查询、学期冻结以及并发/事务回滚控制。

工程位于 [`course-scheduler/`](course-scheduler/)，包含完整源码、测试、数据库脚本、脱敏验收证据与复现说明；仓库根目录的 [`任务验收清单.md`](任务验收清单.md) 已逐项勾选验收结果。

## Day1 完成内容

| 任务 | 主要内容 | 关键结果 |
| --- | --- | --- |
| 任务 1 · 工程启动与权限边界 | Spring Boot 3.5.16 工程、dev/test 双数据源隔离、HTTP Basic 三角色认证、CSRF 防护、统一错误体与请求编号 | 匿名 401、缺 CSRF 403、非法参数 400；`DatabaseConnectionTest` / `DevDatabaseProbeTest` 真实连接 MySQL 核对库名 |
| 任务 2 · 教务建模与主线数据 | Mermaid ER 图、12 张表数据字典、Flyway 风格迁移 SQL、T26F 主线夹具（8 行政班 / 200 学生 / 12 教学班 / 13 候选） | `verify_main.sql` 26 项核对全部通过；唯一键与 CHECK 约束预检命中预期错误并回滚 |
| 任务 3 · 教学班维护与冻结 | 教学班创建/详情、候选时段与罚分、必修/选修规则、事务回滚、并发同码保护、学期冻结校验清单 | 创建 E05 → 回查 → 反例校验 → 冻结 T26F → 冻结后创建 E06 返回 409 的全链路验证通过 |

## 核心特性

- **严格的数据库隔离**：`dev` / `test` profile 只读取各自环境变量，不写死连接串、不提供默认兜底库。
- **安全边界**：角色只来自认证上下文；写接口要求 `X-CSRF-TOKEN`；`/api/terms/*/sections` 与 `/api/terms/*/freeze` 仅 `ADMIN` 可访问；其余请求 `denyAll`。
- **统一错误响应**：错误体固定包含 `code`、`message`、`requestId`，校验错误附带 `field` / `issues`，响应头返回 `X-Request-Id`。
- **事务与并发控制**：创建教学班与冻结学期均对 `term` 行加 `SELECT ... FOR UPDATE` 锁；并发同码创建恰好一个成功、一个 409；候选写入异常时整体回滚。
- **可复现验收证据**：所有测试报告、Postman 集合、断言结果与服务日志均脱敏归档在 [`course-scheduler/evidence/day01/`](course-scheduler/evidence/day01/)。

## 技术栈

| 类别 | 选型 |
| --- | --- |
| 语言与构建 | Java 17、Maven 3.9+ |
| 后端框架 | Spring Boot 3.5.16、Spring Web、Spring Security、Spring Validation |
| 持久层 | MyBatis-Plus 3.5.17、MySQL Connector/J |
| 数据库 | MySQL 8.0.46（`utf8mb4`），`scheduler_dev` / `scheduler_test_a` / `scheduler_test_b` 三库隔离 |
| 测试与接口验证 | JUnit 5、Spring Boot Test、MockMvc、Postman / Newman |
| 辅助脚本 | PowerShell 7、MySQL CLI |

## 仓库结构

```text
2025057404-李雨轩-day1/
├── README.md                      # 项目概览（本文件）
├── .gitignore                     # 排除构建产物、运行日志与本机私有环境文件
├── 任务验收清单.md                 # Day1 任务验收清单（38 项已完成）
└── course-scheduler/
    ├── README.md                  # 环境变量、数据库重建、测试与接口复现详细说明
    ├── pom.xml
    ├── docs/
    │   ├── er.md                  # Mermaid ER 图与关系/唯一键说明
    │   ├── data-dictionary.md     # 12 张表数据字典
    │   └── api.md                 # 接口清单、错误码、E05 流程示例
    ├── scripts/
    │   ├── db-rebuild.ps1         # 一键重建并核对指定数据库
    │   ├── env.example.ps1        # 环境变量示例（仅 CHANGE_ME 占位）
    │   └── sql/                   # 主线核对、唯一键预检与冻结状态 SQL
    ├── src/main/                  # 业务源码、配置与 12 表迁移脚本
    ├── src/test/                  # 8 个测试类、25 个测试方法与两套夹具
    └── evidence/day01/            # 任务 1/2/3 验收说明、日志、Postman 集合与测试报告
```

## 快速开始

前置条件：JDK 17、Maven 3.9+、MySQL 8、PowerShell 7。所有数据库密码与测试账号密码均通过环境变量注入，请参考 [`course-scheduler/scripts/env.example.ps1`](course-scheduler/scripts/env.example.ps1) 准备本机环境；**不要提交填写了真实值的文件**。

```powershell
cd course-scheduler

# 1) 重建测试库（需先设置 MYSQL_PWD）
pwsh -NoProfile -File .\scripts\db-rebuild.ps1 -Database scheduler_test_a

# 2) 编译并启动（test profile，连接 TEST_DB_URL 指向的测试库）
mvn -q -DskipTests package
mvn spring-boot:run -Dspring-boot.run.profiles=test `
  -Dspring-boot.run.arguments="--spring.config.additional-location=file:./src/test/resources/"

# 3) 运行真实 MySQL 集成测试（仅指向 scheduler_test_a / scheduler_test_b）
mvn test
```

> 注意：测试用例会清空并重导测试库业务表，请勿把 `TEST_DB_URL` 指向开发库或生产库。完整配置、Postman/Newman 复现及三种可重建数据状态说明见 [`course-scheduler/README.md`](course-scheduler/README.md)。

## 验证结果摘要

| 验证项 | 结果 |
| --- | --- |
| 真实 MySQL 集成测试（A/B 两库各 25 个测试方法） | 两库均 **25/25 通过** |
| T26F 主线数据核对 `verify_main.sql` | **26/26 通过** |
| Postman / Newman A 库全量集合 | **18 请求 / 18 断言通过** |
| Postman / Newman B 库 E01 联调 | **1 请求 / 1 断言通过** |
| `scheduler_dev` 只读核对 | 保持空库，连接库名与版本探针通过 |

## 文档与验收入口

- [详细工程说明（环境变量 / 构建 / 测试 / 接口复现）](course-scheduler/README.md)
- [ER 图与关系设计](course-scheduler/docs/er.md)
- [数据字典（12 张表）](course-scheduler/docs/data-dictionary.md)
- [API 文档与错误码](course-scheduler/docs/api.md)
- [任务 1 验收记录](course-scheduler/evidence/day01/任务1.md)
- [任务 2 验收记录](course-scheduler/evidence/day01/任务2.md)
- [任务 3 验收记录](course-scheduler/evidence/day01/任务3.md)
- [Day1 任务验收清单](任务验收清单.md)

## 安全说明

仓库仅包含代码、测试、SQL、脱敏文档与证据。数据库密码与三个测试账号密码均通过环境变量提供；示例配置中只有 `CHANGE_ME` 占位值，归档日志与 Postman 环境不包含真实密码、认证头、Cookie 或 CSRF 令牌值。
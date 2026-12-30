# 数据字典（V1 教务模型 + V2 草稿方案）

> 迁移脚本：`src/main/resources/db/migration/V1__init_schema.sql`  
> 数据库：MySQL 8.0.46，InnoDB，默认字符集 `utf8mb4`。  
> 共 12 张表：`term`、`room`、`slot`、`cohort`、`student`、`student_term`、`course`、`course_prerequisite`、`teacher`、`grade`、`section`、`section_slot`。

## 1. 表清单

| # | 表名 | 中文名 | 粒度（一行表示） | 初始行数（T26F 主线数据） |
| --- | --- | --- | --- | --- |
| 1 | `term` | 学期 | 一个学期 | 2（T26S、T26F） |
| 2 | `room` | 教室 | 一间教室 | 5 |
| 3 | `slot` | 周时段 | 某学期的一个“星期+节次”时段 | 20（仅 T26F） |
| 4 | `cohort` | 行政班 | 某学期的一个行政班 | 8（T26F） |
| 5 | `student` | 学生 | 一名学生 | 200 |
| 6 | `student_term` | 学籍 | 一名学生在一个学期的一条学籍 | 200（T26F） |
| 7 | `course` | 课程 | 培养方案中的一门课程 | 5 |
| 8 | `course_prerequisite` | 课程先修关系 | 一条“课程 ← 直接先修课”关系 | 1（C201→C100） |
| 9 | `teacher` | 教师 | 一名教师 | 12 |
| 10 | `grade` | 成绩 | 一名学生一门课程一个学期的成绩 | 200（T26S C100） |
| 11 | `section` | 教学班 | 一门课程在某一学期的一次具体开课 | 12（T26F） |
| 12 | `section_slot` | 教学班候选时段 | 一个教学班的一个候选时段（含罚分） | 13（T26F） |

## 2. 逐表字段说明

### 2.1 `term` 学期

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 学期主键 |
| `term_code` | VARCHAR(16) | 否 | — | `uk_term_code` | 学期业务编码，如 T26S/T26F |
| `name` | VARCHAR(64) | 否 | — | — | 学期名称 |
| `start_date` | DATE | 否 | — | — | 第一周周一日期 |
| `weeks` | INT | 否 | — | `chk_term_weeks (weeks>0)` | 教学周数 |
| `phase` | VARCHAR(16) | 否 | — | `chk_term_phase`：PREPARING/CLOSED | 阶段：准备中/已结束 |
| `frozen` | TINYINT(1) | 否 | 0 | `chk_term_frozen`：0/1 | 排课输入冻结标志，1=已冻结 |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | — | 创建时间 |
| `updated_at` | DATETIME | 否 | CURRENT_TIMESTAMP ON UPDATE | — | 更新时间 |

业务数据：`T26S`（2026 春季学期，CLOSED，frozen=1）；`T26F`（2026 秋季学期，PREPARING，frozen=0）。

### 2.2 `room` 教室

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 教室主键 |
| `campus` | VARCHAR(32) | 否 | — | `uk_room_campus_no(campus, room_no)` | 校区 |
| `room_no` | VARCHAR(16) | 否 | — | 同上 | 房号 |
| `room_type` | VARCHAR(16) | 否 | — | `chk_room_type`：NORMAL/LAB | 教室类型：普通教室/机房 |
| `capacity` | INT | 否 | — | `chk_room_capacity (capacity>0)` | 座位数，正整数 |

业务数据：东区 E101 NORMAL 60、E102 NORMAL 30、E201 LAB 40；西区 W101 NORMAL 60、W201 LAB 30。当前 `section.room_type` 只记录要求类型，不直接外键引用教室。

### 2.3 `slot` 周时段（按学期划分）

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 时段主键 |
| `term_id` | BIGINT | 否 | — | FK→`term.id`；`uk_slot_term_code(term_id, slot_code)`；`uk_slot_term_day_period(term_id, day_of_week, period_code)` | 所属学期 |
| `slot_code` | VARCHAR(16) | 否 | — | 同上 | 时段编码，如 MON-P1/FRI-P2 |
| `day_of_week` | TINYINT | 否 | — | `chk_slot_day`：1–5 | 星期：1=周一 … 5=周五 |
| `period_code` | VARCHAR(8) | 否 | — | 同上唯一键 | 节次：P1–P4 |
| `start_time` | TIME | 否 | — | `chk_slot_time (start_time<end_time)` | 开始时间 |
| `end_time` | TIME | 否 | — | 同上 | 结束时间 |

业务数据：T26F 有 20 个时段（周一至周五 × P1–P4；P1 08:00–09:40、P2 10:00–11:40、P3 14:00–15:40、P4 16:10–17:50）。

### 2.4 `cohort` 行政班

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 行政班主键 |
| `term_id` | BIGINT | 否 | — | FK→`term.id`；`uk_cohort_term_code(term_id, cohort_code)` | 所属学期 |
| `cohort_code` | VARCHAR(16) | 否 | — | 同上 | 行政班编码，如 G01 |
| `name` | VARCHAR(64) | 否 | — | — | 行政班名称 |

业务数据：T26F 的 G01–G08（2026级软件工程1班…8班），每班 25 人。

### 2.5 `student` 学生

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 学生主键 |
| `student_no` | VARCHAR(16) | 否 | — | `uk_student_no` | 学号，如 S001 |
| `name` | VARCHAR(32) | 否 | — | — | 姓名 |
| `cohort_id` | BIGINT | 否 | — | FK→`cohort.id`；`idx_student_cohort` | 所属行政班（每人只属于一个行政班） |

业务数据：S001–S200，按学号每 25 人分入 G01–G08（S001–S025→G01，…，S176–S200→G08）。S001 属于 G01。

### 2.6 `student_term` 学籍（学生-学期）

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 学籍主键 |
| `student_id` | BIGINT | 否 | — | FK→`student.id`；`uk_student_term(student_id, term_id)` | 学生 |
| `term_id` | BIGINT | 否 | — | FK→`term.id`；同上唯一键 | 学期 |
| `credit_limit` | INT | 否 | — | `chk_student_term_limit (credit_limit>0)` | 本学期学分上限 |

业务数据：T26F 200 条，`credit_limit=22`。

### 2.7 `course` 课程

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 课程主键 |
| `course_code` | VARCHAR(16) | 否 | — | `uk_course_code` | 课程编码，如 C201 |
| `name` | VARCHAR(64) | 否 | — | — | 课程名称 |
| `credits` | INT | 否 | — | `chk_course_credits (credits>0)` | 学分，正整数 |

业务数据：C100 高等数学（上）2 学分；C101 高等数学 2 学分；C201 数据库实验 3 学分；C202 计算机网络 3 学分；C203 软件工程 3 学分。课程是培养方案中的本体，不绑定学期/教师/时间，具体开课由 `section` 表达。

### 2.8 `course_prerequisite` 课程直接先修关系

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `course_id` | BIGINT | 否 | — | PK 之一；FK→`course.id`；`chk_prereq_not_self` | 课程（后续课程） |
| `prerequisite_course_id` | BIGINT | 否 | — | PK 之一；FK→`course.id`；`idx_prereq_pre`；`chk_prereq_not_self` | 直接先修课程 |

复合主键 `(course_id, prerequisite_course_id)` 防止重复边；CHECK `course_id <> prerequisite_course_id` 拒绝自指；两个外键保证两端有效。业务数据：C201→C100（唯一一条），无自指。

### 2.9 `teacher` 教师

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 教师主键 |
| `teacher_no` | VARCHAR(16) | 否 | — | `uk_teacher_no` | 教师工号，如 T09 |
| `name` | VARCHAR(32) | 否 | — | — | 姓名 |

业务数据：T01–T12（王伟、李静、张磊、刘芳、陈杰、杨雪、赵强、黄丽、周涛、吴婷、徐鹏、孙悦）。测试账号 `T09` 对应周涛。

### 2.10 `grade` 成绩

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 成绩主键 |
| `student_id` | BIGINT | 否 | — | FK→`student.id`；`uk_grade_student_course_term(student_id, course_id, term_id)` | 学生 |
| `course_id` | BIGINT | 否 | — | FK→`course.id`；`idx_grade_course`；同上唯一键 | 课程 |
| `term_id` | BIGINT | 否 | — | FK→`term.id`；`idx_grade_term`；同上唯一键 | 修读学期 |
| `score` | DECIMAL(5,2) | 否 | — | `chk_grade_score`：0–100 | 成绩 |
| `published` | TINYINT(1) | 否 | 0 | `chk_grade_published`：0/1 | 是否已发布 |

业务数据：T26S 每名学生一条 C100 成绩，共 200 条，`score=75.00`、`published=1`。按“已发布且 ≥60 分”计入已获学分（200 × 2 学分）。成绩表跨学期保存，唯一键含 `term_id`。

### 2.11 `section` 教学班

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 教学班主键 |
| `term_id` | BIGINT | 否 | — | FK→`term.id`；`uk_section_term_code(term_id, code)` | 开设学期 |
| `code` | VARCHAR(16) | 否 | — | 同上唯一键 | 教学班编码（**学期内唯一**），如 E01/M01 |
| `course_id` | BIGINT | 否 | — | FK→`course.id`；`idx_section_course` | 课程 |
| `teacher_id` | BIGINT | 否 | — | FK→`teacher.id`；`idx_section_teacher` | 授课教师 |
| `category` | VARCHAR(16) | 否 | — | `chk_section_category`：REQUIRED/ELECTIVE | 必修/选修 |
| `cohort_id` | BIGINT | 是 | NULL | FK→`cohort.id`；`idx_section_cohort`；`chk_section_cohort_rule` | 绑定行政班：必修班必填，选修班必须为空 |
| `capacity` | INT | 否 | — | `chk_section_capacity (capacity>0)` | 人数上限；必修班不得小于所绑行政班人数 |
| `taken_count` | INT | 否 | 0 | `chk_section_taken (taken_count>=0)` | 已选人数；新建教学班由服务端置 0 |
| `room_type` | VARCHAR(16) | 否 | — | `chk_section_room_type`：NORMAL/LAB | 要求的教室类型 |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | — | 创建时间 |
| `updated_at` | DATETIME | 否 | CURRENT_TIMESTAMP ON UPDATE | — | 更新时间 |

业务数据（T26F，共 12 个）：

| 编码 | 课程 | 教师 | 类别 | 绑定行政班 | 容量 | 教室类型 | 候选时段（罚分） |
| --- | --- | --- | --- | --- | --- | --- | --- |
| M01 | C101 高等数学 | T01 王伟 | REQUIRED | G01 | 25 | NORMAL | MON-P1（0） |
| M02 | C101 | T02 李静 | REQUIRED | G02 | 25 | NORMAL | MON-P2（0） |
| M03 | C101 | T03 张磊 | REQUIRED | G03 | 25 | NORMAL | MON-P3（0） |
| M04 | C101 | T04 刘芳 | REQUIRED | G04 | 25 | NORMAL | MON-P4（0） |
| M05 | C101 | T05 陈杰 | REQUIRED | G05 | 25 | NORMAL | THU-P1（0） |
| M06 | C101 | T06 杨雪 | REQUIRED | G06 | 25 | NORMAL | THU-P2（0） |
| M07 | C101 | T07 赵强 | REQUIRED | G07 | 25 | NORMAL | THU-P3（0） |
| M08 | C101 | T08 黄丽 | REQUIRED | G08 | 25 | NORMAL | THU-P4（0） |
| E01 | C201 数据库实验 | T09 周涛 | ELECTIVE | NULL | 30 | LAB | TUE-P2（0）、WED-P2（1） |
| E02 | C201 | T10 吴婷 | ELECTIVE | NULL | 30 | LAB | TUE-P3（0） |
| E03 | C202 计算机网络 | T11 徐鹏 | ELECTIVE | NULL | 30 | NORMAL | TUE-P2（0） |
| E04 | C203 软件工程 | T12 孙悦 | ELECTIVE | NULL | 30 | NORMAL | TUE-P1（0） |

### 2.12 `section_slot` 教学班候选时段

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 候选时段主键 |
| `section_id` | BIGINT | 否 | — | FK→`section.id`；`uk_section_slot(section_id, slot_id)` | 教学班 |
| `slot_id` | BIGINT | 否 | — | FK→`slot.id`；`idx_ss_slot`；同上唯一键 | 候选时段 |
| `penalty` | INT | 否 | 0 | `chk_ss_penalty (penalty>=0)` | 该候选的罚分，非负整数 |

业务数据（T26F，共 13 条）：M01–M08 各 1 条、E01 2 条、E02/E03/E04 各 1 条；仅 E01×WED-P2 的 `penalty=1`，其余为 0，总罚分 1。`section_slot` 是 `section` 与 `slot` 的多对多关联；同一时段可被多个教学班列为候选（如 E01 与 E03 均候选 TUE-P2），冲突在排课阶段解决。

## 3. 关键规则核对（含两条题目指定规则）

| 规则 | 落点 | 验证方式与实测 |
| --- | --- | --- |
| **同一学期不能有两个编码相同的教学班** | 数据库 `section.uk_section_term_code(term_id, code)`；服务层锁内查重 + 唯一键兜底 | `scripts/sql/duplicate_precheck.sql`（`mysql --force`）：重复插入 T26F `E01` 报 `ERROR 1062 (23000): Duplicate entry '2-E01' for key 'section.uk_section_term_code'`；接口重复创建 E05 返回 409 `DUPLICATE_SECTION_CODE`。唯一键含 `term_id`，所以不同学期可各自使用 E01。 |
| **必修班容量容得下所绑行政班人数** | 服务层跨表校验：创建时与冻结时查询 `student` 按 `cohort_id` 计数，与 `section.capacity` 比较 | 容量 25 对 G01 的 25 人通过；容量 24 被拒：自动化 `SectionValidationTest` 与 Postman 3.4 均返回 400 `CAPACITY_BELOW_COHORT_SIZE`、`field=capacity`；数据库不新增记录。冻结时同样逐班复查并在不满足时返回 `FREEZE_CHECK_FAILED` 的 `CAPACITY_BELOW_COHORT_SIZE` 问题项。 |
| 行政班绑定规则 | `chk_section_cohort_rule` + 服务层 | 必修缺 `cohortId` → 400 `REQUIRED_COHORT_MISSING`；选修传 `cohortId` → 400 `ELECTIVE_COHORT_FORBIDDEN`（`field=cohortId`）；绑定不存在或非本学期行政班 → `COHORT_NOT_FOUND`。 |
| 候选时段约束 | `uk_section_slot`、`chk_ss_penalty` + 请求校验/服务层 | 重复候选 → 400 `DUPLICATE_CANDIDATE`；空候选 → 400 `INVALID_FIELD`；`penalty=-1` → 400 `INVALID_FIELD`（`field=candidates[0].penalty`），数据库直插报 `Check constraint 'chk_ss_penalty' is violated`；跨学期/未知时段 → 400 `INVALID_CANDIDATE_SLOT`。 |
| 先修不自指/不重复 | `PK(course_id, prerequisite_course_id)` + `chk_prereq_not_self` | `duplicate_precheck.sql` 自指插入报 `Check constraint 'chk_prereq_not_self' is violated.`，回滚后关系数仍为 1。 |
| 数据规模 | 夹具 + `verify_main.sql` 26 项 | 见 `docs/er.md` 第 6 节与 `evidence/day01/logs/d1-02-query-main-{a,b}.txt`。 |

## 4. 数据生成与版本管理

- 结构迁移：`src/main/resources/db/migration/V1__init_schema.sql`（仅建表，不写业务数据）。
- 主线夹具（测试专用）：`src/test/resources/fixtures/01_master.sql`（学期、教室、课程、先修、教师、时段）→ `02_main_t26f.sql`（行政班、学生、学籍、成绩、教学班、候选）。脚本使用递归 CTE、显式逐条 `INSERT` 与 `INSERT ... SELECT`，可在空库重复执行。
- 重建入口：`scripts/db-rebuild.ps1 -Database <库名>`（drop/create → 核对库名版本 → V1 迁移 → 两份夹具 → 行数概览 → `verify_main.sql`）。
- 辅助 SQL（`scripts/sql/`）：`verify_main.sql`（26 项只读核对）、`query_main_t26f.sql`（C201 三行与 S001→M01）、`duplicate_precheck.sql`（唯一键/CHECK 预检，需 `mysql --force`）、`remove_e01_candidates.sql` / `restore_e01_candidates.sql`（缺失候选副本）、`freeze_t26f.sql`（冻结后副本）。
## 5. V2 草稿方案模型（Day3 `V2__solve_plan.sql`）

在 V1 12 张表基础上新增 2 张表，共 14 张表；两张表仅在求解接口确认 `OPTIMAL` 且写前复核通过后，由 `DraftWriter.writeDraft` 在单个写事务中写入，状态只写 `DRAFT`（`OPTIMAL` 是求解结论，不是方案状态）。

### 5.1 `plan` 排课草稿方案（主表）

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 方案主键（每次成功求解独立自增） |
| `term_id` | BIGINT | 否 | — | FK→`term.id`；`idx_plan_term` | 所属学期 |
| `status` | VARCHAR(16) | 否 | — | `chk_plan_status`：`status IN ('DRAFT')` | 方案状态：草稿 |
| `total_penalty` | INT | 否 | — | `chk_plan_total_penalty (total_penalty>=0)` | 整张课表总罚分（按冻结候选重算） |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | — | 创建时间 |

### 5.2 `plan_item` 方案明细（教学班-时段-教室）

| 字段 | 类型 | 可空 | 默认 | 键/约束 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `id` | BIGINT AI | 否 | — | PK | 明细主键（不同方案的明细主键独立） |
| `plan_id` | BIGINT | 否 | — | FK→`plan.id`；`idx_plan_item_plan` | 所属方案 |
| `section_id` | BIGINT | 否 | — | FK→`section.id`；`idx_plan_item_section` | 教学班 |
| `slot_id` | BIGINT | 否 | — | FK→`slot.id`；`idx_plan_item_slot` | 时段 |
| `room_id` | BIGINT | 否 | — | FK→`room.id`；`idx_plan_item_room` | 教室 |

- 同一学期允许保留多份草稿（`plan.id` 不同），两个不同方案可包含同一教学班；本版不建“方案内教学班唯一”约束，留待第 4 天发布流程处理。
- 写入特征：主表 1 条 `INSERT INTO plan (term_id, status, total_penalty)`；明细用 MyBatis `insertBatch` 一次性批量 `INSERT INTO plan_item (plan_id, section_id, slot_id, room_id) VALUES (...), (...), (...), (...)`；主表与明细同事务提交/回滚，异常时两表均不残留。
- 行数基准：`SELECT (SELECT COUNT(*) FROM plan) AS plans, (SELECT COUNT(*) FROM plan_item) AS items`；每次请求的新增数须按前后差值计算（Day3 记录见 `evidence/day03/logs/day03-live-db-counts.txt`）。
- Day3 测试造数：`src/test/resources/day03/01_four_sections.sql`（冻结前四班，非 V1 主线夹具）、`02_freeze.sql`（冻结脚本）；变体 SQL 位于 `src/test/resources/day03/variants/`。
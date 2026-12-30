# 教务模型 ER 图与建模说明

> 对应脚本：`src/main/resources/db/migration/V1__init_schema.sql`（12 张表）  
> 主线数据：`src/test/resources/fixtures/01_master.sql`、`02_main_t26f.sql`  
> 适用学期：`T26F`（2026 秋季学期，准备中、未冻结）；历史学期：`T26S`（已结束、已冻结）

## 1. ER 图

```mermaid
erDiagram
    TERM ||--o{ SLOT : "1:N 定义周时段"
    TERM ||--o{ COHORT : "1:N 包含行政班"
    TERM ||--o{ SECTION : "1:N 开设教学班"
    TERM ||--o{ STUDENT_TERM : "1:N 注册学籍"
    TERM ||--o{ GRADE : "1:N 记录成绩"
    COURSE ||--o{ SECTION : "1:N 课程开出教学班"
    COURSE ||--o{ COURSE_PREREQUISITE : "1:N 课程的先修要求"
    COURSE ||--o{ COURSE_PREREQUISITE : "1:N 被作为先修课"
    TEACHER ||--o{ SECTION : "1:N 教师授课"
    COHORT ||--o{ STUDENT : "1:N 行政班管理"
    COHORT |o--o{ SECTION : "0..1:N 必修教学班绑定"
    STUDENT ||--o{ STUDENT_TERM : "1:N 每学期一条学籍"
    STUDENT ||--o{ GRADE : "1:N 获得成绩"
    SECTION ||--o{ SECTION_SLOT : "1:N 设置候选时段"
    SLOT ||--o{ SECTION_SLOT : "1:N 被教学班引用"

    TERM {
        bigint id PK
        varchar term_code UK "T26S/T26F"
        varchar name
        date start_date
        int weeks
        varchar phase "PREPARING/CLOSED"
        tinyint frozen "0/1 输入冻结"
    }
    ROOM {
        bigint id PK
        varchar campus
        varchar room_no "uk(campus,room_no)"
        varchar room_type "NORMAL/LAB"
        int capacity
    }
    SLOT {
        bigint id PK
        bigint term_id FK
        varchar slot_code "uk(term_id,slot_code)"
        tinyint day_of_week "1..5"
        varchar period_code "P1..P4"
        time start_time
        time end_time
    }
    COHORT {
        bigint id PK
        bigint term_id FK
        varchar cohort_code "uk(term_id,cohort_code)"
        varchar name
    }
    STUDENT {
        bigint id PK
        varchar student_no UK
        varchar name
        bigint cohort_id FK
    }
    STUDENT_TERM {
        bigint id PK
        bigint student_id FK
        bigint term_id FK
        int credit_limit "uk(student_id,term_id)"
    }
    COURSE {
        bigint id PK
        varchar course_code UK
        varchar name
        int credits
    }
    COURSE_PREREQUISITE {
        bigint course_id PK_FK
        bigint prerequisite_course_id PK_FK "chk 不等于 course_id"
    }
    TEACHER {
        bigint id PK
        varchar teacher_no UK
        varchar name
    }
    GRADE {
        bigint id PK
        bigint student_id FK
        bigint course_id FK
        bigint term_id FK
        decimal score "0..100"
        tinyint published "0/1"
    }
    SECTION {
        bigint id PK
        bigint term_id FK
        varchar code "uk(term_id,code)"
        bigint course_id FK
        bigint teacher_id FK
        varchar category "REQUIRED/ELECTIVE"
        bigint cohort_id FK "必修必填/选修为空"
        int capacity
        int taken_count
        varchar room_type "NORMAL/LAB"
    }
    SECTION_SLOT {
        bigint id PK
        bigint section_id FK
        bigint slot_id FK
        int penalty ">=0"
    }
```

> 图例：`||--o{` 表示一对多；`|o--o{` 表示 0 或 1 对多。  
> `ROOM` 是独立资源表：当前阶段 `section.room_type` 只保存“要求的教室类型（NORMAL/LAB）”，尚未与具体教室建立外键；排课算法再按 `room.room_type`、`room.capacity` 匹配可用教室。`TAKEN_COUNT` 当前仅由主线数据和服务端初始化为 0，选课阶段再更新。

## 2. 课程、教学班、行政班如何关联

| 概念 | 表 | 主键/业务键 | 说明 |
| --- | --- | --- | --- |
| 课程 | `course` | `id`；`uk_course_code(course_code)` | 培养方案里的课程本体，只描述课程编码、名称、学分，**不绑定学期、教师、时间**。例如 `C201 数据库实验`，3 学分。 |
| 教学班 | `section` | `id`；`uk_section_term_code(term_id, code)` | 一门课程在**某一学期**的一次具体开课：哪门课、哪位教师、是否必修、绑定哪个行政班、容量、教室类型、候选时段。例如 T26F 的 `E01` 与 `E02` 都是 `C201` 的教学班。 |
| 行政班 | `cohort` | `id`；`uk_cohort_term_code(term_id, cohort_code)` | 某一学期的学生管理班级（G01–G08），一个行政班有多名学生；学生通过 `student.cohort_id` 归属唯一行政班。 |
| 候选时段 | `section_slot` | `id`；`uk_section_slot(section_id, slot_id)` | 教学班与周时段的多对多关联表，额外带 `penalty`（非负罚分）。**一条记录是一个候选**，不是一次实际排课结果。 |

关联路径：

1. `course 1 ── N section`：一门课程可在同一学期开多个教学班（C201 → E01、E02），也可跨学期开课。
2. `section N ── 1 term`、`section N ── 1 teacher`、`section 1 ── N section_slot ── 1 slot`。
3. `section N ── 0..1 cohort`：  
   - `REQUIRED`（必修班）：`cohort_id` 必填，一个必修教学班面向一个行政班；同一行政班可被多个必修教学班（不同课程）绑定。  
   - `ELECTIVE`（选修班）：`cohort_id` 必须为空，面向多个行政班学生开放选课。  
   - 该规则同时由数据库 `chk_section_cohort_rule` 与服务层校验保证。
4. `student N ── 1 cohort`：S001–S200 每 25 人一组，S001–S025→G01、S026–S050→G02、…、S176–S200→G08；`student_term` 记录每生每学期一条学籍（`credit_limit=22`）；`grade` 跨学期保存历史成绩（T26S 的 C100 成绩，200 条，均为 75 分且已发布）。

### 主线对象实例：C201、E01、E02、S001、G01、M01、T09

| 对象 | 类型 | 具体值 |
| --- | --- | --- |
| C201 | 课程 `course` | 数据库实验，3 学分；直接先修课为 C100 高等数学（上） |
| E01 | 教学班 `section` | T26F、C201、教师 T09 周涛、ELECTIVE、`cohort_id=NULL`、容量 30、LAB；两个候选：TUE-P2（罚分 0）、WED-P2（罚分 1） |
| E02 | 教学班 `section` | T26F、C201、教师 T10 吴婷、ELECTIVE、`cohort_id=NULL`、容量 30、LAB；一个候选：TUE-P3（罚分 0） |
| S001 | 学生 `student` | 学生 001，所属行政班 G01；T26F 有学籍（学分上限 22）；T26S 有 C100 已发布成绩 75 分（2 学分） |
| G01 | 行政班 `cohort` | 2026级软件工程1班，含 S001–S025 共 25 人 |
| M01 | 教学班 `section` | T26F、C101 高等数学、教师 T01 王伟、REQUIRED、绑定 G01、容量 25、MON-P1（罚分 0） |
| T09 | 教师 `teacher` | 周涛，E01 的授课教师 |

完整查询见 `scripts/sql/query_main_t26f.sql`，实测输出（A/B 两库一致，归档于 `evidence/day01/logs/d1-02-query-main-a.txt`、`d1-02-query-main-b.txt`）：

```text
+-------------+-------------+--------------+------------+----------------+------------+----------+---------+
| course_code | course_name | section_code | teacher_no | candidate_slot | start_time | end_time | penalty |
+-------------+-------------+--------------+------------+----------------+------------+----------+---------+
| C201        | 数据库实验  | E01          | T09        | 周二 P2        | 10:00      | 11:40    |       0 |
| C201        | 数据库实验  | E01          | T09        | 周三 P2        | 10:00      | 11:40    |       1 |
| C201        | 数据库实验  | E02          | T10        | 周二 P3        | 14:00      | 15:40    |       0 |
+-------------+-------------+--------------+------------+----------------+------------+----------+---------+
```

```text
+------------+-------------+------------------+-------------+--------------+---------+
| student_no | cohort_code | required_section | course_code | course_name  | credits |
+------------+-------------+------------------+-------------+--------------+---------+
| S001       | G01         | M01              | C101        | 高等数学     |       2 |
+------------+-------------+------------------+-------------+--------------+---------+
```

## 3. 为什么“三行候选”只需要安排两次课

`query_main_t26f.sql` 把 `section` 与 `section_slot` 连接后，C201 返回 **3 行**：

- 第 1 行：`E01 × TUE-P2`（罚分 0）
- 第 2 行：`E01 × WED-P2`（罚分 1）
- 第 3 行：`E02 × TUE-P3`（罚分 0）

行数由 `section_slot`（候选关联）决定，不是由教学班数量决定。C201 只有 **2 个教学班 E01、E02**，所以只需安排 **2 次课**：E02 只有 1 个候选，只能排在周二 P3；E01 有 2 个候选（周二 P2 或周三 P2），排课时在两者中**选择其一**（罚分用于优化目标，例如优先选罚分更低且不冲突的 TUE-P2）。因此 `COUNT(DISTINCT section_id) = 2`、`COUNT(*) = 3`；`verify_main.sql` 中两项核对“C201 教学班数=2”“C201 候选时段行数=3”均为 `passed=1`。

## 4. 唯一键设计说明

| 唯一键 | 所属表 | 为什么这样选 |
| --- | --- | --- |
| `uk_term_code(term_code)` | `term` | 学期编码全局唯一。 |
| `uk_room_campus_no(campus, room_no)` | `room` | 同一校区内房号不重复；不同校区可以有相同房号。 |
| `uk_slot_term_code(term_id, slot_code)`、`uk_slot_term_day_period(term_id, day_of_week, period_code)` | `slot` | 时段按学期隔离：同一学期内编码唯一、星期+节次唯一；不同学期可各自定义时段。 |
| `uk_cohort_term_code(term_id, cohort_code)` | `cohort` | 行政班编码按学期唯一。 |
| `uk_student_no(student_no)` | `student` | 学号全局唯一；一名学生只属于一个行政班（`cohort_id NOT NULL`）。 |
| `uk_student_term(student_id, term_id)` | `student_term` | 一名学生在一个学期只有一条学籍/学分上限记录。 |
| `uk_course_code(course_code)` | `course` | 课程编码全局唯一。 |
| `PK(course_id, prerequisite_course_id)` + `chk_prereq_not_self` | `course_prerequisite` | 同一先修关系不能重复；CHECK 拒绝 `course_id = prerequisite_course_id` 的自指关系；两个外键保证两端都是有效课程。 |
| `uk_teacher_no(teacher_no)` | `teacher` | 教师工号唯一。 |
| `uk_grade_student_course_term(student_id, course_id, term_id)` | `grade` | 同一学生同一学期同一课程只有一条成绩；不同学期同一课程可重复修读。 |
| **`uk_section_term_code(term_id, code)`** | **`section`** | **教学班编码的唯一约束包含学期**：同一学期内 `E01` 不能出现两次，但不同学期可以各自拥有 `E01`。查询、冻结、服务层查重也必须带 `term_id`（详情接口查 T26S 的 E05 返回 404 即体现学期隔离）。 |
| `uk_section_slot(section_id, slot_id)` | `section_slot` | 同一教学班不能把同一时段重复登记为候选；不同教学班可以共享同一时段作为候选（如 E01、E03 都候选 TUE-P2，再由排课阶段解决冲突）。 |

## 5. 数据库约束与服务层跨表规则分工

| 规则 | 数据库层 | 服务层（何时校验） |
| --- | --- | --- |
| 必修班必须有行政班、选修班必须无行政班 | `chk_section_cohort_rule` | 创建时（`REQUIRED_COHORT_MISSING` / `COHORT_NOT_FOUND` / `ELECTIVE_COHORT_FORBIDDEN`） |
| 教学班编码学期内唯一 | `uk_section_term_code` | 创建事务内 `SELECT ... FOR UPDATE` 锁学期后查重，并兜底捕获 `DuplicateKeyException` → 409 `DUPLICATE_SECTION_CODE` |
| 必修班容量 ≥ 所绑行政班人数 | 无法用单表 CHECK 表达 | 创建时查本学期行政班人数（`CAPACITY_BELOW_COHORT_SIZE`）；冻结时逐班复核（`CAPACITY_BELOW_COHORT_SIZE`） |
| 候选时段必须属于当前学期 | 外键只保证 `slot` 存在 | 创建时逐条校验（`INVALID_CANDIDATE_SLOT`）；冻结时核对（`SLOT_TERM_MISMATCH`） |
| 候选非空、不重复、罚分非负 | `penalty >= 0`、`uk_section_slot` | 请求校验（`@NotEmpty`、`DUPLICATE_CANDIDATE`、`@Min(0)`）与冻结校验（`MISSING_CANDIDATE`） |
| 学分上限：已发布及格学分 + 本学期必修学分 ≤ `credit_limit` | 无法用单表 CHECK 表达 | 冻结时按学生汇总成绩与必修班学分校验（`CREDIT_LIMIT_EXCEEDED`） |
| 冻结后禁止新增教学班 | `term.frozen` 字段 | 创建事务锁学期后检查 `frozen` / `phase` → 409 `TERM_FROZEN` / `TERM_NOT_EDITABLE`；并发下同一行锁串行化 |
| 创建教学班与候选同成同败 | — | `@Transactional` 保证 `section` 与 `section_slot` 同一事务，第二条候选失败时整体回滚 |
| 教室类型/容量匹配 | `room` 自身 `capacity > 0`、`room_type` 枚举 | 当前阶段仅校验教学班 `room_type` 枚举，排课阶段再匹配具体教室 |

## 6. 主线数据规模与核对结果（T26F）

| 数据项 | 预期 | A 库实测 | B 库实测 |
| --- | --- | --- | --- |
| 学期 | T26S（CLOSED，frozen=1）、T26F（PREPARING，frozen=0） | 一致 | 一致 |
| 教室 `room` | 5 间 | 5 | 5 |
| 课程 `course` | 5 门（C100、C101、C201、C202、C203） | 5 | 5 |
| 先修关系 | 1 条（C201→C100，无自指） | 1 | 1 |
| 教师 `teacher` | 12 名（T01–T12） | 12 | 12 |
| 周时段 `slot`（T26F） | 20 个（周一至周五 × P1–P4） | 20 | 20 |
| 行政班 `cohort`（T26F） | 8 个（G01–G08），每班 25 人 | 8 / 25 | 8 / 25 |
| 学生 `student` | 200 名（S001–S200） | 200 | 200 |
| 学籍 `student_term`（T26F） | 200 条，`credit_limit=22` | 200 | 200 |
| 成绩 `grade`（T26S） | 200 条 C100，全部已发布、75 分、及格（2 学分） | 200 | 200 |
| 教学班 `section`（T26F） | 12 个：必修 M01–M08（C101，容量 25，绑 G01–G08）+ 选修 E01–E04（容量 30） | 12 | 12 |
| 候选 `section_slot` | 13 条：E01 两条（TUE-P2 罚 0、WED-P2 罚 1），其余 11 班各 1 条 | 13 | 13 |
| 核对 SQL `verify_main.sql` | 26 项全部 `passed=1` | 26/26 | 26/26 |
## 7. Day3 草稿方案关系（V2）

Day3 在教务模型之上新增“求解草稿”关系，不改变 V1 的表结构：

```mermaid
erDiagram
    term ||--o{ plan : "拥有草稿"
    plan ||--|{ plan_item : "包含明细"
    section ||--o{ plan_item : "被安排"
    slot ||--o{ plan_item : "使用时段"
    room ||--o{ plan_item : "使用教室"
```

- 一个 `term` 可有多份 `plan`（每次成功求解生成独立 `plan_id`，状态 `DRAFT`，`total_penalty` 为整张课表罚分）；
- 一个 `plan` 含若干 `plan_item`，每条明细引用一个 `section`、一个 `slot`、一个 `room`；同一方案的明细必须覆盖本学期全部教学班且每班恰好一次（由 `SolveService` 写前复核，而非数据库唯一键）；
- 求解输入 `SolveInputLoader` 只读 `term/section/teacher/cohort/section_slot/slot/room`（V1 表），搜索纯内存；`DraftWriter` 在 `SELECT ... FOR UPDATE` 锁定 `term` 并复核 `PREPARING && frozen=1` 后写 `plan`/`plan_item`；
- V2 迁移文件：`src/main/resources/db/migration/V2__solve_plan.sql`；`db-rebuild.ps1` 与 `day03-rebuild.ps1` 均按版本号顺序执行 `V*.sql`。
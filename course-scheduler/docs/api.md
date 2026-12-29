# 接口说明（Day1 + Day2）

> 服务地址默认 `http://127.0.0.1:8080`（Day2 接口证据在 18081 运行）；所有接口返回 `application/json`（UTF-8）。  
> 对应代码：`config/SecurityConfig.java`、`config/CsrfController.java`、`section/SectionController.java`、`schedule/ScheduleCheckController.java`、`term/TermController.java`、`common/GlobalExceptionHandler.java`。

## 1. 认证、角色与 CSRF

| 项 | 说明 |
| --- | --- |
| 认证方式 | HTTP Basic。账号由环境变量注入内存：`admin`（角色 `ADMIN`，教务员）、`T09`（角色 `TEACHER`，教师）、`S001`（角色 `STUDENT`，学生）。**密码只来自 `ADMIN_PASSWORD` / `TEACHER_PASSWORD` / `STUDENT_PASSWORD`，配置与代码中不含明文。** |
| 身份来源 | 服务端只信任 Spring Security 认证上下文；请求体里的 `role` 等字段不参与鉴权（例如学生提交 `"role":"ADMIN"` 仍返回 403）。 |
| 会话 | HTTP Basic 认证后建立会话用于保存 CSRF 令牌（Cookie `JSESSIONID`）。同一个客户端会话内先获取令牌、再在写请求携带令牌。 |
| CSRF | 写接口（`POST`）必须带请求头 `X-CSRF-TOKEN`，值为 `GET /api/csrf` 返回的 `token`（非 XOR 掩码，可直接作为请求头值）。 |
| 匿名访问 | 未认证访问任意接口（含 `GET /api/csrf`）→ 401 `UNAUTHORIZED`。 |
| 权限不足 | 已认证但角色不符（如教师/学生访问教学班或冻结接口）→ 403 `FORBIDDEN`，`message="权限不足：该接口仅允许教务员（ADMIN）访问"`。 |
| 请求编号 | 每个请求由最高优先级 `RequestIdFilter` 生成 `req-<8位十六进制>-<4位序号>`，同时写入响应头 `X-Request-Id`、错误体 `requestId`、日志 MDC `[req-...]`。 |

调用顺序（写操作）：

```http
GET /api/csrf HTTP/1.1
Authorization: Basic <base64(admin:ADMIN_PASSWORD)>
```

```json
{"token":"<36 位 CSRF 令牌>","headerName":"X-CSRF-TOKEN"}
```

```http
POST /api/terms/T26F/sections HTTP/1.1
Authorization: Basic <base64(admin:ADMIN_PASSWORD)>
Cookie: JSESSIONID=<同一会话>
X-CSRF-TOKEN: <上一步的 token>
Content-Type: application/json
```

## 2. 接口总览

| 方法 | 路径 | 权限 | 功能 |
| --- | --- | --- | --- |
| GET | `/api/csrf` | 已认证（任意角色） | 获取 CSRF 令牌与请求头名称 |
| POST | `/api/terms/{termId}/sections` | `ADMIN` + CSRF | 在教学班所属学期创建教学班及候选时段（事务） |
| GET | `/api/terms/{termId}/sections` | `ADMIN` | 教学班联表分页与多条件筛选（keyword / teacherId / cohortId / weekday / page / pageSize），返回当前页完整候选 |
| GET | `/api/terms/{termId}/sections/{sectionId}` | `ADMIN` | 查询指定学期下教学班详情及候选时段 |
| POST | `/api/terms/{termId}/schedule/check` | `ADMIN` + CSRF | 教务试排：批量加载上下文并校验时间/资源/通勤冲突，返回 `valid` 与冲突明细，不写库 |
| POST | `/api/terms/{termId}/freeze` | `ADMIN` + CSRF | 冻结学期输入；先做冻结前校验，有问题返回问题清单 |

> 说明：任务 1 阶段合法创建请求的 501 占位已在任务 3 实现后移除；现在合法请求返回 201（或对应业务错误），权限与字段校验行为保留。

## 3. 接口详情

### 3.1 GET `/api/csrf`

- 认证：任意已认证角色（admin / T09 / S001）。
- 匿名：401。

响应 200：

```json
{
  "token": "<CSRF_TOKEN>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 3.2 POST `/api/terms/{termId}/sections`

- 权限：`ADMIN`；需要 `X-CSRF-TOKEN`。
- `Content-Type: application/json`。
- 请求体（均为业务编码，服务端解析为对应主键并在本学期范围内校验）：

| 字段 | 类型 | 必填 | 约束/说明 |
| --- | --- | --- | --- |
| `code` | string | 是 | 教学班编码，非空，学期内唯一，如 `E05`、`M09` |
| `courseId` | string | 是 | 课程编码，如 `C202`，必须存在 |
| `teacherId` | string | 是 | 教师工号，如 `T11`，必须存在 |
| `category` | string | 是 | `REQUIRED` 或 `ELECTIVE` |
| `cohortId` | string/null | 条件 | `REQUIRED` 必填且必须为本学期行政班；`ELECTIVE` 必须为 `null` 或不传 |
| `capacity` | int | 是 | 正整数（`@Positive`）；`REQUIRED` 时不得小于所绑行政班人数 |
| `roomType` | string | 是 | `NORMAL` 或 `LAB` |
| `candidates` | array | 是 | 非空；每项 `{slotId, penalty}` |
| `candidates[].slotId` | string | 是 | 时段编码，如 `FRI-P1`，必须存在且属于当前学期 |
| `candidates[].penalty` | int | 否（默认 0） | 非负整数（`@Min(0)`） |

请求示例（创建 E05，与 Postman 集合 3.1 一致）：

```json
{
  "code": "E05",
  "courseId": "C202",
  "teacherId": "T11",
  "category": "ELECTIVE",
  "cohortId": null,
  "capacity": 30,
  "roomType": "NORMAL",
  "candidates": [
    {"slotId": "FRI-P1", "penalty": 0},
    {"slotId": "FRI-P2", "penalty": 2}
  ]
}
```

成功响应 `201 Created`，响应头 `Location: /api/terms/T26F/sections/{id}`，响应体为与详情接口一致的 `SectionDetailVO`：

```json
{
  "id": 21,
  "termCode": "T26F",
  "code": "E05",
  "courseCode": "C202",
  "courseName": "计算机网络",
  "credits": 3,
  "teacherNo": "T11",
  "teacherName": "徐鹏",
  "category": "ELECTIVE",
  "cohortCode": null,
  "capacity": 30,
  "takenCount": 0,
  "roomType": "NORMAL",
  "candidates": [
    {"slotId": 17, "slotCode": "FRI-P1", "dayOfWeek": 5, "periodCode": "P1", "startTime": "08:00", "endTime": "09:40", "penalty": 0},
    {"slotId": 18, "slotCode": "FRI-P2", "dayOfWeek": 5, "periodCode": "P2", "startTime": "10:00", "endTime": "11:40", "penalty": 2}
  ]
}
```

> `id` 为数据库自增主键，测试库 A 中 E01 为 16、Postman 新建 E05 为 21；自动化测试每例重置数据后新建 E05/M09 常为 20。调用方应按 `code` 或响应 `id`/`Location` 使用，不同库的 E05 主键可能不同。

关键处理流程（`SectionService.createSection`，单事务）：

1. `SELECT ... FOR UPDATE` 锁定 `termId` 对应 `term` 行（同一学期并发创建串行化，冻结与创建互斥）。
2. 校验学期存在（404 `TERM_NOT_FOUND`）、未冻结（409 `TERM_FROZEN`）、`phase=PREPARING`（409 `TERM_NOT_EDITABLE`）。
3. 校验基础字段、课程/教师存在、必修/选修与 `cohortId` 规则、行政班属于本学期、必修容量 ≥ 行政班人数、候选非空/不重复/属于本学期。
4. 校验编码在学期内唯一（锁内查重）；插入 `section`；逐条插入 `section_slot`；唯一键冲突（并发兜底等）→ 409 `DUPLICATE_SECTION_CODE`。
5. 任一步失败抛业务异常，整个事务回滚（`section` 与已插入的 `section_slot` 均不残留）。

### 3.3 GET `/api/terms/{termId}/sections/{sectionId}`

- 权限：`ADMIN`（不需要 CSRF）。
- 成功响应 `200 OK`：`SectionDetailVO`（字段同 3.2 示例）；`candidates` 按 `dayOfWeek, startTime` 排序。
- 路径限定：先按 `termId` 定位学期，再限定 `section.id = sectionId AND section.term_id = termId`；跨学期（如用 T26S 查 T26F 的 E05）或不存在 → 404 `SECTION_NOT_FOUND`。
- 冻结后仍可读取（只读查询不受 `frozen` 影响）。

示例（E01，测试库 A/B 基线）：

```json
{
  "id": 16,
  "termCode": "T26F",
  "code": "E01",
  "courseCode": "C201",
  "courseName": "数据库实验",
  "credits": 3,
  "teacherNo": "T09",
  "teacherName": "周涛",
  "category": "ELECTIVE",
  "cohortCode": null,
  "capacity": 30,
  "takenCount": 0,
  "roomType": "LAB",
  "candidates": [
    {"slotId": 6, "slotCode": "TUE-P2", "dayOfWeek": 2, "periodCode": "P2", "startTime": "10:00", "endTime": "11:40", "penalty": 0},
    {"slotId": 10, "slotCode": "WED-P2", "dayOfWeek": 3, "periodCode": "P2", "startTime": "10:00", "endTime": "11:40", "penalty": 1}
  ]
}
```

### 3.4 POST `/api/terms/{termId}/freeze`

- 权限：`ADMIN`；需要 `X-CSRF-TOKEN`；无请求体。
- 处理流程（`TermService.freeze`，单事务）：锁定 `term` 行 → 校验学期存在、阶段与冻结状态 → 汇总核查问题清单 → 无问题则置 `frozen=1`（`phase` 保持 `PREPARING`），返回汇总。

冻结前校验问题项（`issues[{type, target, message}]`）：

| 问题 `type` | 检查内容 |
| --- | --- |
| `MISSING_CANDIDATE` | 教学班没有任何候选时段 |
| `SLOT_TERM_MISMATCH` | 候选时段不属于当前学期 |
| `MISSING_COHORT` | 必修班未绑定行政班，或绑定的行政班不属于本学期 |
| `CAPACITY_BELOW_COHORT_SIZE` | 必修班容量小于所绑行政班人数 |
| `ELECTIVE_COHORT_FORBIDDEN` | 选修班绑定了行政班 |
| `CREDIT_LIMIT_EXCEEDED` | 学生已获学分（历史学期已发布且 ≥60 分）+ 本学期必修班学分之和 > `student_term.credit_limit` |

成功响应 `200 OK`：

```json
{"termCode":"T26F","phase":"PREPARING","frozen":true,"sectionCount":12,"studentCount":200}
```

校验失败响应 `409 Conflict`（不修改任何数据，`frozen` 仍为 0）：

```json
{
  "code": "FREEZE_CHECK_FAILED",
  "message": "冻结校验未通过，发现 1 项问题",
  "requestId": "req-8036d6c5-0009",
  "issues": [
    {"type": "MISSING_CANDIDATE", "target": "E01", "message": "教学班 E01 缺少候选时段"}
  ]
}
```

重复冻结：409 `TERM_FROZEN`（`message="学期 T26F 已冻结，无需重复冻结"`）。冻结后创建教学班（含新编码 E06）→ 409 `TERM_FROZEN`；冻结后查询详情仍 200。

### 3.5 POST `/api/terms/{termId}/schedule/check`（Day2 任务 2）

- 权限：`ADMIN` + `X-CSRF-TOKEN`；教师/学生 403，admin 缺 CSRF 403，匿名 401。
- 请求体：

```json
{
  "items": [
    {"sectionId": "E04", "slotId": "TUE-P1", "roomId": "W101"},
    {"sectionId": "E01", "slotId": "TUE-P2", "roomId": "E201"}
  ]
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `items` | array | 是 | 非空（`@NotEmpty`，消息“试排条目不能为空”）；保留原顺序与重复项 |
| `items[].sectionId` | string | 是 | 教学班编码，如 `E01`；不可为空 |
| `items[].slotId` | string | 是 | 时段编码，如 `TUE-P2`；不可为空 |
| `items[].roomId` | string | 是 | 教室编号，如 `E201`；缺失返回 400 `field=items[1].roomId` |

- 响应（业务结果**始终 HTTP 200**，能否排课看 `valid`；`conflicts` 为空才 `valid=true`）：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "TRAVEL_GAP",
      "sections": ["E01", "E04"],
      "resource": "T09",
      "actualMinutes": 20,
      "requiredMinutes": 30
    }
  ]
}
```

- 冲突码：`INVALID_ASSIGNMENT`（缺失/跨学期引用、非候选时段、重复教学班）、`ROOM_TYPE`、`ROOM_CAPACITY`、`TEACHER_OVERLAP`、`ROOM_OVERLAP`、`COHORT_OVERLAP`、`TRAVEL_GAP`。
- 规则：`sections` 始终按教学班编码升序；冲突按“首个班编码、第二个班编码、code、resource”去重稳定排序，倒序提交响应完全一致；时间左闭右开，端点相接不重叠；跨校区通勤间隔 `< 30` 分钟报 `TRAVEL_GAP`（`requiredMinutes=30` 固定输出，`actualMinutes` 为实际间隔）；同校区、不同日期不检查通勤；空行政班不参与行政班分组；`ROOM_CAPACITY` 按 `section.capacity` 上限比较而非 `takenCount`。
- 只读：`@Transactional(readOnly = true)`，加载固定批量查询（term、section IN、teacher、可选 cohort、section_slot IN、slot、room），校验器执行阶段 0 条 SQL，不写库。
- 参数校验：`items` 为空/缺失、某条字段缺失 → 400 `INVALID_FIELD`，`field` 精确到 `items` 或 `items[i].xxx`。

### 3.6 GET `/api/terms/{termId}/sections`（Day2 任务 3）

- 权限：`ADMIN`（教师/学生 403，匿名 401）。
- 查询参数（均可选，组合 AND；默认 `page=1&pageSize=10`）：

| 参数 | 类型 | 约束 | 说明 |
| --- | --- | --- | --- |
| `keyword` | string | — | 课程名称 `LIKE CONCAT('%', ?, '%')` |
| `teacherId` | string | — | 教师工号精确匹配（如 `T09`） |
| `cohortId` | string | — | 行政班编码精确匹配（如 `G01`） |
| `weekday` | int | 1–5 | 至少有一个候选落在该星期（`EXISTS`，不放大 section 行数）；不传不筛选 |
| `page` | int | ≥ 1 | 页码，从 1 开始 |
| `pageSize` | int | 1–100 | 每页条数，默认 10 |

- 响应 200：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 12,
  "totalPages": 3,
  "items": [
    {
      "id": 16,
      "termCode": "T26F",
      "code": "E01",
      "courseCode": "C201",
      "courseName": "数据库实验",
      "credits": 3,
      "teacherNo": "T09",
      "teacherName": "周涛",
      "category": "ELECTIVE",
      "cohortCode": null,
      "capacity": 30,
      "takenCount": 0,
      "roomType": "LAB",
      "candidates": [
        {"slotId": 6, "slotCode": "TUE-P2", "dayOfWeek": 2, "periodCode": "P2", "startTime": "10:00", "endTime": "11:40", "penalty": 0},
        {"slotId": 10, "slotCode": "WED-P2", "dayOfWeek": 3, "periodCode": "P2", "startTime": "10:00", "endTime": "11:40", "penalty": 1}
      ]
    }
  ]
}
```

- 分页与候选语义：COUNT 与 page 使用同一 WHERE（包含 `weekday` 的 `EXISTS`）；当前页教学班候选用 **一次** `section_id IN (...)` 批量查询，**不带 `weekday` 条件**，因此按周二筛选时 `E01` 仍返回周二 `TUE-P2` 与周三 `WED-P2` 两条完整候选。`page` 越界（如 `total=12,totalPages=3` 查 `page=4`）返回 200、`items=[]`，保留真实 `total/totalPages`；`total=0` 或空页时跳过 page 与候选查询，仅执行 term + COUNT（空页多一条 page SQL）。排序固定 `s.code ASC, s.id ASC`。
- 参数错误：`weekday=0`、`page=0`、`page=abc`、`pageSize=101` 均 400 `INVALID_FIELD`，`field` 为对应参数名（`page=abc` 的 `message` 为 Spring 类型转换消息）；学期不存在 404 `TERM_NOT_FOUND`。

## 4. 统一错误响应

错误体结构：

```json
{
  "code": "INVALID_FIELD",
  "message": "容量必须大于零",
  "requestId": "req-d7c64247-0007",
  "field": "capacity"
}
```

- `requestId` 与响应头 `X-Request-Id` 一致，可用于在 `logs/scheduler.log` 中定位同一次请求的 `WARN`/`INFO` 记录。
- `field` 仅在字段/业务字段错误时出现；`issues` 仅在 `FREEZE_CHECK_FAILED` 时出现。
- 多个字段同时非法时，全局异常处理按固定优先级选取 `field`（`capacity` 优先于其他字段），`message` 为对应校验消息。

### 错误码表

| HTTP | `code` | 触发场景 | 典型 `field`/附加信息 |
| --- | --- | --- | --- |
| 401 | `UNAUTHORIZED` | 匿名访问或 HTTP Basic 凭据错误 | `message="未认证：请先登录或提供有效的 HTTP Basic 凭据"` |
| 403 | `FORBIDDEN` | 已认证角色不是 `ADMIN`；或管理员缺少/携带无效 CSRF 令牌 | 缺令牌时 `message="CSRF 令牌缺失或无效"`；角色不足时 `message="权限不足：该接口仅允许教务员（ADMIN）访问"` |
| 400 | `INVALID_FIELD` | Bean Validation 失败：字段缺失/为空、`capacity<=0`、`penalty<0`、候选列表为空、非法枚举；分页/试排参数非法；或业务编码不存在/类别或教室类型非法 | `field` 如 `capacity`、`candidates`、`candidates[0].penalty`、`courseId`、`teacherId`、`category`、`roomType`、`items`、`items[1].roomId`、`weekday`、`page`、`pageSize`；消息如“容量不能为空”“容量必须大于零”“罚分不能为负数”“候选时段列表不能为空”“课程不存在：C999”“教师不存在：T99”“试排条目不能为空”“教室不能为空”“星期取值必须在 1 到 5 之间”“页码必须从 1 开始”“每页数量不能超过 100” |
| 400 | `INVALID_REQUEST` | 请求体缺失或不是合法 JSON | — |
| 400 | `REQUIRED_COHORT_MISSING` | 必修班未传 `cohortId` | `field=cohortId` |
| 400 | `COHORT_NOT_FOUND` | `cohortId` 不存在或不属于本学期 | `field=cohortId` |
| 400 | `ELECTIVE_COHORT_FORBIDDEN` | 选修班传了 `cohortId` | `field=cohortId` |
| 400 | `CAPACITY_BELOW_COHORT_SIZE` | 必修班容量 < 行政班人数（25） | `field=capacity` |
| 400 | `DUPLICATE_CANDIDATE` | 候选列表内 `slotId` 重复 | `field=candidates[i].slotId` |
| 400 | `INVALID_CANDIDATE_SLOT` | 候选时段不存在或不属于当前学期 | `field=candidates[i].slotId` |
| 404 | `TERM_NOT_FOUND` | `termId` 学期不存在 | — |
| 404 | `SECTION_NOT_FOUND` | 教学班不存在，或不属于路径中的学期（跨学期查询/详情） | — |
| 409 | `DUPLICATE_SECTION_CODE` | 同一学期已存在相同教学班编码（锁内查重或唯一键 `uk_section_term_code` 兜底） | — |
| 409 | `TERM_FROZEN` | 学期已冻结（`frozen=1`），拒绝创建或重复冻结 | — |
| 409 | `TERM_NOT_EDITABLE` | 学期 `phase` 不是 `PREPARING`（如 `CLOSED`） | — |
| 409 | `FREEZE_CHECK_FAILED` | 冻结前校验发现问题 | `issues[]` 问题清单 |
| 500 | `INTERNAL_ERROR` | 未预期异常（含数据库异常） | 已回滚事务；`message` 含异常摘要，`requestId` 写入响应头与错误体 |

> 说明：Spring Security 过滤器链先于 MVC 执行，因此同一非法请求体 `{"capacity":-1,"role":"ADMIN"}`：匿名 → 401；教师/学生即使带令牌 → 403 `FORBIDDEN`（未进入参数校验）；管理员缺 CSRF 令牌 → 403 `FORBIDDEN`（CSRF 校验未过）；管理员带令牌 → 400 `INVALID_FIELD`，`field=capacity`。两次 403 的区别见 `evidence/day01/任务1.md`。

## 5. E05 主线接口流程（Postman 集合 `任务3` 文件夹）

| 步骤 | 请求 | 预期 | 实测（测试库 A，新启服务） |
| --- | --- | --- | --- |
| 1 | `POST /api/terms/T26F/sections` 创建 E05（`C202`/`T11`/`ELECTIVE`/容量 30/`FRI-P1`,`FRI-P2`） | 201，`id` 自增，2 条候选 | 201，`id=21`，`requestId=req-a11f4aa6-0011` |
| 2 | `GET /api/terms/T26F/sections/{e05Id}` | 200，两条候选 `FRI-P1`/`FRI-P2` 按序 | 200，2 条候选一致，`requestId=req-50a32965-0012` |
| 3 | 边界反例：选修班 E07 绑定 `G01` | 400 `ELECTIVE_COHORT_FORBIDDEN`，`field=cohortId` | 400，`requestId=req-7517c685-0013` |
| 4 | 边界反例：必修班 M09 容量 24（G01 有 25 人） | 400 `CAPACITY_BELOW_COHORT_SIZE`，`field=capacity` | 400，`requestId=req-3e8a7858-0014` |
| 5 | 重复创建 E05 | 409 `DUPLICATE_SECTION_CODE` | 409，`requestId=req-4f9f1009-0015` |
| 6 | `GET /api/terms/T26S/sections/{e05Id}` 跨学期回查 | 404 `SECTION_NOT_FOUND` | 404，`requestId=req-f9bf3644-0016` |
| 7 | `POST /api/terms/T26F/freeze` | 200，`frozen=true`，`phase=PREPARING`，`sectionCount=13`，`studentCount=200` | 200，`requestId=req-b5cda8d4-0017` |
| 8 | 冻结后用新编码 E06 创建 | 409 `TERM_FROZEN` | 409，`requestId=req-cf46285e-0018` |
| 9 | 冻结后回查 E05 | 200，候选不变 | 200，`requestId=req-96554f51-0019` |

完整断言结果见 `evidence/day01/postman/断言结果-测试库A.txt`（18 请求 / 18 断言 / 0 失败）；B 库 E01 联调见 `断言结果-测试库B-E01联调.txt`（1 请求 / 1 断言 / 0 失败）。
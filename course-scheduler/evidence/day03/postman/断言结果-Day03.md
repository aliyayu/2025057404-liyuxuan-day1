# Day03 Newman 脱敏断言结果

> 由 `day03-course-scheduler.postman_collection.json` 在本地真实 MySQL 8.0.46 的 6 个变体库上分组运行得到（每次 `--folder` 独立 Newman 进程；匿名访问为全新 Cookie 会话）。
> 已移除账号口令、Authorization/Basic 头、Cookie、CSRF 令牌与原始 JSON 报告；只保留请求方法、URL 路径、状态码、响应体（业务 JSON；`/api/csrf` 的 token 已替换为 `<redacted-csrf-token>`）与 `X-Request-Id`，用于和 `evidence/day03/logs/` 对照。
> 密码通过 `--env-var` 注入，模板文件中的密码为占位符 `CHANGE_ME`。每个分组前后的 `plan/plan_item` 行数由独立 mysql 连接查询。

## 汇总

| 运行分组 | 数据库 | 场景 | 请求 | 请求失败 | 断言 | 断言失败 | 运行前 plan/item | 运行后 plan/item |
| --- | --- | --- | ---: | ---: | ---: | ---: | --- | --- |
| 01-03A-four | scheduler_day03_four | 03A 两次最优（201×2、不同 planId、明细一致）、maxNodes=1 预算耗尽（200）、恢复默认（201） | 5 | 0 | 14 | 0 | 0/0 | 3/12 |
| 02-03B-infeasible | scheduler_day03_infeasible | 03B 无解（422、A 三处冲突证据）、同快照 maxNodes=1（200 未判定） | 3 | 0 | 9 | 0 | 0/0 | 0/0 |
| 03-boundary-four | scheduler_day03_four | 自建反例 maxNodes=0（400）、maxNodes=1.0（400）、maxNodes=6（200 未证明最优）、maxNodes=7（201） | 5 | 0 | 8 | 0 | 3/12 | 4/16 |
| 04-permissions | scheduler_day03_four | 权限自测（教师/学生 403、缺 CSRF 403、伪造 role 无效、教务员 201） | 8 | 0 | 9 | 0 | 4/16 | 5/20 |
| 05-anonymous | scheduler_day03_four | 匿名访问（全新 Cookie 会话，401/过滤链拒绝） | 2 | 0 | 2 | 0 | 5/20 | 5/20 |
| 06-lab39 | scheduler_day03_lab39 | 39 座机房容量不足（422、ROOM_CAPACITY 39/40） | 2 | 0 | 4 | 0 | 0/0 | 0/0 |
| 07-travel | scheduler_day03_travel | 跨区通勤 20 分钟（422、TRAVEL_GAP 20/30） | 2 | 0 | 3 | 0 | 0/0 | 0/0 |
| 08-boundary | scheduler_day03_boundary | 同校区边界（201、OPTIMAL 7 分） | 2 | 0 | 3 | 0 | 0/0 | 1/4 |
| 09-reordered | scheduler_day03_reordered | 倒序插入等价库两次求解（201×2、独立 planId、均为 4 分） | 3 | 0 | 5 | 0 | 0/0 | 2/8 |
| **合计** | 6 个变体库 | 9 次分组运行 | **32** | **0** | **57** | **0** | - | - |

## 01-03A-four · scheduler_day03_four

- 场景：scheduler_day03_four：03A 两次最优（201×2、不同 planId、明细一致）、maxNodes=1 预算耗尽（200）、恢复默认（201）
- 请求：5（失败 0）；断言：5（失败 0）；运行前后 `plan/plan_item`：`0/0` → `3/12`，新增 `3/12` 对应的差值

### 1.1 教务员获取 CSRF 令牌

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-4391205e-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 1.2 [03A-①] 首次求解 {}：201 OPTIMAL，totalPenalty=4，items=4，暂存首个 planId 与明细

- `POST /api/terms/T26F/solve` -> HTTP 201（Created），断言 4 条全部通过，`X-Request-Id: req-6b71fa46-0003`
- 响应体：

```json
{
  "status": "OPTIMAL",
  "visitedNodes": 7,
  "prunedNodes": 1,
  "bestPenalty": 4,
  "totalPenalty": 4,
  "planId": 1,
  "items": [
    {
      "sectionId": 1,
      "sectionCode": "A",
      "slotId": 3,
      "slotCode": "MON-P3",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 4
    },
    {
      "sectionId": 2,
      "sectionCode": "B",
      "slotId": 1,
      "slotCode": "MON-P1",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 3,
      "sectionCode": "C",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 4,
      "sectionCode": "D",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 0
    }
  ]
}
```

### 1.3 [03A-②] 第二次求解 {}：201 OPTIMAL，planId 与首次不同，明细与首次完全一致

- `POST /api/terms/T26F/solve` -> HTTP 201（Created），断言 3 条全部通过，`X-Request-Id: req-36ab863a-0004`
- 响应体：

```json
{
  "status": "OPTIMAL",
  "visitedNodes": 7,
  "prunedNodes": 1,
  "bestPenalty": 4,
  "totalPenalty": 4,
  "planId": 2,
  "items": [
    {
      "sectionId": 1,
      "sectionCode": "A",
      "slotId": 3,
      "slotCode": "MON-P3",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 4
    },
    {
      "sectionId": 2,
      "sectionCode": "B",
      "slotId": 1,
      "slotCode": "MON-P1",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 3,
      "sectionCode": "C",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 4,
      "sectionCode": "D",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 0
    }
  ]
}
```

### 1.4 [03A-③ D3-03] 只减小预算 {"maxNodes":1}：200 BUDGET_EXHAUSTED，visitedNodes=1，bestPenalty=null，无 planId

- `POST /api/terms/T26F/solve` -> HTTP 200（OK），断言 3 条全部通过，`X-Request-Id: req-29954c54-0005`
- 响应体：

```json
{
  "status": "BUDGET_EXHAUSTED",
  "visitedNodes": 1,
  "prunedNodes": 0,
  "bestPenalty": null
}
```

### 1.5 [03A-④] 恢复默认预算 {}：201 OPTIMAL 4 分，额外成功单独记录（第三次不同 planId）

- `POST /api/terms/T26F/solve` -> HTTP 201（Created），断言 3 条全部通过，`X-Request-Id: req-9cf6c9c6-0006`
- 响应体：

```json
{
  "status": "OPTIMAL",
  "visitedNodes": 7,
  "prunedNodes": 1,
  "bestPenalty": 4,
  "totalPenalty": 4,
  "planId": 3,
  "items": [
    {
      "sectionId": 1,
      "sectionCode": "A",
      "slotId": 3,
      "slotCode": "MON-P3",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 4
    },
    {
      "sectionId": 2,
      "sectionCode": "B",
      "slotId": 1,
      "slotCode": "MON-P1",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 3,
      "sectionCode": "C",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 4,
      "sectionCode": "D",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 0
    }
  ]
}
```


## 02-03B-infeasible · scheduler_day03_infeasible

- 场景：scheduler_day03_infeasible：03B 无解（422、A 三处冲突证据）、同快照 maxNodes=1（200 未判定）
- 请求：3（失败 0）；断言：3（失败 0）；运行前后 `plan/plan_item`：`0/0` → `0/0`，新增 `0/0` 对应的差值

### 2.1 教务员获取 CSRF 令牌

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-18009499-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 2.2 [03B] 无解快照（C 仅 P2、D 仅 P3）{}：422 INFEASIBLE，冲突证据指出 A 三个位置分别被 B/C/D 挡住

- `POST /api/terms/T26F/solve` -> HTTP 422（Unprocessable Entity (WebDAV) (RFC 4918)），断言 6 条全部通过，`X-Request-Id: req-10e82850-0003`
- 响应体：

```json
{
  "status": "INFEASIBLE",
  "visitedNodes": 4,
  "prunedNodes": 0,
  "bestPenalty": null,
  "conflicts": [
    {
      "sectionCode": "A",
      "slotCode": "MON-P1",
      "roomCode": "E101",
      "code": "TEACHER_OVERLAP",
      "otherSections": [
        "B"
      ],
      "resource": "T01"
    },
    {
      "sectionCode": "A",
      "slotCode": "MON-P2",
      "roomCode": "E101",
      "code": "COHORT_OVERLAP",
      "otherSections": [
        "C"
      ],
      "resource": "G01"
    },
    {
      "sectionCode": "A",
      "slotCode": "MON-P3",
      "roomCode": "E101",
      "code": "ROOM_OVERLAP",
      "otherSections": [
        "D"
      ],
      "resource": "E101"
    }
  ],
  "code": "SOLVE_INFEASIBLE",
  "message": "学期 T26F 在冻结候选下无可行排课方案（已排除全部可能）",
  "requestId": "req-10e82850-0003"
}
```

### 2.3 同一无解快照只给 {"maxNodes":1}：200 BUDGET_EXHAUSTED（预算耗尽尚未判定，不等于已证明无解）

- `POST /api/terms/T26F/solve` -> HTTP 200（OK），断言 2 条全部通过，`X-Request-Id: req-609b0050-0004`
- 响应体：

```json
{
  "status": "BUDGET_EXHAUSTED",
  "visitedNodes": 1,
  "prunedNodes": 0,
  "bestPenalty": null
}
```


## 03-boundary-four · scheduler_day03_four

- 场景：scheduler_day03_four：自建反例 maxNodes=0（400）、maxNodes=1.0（400）、maxNodes=6（200 未证明最优）、maxNodes=7（201）
- 请求：5（失败 0）；断言：5（失败 0）；运行前后 `plan/plan_item`：`3/12` → `4/16`，新增 `4/16` 对应的差值

### 3.1 教务员获取 CSRF 令牌

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-53fed1fc-0007`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 3.2 自建反例 maxNodes=0：400 INVALID_FIELD，field=maxNodes（参数非法，先于数据库）

- `POST /api/terms/T26F/solve` -> HTTP 400（Bad Request），断言 2 条全部通过，`X-Request-Id: req-435f3993-0008`
- 响应体：

```json
{
  "code": "INVALID_FIELD",
  "message": "maxNodes 必须是正整数",
  "requestId": "req-435f3993-0008",
  "field": "maxNodes"
}
```

### 3.3 自选参数边界 maxNodes=1.0（JSON 小数）：400 INVALID_FIELD，不截断成 1

- `POST /api/terms/T26F/solve` -> HTTP 400（Bad Request），断言 1 条全部通过，`X-Request-Id: req-627e2c09-0009`
- 响应体：

```json
{
  "code": "INVALID_FIELD",
  "message": "maxNodes 必须是正整数",
  "requestId": "req-627e2c09-0009",
  "field": "maxNodes"
}
```

### 3.4 自选预算边界 maxNodes=6：200 BUDGET_EXHAUSTED，已找到 bestPenalty=4 但未证明最优，不写库

- `POST /api/terms/T26F/solve` -> HTTP 200（OK），断言 2 条全部通过，`X-Request-Id: req-cebf7ef8-0010`
- 响应体：

```json
{
  "status": "BUDGET_EXHAUSTED",
  "visitedNodes": 6,
  "prunedNodes": 0,
  "bestPenalty": 4
}
```

### 3.5 自选预算边界 maxNodes=7：恰好在最后一个必要节点用完预算仍 201 OPTIMAL，4 分并写草稿

- `POST /api/terms/T26F/solve` -> HTTP 201（Created），断言 2 条全部通过，`X-Request-Id: req-25b3f7ec-0011`
- 响应体：

```json
{
  "status": "OPTIMAL",
  "visitedNodes": 7,
  "prunedNodes": 1,
  "bestPenalty": 4,
  "totalPenalty": 4,
  "planId": 4,
  "items": [
    {
      "sectionId": 1,
      "sectionCode": "A",
      "slotId": 3,
      "slotCode": "MON-P3",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 4
    },
    {
      "sectionId": 2,
      "sectionCode": "B",
      "slotId": 1,
      "slotCode": "MON-P1",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 3,
      "sectionCode": "C",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 4,
      "sectionCode": "D",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 0
    }
  ]
}
```


## 04-permissions · scheduler_day03_four

- 场景：scheduler_day03_four：权限自测（教师/学生 403、缺 CSRF 403、伪造 role 无效、教务员 201）
- 请求：8（失败 0）；断言：8（失败 0）；运行前后 `plan/plan_item`：`4/16` → `5/20`，新增 `5/20` 对应的差值

### 4.1 教师获取自己的 CSRF 令牌（独立会话）

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-b4e79628-0012`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 4.2 教师 POST solve（请求体伪造 role=ADMIN）：403 FORBIDDEN，无权生成排课方案

- `POST /api/terms/T26F/solve` -> HTTP 403（Forbidden），断言 1 条全部通过，`X-Request-Id: req-ea531059-0013`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "权限不足：该接口仅允许教务员（ADMIN）访问",
  "requestId": "req-ea531059-0013"
}
```

### 4.3 学生获取自己的 CSRF 令牌（独立会话）

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-4b62cd23-0014`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 4.4 学生 POST solve（请求体伪造 role=ADMIN）：403 FORBIDDEN，无权访问草稿

- `POST /api/terms/T26F/solve` -> HTTP 403（Forbidden），断言 1 条全部通过，`X-Request-Id: req-2e3606c7-0015`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "权限不足：该接口仅允许教务员（ADMIN）访问",
  "requestId": "req-2e3606c7-0015"
}
```

### 4.5 教务员获取自己的 CSRF 令牌（独立会话）

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-ffc09d61-0016`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 4.6 教务员缺失 CSRF 令牌 POST solve：403 FORBIDDEN，message 指出 CSRF

- `POST /api/terms/T26F/solve` -> HTTP 403（Forbidden），断言 1 条全部通过，`X-Request-Id: req-11316221-0017`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "CSRF 令牌缺失或无效",
  "requestId": "req-11316221-0017"
}
```

### 4.7 教务员请求体伪造 role=STUDENT + maxNodes=1：200 BUDGET_EXHAUSTED，身份取自认证上下文而非请求体

- `POST /api/terms/T26F/solve` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-749fdc19-0018`
- 响应体：

```json
{
  "status": "BUDGET_EXHAUSTED",
  "visitedNodes": 1,
  "prunedNodes": 0,
  "bestPenalty": null
}
```

### 4.8 教务员正常求解 {}：201 OPTIMAL，可生成并查看草稿明细（有权限对照）

- `POST /api/terms/T26F/solve` -> HTTP 201（Created），断言 2 条全部通过，`X-Request-Id: req-06354bd7-0019`
- 响应体：

```json
{
  "status": "OPTIMAL",
  "visitedNodes": 7,
  "prunedNodes": 1,
  "bestPenalty": 4,
  "totalPenalty": 4,
  "planId": 5,
  "items": [
    {
      "sectionId": 1,
      "sectionCode": "A",
      "slotId": 3,
      "slotCode": "MON-P3",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 4
    },
    {
      "sectionId": 2,
      "sectionCode": "B",
      "slotId": 1,
      "slotCode": "MON-P1",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 3,
      "sectionCode": "C",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 4,
      "sectionCode": "D",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 0
    }
  ]
}
```


## 05-anonymous · scheduler_day03_four

- 场景：scheduler_day03_four：匿名访问（全新 Cookie 会话，401/过滤链拒绝）
- 请求：2（失败 0）；断言：2（失败 0）；运行前后 `plan/plan_item`：`5/20` → `5/20`，新增 `5/20` 对应的差值

### 5.1 匿名 GET /api/csrf：401 UNAUTHORIZED

- `GET /api/csrf` -> HTTP 401（Unauthorized），断言 1 条全部通过，`X-Request-Id: req-0c46c136-0020`
- 响应体：

```json
{
  "code": "UNAUTHORIZED",
  "message": "未认证：请先登录或提供有效的 HTTP Basic 凭据",
  "requestId": "req-0c46c136-0020"
}
```

### 5.2 匿名 POST solve {}（无认证、无 CSRF）：在安全过滤链被拒绝，401/403，绝不产生草稿

- `POST /api/terms/T26F/solve` -> HTTP 403（Forbidden），断言 1 条全部通过，`X-Request-Id: req-d8cf79e7-0021`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "CSRF 令牌缺失或无效",
  "requestId": "req-d8cf79e7-0021"
}
```


## 06-lab39 · scheduler_day03_lab39

- 场景：scheduler_day03_lab39：39 座机房容量不足（422、ROOM_CAPACITY 39/40）
- 请求：2（失败 0）；断言：2（失败 0）；运行前后 `plan/plan_item`：`0/0` → `0/0`，新增 `0/0` 对应的差值

### 6.1 教务员获取 CSRF 令牌

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-7408de2d-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 6.2 [D3-04 容量变体] 机房 39 座 {}：422 INFEASIBLE，B、C 留下 ROOM_CAPACITY(39/40) 证据

- `POST /api/terms/T26F/solve` -> HTTP 422（Unprocessable Entity (WebDAV) (RFC 4918)），断言 3 条全部通过，`X-Request-Id: req-2af63011-0003`
- 响应体：

```json
{
  "status": "INFEASIBLE",
  "visitedNodes": 1,
  "prunedNodes": 0,
  "bestPenalty": null,
  "conflicts": [
    {
      "sectionCode": "B",
      "slotCode": "MON-P1",
      "roomCode": "E101",
      "code": "ROOM_TYPE",
      "otherSections": [],
      "resource": "E101",
      "actual": "NORMAL",
      "required": "LAB"
    },
    {
      "sectionCode": "B",
      "slotCode": "MON-P1",
      "roomCode": "E201",
      "code": "ROOM_CAPACITY",
      "otherSections": [],
      "resource": "E201",
      "actual": "39",
      "required": "40"
    },
    {
      "sectionCode": "C",
      "slotCode": "MON-P2",
      "roomCode": "E101",
      "code": "ROOM_TYPE",
      "otherSections": [],
      "resource": "E101",
      "actual": "NORMAL",
      "required": "LAB"
    },
    {
      "sectionCode": "C",
      "slotCode": "MON-P2",
      "roomCode": "E201",
      "code": "ROOM_CAPACITY",
      "otherSections": [],
      "resource": "E201",
      "actual": "39",
      "required": "40"
    },
    {
      "sectionCode": "C",
      "slotCode": "MON-P3",
      "roomCode": "E101",
      "code": "ROOM_TYPE",
      "otherSections": [],
      "resource": "E101",
      "actual": "NORMAL",
      "required": "LAB"
    },
    {
      "sectionCode": "C",
      "slotCode": "MON-P3",
      "roomCode": "E201",
      "code": "ROOM_CAPACITY",
      "otherSections": [],
      "resource": "E201",
      "actual": "39",
      "required": "40"
    }
  ],
  "code": "SOLVE_INFEASIBLE",
  "message": "学期 T26F 在冻结候选下无可行排课方案（已排除全部可能）",
  "requestId": "req-2af63011-0003"
}
```


## 07-travel · scheduler_day03_travel

- 场景：scheduler_day03_travel：跨区通勤 20 分钟（422、TRAVEL_GAP 20/30）
- 请求：2（失败 0）；断言：2（失败 0）；运行前后 `plan/plan_item`：`0/0` → `0/0`，新增 `0/0` 对应的差值

### 7.1 教务员获取 CSRF 令牌

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-6e94abc0-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 7.2 [D3-04 通勤变体] 机房西区、A 限定 P2 {}：422 INFEASIBLE，TRAVEL_GAP(20/30, T01)

- `POST /api/terms/T26F/solve` -> HTTP 422（Unprocessable Entity (WebDAV) (RFC 4918)），断言 2 条全部通过，`X-Request-Id: req-1fd2dfb2-0003`
- 响应体：

```json
{
  "status": "INFEASIBLE",
  "visitedNodes": 2,
  "prunedNodes": 0,
  "bestPenalty": null,
  "conflicts": [
    {
      "sectionCode": "B",
      "slotCode": "MON-P1",
      "roomCode": "E201",
      "code": "TRAVEL_GAP",
      "otherSections": [
        "A"
      ],
      "resource": "T01",
      "actual": "20",
      "required": "30"
    }
  ],
  "code": "SOLVE_INFEASIBLE",
  "message": "学期 T26F 在冻结候选下无可行排课方案（已排除全部可能）",
  "requestId": "req-1fd2dfb2-0003"
}
```


## 08-boundary · scheduler_day03_boundary

- 场景：scheduler_day03_boundary：同校区边界（201、OPTIMAL 7 分）
- 请求：2（失败 0）；断言：2（失败 0）；运行前后 `plan/plan_item`：`0/0` → `1/4`，新增 `1/4` 对应的差值

### 8.1 教务员获取 CSRF 令牌

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-2a4b9cee-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 8.2 [D3-04 自选边界] 只把机房移回东区（A 仍只选 P2，换场仍 20 分钟但同校区）{}：201 OPTIMAL，7 分

- `POST /api/terms/T26F/solve` -> HTTP 201（Created），断言 2 条全部通过，`X-Request-Id: req-f6ccb105-0003`
- 响应体：

```json
{
  "status": "OPTIMAL",
  "visitedNodes": 5,
  "prunedNodes": 0,
  "bestPenalty": 7,
  "totalPenalty": 7,
  "planId": 1,
  "items": [
    {
      "sectionId": 1,
      "sectionCode": "A",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 1
    },
    {
      "sectionId": 2,
      "sectionCode": "B",
      "slotId": 1,
      "slotCode": "MON-P1",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 3,
      "sectionCode": "C",
      "slotId": 3,
      "slotCode": "MON-P3",
      "roomId": 2,
      "roomCode": "E201",
      "penalty": 5
    },
    {
      "sectionId": 4,
      "sectionCode": "D",
      "slotId": 3,
      "slotCode": "MON-P3",
      "roomId": 1,
      "roomCode": "E101",
      "penalty": 1
    }
  ]
}
```


## 09-reordered · scheduler_day03_reordered

- 场景：scheduler_day03_reordered：倒序插入等价库两次求解（201×2、独立 planId、均为 4 分）
- 请求：3（失败 0）；断言：3（失败 0）；运行前后 `plan/plan_item`：`0/0` → `2/8`，新增 `2/8` 对应的差值

### 9.1 教务员获取 CSRF 令牌

- `GET /api/csrf` -> HTTP 200（OK），断言 1 条全部通过，`X-Request-Id: req-16dc913a-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 9.2 [D3-01 倒序插入库] 首次求解 {}：201 OPTIMAL 4 分，明细与正序库一致

- `POST /api/terms/T26F/solve` -> HTTP 201（Created），断言 2 条全部通过，`X-Request-Id: req-46f86154-0003`
- 响应体：

```json
{
  "status": "OPTIMAL",
  "visitedNodes": 7,
  "prunedNodes": 1,
  "bestPenalty": 4,
  "totalPenalty": 4,
  "planId": 1,
  "items": [
    {
      "sectionId": 4,
      "sectionCode": "A",
      "slotId": 1,
      "slotCode": "MON-P3",
      "roomId": 2,
      "roomCode": "E101",
      "penalty": 4
    },
    {
      "sectionId": 3,
      "sectionCode": "B",
      "slotId": 3,
      "slotCode": "MON-P1",
      "roomId": 1,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 2,
      "sectionCode": "C",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 1,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 1,
      "sectionCode": "D",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 2,
      "roomCode": "E101",
      "penalty": 0
    }
  ]
}
```

### 9.3 [D3-01 倒序插入库] 再次求解 {}：201 新的独立 planId，总罚分仍 4，明细不变

- `POST /api/terms/T26F/solve` -> HTTP 201（Created），断言 2 条全部通过，`X-Request-Id: req-a56e9aca-0004`
- 响应体：

```json
{
  "status": "OPTIMAL",
  "visitedNodes": 7,
  "prunedNodes": 1,
  "bestPenalty": 4,
  "totalPenalty": 4,
  "planId": 2,
  "items": [
    {
      "sectionId": 4,
      "sectionCode": "A",
      "slotId": 1,
      "slotCode": "MON-P3",
      "roomId": 2,
      "roomCode": "E101",
      "penalty": 4
    },
    {
      "sectionId": 3,
      "sectionCode": "B",
      "slotId": 3,
      "slotCode": "MON-P1",
      "roomId": 1,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 2,
      "sectionCode": "C",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 1,
      "roomCode": "E201",
      "penalty": 0
    },
    {
      "sectionId": 1,
      "sectionCode": "D",
      "slotId": 2,
      "slotCode": "MON-P2",
      "roomId": 2,
      "roomCode": "E101",
      "penalty": 0
    }
  ]
}
```


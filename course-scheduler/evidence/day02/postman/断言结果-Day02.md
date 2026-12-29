# Day02 Newman 脱敏断言结果

> 由 `day02-course-scheduler.postman_collection.json` 在本地真实 MySQL 8.0.46 的 7 个变体库上分组运行得到。
> 已移除账号口令、Authorization/Basic 头、Cookie、CSRF 令牌与原始 JSON 报告；只保留请求方法、URL、状态码、响应体（业务 JSON；`/api/csrf` 的 token 已替换为 `<redacted-csrf-token>`）与 `X-Request-Id`，用于和 `evidence/day02/logs/` 对照。
> 运行环境密码通过 `--env-var` 注入，模板文件中的密码为占位符 `CHANGE_ME`。

## 汇总

| 运行分组 | 数据库/场景 | 请求 | 请求失败 | 断言 | 断言失败 |
| --- | --- | ---: | ---: | ---: | ---: |
| 01-main | 主线 scheduler_day02_main：D2-01 合法试排、D2-04 单条/反例、权限 | 16 | 0 | 16 | 0 |
| 02-single | 单条容量 scheduler_day02_single：D2-04 ROOM_CAPACITY | 2 | 0 | 2 | 0 |
| 03-t09-20 | T09 20 分钟 scheduler_day02_t09_20：D2-03 正序/倒序/跨日 | 4 | 0 | 4 | 0 |
| 04-t09-29 | T09 29 分钟 scheduler_day02_t09_29：D2-03 边界差 1 分钟 | 2 | 0 | 2 | 0 |
| 05-t09-30 | T09 30 分钟 scheduler_day02_t09_30：D2-03 恰好通过 | 2 | 0 | 2 | 0 |
| 06-overlap-0930 | 重叠 09:30 scheduler_day02_overlap_0930：D2-02 三类冲突/倒序 | 3 | 0 | 3 | 0 |
| 07-overlap-0940 | 端点相接 09:40 scheduler_day02_overlap_0940：D2-02 边界通过 | 2 | 0 | 2 | 0 |
| 08-main | 主线 scheduler_day02_main：D2-05 分页与筛选、边界反例、越权 | 18 | 0 | 18 | 0 |
| 09-anonymous | 主线 scheduler_day02_main：匿名访问（独立全新会话） | 1 | 0 | 1 | 0 |
| **合计** | 9 次分组运行（7 个变体库） | **50** | **0** | **50** | **0** |

## 01-main · 主线 scheduler_day02_main：D2-01 合法试排、D2-04 单条/反例、权限

- 请求：16（失败 0）；断言：16（失败 0）

### 获取教务员 CSRF 令牌

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-7ba1251a-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 1.2 D2-01 合法试排：E01(E201)+E03(E102) 同为周二 P2 -> 200 valid=true

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-3dcd109f-0003`
- 响应体：

```json
{
  "valid": true,
  "conflicts": []
}
```

### 1.3 D2-04 教室类型：E01 放东区 E102（普通 30 座）-> ROOM_TYPE

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-9b8a2205-0004`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "ROOM_TYPE",
      "sections": [
        "E01"
      ],
      "resource": "E102"
    }
  ]
}
```

### 1.4 D2-04 非候选时段：E01 改周二 P3（W201）-> INVALID_ASSIGNMENT

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-6d23ba14-0005`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "INVALID_ASSIGNMENT",
      "sections": [
        "E01"
      ],
      "resource": "TUE-P3"
    }
  ]
}
```

### 1.5 D2-04 容量刚好：E01 用西区 W201（LAB 30 座）-> valid=true

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-1f1d1e28-0006`
- 响应体：

```json
{
  "valid": true,
  "conflicts": []
}
```

### 1.6 D2-04 重复教学班：同一 E01 原样复制两条 -> INVALID_ASSIGNMENT

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-367c2e6a-0007`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "INVALID_ASSIGNMENT",
      "sections": [
        "E01"
      ],
      "resource": "E01"
    }
  ]
}
```

### 1.7 自选反例：合法 E01/E03 中混入本学期不存在的 E99 -> 定位 E99

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-b5823681-0008`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "INVALID_ASSIGNMENT",
      "sections": [
        "E99"
      ],
      "resource": "E99"
    }
  ]
}
```

### 1.8 D2-04 缺失字段：删除第二条 roomId -> 400 field=items[1].roomId

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 400（Bad Request），断言全部通过，`X-Request-Id: req-c5eabc06-0009`
- 响应体：

```json
{
  "code": "INVALID_FIELD",
  "message": "教室不能为空",
  "requestId": "req-c5eabc06-0009",
  "field": "items[1].roomId"
}
```

### 1.9 D2-04 空 items -> 400 field=items

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 400（Bad Request），断言全部通过，`X-Request-Id: req-4c633f37-0010`
- 响应体：

```json
{
  "code": "INVALID_FIELD",
  "message": "试排条目不能为空",
  "requestId": "req-4c633f37-0010",
  "field": "items"
}
```

### 1.10 权限反例：admin 缺少 CSRF 令牌 POST 试排 -> 403

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 403（Forbidden），断言全部通过，`X-Request-Id: req-30116a10-0011`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "CSRF 令牌缺失或无效",
  "requestId": "req-30116a10-0011"
}
```

### 1.11 权限：教师 T09 获取自己的 CSRF 令牌 -> 200

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-62bfda70-0012`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 1.12 权限：教师带有效令牌试排 -> 403 FORBIDDEN

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 403（Forbidden），断言全部通过，`X-Request-Id: req-b111cca1-0013`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "权限不足：该接口仅允许教务员（ADMIN）访问",
  "requestId": "req-b111cca1-0013"
}
```

### 1.13 权限：学生 S001 获取自己的 CSRF 令牌 -> 200

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-2bbf5cf8-0014`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 1.14 权限：学生带有效令牌并伪造 role=ADMIN 试排 -> 403 FORBIDDEN

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 403（Forbidden），断言全部通过，`X-Request-Id: req-6ec590b6-0015`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "权限不足：该接口仅允许教务员（ADMIN）访问",
  "requestId": "req-6ec590b6-0015"
}
```

### 1.15 权限：教师 GET 教学班列表 -> 403

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=1&pageSize=5` -> HTTP 403（Forbidden），断言全部通过，`X-Request-Id: req-4b841c5b-0016`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "权限不足：该接口仅允许教务员（ADMIN）访问",
  "requestId": "req-4b841c5b-0016"
}
```

### 1.16 权限：学生 GET 教学班列表 -> 403

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=1&pageSize=5` -> HTTP 403（Forbidden），断言全部通过，`X-Request-Id: req-a472b5ce-0017`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "权限不足：该接口仅允许教务员（ADMIN）访问",
  "requestId": "req-a472b5ce-0017"
}
```


## 02-single · 单条容量 scheduler_day02_single：D2-04 ROOM_CAPACITY

- 请求：2（失败 0）；断言：2（失败 0）

### 获取教务员 CSRF 令牌

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-e058cd62-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 2.2 D2-04 容量不足：E01 放临时 29 座机房 TEMP29（已选 0 人，上限 30）-> ROOM_CAPACITY

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-e9787ef5-0003`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "ROOM_CAPACITY",
      "sections": [
        "E01"
      ],
      "resource": "TEMP29"
    }
  ]
}
```


## 03-t09-20 · T09 20 分钟 scheduler_day02_t09_20：D2-03 正序/倒序/跨日

- 请求：4（失败 0）；断言：4（失败 0）

### 获取教务员 CSRF 令牌

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-d6f91267-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 3.2 D2-03 20 分钟：E04 先、E01 后 -> TRAVEL_GAP 20/30

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-07ce2ad9-0003`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "TRAVEL_GAP",
      "sections": [
        "E01",
        "E04"
      ],
      "resource": "T09",
      "actualMinutes": 20,
      "requiredMinutes": 30
    }
  ]
}
```

### 3.3 D2-03 倒序：E01 先、E04 后 -> 响应体与正序完全一致

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-8c8520a3-0004`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "TRAVEL_GAP",
      "sections": [
        "E01",
        "E04"
      ],
      "resource": "T09",
      "actualMinutes": 20,
      "requiredMinutes": 30
    }
  ]
}
```

### 3.4 D2-03 跨日：E04 周二 P1 + E01 周三 P2 -> 不检查通勤，valid=true

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-dcdef36d-0005`
- 响应体：

```json
{
  "valid": true,
  "conflicts": []
}
```


## 04-t09-29 · T09 29 分钟 scheduler_day02_t09_29：D2-03 边界差 1 分钟

- 请求：2（失败 0）；断言：2（失败 0）

### 获取教务员 CSRF 令牌

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-e6149a5b-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 4.2 D2-03 29 分钟：TUE-P1 改为 09:31 结束 -> TRAVEL_GAP 29/30

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-7da3e502-0003`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "TRAVEL_GAP",
      "sections": [
        "E01",
        "E04"
      ],
      "resource": "T09",
      "actualMinutes": 29,
      "requiredMinutes": 30
    }
  ]
}
```


## 05-t09-30 · T09 30 分钟 scheduler_day02_t09_30：D2-03 恰好通过

- 请求：2（失败 0）；断言：2（失败 0）

### 获取教务员 CSRF 令牌

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-9bfe935b-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 5.2 D2-03 30 分钟：TUE-P1 改为 09:30 结束 -> valid=true

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-67d66017-0003`
- 响应体：

```json
{
  "valid": true,
  "conflicts": []
}
```


## 06-overlap-0930 · 重叠 09:30 scheduler_day02_overlap_0930：D2-02 三类冲突/倒序

- 请求：3（失败 0）；断言：3（失败 0）

### 获取教务员 CSRF 令牌

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-3b8f75f1-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 6.2 D2-02 正序：M01(MON-P1 E101) + M09(MON-P1B E101) 重叠 10 分钟 -> 三种冲突

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-9f810d92-0003`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "COHORT_OVERLAP",
      "sections": [
        "M01",
        "M09"
      ],
      "resource": "G01"
    },
    {
      "code": "ROOM_OVERLAP",
      "sections": [
        "M01",
        "M09"
      ],
      "resource": "E101"
    },
    {
      "code": "TEACHER_OVERLAP",
      "sections": [
        "M01",
        "M09"
      ],
      "resource": "T01"
    }
  ]
}
```

### 6.3 D2-02 倒序：M09 先、M01 后 -> 响应体与正序完全一致

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-ce10b892-0004`
- 响应体：

```json
{
  "valid": false,
  "conflicts": [
    {
      "code": "COHORT_OVERLAP",
      "sections": [
        "M01",
        "M09"
      ],
      "resource": "G01"
    },
    {
      "code": "ROOM_OVERLAP",
      "sections": [
        "M01",
        "M09"
      ],
      "resource": "E101"
    },
    {
      "code": "TEACHER_OVERLAP",
      "sections": [
        "M01",
        "M09"
      ],
      "resource": "T01"
    }
  ]
}
```


## 07-overlap-0940 · 端点相接 09:40 scheduler_day02_overlap_0940：D2-02 边界通过

- 请求：2（失败 0）；断言：2（失败 0）

### 获取教务员 CSRF 令牌

- `GET http://127.0.0.1:18081/api/csrf` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-dfa0c4d5-0002`
- 响应体：

```json
{
  "token": "<redacted-csrf-token>",
  "headerName": "X-CSRF-TOKEN"
}
```

### 7.2 D2-02 端点相等：M01 08:00–09:40 + M09 09:40–11:00 -> 左闭右开无冲突

- `POST http://127.0.0.1:18081/api/terms/T26F/schedule/check` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-3ec3d52a-0003`
- 响应体：

```json
{
  "valid": true,
  "conflicts": []
}
```


## 08-main · 主线 scheduler_day02_main：D2-05 分页与筛选、边界反例、越权

- 请求：18（失败 0）；断言：18（失败 0）

### 8.1 D2-05 全量第 1 页：page=1&pageSize=5 -> total=12，5 个班 E01–E04,M01

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-23f6939e-0018`
- 响应体：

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
        {
          "slotId": 6,
          "slotCode": "TUE-P2",
          "dayOfWeek": 2,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        },
        {
          "slotId": 10,
          "slotCode": "WED-P2",
          "dayOfWeek": 3,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 1
        }
      ]
    },
    {
      "id": 17,
      "termCode": "T26F",
      "code": "E02",
      "courseCode": "C201",
      "courseName": "数据库实验",
      "credits": 3,
      "teacherNo": "T10",
      "teacherName": "吴婷",
      "category": "ELECTIVE",
      "cohortCode": null,
      "capacity": 30,
      "takenCount": 0,
      "roomType": "LAB",
      "candidates": [
        {
          "slotId": 7,
          "slotCode": "TUE-P3",
          "dayOfWeek": 2,
          "periodCode": "P3",
          "startTime": "14:00",
          "endTime": "15:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 18,
      "termCode": "T26F",
      "code": "E03",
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
        {
          "slotId": 6,
          "slotCode": "TUE-P2",
          "dayOfWeek": 2,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 19,
      "termCode": "T26F",
      "code": "E04",
      "courseCode": "C203",
      "courseName": "软件工程",
      "credits": 3,
      "teacherNo": "T12",
      "teacherName": "孙悦",
      "category": "ELECTIVE",
      "cohortCode": null,
      "capacity": 30,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 5,
          "slotCode": "TUE-P1",
          "dayOfWeek": 2,
          "periodCode": "P1",
          "startTime": "08:00",
          "endTime": "09:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 1,
      "termCode": "T26F",
      "code": "M01",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T01",
      "teacherName": "王伟",
      "category": "REQUIRED",
      "cohortCode": "G01",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 1,
          "slotCode": "MON-P1",
          "dayOfWeek": 1,
          "periodCode": "P1",
          "startTime": "08:00",
          "endTime": "09:40",
          "penalty": 0
        }
      ]
    }
  ]
}
```

### 8.2 D2-05 全量第 2 页：page=2&pageSize=5 -> 5 个班 M02–M06，主键不与第 1 页重复

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=2&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-ac8c65eb-0019`
- 响应体：

```json
{
  "page": 2,
  "pageSize": 5,
  "total": 12,
  "totalPages": 3,
  "items": [
    {
      "id": 2,
      "termCode": "T26F",
      "code": "M02",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T02",
      "teacherName": "李静",
      "category": "REQUIRED",
      "cohortCode": "G02",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 2,
          "slotCode": "MON-P2",
          "dayOfWeek": 1,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 3,
      "termCode": "T26F",
      "code": "M03",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T03",
      "teacherName": "张磊",
      "category": "REQUIRED",
      "cohortCode": "G03",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 3,
          "slotCode": "MON-P3",
          "dayOfWeek": 1,
          "periodCode": "P3",
          "startTime": "14:00",
          "endTime": "15:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 4,
      "termCode": "T26F",
      "code": "M04",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T04",
      "teacherName": "刘芳",
      "category": "REQUIRED",
      "cohortCode": "G04",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 4,
          "slotCode": "MON-P4",
          "dayOfWeek": 1,
          "periodCode": "P4",
          "startTime": "16:10",
          "endTime": "17:50",
          "penalty": 0
        }
      ]
    },
    {
      "id": 5,
      "termCode": "T26F",
      "code": "M05",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T05",
      "teacherName": "陈杰",
      "category": "REQUIRED",
      "cohortCode": "G05",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 13,
          "slotCode": "THU-P1",
          "dayOfWeek": 4,
          "periodCode": "P1",
          "startTime": "08:00",
          "endTime": "09:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 6,
      "termCode": "T26F",
      "code": "M06",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T06",
      "teacherName": "杨雪",
      "category": "REQUIRED",
      "cohortCode": "G06",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 14,
          "slotCode": "THU-P2",
          "dayOfWeek": 4,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        }
      ]
    }
  ]
}
```

### 8.3 D2-05 全量第 3 页：page=3&pageSize=5 -> 2 个班 M07,M08；合并三页 12 个不同主键

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=3&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-a2ee625d-0020`
- 响应体：

```json
{
  "page": 3,
  "pageSize": 5,
  "total": 12,
  "totalPages": 3,
  "items": [
    {
      "id": 7,
      "termCode": "T26F",
      "code": "M07",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T07",
      "teacherName": "赵强",
      "category": "REQUIRED",
      "cohortCode": "G07",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 15,
          "slotCode": "THU-P3",
          "dayOfWeek": 4,
          "periodCode": "P3",
          "startTime": "14:00",
          "endTime": "15:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 8,
      "termCode": "T26F",
      "code": "M08",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T08",
      "teacherName": "黄丽",
      "category": "REQUIRED",
      "cohortCode": "G08",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 16,
          "slotCode": "THU-P4",
          "dayOfWeek": 4,
          "periodCode": "P4",
          "startTime": "16:10",
          "endTime": "17:50",
          "penalty": 0
        }
      ]
    }
  ]
}
```

### 8.4 D2-05 周二筛选：weekday=2&pageSize=5 -> total=4，E01 仍完整带周二、周三两条候选

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?weekday=2&page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-2e5ef4ce-0021`
- 响应体：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 4,
  "totalPages": 1,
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
        {
          "slotId": 6,
          "slotCode": "TUE-P2",
          "dayOfWeek": 2,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        },
        {
          "slotId": 10,
          "slotCode": "WED-P2",
          "dayOfWeek": 3,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 1
        }
      ]
    },
    {
      "id": 17,
      "termCode": "T26F",
      "code": "E02",
      "courseCode": "C201",
      "courseName": "数据库实验",
      "credits": 3,
      "teacherNo": "T10",
      "teacherName": "吴婷",
      "category": "ELECTIVE",
      "cohortCode": null,
      "capacity": 30,
      "takenCount": 0,
      "roomType": "LAB",
      "candidates": [
        {
          "slotId": 7,
          "slotCode": "TUE-P3",
          "dayOfWeek": 2,
          "periodCode": "P3",
          "startTime": "14:00",
          "endTime": "15:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 18,
      "termCode": "T26F",
      "code": "E03",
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
        {
          "slotId": 6,
          "slotCode": "TUE-P2",
          "dayOfWeek": 2,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        }
      ]
    },
    {
      "id": 19,
      "termCode": "T26F",
      "code": "E04",
      "courseCode": "C203",
      "courseName": "软件工程",
      "credits": 3,
      "teacherNo": "T12",
      "teacherName": "孙悦",
      "category": "ELECTIVE",
      "cohortCode": null,
      "capacity": 30,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 5,
          "slotCode": "TUE-P1",
          "dayOfWeek": 2,
          "periodCode": "P1",
          "startTime": "08:00",
          "endTime": "09:40",
          "penalty": 0
        }
      ]
    }
  ]
}
```

### 8.5 D2-05 周三筛选：weekday=3 -> 仅 E01，两条候选罚分依次 0、1

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?weekday=3&page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-fd2a6ddc-0022`
- 响应体：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 1,
  "totalPages": 1,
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
        {
          "slotId": 6,
          "slotCode": "TUE-P2",
          "dayOfWeek": 2,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        },
        {
          "slotId": 10,
          "slotCode": "WED-P2",
          "dayOfWeek": 3,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 1
        }
      ]
    }
  ]
}
```

### 8.6 单独筛选：keyword=数据库 -> total=2（E01,E02）

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?keyword=%E6%95%B0%E6%8D%AE%E5%BA%93&page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-ec730427-0023`
- 响应体：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 2,
  "totalPages": 1,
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
        {
          "slotId": 6,
          "slotCode": "TUE-P2",
          "dayOfWeek": 2,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        },
        {
          "slotId": 10,
          "slotCode": "WED-P2",
          "dayOfWeek": 3,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 1
        }
      ]
    },
    {
      "id": 17,
      "termCode": "T26F",
      "code": "E02",
      "courseCode": "C201",
      "courseName": "数据库实验",
      "credits": 3,
      "teacherNo": "T10",
      "teacherName": "吴婷",
      "category": "ELECTIVE",
      "cohortCode": null,
      "capacity": 30,
      "takenCount": 0,
      "roomType": "LAB",
      "candidates": [
        {
          "slotId": 7,
          "slotCode": "TUE-P3",
          "dayOfWeek": 2,
          "periodCode": "P3",
          "startTime": "14:00",
          "endTime": "15:40",
          "penalty": 0
        }
      ]
    }
  ]
}
```

### 8.7 单独筛选：teacherId=T09 -> total=1（E01）

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?teacherId=T09&page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-d0b22cdf-0024`
- 响应体：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 1,
  "totalPages": 1,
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
        {
          "slotId": 6,
          "slotCode": "TUE-P2",
          "dayOfWeek": 2,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        },
        {
          "slotId": 10,
          "slotCode": "WED-P2",
          "dayOfWeek": 3,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 1
        }
      ]
    }
  ]
}
```

### 8.8 单独筛选：cohortId=G01 -> total=1（M01）

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?cohortId=G01&page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-e6ca1dda-0025`
- 响应体：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 1,
  "totalPages": 1,
  "items": [
    {
      "id": 1,
      "termCode": "T26F",
      "code": "M01",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T01",
      "teacherName": "王伟",
      "category": "REQUIRED",
      "cohortCode": "G01",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 1,
          "slotCode": "MON-P1",
          "dayOfWeek": 1,
          "periodCode": "P1",
          "startTime": "08:00",
          "endTime": "09:40",
          "penalty": 0
        }
      ]
    }
  ]
}
```

### 8.9 组合筛选：keyword=数据库 + teacherId=T09 -> total=1（E01）

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?keyword=%E6%95%B0%E6%8D%AE%E5%BA%93&teacherId=T09&page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-75fd7a7f-0026`
- 响应体：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 1,
  "totalPages": 1,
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
        {
          "slotId": 6,
          "slotCode": "TUE-P2",
          "dayOfWeek": 2,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 0
        },
        {
          "slotId": 10,
          "slotCode": "WED-P2",
          "dayOfWeek": 3,
          "periodCode": "P2",
          "startTime": "10:00",
          "endTime": "11:40",
          "penalty": 1
        }
      ]
    }
  ]
}
```

### 8.10 组合筛选：cohortId=G01 + weekday=1 -> total=1（M01）

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?cohortId=G01&weekday=1&page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-e60677e1-0027`
- 响应体：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 1,
  "totalPages": 1,
  "items": [
    {
      "id": 1,
      "termCode": "T26F",
      "code": "M01",
      "courseCode": "C101",
      "courseName": "高等数学",
      "credits": 2,
      "teacherNo": "T01",
      "teacherName": "王伟",
      "category": "REQUIRED",
      "cohortCode": "G01",
      "capacity": 25,
      "takenCount": 0,
      "roomType": "NORMAL",
      "candidates": [
        {
          "slotId": 1,
          "slotCode": "MON-P1",
          "dayOfWeek": 1,
          "periodCode": "P1",
          "startTime": "08:00",
          "endTime": "09:40",
          "penalty": 0
        }
      ]
    }
  ]
}
```

### 8.11 组合空结果：cohortId=G01 + weekday=2 -> total=0、items=[]

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?cohortId=G01&weekday=2&page=1&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-eeaa4f64-0028`
- 响应体：

```json
{
  "page": 1,
  "pageSize": 5,
  "total": 0,
  "totalPages": 0,
  "items": []
}
```

### 8.12 自选边界：翻到第 4 页（page=4&pageSize=5）-> total=12、items=[]

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=4&pageSize=5` -> HTTP 200（OK），断言全部通过，`X-Request-Id: req-84deb796-0029`
- 响应体：

```json
{
  "page": 4,
  "pageSize": 5,
  "total": 12,
  "totalPages": 3,
  "items": []
}
```

### 8.13 反例：weekday=0 -> 400 INVALID_FIELD field=weekday

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?weekday=0&page=1&pageSize=5` -> HTTP 400（Bad Request），断言全部通过，`X-Request-Id: req-f5cbf3b8-0030`
- 响应体：

```json
{
  "code": "INVALID_FIELD",
  "message": "星期取值必须在 1 到 5 之间",
  "requestId": "req-f5cbf3b8-0030",
  "field": "weekday"
}
```

### 8.14 反例：page=0 -> 400 INVALID_FIELD field=page

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=0&pageSize=5` -> HTTP 400（Bad Request），断言全部通过，`X-Request-Id: req-59c35273-0031`
- 响应体：

```json
{
  "code": "INVALID_FIELD",
  "message": "页码必须从 1 开始",
  "requestId": "req-59c35273-0031",
  "field": "page"
}
```

### 8.15 反例：page=abc（类型不匹配）-> 400 field=page

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=abc` -> HTTP 400（Bad Request），断言全部通过，`X-Request-Id: req-0b2645ea-0032`
- 响应体：

```json
{
  "code": "INVALID_FIELD",
  "message": "Failed to convert property value of type 'java.lang.String' to required type 'java.lang.Integer' for property 'page'; For input string: \"abc\"",
  "requestId": "req-0b2645ea-0032",
  "field": "page"
}
```

### 8.16 反例：pageSize=101 -> 400 field=pageSize

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?pageSize=101` -> HTTP 400（Bad Request），断言全部通过，`X-Request-Id: req-7e786b8d-0033`
- 响应体：

```json
{
  "code": "INVALID_FIELD",
  "message": "每页数量不能超过 100",
  "requestId": "req-7e786b8d-0033",
  "field": "pageSize"
}
```

### 8.17 权限：教师 GET 列表 -> 403

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=1&pageSize=5` -> HTTP 403（Forbidden），断言全部通过，`X-Request-Id: req-cadee70c-0034`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "权限不足：该接口仅允许教务员（ADMIN）访问",
  "requestId": "req-cadee70c-0034"
}
```

### 8.18 权限：学生 GET 列表 -> 403

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=1&pageSize=5` -> HTTP 403（Forbidden），断言全部通过，`X-Request-Id: req-32933415-0035`
- 响应体：

```json
{
  "code": "FORBIDDEN",
  "message": "权限不足：该接口仅允许教务员（ADMIN）访问",
  "requestId": "req-32933415-0035"
}
```


## 09-anonymous · 主线 scheduler_day02_main：匿名访问（独立全新会话）

- 请求：1（失败 0）；断言：1（失败 0）

### 9.1 匿名 GET 教学班列表 -> 401 UNAUTHORIZED

- `GET http://127.0.0.1:18081/api/terms/T26F/sections?page=1&pageSize=5` -> HTTP 401（Unauthorized），断言全部通过，`X-Request-Id: req-654d612a-0036`
- 响应体：

```json
{
  "code": "UNAUTHORIZED",
  "message": "未认证：请先登录或提供有效的 HTTP Basic 凭据",
  "requestId": "req-654d612a-0036"
}
```


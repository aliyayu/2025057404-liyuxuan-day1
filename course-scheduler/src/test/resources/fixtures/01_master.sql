-- =====================================================================
-- 01_master.sql（仅测试造数使用）
-- 基础主数据：学期、教室、课程、先修关系、教师、T26F 的 20 个周时段
-- 依赖：已执行 V1__init_schema.sql
-- =====================================================================

-- 学期：T26S 上学期（已结束、输入已冻结），T26F 本学期（准备中、未冻结）
INSERT INTO term (term_code, name, start_date, weeks, phase, frozen)
VALUES ('T26S', '2026 春季学期', '2026-02-23', 16, 'CLOSED', 1),
       ('T26F', '2026 秋季学期', '2026-09-07', 16, 'PREPARING', 0);

-- 5 间教室：东区 3 间、西区 2 间
INSERT INTO room (campus, room_no, room_type, capacity)
VALUES ('东区', 'E101', 'NORMAL', 60),
       ('东区', 'E102', 'NORMAL', 30),
       ('东区', 'E201', 'LAB', 40),
       ('西区', 'W101', 'NORMAL', 60),
       ('西区', 'W201', 'LAB', 30);

-- 课程：C100 为上学期已修课程，其余为本学期开设课程
INSERT INTO course (course_code, name, credits)
VALUES ('C100', '高等数学（上）', 2),
       ('C101', '高等数学', 2),
       ('C201', '数据库实验', 3),
       ('C202', '计算机网络', 3),
       ('C203', '软件工程', 3);

-- 先修关系：C201 的唯一直接先修课为 C100，其他课程无先修
INSERT INTO course_prerequisite (course_id, prerequisite_course_id)
SELECT c.id, p.id
FROM course c
         JOIN course p ON p.course_code = 'C100'
WHERE c.course_code = 'C201';

-- 教师 T01-T12
INSERT INTO teacher (teacher_no, name)
VALUES ('T01', '王伟'),
       ('T02', '李静'),
       ('T03', '张磊'),
       ('T04', '刘芳'),
       ('T05', '陈杰'),
       ('T06', '杨雪'),
       ('T07', '赵强'),
       ('T08', '黄丽'),
       ('T09', '周涛'),
       ('T10', '吴婷'),
       ('T11', '徐鹏'),
       ('T12', '孙悦');

-- T26F 周一至周五 × P1-P4，共 20 个时段（显式列出，便于逐条核对）
INSERT INTO slot (term_id, slot_code, day_of_week, period_code, start_time, end_time)
SELECT t.id, x.slot_code, x.day_of_week, x.period_code, x.start_time, x.end_time
FROM term t
         JOIN (SELECT 'MON-P1' AS slot_code, 1 AS day_of_week, 'P1' AS period_code, '08:00:00' AS start_time, '09:40:00' AS end_time
               UNION ALL SELECT 'MON-P2', 1, 'P2', '10:00:00', '11:40:00'
               UNION ALL SELECT 'MON-P3', 1, 'P3', '14:00:00', '15:40:00'
               UNION ALL SELECT 'MON-P4', 1, 'P4', '16:10:00', '17:50:00'
               UNION ALL SELECT 'TUE-P1', 2, 'P1', '08:00:00', '09:40:00'
               UNION ALL SELECT 'TUE-P2', 2, 'P2', '10:00:00', '11:40:00'
               UNION ALL SELECT 'TUE-P3', 2, 'P3', '14:00:00', '15:40:00'
               UNION ALL SELECT 'TUE-P4', 2, 'P4', '16:10:00', '17:50:00'
               UNION ALL SELECT 'WED-P1', 3, 'P1', '08:00:00', '09:40:00'
               UNION ALL SELECT 'WED-P2', 3, 'P2', '10:00:00', '11:40:00'
               UNION ALL SELECT 'WED-P3', 3, 'P3', '14:00:00', '15:40:00'
               UNION ALL SELECT 'WED-P4', 3, 'P4', '16:10:00', '17:50:00'
               UNION ALL SELECT 'THU-P1', 4, 'P1', '08:00:00', '09:40:00'
               UNION ALL SELECT 'THU-P2', 4, 'P2', '10:00:00', '11:40:00'
               UNION ALL SELECT 'THU-P3', 4, 'P3', '14:00:00', '15:40:00'
               UNION ALL SELECT 'THU-P4', 4, 'P4', '16:10:00', '17:50:00'
               UNION ALL SELECT 'FRI-P1', 5, 'P1', '08:00:00', '09:40:00'
               UNION ALL SELECT 'FRI-P2', 5, 'P2', '10:00:00', '11:40:00'
               UNION ALL SELECT 'FRI-P3', 5, 'P3', '14:00:00', '15:40:00'
               UNION ALL SELECT 'FRI-P4', 5, 'P4', '16:10:00', '17:50:00') x
WHERE t.term_code = 'T26F';
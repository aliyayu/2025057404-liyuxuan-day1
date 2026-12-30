-- =====================================================================
-- day03/01_four_sections.sql（仅测试造数使用）
-- Day3 任务1 第一步：只有四个教学班的测试库（冻结前副本，term.frozen = 0）
-- 依赖：V1__init_schema.sql、V2__solve_plan.sql 已执行，且库为空库
--
-- 数据摘要：
--   学期 T26F（PREPARING，未冻结）
--   教室 2 间，同在东区，初始各 40 座：E101 普通教室 NORMAL、E201 机房 LAB
--   教师 3 名：T01 张老师、T02 李老师、T03 王老师
--   行政班 2 个：G01 甲班（2 人）、G02 乙班（2 人）
--   课程 4 门：C301-C304，各开一个必修班 A/B/C/D（人数上限均为 40）
--   ！本脚本只造「冻结前」数据；冻结请调用 POST /api/terms/T26F/freeze 或执行 02_freeze.sql
-- =====================================================================

INSERT INTO term (term_code, name, start_date, weeks, phase, frozen)
VALUES ('T26F', '2026 秋季学期', '2026-09-07', 16, 'PREPARING', 0);

-- 两间教室在同一校区（东区），初始各有 40 个座位：E101 普通教室、E201 机房
INSERT INTO room (campus, room_no, room_type, capacity)
VALUES ('东区', 'E101', 'NORMAL', 40),
       ('东区', 'E201', 'LAB', 40);

-- 教师：张（A/B）、李（C）、王（D）
INSERT INTO teacher (teacher_no, name)
VALUES ('T01', '张老师'),
       ('T02', '李老师'),
       ('T03', '王老师');

-- 四门不同课程，每门开一个必修班
INSERT INTO course (course_code, name, credits)
VALUES ('C301', '算法设计基础', 3),
       ('C302', '操作系统原理', 3),
       ('C303', '计算机网络实践', 3),
       ('C304', '软件工程导论', 3);

-- 两个行政班：G01 甲班、G02 乙班
INSERT INTO cohort (term_id, cohort_code, name)
SELECT t.id, 'G01', '甲班' FROM term t WHERE t.term_code = 'T26F';
INSERT INTO cohort (term_id, cohort_code, name)
SELECT t.id, 'G02', '乙班' FROM term t WHERE t.term_code = 'T26F';

-- 每个行政班 2 名学生，并建立本学期学籍（学分上限 22，足以覆盖两个必修班 6 学分）
INSERT INTO student (student_no, name, cohort_id)
SELECT s.student_no, s.name, c.id
FROM cohort c
         JOIN term t ON t.id = c.term_id AND t.term_code = 'T26F'
         JOIN (
             SELECT 'G01' AS cohort_code, 'D3S01' AS student_no, '甲班学生一' AS name
             UNION ALL SELECT 'G01', 'D3S02', '甲班学生二'
             UNION ALL SELECT 'G02', 'D3S03', '乙班学生一'
             UNION ALL SELECT 'G02', 'D3S04', '乙班学生二'
         ) s ON s.cohort_code = c.cohort_code;

INSERT INTO student_term (student_id, term_id, credit_limit)
SELECT st.id, t.id, 22
FROM student st
         JOIN term t ON t.term_code = 'T26F'
WHERE st.student_no LIKE 'D3S%';

-- 周一 P1 08:00-09:40、P2 10:00-11:40、P3 14:00-15:40
INSERT INTO slot (term_id, slot_code, day_of_week, period_code, start_time, end_time)
SELECT t.id, x.slot_code, 1, x.period_code, x.start_time, x.end_time
FROM term t
         JOIN (
             SELECT 'MON-P1' AS slot_code, 'P1' AS period_code, '08:00:00' AS start_time, '09:40:00' AS end_time
             UNION ALL SELECT 'MON-P2', 'P2', '10:00:00', '11:40:00'
             UNION ALL SELECT 'MON-P3', 'P3', '14:00:00', '15:40:00'
         ) x
WHERE t.term_code = 'T26F';

-- 四个必修教学班：A(张/甲/普通)、B(张/乙/机房)、C(李/甲/机房)、D(王/乙/普通)，上限均 40
INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'A', c.id, te.id, 'REQUIRED', co.id, 40, 0, 'NORMAL'
FROM term t, course c, teacher te, cohort co
WHERE t.term_code = 'T26F' AND c.course_code = 'C301' AND te.teacher_no = 'T01'
  AND co.term_id = t.id AND co.cohort_code = 'G01';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'B', c.id, te.id, 'REQUIRED', co.id, 40, 0, 'LAB'
FROM term t, course c, teacher te, cohort co
WHERE t.term_code = 'T26F' AND c.course_code = 'C302' AND te.teacher_no = 'T01'
  AND co.term_id = t.id AND co.cohort_code = 'G02';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'C', c.id, te.id, 'REQUIRED', co.id, 40, 0, 'LAB'
FROM term t, course c, teacher te, cohort co
WHERE t.term_code = 'T26F' AND c.course_code = 'C303' AND te.teacher_no = 'T02'
  AND co.term_id = t.id AND co.cohort_code = 'G01';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'D', c.id, te.id, 'REQUIRED', co.id, 40, 0, 'NORMAL'
FROM term t, course c, teacher te, cohort co
WHERE t.term_code = 'T26F' AND c.course_code = 'C304' AND te.teacher_no = 'T03'
  AND co.term_id = t.id AND co.cohort_code = 'G02';

-- 候选时段与罚分：A P1(0)/P2(1)/P3(4)；B P1(0)；C P2(0)/P3(5)；D P2(0)/P3(1)
INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, x.penalty
FROM (
    SELECT 'A' AS section_code, 'MON-P1' AS slot_code, 0 AS penalty
    UNION ALL SELECT 'A', 'MON-P2', 1
    UNION ALL SELECT 'A', 'MON-P3', 4
    UNION ALL SELECT 'B', 'MON-P1', 0
    UNION ALL SELECT 'C', 'MON-P2', 0
    UNION ALL SELECT 'C', 'MON-P3', 5
    UNION ALL SELECT 'D', 'MON-P2', 0
    UNION ALL SELECT 'D', 'MON-P3', 1
) x
         JOIN term t ON t.term_code = 'T26F'
         JOIN section sec ON sec.term_id = t.id AND sec.code = x.section_code
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = x.slot_code;
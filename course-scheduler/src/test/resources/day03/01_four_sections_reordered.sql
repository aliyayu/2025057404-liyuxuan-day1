-- =====================================================================
-- day03/01_four_sections_reordered.sql（仅测试造数使用，D3-01 输入顺序稳定性对照）
-- 与 01_four_sections.sql 数据完全等价，但故意把插入顺序整体倒过来：
--   教室 E201→E101、教师 T03→T01、课程 C304→C301、行政班 G02→G01、
--   时段 P3→P1、教学班 D→C→B→A、候选关系 D(P3,P2)…A(P3,P2,P1)。
-- 冻结后由 SolveInputLoader 加载，应得到与正序库一致的每班位置列表与最优课表。
-- =====================================================================

INSERT INTO term (term_code, name, start_date, weeks, phase, frozen)
VALUES ('T26F', '2026 秋季学期', '2026-09-07', 16, 'PREPARING', 0);

INSERT INTO room (campus, room_no, room_type, capacity)
VALUES ('东区', 'E201', 'LAB', 40),
       ('东区', 'E101', 'NORMAL', 40);

INSERT INTO teacher (teacher_no, name)
VALUES ('T03', '王老师'),
       ('T02', '李老师'),
       ('T01', '张老师');

INSERT INTO course (course_code, name, credits)
VALUES ('C304', '软件工程导论', 3),
       ('C303', '计算机网络实践', 3),
       ('C302', '操作系统原理', 3),
       ('C301', '算法设计基础', 3);

INSERT INTO cohort (term_id, cohort_code, name)
SELECT t.id, 'G02', '乙班' FROM term t WHERE t.term_code = 'T26F';
INSERT INTO cohort (term_id, cohort_code, name)
SELECT t.id, 'G01', '甲班' FROM term t WHERE t.term_code = 'T26F';

INSERT INTO student (student_no, name, cohort_id)
SELECT s.student_no, s.name, c.id
FROM cohort c
         JOIN term t ON t.id = c.term_id AND t.term_code = 'T26F'
         JOIN (
             SELECT 'G02' AS cohort_code, 'D3S04' AS student_no, '乙班学生二' AS name
             UNION ALL SELECT 'G02', 'D3S03', '乙班学生一'
             UNION ALL SELECT 'G01', 'D3S02', '甲班学生二'
             UNION ALL SELECT 'G01', 'D3S01', '甲班学生一'
         ) s ON s.cohort_code = c.cohort_code;

INSERT INTO student_term (student_id, term_id, credit_limit)
SELECT st.id, t.id, 22
FROM student st
         JOIN term t ON t.term_code = 'T26F'
WHERE st.student_no LIKE 'D3S%';

INSERT INTO slot (term_id, slot_code, day_of_week, period_code, start_time, end_time)
SELECT t.id, x.slot_code, 1, x.period_code, x.start_time, x.end_time
FROM term t
         JOIN (
             SELECT 'MON-P3' AS slot_code, 'P3' AS period_code, '14:00:00' AS start_time, '15:40:00' AS end_time
             UNION ALL SELECT 'MON-P2', 'P2', '10:00:00', '11:40:00'
             UNION ALL SELECT 'MON-P1', 'P1', '08:00:00', '09:40:00'
         ) x
WHERE t.term_code = 'T26F';

-- 教学班倒序插入：D、C、B、A（主键顺序与正序库相反）
INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'D', c.id, te.id, 'REQUIRED', co.id, 40, 0, 'NORMAL'
FROM term t, course c, teacher te, cohort co
WHERE t.term_code = 'T26F' AND c.course_code = 'C304' AND te.teacher_no = 'T03'
  AND co.term_id = t.id AND co.cohort_code = 'G02';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'C', c.id, te.id, 'REQUIRED', co.id, 40, 0, 'LAB'
FROM term t, course c, teacher te, cohort co
WHERE t.term_code = 'T26F' AND c.course_code = 'C303' AND te.teacher_no = 'T02'
  AND co.term_id = t.id AND co.cohort_code = 'G01';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'B', c.id, te.id, 'REQUIRED', co.id, 40, 0, 'LAB'
FROM term t, course c, teacher te, cohort co
WHERE t.term_code = 'T26F' AND c.course_code = 'C302' AND te.teacher_no = 'T01'
  AND co.term_id = t.id AND co.cohort_code = 'G02';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'A', c.id, te.id, 'REQUIRED', co.id, 40, 0, 'NORMAL'
FROM term t, course c, teacher te, cohort co
WHERE t.term_code = 'T26F' AND c.course_code = 'C301' AND te.teacher_no = 'T01'
  AND co.term_id = t.id AND co.cohort_code = 'G01';

-- 候选关系同样倒序插入：D 的两条 → C 的两条 → B → A 的三条
INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, x.penalty
FROM (
    SELECT 'D' AS section_code, 'MON-P3' AS slot_code, 1 AS penalty
    UNION ALL SELECT 'D', 'MON-P2', 0
    UNION ALL SELECT 'C', 'MON-P3', 5
    UNION ALL SELECT 'C', 'MON-P2', 0
    UNION ALL SELECT 'B', 'MON-P1', 0
    UNION ALL SELECT 'A', 'MON-P3', 4
    UNION ALL SELECT 'A', 'MON-P2', 1
    UNION ALL SELECT 'A', 'MON-P1', 0
) x
         JOIN term t ON t.term_code = 'T26F'
         JOIN section sec ON sec.term_id = t.id AND sec.code = x.section_code
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = x.slot_code;
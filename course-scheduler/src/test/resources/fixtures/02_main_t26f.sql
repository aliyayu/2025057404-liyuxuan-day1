-- =====================================================================
-- 02_main_t26f.sql（仅测试造数使用）
-- T26F 主线数据：行政班、学生、学籍、历史成绩、教学班、候选时段
-- 依赖：01_master.sql
-- =====================================================================

-- 行政班 G01-G08：绑定 T26F 学期
INSERT INTO cohort (term_id, cohort_code, name)
WITH RECURSIVE seq(n) AS (SELECT 1
                          UNION ALL
                          SELECT n + 1
                          FROM seq
                          WHERE n < 8)
SELECT t.id, CONCAT('G', LPAD(seq.n, 2, '0')), CONCAT('2026级软件工程', seq.n, '班')
FROM seq
         JOIN term t ON t.term_code = 'T26F';

-- 学生 S001-S200：按学号顺序每 25 人一个行政班
INSERT INTO student (student_no, name, cohort_id)
WITH RECURSIVE seq(n) AS (SELECT 1
                          UNION ALL
                          SELECT n + 1
                          FROM seq
                          WHERE n < 200)
SELECT CONCAT('S', LPAD(seq.n, 3, '0')),
       CONCAT('学生', LPAD(seq.n, 3, '0')),
       c.id
FROM seq
         JOIN term t ON t.term_code = 'T26F'
         JOIN cohort c ON c.term_id = t.id
    AND c.cohort_code = CONCAT('G', LPAD(FLOOR((seq.n - 1) / 25) + 1, 2, '0'));

-- T26F 学籍：200 条，学分上限 22
INSERT INTO student_term (student_id, term_id, credit_limit)
SELECT s.id, t.id, 22
FROM student s
         JOIN term t ON t.term_code = 'T26F';

-- T26S 成绩：每人一条 C100 已发布成绩，均为 75 分
INSERT INTO grade (student_id, course_id, term_id, score, published)
SELECT s.id, c.id, t.id, 75.00, 1
FROM student s
         JOIN course c ON c.course_code = 'C100'
         JOIN term t ON t.term_code = 'T26S';

-- 必修教学班 M01-M08：C101 高等数学，T01-T08，依次绑定 G01-G08，容量 25，普通教室
INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
WITH RECURSIVE seq(n) AS (SELECT 1
                          UNION ALL
                          SELECT n + 1
                          FROM seq
                          WHERE n < 8)
SELECT t.id,
       CONCAT('M', LPAD(seq.n, 2, '0')),
       c.id,
       te.id,
       'REQUIRED',
       co.id,
       25,
       0,
       'NORMAL'
FROM seq
         JOIN term t ON t.term_code = 'T26F'
         JOIN course c ON c.course_code = 'C101'
         JOIN teacher te ON te.teacher_no = CONCAT('T', LPAD(seq.n, 2, '0'))
         JOIN cohort co ON co.term_id = t.id
    AND co.cohort_code = CONCAT('G', LPAD(seq.n, 2, '0'));

-- 选修教学班 E01-E04：绑定行政班为空，taken_count 初始为 0
INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'E01', c.id, te.id, 'ELECTIVE', NULL, 30, 0, 'LAB'
FROM term t, course c, teacher te
WHERE t.term_code = 'T26F' AND c.course_code = 'C201' AND te.teacher_no = 'T09';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'E02', c.id, te.id, 'ELECTIVE', NULL, 30, 0, 'LAB'
FROM term t, course c, teacher te
WHERE t.term_code = 'T26F' AND c.course_code = 'C201' AND te.teacher_no = 'T10';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'E03', c.id, te.id, 'ELECTIVE', NULL, 30, 0, 'NORMAL'
FROM term t, course c, teacher te
WHERE t.term_code = 'T26F' AND c.course_code = 'C202' AND te.teacher_no = 'T11';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'E04', c.id, te.id, 'ELECTIVE', NULL, 30, 0, 'NORMAL'
FROM term t, course c, teacher te
WHERE t.term_code = 'T26F' AND c.course_code = 'C203' AND te.teacher_no = 'T12';

-- 候选时段：共 13 条；仅 E01 的周三 P2 罚 1 分，其余为 0
INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M01'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'MON-P1'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M02'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'MON-P2'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M03'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'MON-P3'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M04'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'MON-P4'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M05'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'THU-P1'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M06'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'THU-P2'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M07'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'THU-P3'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M08'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'THU-P4'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'E01'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'TUE-P2'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 1
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'E01'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'WED-P2'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'E02'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'TUE-P3'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'E03'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'TUE-P2'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'E04'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'TUE-P1'
WHERE t.term_code = 'T26F';
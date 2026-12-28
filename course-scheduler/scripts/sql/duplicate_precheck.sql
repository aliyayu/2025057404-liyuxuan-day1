-- =====================================================================
-- duplicate_precheck.sql：任务 2 D1-02 唯一键预检（两个独立事务，只违反一个约束）
-- 用法：在测试库上按顺序执行；每段之间开新会话即可视为独立事务
-- =====================================================================

-- ---------- 预检 1：同一学期插入重复的教学班编码 E01 ----------
START TRANSACTION;
INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'E01', c.id, te.id, 'ELECTIVE', NULL, 30, 0, 'LAB'
FROM term t
         JOIN course c ON c.course_code = 'C201'
         JOIN teacher te ON te.teacher_no = 'T09'
WHERE t.term_code = 'T26F';
-- 预期：ERROR 1062 Duplicate entry 'T26F-E01' for key 'section.uk_section_term_code'
ROLLBACK;

-- ---------- 预检 2：给 E01 重复插入同一候选时段（周二 P2） ----------
START TRANSACTION;
INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'E01'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'TUE-P2'
WHERE t.term_code = 'T26F';
-- 预期：ERROR 1062 Duplicate entry 'xx-x' for key 'section_slot.uk_section_slot'
ROLLBACK;

-- ---------- 回滚后计数：教学班仍 12，候选仍 13 ----------
SELECT 'section' AS table_name, COUNT(*) AS row_count FROM section
UNION ALL
SELECT 'section_slot', COUNT(*) FROM section_slot;

-- ---------- 自选边界：向 section_slot 写入负罚分 ----------
START TRANSACTION;
INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, -1
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'E02'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'FRI-P1'
WHERE t.term_code = 'T26F';
-- 预期：ERROR 3819 Check constraint 'section_slot.chk_ss_penalty' is violated
ROLLBACK;

-- ---------- 自选边界：先修关系指向自己 ----------
START TRANSACTION;
INSERT INTO course_prerequisite (course_id, prerequisite_course_id)
SELECT id, id FROM course WHERE course_code = 'C101';
-- 预期：ERROR 3819 Check constraint 'course_prerequisite.chk_prereq_not_self' is violated
ROLLBACK;
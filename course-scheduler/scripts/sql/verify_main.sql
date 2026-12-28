-- =====================================================================
-- verify_main.sql：T26F 主线数据核对（只读）
-- 用法：mysql --default-character-set=utf8mb4 -u <user> -p <db> < verify_main.sql
-- 每一行输出一项核对：expected=预期值，actual=实际值，passed=1 表示一致
-- =====================================================================
SELECT DATABASE() AS current_database, VERSION() AS server_version;

SELECT 'T26F 学籍数(student_term)' AS check_item, '200' AS expected, CAST(COUNT(*) AS CHAR) AS actual,
       IF(COUNT(*) = 200, 1, 0) AS passed
FROM student_term st JOIN term t ON t.id = st.term_id AND t.term_code = 'T26F'
UNION ALL
SELECT 'T26F 周时段数(slot)', '20', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 20, 1, 0)
FROM slot s JOIN term t ON t.id = s.term_id AND t.term_code = 'T26F'
UNION ALL
SELECT '教室数(room)', '5', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 5, 1, 0)
FROM room
UNION ALL
SELECT 'T26F 必修教学班数', '8', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 8, 1, 0)
FROM section sec JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
WHERE sec.category = 'REQUIRED'
UNION ALL
SELECT 'T26F 选修教学班数', '4', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 4, 1, 0)
FROM section sec JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
WHERE sec.category = 'ELECTIVE'
UNION ALL
SELECT 'T26F 选修班已选数均为 0', '4', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 4, 1, 0)
FROM section sec JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
WHERE sec.category = 'ELECTIVE' AND sec.taken_count = 0
UNION ALL
SELECT 'T26F 教学班总数', '12', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 12, 1, 0)
FROM section sec JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
UNION ALL
SELECT '候选关联总数(section_slot)', '13', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 13, 1, 0)
FROM section_slot ss JOIN section sec ON sec.id = ss.section_id
JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
UNION ALL
SELECT 'E01 候选数', '2', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 2, 1, 0)
FROM section_slot ss JOIN section sec ON sec.id = ss.section_id
JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
WHERE sec.code = 'E01'
UNION ALL
SELECT '其余 11 个教学班各 1 条候选', '11', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 11, 1, 0)
FROM (SELECT sec.id, COUNT(ss.id) AS cnt
      FROM section sec JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
      LEFT JOIN section_slot ss ON ss.section_id = sec.id
      WHERE sec.code <> 'E01'
      GROUP BY sec.id
      HAVING COUNT(ss.id) = 1) x
UNION ALL
SELECT '没有任何教学班缺少候选', '0', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 0, 1, 0)
FROM section sec JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
LEFT JOIN section_slot ss ON ss.section_id = sec.id
WHERE ss.id IS NULL
UNION ALL
SELECT '候选时段总罚分', '1', CAST(COALESCE(SUM(ss.penalty), 0) AS CHAR),
       IF(COALESCE(SUM(ss.penalty), 0) = 1, 1, 0)
FROM section_slot ss JOIN section sec ON sec.id = ss.section_id
JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
UNION ALL
SELECT 'T26S C100 成绩记录数', '200', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 200, 1, 0)
FROM grade g JOIN term t ON t.id = g.term_id AND t.term_code = 'T26S'
JOIN course c ON c.id = g.course_id AND c.course_code = 'C100'
UNION ALL
SELECT 'T26S C100 不同学生数', '200', CAST(COUNT(DISTINCT g.student_id) AS CHAR),
       IF(COUNT(DISTINCT g.student_id) = 200, 1, 0)
FROM grade g JOIN term t ON t.id = g.term_id AND t.term_code = 'T26S'
JOIN course c ON c.id = g.course_id AND c.course_code = 'C100'
UNION ALL
SELECT 'C100 成绩全部已发布', '200', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 200, 1, 0)
FROM grade g JOIN term t ON t.id = g.term_id AND t.term_code = 'T26S'
JOIN course c ON c.id = g.course_id AND c.course_code = 'C100'
WHERE g.published = 1
UNION ALL
SELECT 'C100 成绩全部为 75 分', '200', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 200, 1, 0)
FROM grade g JOIN term t ON t.id = g.term_id AND t.term_code = 'T26S'
JOIN course c ON c.id = g.course_id AND c.course_code = 'C100'
WHERE g.score = 75.00
UNION ALL
SELECT 'T26F 行政班数', '8', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 8, 1, 0)
FROM cohort co JOIN term t ON t.id = co.term_id AND t.term_code = 'T26F'
UNION ALL
SELECT '每个行政班均为 25 人(班级数)', '8', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 8, 1, 0)
FROM (SELECT co.id
      FROM cohort co JOIN term t ON t.id = co.term_id AND t.term_code = 'T26F'
      JOIN student s ON s.cohort_id = co.id
      GROUP BY co.id
      HAVING COUNT(*) = 25) x
UNION ALL
SELECT 'S025 所在行政班', 'G01',
       (SELECT co.cohort_code FROM student s JOIN cohort co ON co.id = s.cohort_id
        WHERE s.student_no = 'S025'),
       IF((SELECT co.cohort_code FROM student s JOIN cohort co ON co.id = s.cohort_id
           WHERE s.student_no = 'S025') = 'G01', 1, 0)
UNION ALL
SELECT 'S026 所在行政班', 'G02',
       (SELECT co.cohort_code FROM student s JOIN cohort co ON co.id = s.cohort_id
        WHERE s.student_no = 'S026'),
       IF((SELECT co.cohort_code FROM student s JOIN cohort co ON co.id = s.cohort_id
           WHERE s.student_no = 'S026') = 'G02', 1, 0)
UNION ALL
SELECT 'S200 所在行政班', 'G08',
       (SELECT co.cohort_code FROM student s JOIN cohort co ON co.id = s.cohort_id
        WHERE s.student_no = 'S200'),
       IF((SELECT co.cohort_code FROM student s JOIN cohort co ON co.id = s.cohort_id
           WHERE s.student_no = 'S200') = 'G08', 1, 0)
UNION ALL
SELECT '从 S001 经 G01 查到必修班', 'M01',
       (SELECT sec.code
        FROM student s
                 JOIN cohort co ON co.id = s.cohort_id
                 JOIN section sec ON sec.cohort_id = co.id AND sec.category = 'REQUIRED'
        WHERE s.student_no = 'S001'),
       IF((SELECT sec.code
           FROM student s
                    JOIN cohort co ON co.id = s.cohort_id
                    JOIN section sec ON sec.cohort_id = co.id AND sec.category = 'REQUIRED'
           WHERE s.student_no = 'S001') = 'M01', 1, 0)
UNION ALL
SELECT 'C201 教学班数', '2', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 2, 1, 0)
FROM section sec JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
JOIN course c ON c.id = sec.course_id AND c.course_code = 'C201'
UNION ALL
SELECT 'C201 候选时段行数(按班+时段)', '3', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 3, 1, 0)
FROM section sec JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
JOIN course c ON c.id = sec.course_id AND c.course_code = 'C201'
JOIN section_slot ss ON ss.section_id = sec.id
UNION ALL
SELECT '先修关系数(C201->C100)', '1', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 1, 1, 0)
FROM course_prerequisite cp
WHERE cp.course_id = (SELECT id FROM course WHERE course_code = 'C201')
  AND cp.prerequisite_course_id = (SELECT id FROM course WHERE course_code = 'C100')
UNION ALL
SELECT '自指先修关系数(应为 0)', '0', CAST(COUNT(*) AS CHAR), IF(COUNT(*) = 0, 1, 0)
FROM course_prerequisite WHERE course_id = prerequisite_course_id;
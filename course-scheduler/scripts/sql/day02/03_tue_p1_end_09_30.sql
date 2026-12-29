-- =====================================================================
-- day02/03_tue_p1_end_09_30.sql：D2-03 的 30 分钟边界变体（冻结前执行）
-- T26F 的 TUE-P1 结束时间由 09:40 调整为 09:30；
-- 与 T09 变体组合后，E04 结束 09:30、E01 于 10:00 开始，恰好 30 分钟，应通过。
-- =====================================================================

UPDATE slot sl
JOIN term t ON t.id = sl.term_id
SET sl.end_time = '09:30:00'
WHERE t.term_code = 'T26F' AND sl.slot_code = 'TUE-P1';

SELECT sl.slot_code, sl.day_of_week, sl.start_time, sl.end_time
FROM slot sl
         JOIN term t ON t.id = sl.term_id
WHERE t.term_code = 'T26F' AND sl.slot_code IN ('TUE-P1', 'TUE-P2')
ORDER BY sl.slot_code;
-- =====================================================================
-- day02/06_temp29_room.sql：D2-04「临时增加 29 座机房」变体（冻结前执行）
-- 只在 scheduler_day02_single 库中增加 TEMP29；主线库 scheduler_day02_main 不加入该教室。
-- =====================================================================

INSERT INTO room (campus, room_no, room_type, capacity)
VALUES ('东区', 'TEMP29', 'LAB', 29);

SELECT room_no, room_type, capacity
FROM room
WHERE room_no = 'TEMP29';
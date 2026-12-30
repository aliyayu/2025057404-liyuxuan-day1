-- =====================================================================
-- V2__solve_plan.sql
-- 高校智能排课系统 Day3：求解草稿方案表 plan 与方案明细表 plan_item（MySQL 8）
-- 说明：
--   1. 主表保存方案主键、学期、状态和总罚分；每条明细保存方案、教学班、时段和教室；
--   2. 同一学期允许保留多份草稿，两个不同方案可以包含同一个教学班，因此本版不建
--      「方案内教学班唯一」约束，留到第 4 天与发布流程一起处理；
--   3. 方案状态本版只允许 DRAFT（OPTIMAL 是求解结论，不是方案状态）。
-- =====================================================================

CREATE TABLE plan (
    id            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '方案主键',
    term_id       BIGINT      NOT NULL COMMENT '所属学期',
    status        VARCHAR(16) NOT NULL COMMENT '方案状态：DRAFT 草稿',
    total_penalty INT         NOT NULL COMMENT '整张课表的总罚分（非负整数）',
    created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_plan_term (term_id),
    CONSTRAINT fk_plan_term FOREIGN KEY (term_id) REFERENCES term (id),
    CONSTRAINT chk_plan_status CHECK (status IN ('DRAFT')),
    CONSTRAINT chk_plan_total_penalty CHECK (total_penalty >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排课草稿方案（主表）';

CREATE TABLE plan_item (
    id         BIGINT NOT NULL AUTO_INCREMENT COMMENT '方案明细主键',
    plan_id    BIGINT NOT NULL COMMENT '所属方案',
    section_id BIGINT NOT NULL COMMENT '教学班主键',
    slot_id    BIGINT NOT NULL COMMENT '时段主键',
    room_id    BIGINT NOT NULL COMMENT '教室主键',
    PRIMARY KEY (id),
    KEY idx_plan_item_plan (plan_id),
    KEY idx_plan_item_section (section_id),
    KEY idx_plan_item_slot (slot_id),
    KEY idx_plan_item_room (room_id),
    CONSTRAINT fk_plan_item_plan FOREIGN KEY (plan_id) REFERENCES plan (id),
    CONSTRAINT fk_plan_item_section FOREIGN KEY (section_id) REFERENCES section (id),
    CONSTRAINT fk_plan_item_slot FOREIGN KEY (slot_id) REFERENCES slot (id),
    CONSTRAINT fk_plan_item_room FOREIGN KEY (room_id) REFERENCES room (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排课草稿方案明细（教学班-时段-教室）';
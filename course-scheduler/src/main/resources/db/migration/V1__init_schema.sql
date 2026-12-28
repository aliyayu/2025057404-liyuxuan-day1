-- =====================================================================
-- V1__init_schema.sql
-- 高校智能排课系统 Day1 教务建模初始结构（MySQL 8）
-- 只包含建表语句；T26F 主线数据在 src/test/resources/fixtures/ 下维护
-- =====================================================================

CREATE TABLE term (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '学期主键',
    term_code   VARCHAR(16)  NOT NULL COMMENT '学期业务编码，如 T26S/T26F',
    name        VARCHAR(64)  NOT NULL COMMENT '学期名称',
    start_date  DATE         NOT NULL COMMENT '学期第一周周一日期',
    weeks       INT          NOT NULL COMMENT '教学周数',
    phase       VARCHAR(16)  NOT NULL COMMENT '阶段：PREPARING(准备中)/CLOSED(已结束)',
    frozen      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '排课输入冻结标志：0 未冻结 1 已冻结',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_term_code (term_code),
    CONSTRAINT chk_term_weeks CHECK (weeks > 0),
    CONSTRAINT chk_term_phase CHECK (phase IN ('PREPARING', 'CLOSED')),
    CONSTRAINT chk_term_frozen CHECK (frozen IN (0, 1))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '学期';

CREATE TABLE room (
    id        BIGINT      NOT NULL AUTO_INCREMENT COMMENT '教室主键',
    campus    VARCHAR(32) NOT NULL COMMENT '校区',
    room_no   VARCHAR(16) NOT NULL COMMENT '房号',
    room_type VARCHAR(16) NOT NULL COMMENT '教室类型：NORMAL 普通教室 / LAB 机房',
    capacity  INT         NOT NULL COMMENT '座位数，正整数',
    PRIMARY KEY (id),
    UNIQUE KEY uk_room_campus_no (campus, room_no),
    CONSTRAINT chk_room_type CHECK (room_type IN ('NORMAL', 'LAB')),
    CONSTRAINT chk_room_capacity CHECK (capacity > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '教室';

CREATE TABLE slot (
    id           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '时段主键',
    term_id      BIGINT      NOT NULL COMMENT '所属学期',
    slot_code    VARCHAR(16) NOT NULL COMMENT '时段业务编码，如 MON-P1/FRI-P2',
    day_of_week  TINYINT     NOT NULL COMMENT '星期：1=周一 … 5=周五',
    period_code  VARCHAR(8)  NOT NULL COMMENT '节次：P1-P4',
    start_time   TIME        NOT NULL COMMENT '开始时间',
    end_time     TIME        NOT NULL COMMENT '结束时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_slot_term_code (term_id, slot_code),
    UNIQUE KEY uk_slot_term_day_period (term_id, day_of_week, period_code),
    CONSTRAINT fk_slot_term FOREIGN KEY (term_id) REFERENCES term (id),
    CONSTRAINT chk_slot_day CHECK (day_of_week BETWEEN 1 AND 5),
    CONSTRAINT chk_slot_time CHECK (start_time < end_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '周时段（按学期划分）';

CREATE TABLE cohort (
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '行政班主键',
    term_id     BIGINT      NOT NULL COMMENT '所属学期',
    cohort_code VARCHAR(16) NOT NULL COMMENT '行政班编码，如 G01',
    name        VARCHAR(64) NOT NULL COMMENT '行政班名称',
    PRIMARY KEY (id),
    UNIQUE KEY uk_cohort_term_code (term_id, cohort_code),
    CONSTRAINT fk_cohort_term FOREIGN KEY (term_id) REFERENCES term (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '行政班';

CREATE TABLE student (
    id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '学生主键',
    student_no VARCHAR(16) NOT NULL COMMENT '学号，如 S001',
    name       VARCHAR(32) NOT NULL COMMENT '姓名',
    cohort_id  BIGINT      NOT NULL COMMENT '所属行政班（每人只属于一个行政班）',
    PRIMARY KEY (id),
    UNIQUE KEY uk_student_no (student_no),
    KEY idx_student_cohort (cohort_id),
    CONSTRAINT fk_student_cohort FOREIGN KEY (cohort_id) REFERENCES cohort (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '学生';

CREATE TABLE student_term (
    id           BIGINT NOT NULL AUTO_INCREMENT COMMENT '学籍主键',
    student_id   BIGINT NOT NULL COMMENT '学生',
    term_id      BIGINT NOT NULL COMMENT '学期',
    credit_limit INT    NOT NULL COMMENT '本学期学分上限',
    PRIMARY KEY (id),
    UNIQUE KEY uk_student_term (student_id, term_id),
    CONSTRAINT fk_student_term_student FOREIGN KEY (student_id) REFERENCES student (id),
    CONSTRAINT fk_student_term_term FOREIGN KEY (term_id) REFERENCES term (id),
    CONSTRAINT chk_student_term_limit CHECK (credit_limit > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '学籍（学生-学期）';

CREATE TABLE course (
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '课程主键',
    course_code VARCHAR(16) NOT NULL COMMENT '课程编码，如 C201',
    name        VARCHAR(64) NOT NULL COMMENT '课程名称',
    credits     INT         NOT NULL COMMENT '学分，正整数',
    PRIMARY KEY (id),
    UNIQUE KEY uk_course_code (course_code),
    CONSTRAINT chk_course_credits CHECK (credits > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '课程（培养方案中的课程本体，不是具体开课）';

CREATE TABLE course_prerequisite (
    course_id              BIGINT NOT NULL COMMENT '课程',
    prerequisite_course_id BIGINT NOT NULL COMMENT '直接先修课程',
    PRIMARY KEY (course_id, prerequisite_course_id),
    KEY idx_prereq_pre (prerequisite_course_id),
    CONSTRAINT fk_prereq_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT fk_prereq_pre FOREIGN KEY (prerequisite_course_id) REFERENCES course (id),
    CONSTRAINT chk_prereq_not_self CHECK (course_id <> prerequisite_course_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '课程直接先修关系（拒绝重复与自指）';

CREATE TABLE teacher (
    id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '教师主键',
    teacher_no VARCHAR(16) NOT NULL COMMENT '教师工号，如 T09',
    name       VARCHAR(32) NOT NULL COMMENT '姓名',
    PRIMARY KEY (id),
    UNIQUE KEY uk_teacher_no (teacher_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '教师';

CREATE TABLE grade (
    id        BIGINT       NOT NULL AUTO_INCREMENT COMMENT '成绩主键',
    student_id BIGINT      NOT NULL COMMENT '学生',
    course_id BIGINT       NOT NULL COMMENT '课程',
    term_id   BIGINT       NOT NULL COMMENT '修读学期',
    score     DECIMAL(5, 2) NOT NULL COMMENT '成绩（0-100）',
    published TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否已发布：0 否 1 是',
    PRIMARY KEY (id),
    UNIQUE KEY uk_grade_student_course_term (student_id, course_id, term_id),
    KEY idx_grade_term (term_id),
    KEY idx_grade_course (course_id),
    CONSTRAINT fk_grade_student FOREIGN KEY (student_id) REFERENCES student (id),
    CONSTRAINT fk_grade_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT fk_grade_term FOREIGN KEY (term_id) REFERENCES term (id),
    CONSTRAINT chk_grade_score CHECK (score >= 0 AND score <= 100),
    CONSTRAINT chk_grade_published CHECK (published IN (0, 1))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '跨学期成绩记录';

CREATE TABLE section (
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '教学班主键',
    term_id     BIGINT      NOT NULL COMMENT '开设学期',
    code        VARCHAR(16) NOT NULL COMMENT '教学班编码（学期内唯一），如 E01/M01',
    course_id   BIGINT      NOT NULL COMMENT '课程',
    teacher_id  BIGINT      NOT NULL COMMENT '授课教师',
    category    VARCHAR(16) NOT NULL COMMENT '类别：REQUIRED 必修 / ELECTIVE 选修',
    cohort_id   BIGINT      NULL COMMENT '绑定行政班；必修班必填，选修班必须为空',
    capacity    INT         NOT NULL COMMENT '人数上限，正整数；必修班不得小于行政班人数',
    taken_count INT         NOT NULL DEFAULT 0 COMMENT '已选人数；选修班创建时由服务端置 0',
    room_type   VARCHAR(16) NOT NULL COMMENT '要求的教室类型：NORMAL/LAB',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_section_term_code (term_id, code),
    KEY idx_section_course (course_id),
    KEY idx_section_teacher (teacher_id),
    KEY idx_section_cohort (cohort_id),
    CONSTRAINT fk_section_term FOREIGN KEY (term_id) REFERENCES term (id),
    CONSTRAINT fk_section_course FOREIGN KEY (course_id) REFERENCES course (id),
    CONSTRAINT fk_section_teacher FOREIGN KEY (teacher_id) REFERENCES teacher (id),
    CONSTRAINT fk_section_cohort FOREIGN KEY (cohort_id) REFERENCES cohort (id),
    CONSTRAINT chk_section_category CHECK (category IN ('REQUIRED', 'ELECTIVE')),
    CONSTRAINT chk_section_capacity CHECK (capacity > 0),
    CONSTRAINT chk_section_taken CHECK (taken_count >= 0),
    CONSTRAINT chk_section_room_type CHECK (room_type IN ('NORMAL', 'LAB')),
    CONSTRAINT chk_section_cohort_rule CHECK (
        (category = 'REQUIRED' AND cohort_id IS NOT NULL)
        OR (category = 'ELECTIVE' AND cohort_id IS NULL)
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '教学班（一门课在某一学期的一次具体开课）';

CREATE TABLE section_slot (
    id         BIGINT NOT NULL AUTO_INCREMENT COMMENT '候选时段主键',
    section_id BIGINT NOT NULL COMMENT '教学班',
    slot_id    BIGINT NOT NULL COMMENT '候选时段',
    penalty    INT    NOT NULL DEFAULT 0 COMMENT '该候选的罚分，非负整数',
    PRIMARY KEY (id),
    UNIQUE KEY uk_section_slot (section_id, slot_id),
    KEY idx_ss_slot (slot_id),
    CONSTRAINT fk_ss_section FOREIGN KEY (section_id) REFERENCES section (id),
    CONSTRAINT fk_ss_slot FOREIGN KEY (slot_id) REFERENCES slot (id),
    CONSTRAINT chk_ss_penalty CHECK (penalty >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '教学班候选时段（与教学班一对多）';
-- ============================================================
-- 智学伴 EduMate 数据库脚本（MySQL 8 / H2 兼容）
-- 文档编号：EduMate-DB-V1.0
-- 说明：使用标准 SQL 与 MySQL 方言子集，H2 以 MODE=MySQL 运行，
--       生产环境按 db/mysql-init.sql 执行同一份脚本即可。
-- ============================================================

-- 1. 账号
CREATE TABLE IF NOT EXISTS app_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(64) NOT NULL,
  password_hash VARCHAR(128) NOT NULL,
  name VARCHAR(64) NOT NULL,
  role VARCHAR(16) NOT NULL,
  phone VARCHAR(32),
  email VARCHAR(128),
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  last_login_at DATETIME,
  created_at DATETIME NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_username ON app_user(username);
CREATE INDEX IF NOT EXISTS idx_user_role ON app_user(role);

-- 2. 课程 / 班级 / 教师 / 学生
CREATE TABLE IF NOT EXISTS course (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(32) NOT NULL,
  name VARCHAR(128) NOT NULL,
  term VARCHAR(32),
  description VARCHAR(512),
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  created_at DATETIME NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_course_code ON course(code);

CREATE TABLE IF NOT EXISTS clazz (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(32) NOT NULL,
  name VARCHAR(128) NOT NULL,
  course_id BIGINT NOT NULL,
  grade VARCHAR(16),
  teacher_id BIGINT,
  created_at DATETIME NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_class_code ON clazz(code);

CREATE TABLE IF NOT EXISTS class_teacher (
  class_id BIGINT NOT NULL,
  teacher_id BIGINT NOT NULL,
  PRIMARY KEY (class_id, teacher_id)
);

CREATE TABLE IF NOT EXISTS teacher (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  teacher_no VARCHAR(32) NOT NULL,
  title VARCHAR(32),
  department VARCHAR(64)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_teacher_no ON teacher(teacher_no);

CREATE TABLE IF NOT EXISTS student (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  student_no VARCHAR(32) NOT NULL,
  name VARCHAR(64) NOT NULL,
  class_id BIGINT,
  phone VARCHAR(32),
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  created_at DATETIME NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_student_no ON student(student_no);
CREATE INDEX IF NOT EXISTS idx_student_class ON student(class_id);

-- 学生在修课程（一个学生可同时修多门课，对应不同班级与不同学科的学习数据）
CREATE TABLE IF NOT EXISTS student_course (
  student_id BIGINT NOT NULL,
  course_id BIGINT NOT NULL,
  class_id BIGINT,
  enrolled_at DATETIME NOT NULL,
  PRIMARY KEY (student_id, course_id)
);
CREATE INDEX IF NOT EXISTS idx_student_course_course ON student_course(course_id, class_id);

-- 3. 知识点 / 题目
CREATE TABLE IF NOT EXISTS knowledge_point (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  course_id BIGINT NOT NULL,
  code VARCHAR(32) NOT NULL,
  name VARCHAR(128) NOT NULL,
  parent_id BIGINT,
  prev_ids VARCHAR(255),
  weight DECIMAL(4,3) NOT NULL DEFAULT 0.500,
  level INT NOT NULL DEFAULT 1,
  description VARCHAR(1024)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_kp_code ON knowledge_point(course_id, code);

CREATE TABLE IF NOT EXISTS exercise (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  course_id BIGINT NOT NULL,
  kp_ids VARCHAR(255) NOT NULL,
  title VARCHAR(255) NOT NULL,
  type VARCHAR(16) NOT NULL,
  stem TEXT NOT NULL,
  options_json TEXT,
  answer VARCHAR(255) NOT NULL,
  solution TEXT,
  difficulty DECIMAL(3,2) NOT NULL DEFAULT 0.50,
  source VARCHAR(32) NOT NULL DEFAULT 'SEED',
  status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED',
  creator_id BIGINT,
  created_at DATETIME NOT NULL,
  updated_at DATETIME
);
CREATE INDEX IF NOT EXISTS idx_exercise_course ON exercise(course_id);

-- 4. 作答 / 掌握度
CREATE TABLE IF NOT EXISTS answer_record (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id BIGINT NOT NULL,
  exercise_id BIGINT NOT NULL,
  answer_text VARCHAR(512),
  is_correct TINYINT NOT NULL,
  duration_sec INT,
  submitted_at DATETIME NOT NULL,
  error_tag VARCHAR(32),
  valid_flag TINYINT NOT NULL DEFAULT 1,
  assignment_id BIGINT
);
CREATE INDEX IF NOT EXISTS idx_answer_student ON answer_record(student_id, submitted_at);
CREATE INDEX IF NOT EXISTS idx_answer_exercise ON answer_record(exercise_id);

CREATE TABLE IF NOT EXISTS mastery (
  student_id BIGINT NOT NULL,
  kp_id BIGINT NOT NULL,
  score DECIMAL(4,3) NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  correct_count INT NOT NULL DEFAULT 0,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (student_id, kp_id)
);

-- 掌握度每日快照：支撑"掌握度趋势"（学生 14 天 / 教师班级趋势）
CREATE TABLE IF NOT EXISTS mastery_daily (
  student_id BIGINT NOT NULL,
  kp_id BIGINT NOT NULL,
  snapshot_date DATE NOT NULL,
  score DECIMAL(4,3) NOT NULL,
  PRIMARY KEY (student_id, kp_id, snapshot_date)
);
CREATE INDEX IF NOT EXISTS idx_mastery_daily_date ON mastery_daily(snapshot_date);

-- 5. 推荐
CREATE TABLE IF NOT EXISTS recommendation (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id BIGINT NOT NULL,
  exercise_id BIGINT NOT NULL,
  score DECIMAL(6,5) NOT NULL,
  reason VARCHAR(255),
  strategy VARCHAR(32) NOT NULL,
  created_at DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_rec_student ON recommendation(student_id, created_at);

CREATE TABLE IF NOT EXISTS item_similarity (
  exercise_id BIGINT NOT NULL,
  similar_id BIGINT NOT NULL,
  score DECIMAL(6,5) NOT NULL,
  PRIMARY KEY (exercise_id, similar_id)
);

-- 5.1 学习路径任务（按天记录，用于跳过/完成状态）
CREATE TABLE IF NOT EXISTS path_task (
  student_id BIGINT NOT NULL,
  kp_id BIGINT NOT NULL,
  task_date DATE NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'TODO',
  skipped_count INT NOT NULL DEFAULT 0,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (student_id, kp_id, task_date)
);

-- 6. 答疑 / 模型版本
CREATE TABLE IF NOT EXISTS qa_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id BIGINT NOT NULL,
  exercise_id BIGINT,
  question TEXT NOT NULL,
  answer MEDIUMTEXT,
  mode VARCHAR(16) NOT NULL DEFAULT 'HINT',
  model_version VARCHAR(32),
  citations_json TEXT,
  helpful TINYINT,
  latency_ms INT,
  degraded TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_qa_student ON qa_log(student_id, created_at);

CREATE TABLE IF NOT EXISTS model_version (
  version VARCHAR(32) PRIMARY KEY,
  name VARCHAR(128) NOT NULL,
  base_model VARCHAR(64),
  rouge_l DECIMAL(5,4),
  human_score DECIMAL(4,2),
  status VARCHAR(16) NOT NULL DEFAULT 'EXPERIMENT',
  eval_json TEXT,
  trained_at DATETIME,
  created_at DATETIME NOT NULL
);

-- 7. 预警
CREATE TABLE IF NOT EXISTS academic_warning (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id BIGINT NOT NULL,
  class_id BIGINT NOT NULL,
  kp_id BIGINT,
  level VARCHAR(16) NOT NULL DEFAULT 'MEDIUM',
  reason VARCHAR(512) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  handled_by BIGINT,
  handled_at DATETIME,
  note VARCHAR(512),
  created_at DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_warning_class ON academic_warning(class_id, status);

CREATE TABLE IF NOT EXISTS warning_rule (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  class_id BIGINT NOT NULL,
  mastery_threshold DECIMAL(4,3) NOT NULL DEFAULT 0.400,
  missing_homework_count INT NOT NULL DEFAULT 2,
  auto_generate TINYINT NOT NULL DEFAULT 1,
  updated_at DATETIME NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_warning_rule_class ON warning_rule(class_id);

CREATE TABLE IF NOT EXISTS assignment (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  class_id BIGINT NOT NULL,
  title VARCHAR(255) NOT NULL,
  exercise_ids VARCHAR(1024),
  due_at DATETIME,
  created_by BIGINT,
  created_at DATETIME NOT NULL
);

CREATE TABLE IF NOT EXISTS submission (
  assignment_id BIGINT NOT NULL,
  student_id BIGINT NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  submitted_at DATETIME,
  score DECIMAL(5,2),
  answer_json TEXT,
  comment VARCHAR(255),
  graded_at DATETIME,
  PRIMARY KEY (assignment_id, student_id)
);

-- 8. 学习行为 / 通知
CREATE TABLE IF NOT EXISTS learning_activity (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id BIGINT NOT NULL,
  kp_id BIGINT,
  activity_type VARCHAR(32) NOT NULL,
  duration_sec INT NOT NULL DEFAULT 0,
  occurred_at DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_activity_student ON learning_activity(student_id, occurred_at);

CREATE TABLE IF NOT EXISTS notification (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  title VARCHAR(255) NOT NULL,
  content VARCHAR(1024),
  type VARCHAR(32) NOT NULL DEFAULT 'REMIND',
  read_flag TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_notify_user ON notification(user_id, read_flag);

-- 9. 备课草稿
CREATE TABLE IF NOT EXISTS prep_draft (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  teacher_id BIGINT NOT NULL,
  class_id BIGINT,
  kp_id BIGINT NOT NULL,
  title VARCHAR(255) NOT NULL,
  outline_json TEXT,
  exercises_json MEDIUMTEXT,
  params_json TEXT,
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  degraded TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL,
  published_at DATETIME
);

-- 10. 导入 / 审计 / 知识库
CREATE TABLE IF NOT EXISTS import_task (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  type VARCHAR(32) NOT NULL,
  file_name VARCHAR(255),
  total_rows INT NOT NULL DEFAULT 0,
  success_rows INT NOT NULL DEFAULT 0,
  failed_rows INT NOT NULL DEFAULT 0,
  skipped_rows INT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'RUNNING',
  errors_json TEXT,
  operator_id BIGINT,
  created_at DATETIME NOT NULL,
  finished_at DATETIME
);

CREATE TABLE IF NOT EXISTS audit_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT,
  username VARCHAR(64),
  role VARCHAR(16),
  action VARCHAR(64) NOT NULL,
  target VARCHAR(128),
  detail VARCHAR(1024),
  ip VARCHAR(64),
  created_at DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_audit_time ON audit_log(created_at);
CREATE INDEX IF NOT EXISTS idx_audit_action ON audit_log(action);

CREATE TABLE IF NOT EXISTS knowledge_base (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  course_id BIGINT NOT NULL,
  title VARCHAR(255) NOT NULL,
  chunk_no INT NOT NULL DEFAULT 1,
  content TEXT NOT NULL,
  tokens INT NOT NULL DEFAULT 0,
  source VARCHAR(64),
  created_at DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_kb_course ON knowledge_base(course_id);

-- 11. 数据质量 / 系统配置
CREATE TABLE IF NOT EXISTS data_quality (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  batch_no VARCHAR(32) NOT NULL,
  total_rows INT NOT NULL DEFAULT 0,
  valid_rows INT NOT NULL DEFAULT 0,
  missing_rows INT NOT NULL DEFAULT 0,
  duplicate_rows INT NOT NULL DEFAULT 0,
  abnormal_rows INT NOT NULL DEFAULT 0,
  report_json TEXT,
  created_at DATETIME NOT NULL
);

CREATE TABLE IF NOT EXISTS system_config (
  config_key VARCHAR(64) PRIMARY KEY,
  config_value VARCHAR(512),
  updated_at DATETIME NOT NULL
);

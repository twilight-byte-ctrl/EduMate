# -*- coding: utf-8 -*-
"""由 H2/MySQL 兼容的 schema.sql 生成 MySQL 8 建库建表脚本。"""
import io, re, os

src = io.open("backend/src/main/resources/schema.sql", encoding="utf-8").read()
body = re.sub(r"CREATE (UNIQUE )?INDEX IF NOT EXISTS", lambda m: "CREATE %sINDEX" % (m.group(1) or ""), src)
header = """-- ============================================================
-- 智学伴（EduMate）教育智能系统 · MySQL 8 建库建表脚本
-- 生成自 backend/src/main/resources/schema.sql（H2 兼容版）
-- 使用：mysql -uroot -p < sql/edumate_mysql.sql
-- 说明：脚本为首次初始化用；重复执行时 CREATE INDEX 会因索引已存在而报错，可忽略或先删库重建。
-- ============================================================

CREATE DATABASE IF NOT EXISTS edumate DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE edumate;
SET NAMES utf8mb4;

"""
os.makedirs("sql", exist_ok=True)
io.open("sql/edumate_mysql.sql", "w", encoding="utf-8", newline="\n").write(header + body)
print("tables:", len(re.findall(r"CREATE TABLE IF NOT EXISTS", body)))

yml = """spring:
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:mysql://127.0.0.1:3306/edumate?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai}
    username: ${SPRING_DATASOURCE_USERNAME:edumate}
    password: ${SPRING_DATASOURCE_PASSWORD:edumate}
    driver-class-name: com.mysql.cj.jdbc.Driver
    hikari:
      maximum-pool-size: 10
      minimum-idle: 2
  sql:
    init:
      mode: never          # 生产环境使用 sql/edumate_mysql.sql 手工建表
  h2:
    console:
      enabled: false

app:
  demo:
    seed-on-start: ${APP_DEMO_SEED_ON_START:false}
  etl:
    schedule-cron: ${APP_ETL_CRON:0 30 2 * * *}

logging:
  level:
    com.xuelian.edumate: INFO
"""
io.open("backend/src/main/resources/application-mysql.yml", "w", encoding="utf-8", newline="\n").write(yml)
print("yml ok")
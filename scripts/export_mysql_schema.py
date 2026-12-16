"""从 schema.sql 生成 MySQL 专用建表脚本（去掉第一段说明、索引去掉 IF NOT EXISTS，加建库头）。"""
import io
import re

root = r'E:\deepseekworkplace\软件开发实训\智学伴教育智能系统'
src = io.open(root + r'\backend\src\main\resources\schema.sql', encoding='utf-8').read()

# 去掉文件头注释块（到第一个 -- 1. 账号 之前）
body = src.split('-- 1. 账号', 1)[1]
body = '-- 1. 账号' + body
body = body.replace('CREATE INDEX IF NOT EXISTS', 'CREATE INDEX')
body = body.replace('CREATE UNIQUE INDEX IF NOT EXISTS', 'CREATE UNIQUE INDEX')

tables = re.findall(r'CREATE TABLE IF NOT EXISTS (\w+)', body)
print('tables', len(tables))

header = """-- ============================================================
-- 智学伴（EduMate）教育智能系统 · MySQL 8 建库建表脚本
-- 由 scripts/export_mysql_schema.py 从 backend/src/main/resources/schema.sql 生成，请勿手工修改
-- 使用：mysql -uroot -p < sql/edumate_mysql.sql（首次初始化）
-- 说明：重复执行时 CREATE INDEX 会因索引已存在报错，可加 --force 或用
--       scripts/start-mysql.ps1（只在库不存在时导入）。共 {n} 张表。
-- ============================================================

CREATE DATABASE IF NOT EXISTS edumate DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE edumate;
SET NAMES utf8mb4;

""".format(n=len(tables))

out = header + body.strip() + '\n'
io.open(root + r'\sql\edumate_mysql.sql', 'w', encoding='utf-8', newline='\n').write(out)
print('written', len(out), 'chars')

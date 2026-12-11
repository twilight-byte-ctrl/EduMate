# -*- coding: utf-8 -*-
"""生成《智学伴教育智能系统》答辩演示文稿。"""
from pptx import Presentation
from pptx.util import Inches, Pt, Emu
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from pptx.chart.data import CategoryChartData
from pptx.enum.chart import XL_CHART_TYPE, XL_LEGEND_POSITION

NAVY = RGBColor(0x1F, 0x3A, 0x5F)
NAVY_D = RGBColor(0x16, 0x2A, 0x45)
ORANGE = RGBColor(0xE8, 0x83, 0x3A)
LIGHT = RGBColor(0xEA, 0xF1, 0xF8)
GREY = RGBColor(0x5A, 0x6B, 0x7D)
WHITE = RGBColor(0xFF, 0xFF, 0xFF)
DARK = RGBColor(0x22, 0x2A, 0x35)
TEAL = RGBColor(0x2E, 0x8B, 0x8B)

FONT = "Microsoft YaHei"

prs = Presentation()
prs.slide_width = Inches(13.333)
prs.slide_height = Inches(7.5)
BLANK = prs.slide_layouts[6]


def txbox(slide, x, y, w, h, text, size=18, bold=False, color=DARK,
          align=PP_ALIGN.LEFT, anchor=MSO_ANCHOR.TOP, line_spacing=1.25,
          font=FONT):
    box = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = box.text_frame
    tf.word_wrap = True
    tf.vertical_anchor = anchor
    tf.margin_left = tf.margin_right = Emu(0)
    tf.margin_top = tf.margin_bottom = Emu(0)
    lines = text.split("\n")
    for i, line in enumerate(lines):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = align
        p.line_spacing = line_spacing
        r = p.add_run()
        r.text = line
        r.font.size = Pt(size)
        r.font.bold = bold
        r.font.color.rgb = color
        r.font.name = font
    return box


def rect(slide, x, y, w, h, fill, line=None, shape=MSO_SHAPE.ROUNDED_RECTANGLE,
         radius=0.06):
    shp = slide.shapes.add_shape(shape, Inches(x), Inches(y), Inches(w), Inches(h))
    shp.fill.solid()
    shp.fill.fore_color.rgb = fill
    if line is None:
        shp.line.fill.background()
    else:
        shp.line.color.rgb = line
        shp.line.width = Pt(1.0)
    shp.shadow.inherit = False
    if shape == MSO_SHAPE.ROUNDED_RECTANGLE:
        try:
            shp.adjustments[0] = radius
        except Exception:
            pass
    return shp


def slide_base(title, kicker=None):
    s = prs.slides.add_slide(BLANK)
    rect(s, 0, 0, 13.333, 0.10, NAVY, shape=MSO_SHAPE.RECTANGLE)
    rect(s, 0.62, 0.46, 0.10, 0.62, ORANGE, shape=MSO_SHAPE.RECTANGLE)
    txbox(s, 0.86, 0.42, 10.5, 0.62, title, 28, True, NAVY,
          anchor=MSO_ANCHOR.MIDDLE)
    if kicker:
        txbox(s, 0.88, 1.10, 11.6, 0.34, kicker, 13, False, GREY)
    n = len(prs.slides._sldIdLst)
    txbox(s, 11.6, 6.95, 1.2, 0.3, f"{n:02d}", 11, False, GREY, PP_ALIGN.RIGHT)
    txbox(s, 0.62, 6.95, 6.0, 0.3, "智学伴 EduMate · 软件开发实训", 10, False, GREY)
    return s


def bullets(slide, x, y, w, h, items, size=15, gap=6):
    """items: (level, text, bold?)"""
    box = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = box.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = Emu(0)
    tf.margin_top = tf.margin_bottom = Emu(0)
    first = True
    for item in items:
        level, text = item[0], item[1]
        bold = item[2] if len(item) > 2 else False
        p = tf.paragraphs[0] if first else tf.add_paragraph()
        first = False
        p.line_spacing = 1.28
        p.space_after = Pt(gap)
        r = p.add_run()
        r.text = ("• " if level == 0 else "– ") + text
        r.font.size = Pt(size if level == 0 else size - 2)
        r.font.bold = bold
        r.font.color.rgb = DARK if level == 0 else GREY
        r.font.name = FONT
        p.level = level
    return box


def card(slide, x, y, w, h, title, lines, accent=NAVY, tsize=15, bsize=12):
    rect(slide, x, y, w, h, WHITE, line=RGBColor(0xD6, 0xDF, 0xE8))
    rect(slide, x, y, 0.07, h, accent, shape=MSO_SHAPE.RECTANGLE)
    txbox(slide, x + 0.24, y + 0.16, w - 0.4, 0.36, title, tsize, True, accent)
    body = "\n".join(lines)
    txbox(slide, x + 0.24, y + 0.62, w - 0.42, h - 0.75, body, bsize, False, GREY,
          line_spacing=1.3)


def table(slide, x, y, w, h, data, col_ratio, header_size=12, body_size=11,
          first_bold=False):
    rows, cols = len(data), len(data[0])
    gt = slide.shapes.add_table(rows, cols, Inches(x), Inches(y), Inches(w),
                                Inches(h)).table
    total = sum(col_ratio)
    for i, ratio in enumerate(col_ratio):
        gt.columns[i].width = Emu(int(Inches(w) * ratio / total))
    for r in range(rows):
        gt.rows[r].height = Inches(h / rows)
        for c in range(cols):
            cell = gt.cell(r, c)
            cell.margin_left = Inches(0.09)
            cell.margin_right = Inches(0.06)
            cell.margin_top = Inches(0.03)
            cell.margin_bottom = Inches(0.03)
            cell.vertical_anchor = MSO_ANCHOR.MIDDLE
            cell.fill.solid()
            if r == 0:
                cell.fill.fore_color.rgb = NAVY
            else:
                cell.fill.fore_color.rgb = WHITE if r % 2 else LIGHT
            tf = cell.text_frame
            tf.word_wrap = True
            p = tf.paragraphs[0]
            p.alignment = PP_ALIGN.LEFT if c == 0 else PP_ALIGN.CENTER
            run = p.add_run()
            run.text = str(data[r][c])
            run.font.size = Pt(header_size if r == 0 else body_size)
            run.font.bold = (r == 0) or (first_bold and c == 0)
            run.font.color.rgb = WHITE if r == 0 else DARK
            run.font.name = FONT


def pill(slide, x, y, w, text, color=NAVY, size=12):
    rect(slide, x, y, w, 0.36, color)
    txbox(slide, x, y + 0.05, w, 0.26, text, size, True, WHITE, PP_ALIGN.CENTER)


# ---------------------------------------------------------------- 1 封面
s = prs.slides.add_slide(BLANK)
rect(s, 0, 0, 13.333, 7.5, NAVY_D, shape=MSO_SHAPE.RECTANGLE)
rect(s, 0, 0, 13.333, 0.14, ORANGE, shape=MSO_SHAPE.RECTANGLE)
txbox(s, 1.05, 1.55, 11, 0.5, "软件开发实训 · 综合实践项目答辩", 16, False,
      RGBColor(0xB9, 0xC8, 0xD8))
txbox(s, 1.02, 2.10, 11.3, 1.3, "智学伴 EduMate 教育智能系统", 50, True, WHITE)
txbox(s, 1.05, 3.35, 11, 0.5, "以作答数据驱动的「练—评—诊—荐—管」教学闭环", 21, False,
      RGBColor(0xE8, 0x83, 0x3A))
rect(s, 1.05, 4.05, 4.2, 0.03, RGBColor(0x3E, 0x5A, 0x7A), shape=MSO_SHAPE.RECTANGLE)
txbox(s, 1.05, 4.30, 6.4, 1.5,
      "项目编号：EduMate-2026-001    版本：V1.0\n"
      "答辩人：李世康    团队成员：臧鸣宇、邢文磊\n"
      "指导教师：软件开发实训课程组", 14, False, RGBColor(0xC9, 0xD5, 0xE2),
      line_spacing=1.5)
txbox(s, 1.05, 6.25, 8, 0.4, "2026 年 12 月 10 日", 13, False,
      RGBColor(0x9F, 0xB1, 0xC4))
txbox(s, 8.9, 5.9, 3.5, 1.0, "Spring Boot 3.4 · Vue 3\nH2 / MySQL · 27 表 · 三端", 12,
      False, RGBColor(0x7E, 0x93, 0xA8), PP_ALIGN.RIGHT)

# ---------------------------------------------------------------- 2 背景与目标
s = slide_base("一、项目背景：教学数据很多，可用洞察很少",
               "从「事后看成绩」到「过程可诊断、干预有依据」")
left = [
    (0, "学生侧：题做了不少，但不知道薄弱在哪、下一步练什么"),
    (0, "教师侧：班级差异、共性错点靠经验判断，预警滞后到期末"),
    (0, "管理侧：多源数据口径不一，导入靠手工，质量无法追溯"),
    (0, "已有平台：重内容轻诊断，算法结果不可解释，教师不敢用", True),
]
txbox(s, 0.66, 1.62, 5.9, 0.4, "四类现实痛点", 17, True, NAVY)
bullets(s, 0.66, 2.16, 6.0, 3.2, left, size=15, gap=12)

rect(s, 7.05, 1.62, 5.6, 4.55, LIGHT)
txbox(s, 7.35, 1.84, 5.0, 0.4, "我们给出的答案", 17, True, ORANGE)
ans = [
    (0, "一个数据底座：27 张表统一课程 / 学情 / 行为 / 运营口径"),
    (0, "七个算法服务：掌握度、相似度、推荐、路径、预警、ETL、RAG"),
    (0, "三端产品化：学生看得懂、教师用得动、管理管得住", True),
    (0, "每一条推荐与预警都可解释、可回溯、可导出"),
]
bullets(s, 7.35, 2.34, 5.0, 3.6, ans, size=14, gap=11)
txbox(s, 0.66, 5.55, 12.0, 1.0,
      "项目定位：面向高校课程班的教学智能系统，把学生在练习中产生的每一次作答，"
      "转化为可执行的学习建议与教学决策依据。", 14, False, GREY, line_spacing=1.4)

# ---------------------------------------------------------------- 3 目标与范围
s = slide_base("二、建设目标与功能范围：17 项功能全部交付",
               "4 个功能域 · 3 个角色端 · 7 个算法与数据服务")
cols = [
    ("学生端 · 5 项", ["个人画像与掌握度", "今日学习路径", "练习作答与即时判分",
                    "错题本与 AI 答疑", "周/月学习报告与消息"], NAVY),
    ("教师端 · 5 项", ["班级学情看板", "三级预警与规则配置", "AI 辅助备课（生成-审核-发布）",
                    "题库与作业管理", "班级对比与答疑记录"], TEAL),
    ("管理端 · 4 项", ["用户/课程/班级管理", "名单/成绩/题库导入", "数据质量与 ETL",
                    "模型版本、知识库与审计"], ORANGE),
    ("平台能力 · 3 项", ["统一鉴权与数据级权限", "定时任务与降级策略", "报表导出与脱敏"],
     RGBColor(0x6B, 0x5B, 0x95)),
]
for i, (t, items, color) in enumerate(cols):
    x = 0.66 + i * 3.10
    card(s, x, 1.66, 2.92, 3.05, t, ["· " + it for it in items], accent=color,
         tsize=14, bsize=11.5)

txbox(s, 0.66, 4.95, 12.0, 0.36, "验收口径（全部达成）", 15, True, NAVY)
kpis = [("17/17", "功能项完成"), ("35/35", "接口冒烟用例"), ("12/12", "自动化测试"),
        ("27 表", "数据模型"), ("26 页", "前端页面组件"), ("38 人天", "实际投入")]
for i, (big, small) in enumerate(kpis):
    x = 0.66 + i * 2.03
    rect(s, x, 5.42, 1.90, 1.05, LIGHT)
    txbox(s, x, 5.52, 1.90, 0.45, big, 20, True, NAVY, PP_ALIGN.CENTER)
    txbox(s, x, 6.00, 1.90, 0.32, small, 10.5, False, GREY, PP_ALIGN.CENTER)

# ---------------------------------------------------------------- 4 架构
s = slide_base("三、总体架构：单体部署，分层清晰",
               "单 jar 内嵌前端，同源部署；数据层 H2 / MySQL 双模式切换")
layers = [
    ("表现层", "Vue 3 + Vite + Element Plus + ECharts + Pinia｜学生端 9 页 / 教师端 6 页 / 管理端 8 页",
     NAVY, 1.62),
    ("接入层", "Spring Security + JWT 过滤器｜@RequireRole 角色注解｜Guard 数据级校验（学生本人 / 教师所带班级）",
     TEAL, 2.42),
    ("业务层", "认证 / 画像 / 练习判分 / 路径 / 推荐 / 答疑 / 报告 / 看板 / 预警 / 备课 / 导入 / 运营",
     RGBColor(0x3C, 0x6E, 0xA5), 3.22),
    ("算法服务层", "掌握度 EMA · ItemCF 相似度 · 加权推荐 · 拓扑路径 · 规则预警 · 质量 ETL · RAG 答疑",
     ORANGE, 4.02),
    ("数据层", "JdbcTemplate + 轻量 Sql 组件（命名参数 / 批量 / 行映射转驼峰）｜H2 文件库 / MySQL 8｜27 表",
     RGBColor(0x6B, 0x5B, 0x95), 4.82),
]
for name, desc, color, y in layers:
    rect(s, 0.66, y, 8.55, 0.66, WHITE, line=RGBColor(0xD6, 0xDF, 0xE8))
    rect(s, 0.66, y, 1.55, 0.66, color)
    txbox(s, 0.66, y + 0.19, 1.55, 0.3, name, 12.5, True, WHITE, PP_ALIGN.CENTER)
    txbox(s, 2.34, y + 0.10, 6.75, 0.5, desc, 10.5, False, GREY, line_spacing=1.15)

rect(s, 9.45, 1.62, 3.2, 3.86, LIGHT)
txbox(s, 9.68, 1.80, 2.8, 0.35, "关键技术决策", 14, True, NAVY)
dec = ["轻量 Sql 组件替代 ORM：聚合查询可控、启动快",
       "契约先行：API.md 冻结后前后端并行",
       "统一响应 + 30 余个业务错误码",
       "LLM 可降级：无密钥时走本地检索"]
bullets(s, 9.68, 2.22, 2.82, 3.1, [(0, d) for d in dec], size=10.5, gap=9)
txbox(s, 9.45, 5.62, 3.2, 0.9, "部署：java -jar edumate-server.jar\n46.9 MB · 启动即建表播种 · 1 秒",
      10.5, False, GREY, line_spacing=1.35)

# ---------------------------------------------------------------- 5 数据模型
s = slide_base("四、数据模型：27 张表，六个数据域",
               "以 student / clazz / knowledge_point 为核心，行为数据可回溯到每一次作答")
domains = [("组织与账号", "app_user、student、teacher、clazz、class_teacher、course"),
           ("知识与题库", "knowledge_point、exercise、knowledge_base、model_version"),
           ("学情与行为", "answer_record、submission、learning_activity、mastery"),
           ("教学运营", "assignment、recommendation、path_task、prep_draft、qa_log、notification"),
           ("预警与治理", "academic_warning、warning_rule、import_task、data_quality、item_similarity"),
           ("系统支撑", "system_config、audit_log")]
for i, (t, body) in enumerate(domains):
    x = 0.66 + (i % 3) * 4.10
    y = 1.66 + (i // 3) * 1.62
    card(s, x, y, 3.92, 1.42, t, [body], accent=NAVY if i % 2 == 0 else TEAL,
         tsize=13, bsize=11)
txbox(s, 0.66, 5.10, 12.0, 0.36, "关键设计取舍", 14, True, NAVY)
deal = [
    "冗余快照：assignment.exercise_ids、answer 冗余难度与知识点，避免高频 join",
    "质量标记：answer_record.valid_flag + error_tag 承载 ETL 结论，不删原始数据",
    "复合主键：mastery / class_teacher / submission 用业务键天然去重",
]
bullets(s, 0.66, 5.50, 12.0, 1.3, [(0, d) for d in deal], size=12, gap=7)

# ---------------------------------------------------------------- 6 算法 1
s = slide_base("五、核心算法（1/2）：掌握度与个性化推荐",
               "可解释是底线——每个数字都能说清从哪来")
rect(s, 0.66, 1.62, 5.55, 2.30, LIGHT)
txbox(s, 0.90, 1.78, 5.1, 0.34, "掌握度指数（EMA）", 15, True, NAVY)
txbox(s, 0.90, 2.16, 5.1, 0.46, "M ← α·正确率 + (1-α)·M ，α = 0.3，初值 0.5", 15, True, ORANGE)
txbox(s, 0.90, 2.72, 5.1, 1.1,
      "窗口取最近 N 次作答；按知识点与难度加权累加；\n"
      "保留证据计数，随作答实时更新并落库（3 位小数）。", 11.5, False, GREY,
      line_spacing=1.35)
bullets(s, 0.90, 3.46, 5.1, 0.4, [(0, "单测验证：连续答对收敛 > 0.999，连续答错 < 0.001", False)],
        size=11)

rect(s, 6.42, 1.62, 6.25, 2.30, LIGHT)
txbox(s, 6.66, 1.78, 5.8, 0.34, "题目相似度 ItemCF", 15, True, NAVY)
txbox(s, 6.66, 2.16, 5.8, 0.46, "sim(i,j) = |S_i ∩ S_j| / √(|S_i|·|S_j|)", 15, True, ORANGE)
txbox(s, 6.66, 2.72, 5.78, 1.1,
      "以「同一学生做过两题」构造共现集合，余弦归一化；\n"
      "离线按知识点分块计算 Top-K，落 item_similarity 表复用。", 11.5, False, GREY,
      line_spacing=1.35)

txbox(s, 0.66, 4.10, 12.0, 0.34, "推荐打分与三策略回退", 15, True, NAVY)
data = [["组成", "权重", "含义", "缺失时"],
        ["知识点薄弱度", "0.10", "1 - 该生该知识点掌握度", "取 0.5"],
        ["题目相似度", "0.40", "与已练题的最大相似度（ItemCF）", "整条降级"],
        ["新鲜度", "0.25", "未做过的题优先，做过按时间衰减", "按未做处理"],
        ["难度匹配", "0.25", "1 - |题目难度 - 学生能力|", "取 0.5"]]
table(s, 0.66, 4.50, 6.6, 1.95, data, [1.5, 0.7, 3.0, 1.3], 11, 10.5, first_bold=True)
rect(s, 7.55, 4.50, 5.12, 1.95, WHITE, line=RGBColor(0xD6, 0xDF, 0xE8))
txbox(s, 7.78, 4.64, 4.7, 0.3, "策略标记（写入 recommendation.strategy）", 12.5, True, NAVY)
bullets(s, 7.78, 5.02, 4.7, 1.3,
        [(0, "CF：有相似题共现，走协同过滤"), (0, "WEAK：无共现，退薄弱知识点出题"),
         (0, "COLD：新用户冷启动，按难度阶梯给题")], size=10.5, gap=5)
txbox(s, 0.66, 6.60, 12.0, 0.34,
      "实测：1.8 万作答下推荐接口中位耗时 28.3 ms；推荐理由随结果一并返回，前端「为什么推荐」直接可读。",
      12, False, GREY)

# ---------------------------------------------------------------- 7 算法 2
s = slide_base("五、核心算法（2/2）：路径、预警、数据治理与答疑",
               "四个服务，四条可验证的规则")
items = [
    ("学习路径", ["按 prev_ids 构建知识点前驱图，拓扑排序",
              "综合掌握度缺口与临期作业，产出今日 3 个任务",
              "支持跳过并记录 path_task，次日重排"], TEAL),
    ("三级预警", ["规则：掌握度阈值 0.4 + 近 14 天缺交 ≥ 2",
              "按班级生成，红/橙/黄三级，去重后落库",
              "教师可改状态、批量导出 CSV"], ORANGE),
    ("数据质量 ETL", ["三类规则：缺失、重复（同学生同题同分钟）、异常",
                "标记 valid_flag 与 error_tag，不删除原始数据",
                "生成批次报告与质量分，页面可追溯"], RGBColor(0x6B, 0x5B, 0x95)),
    ("RAG 智能答疑", ["知识库分块检索 Top-K，拼装提示词并附引用",
                 "SSE 流式返回，答案与引用落 qa_log",
                 "超时 / 无密钥自动降级，响应标记 degraded"], NAVY),
]
for i, (t, lines, color) in enumerate(items):
    x = 0.66 + (i % 2) * 6.20
    y = 1.64 + (i // 2) * 2.30
    card(s, x, y, 5.92, 2.10, t, ["· " + l for l in lines], accent=color, tsize=15,
         bsize=11.5)
txbox(s, 0.66, 6.30, 12.0, 0.6,
      "共同原则：算法输出必须落库、必须带解释字段、必须能在演示数据上复现——"
      "这三点决定了它能否被教师真正使用。", 12.5, False, GREY, line_spacing=1.3)

# ---------------------------------------------------------------- 8 学生端
s = slide_base("六、学生端：从「做了多少题」到「下一步做什么」",
               "9 个页面 · 作答后画像、路径、推荐同源联动")
pages = ["学习工作台", "个人画像", "今日路径", "练习列表", "练习详情",
         "错题本", "AI 答疑", "学习报告", "消息中心"]
for i, p in enumerate(pages):
    x = 0.66 + (i % 5) * 2.46
    y = 1.66 + (i // 5) * 0.62
    rect(s, x, y, 2.32, 0.5, LIGHT)
    txbox(s, x, y + 0.11, 2.32, 0.3, p, 12, True, NAVY, PP_ALIGN.CENTER)
flow = ["作答提交", "即时判分", "掌握度更新", "路径与推荐重排", "报告与消息"]
for i, f in enumerate(flow):
    x = 0.66 + i * 2.46
    pill(s, x, 3.00, 2.20, f, NAVY if i % 2 == 0 else TEAL, 11.5)
    if i < 4:
        txbox(s, x + 2.20, 3.05, 0.26, 0.3, "›", 16, True, GREY, PP_ALIGN.CENTER)

rect(s, 0.66, 3.72, 5.95, 2.55, LIGHT)
txbox(s, 0.92, 3.90, 5.4, 0.34, "演示动线（实测数据）", 14, True, NAVY)
bullets(s, 0.92, 4.28, 5.45, 1.9,
        [(0, "画像：平均掌握度 0.705，薄弱知识点 0 个，8 个知识组"),
         (0, "路径：今日 3 个任务，按缺口排序，可跳过"),
         (0, "作答：正确后掌握度 0.5 → 0.768，推荐策略随之为 CF"),
         (0, "答疑：流式输出 + 3 条引用，降级时 3 ms 返回")], size=11.5, gap=8)
rect(s, 6.78, 3.72, 5.9, 2.55, WHITE, line=RGBColor(0xD6, 0xDF, 0xE8))
txbox(s, 7.02, 3.90, 5.4, 0.34, "体验设计要点", 14, True, ORANGE)
bullets(s, 7.02, 4.28, 5.4, 1.9,
        [(0, "掌握度用等级 + 进度条表达，不直接抛小数"),
         (0, "错题本按知识点分组，支持「只练同考点」"),
         (0, "报告给出每日正确率曲线与三条改进建议"),
         (0, "空态与加载态统一，弱网下不白屏")], size=11.5, gap=8)
txbox(s, 0.66, 6.45, 12.0, 0.4,
      "路由守卫按角色拦截，学生无法访问教师 / 管理端页面；接口侧再由 Guard 二次校验，避免仅靠前端隐藏。",
      12, False, GREY)

# ---------------------------------------------------------------- 9 教师端
s = slide_base("七、教师端：把「感觉这个班不行」变成可下钻的证据",
               "6 个页面 · 看板—预警—干预—复盘形成闭环")
rect(s, 0.66, 1.64, 6.1, 2.55, LIGHT)
txbox(s, 0.92, 1.80, 5.6, 0.34, "班级看板（CS2401 实测）", 14, True, NAVY)
bullets(s, 0.92, 2.20, 5.6, 1.9,
        [(0, "学生 50 人，平均掌握度 0.606，中位数 0.623"),
         (0, "掌握度分布 6 个区间，快速识别长尾"),
         (0, "薄弱知识点 Top5 与周趋势同屏对比"),
         (0, "支持按学生下钻到个人画像与作答记录")], size=11.5, gap=8)
chart_data = CategoryChartData()
chart_data.categories = ["0-0.2", "0.2-0.4", "0.4-0.6", "0.6-0.8", "0.8-1.0"]
chart_data.add_series("学生数", (2, 6, 13, 21, 8))
gf = s.shapes.add_chart(XL_CHART_TYPE.COLUMN_CLUSTERED, Inches(6.95), Inches(1.58),
                        Inches(5.7), Inches(2.65), chart_data)
ch = gf.chart
ch.has_legend = False
ch.has_title = True
ch.chart_title.text_frame.text = "掌握度分布（演示数据）"
for p in ch.chart_title.text_frame.paragraphs:
    for r in p.runs:
        r.font.size = Pt(11)
        r.font.name = FONT
        r.font.color.rgb = NAVY
ch.font.size = Pt(9)
ch.font.name = FONT

blocks = [("预警与干预", "三级预警名单，可筛选、改状态、导出；规则阈值按班级配置", ORANGE),
          ("AI 辅助备课", "选题→生成教案→教师编辑→审核发布，草稿与发布分离", TEAL),
          ("题库与作业", "按知识点 / 难度 / 类型组卷，作业带截止时间与提交率", NAVY),
          ("班级对比与答疑记录", "班级间掌握度对比；答疑质量与降级率可查", RGBColor(0x6B, 0x5B, 0x95))]
for i, (t, body, color) in enumerate(blocks):
    x = 0.66 + (i % 2) * 6.20
    y = 4.42 + (i // 2) * 1.02
    rect(s, x, y, 5.92, 0.88, WHITE, line=RGBColor(0xD6, 0xDF, 0xE8))
    rect(s, x, y, 0.07, 0.88, color, shape=MSO_SHAPE.RECTANGLE)
    txbox(s, x + 0.24, y + 0.10, 5.4, 0.3, t, 12.5, True, color)
    txbox(s, x + 0.24, y + 0.44, 5.5, 0.36, body, 10.5, False, GREY)

# ---------------------------------------------------------------- 10 管理端
s = slide_base("八、管理端：数据进得来、质量看得见、模型管得住",
               "8 个页面 · 导入—清洗—质量报告—运营审计全链路")
rows = [["能力", "实现要点"],
        ["数据导入", "名单 / 成绩 / 题库三类模板；逐行校验并回执错误行号原因"],
        ["数据质量", "批量 ETL 生成批次号、有效/缺失/重复/异常计数与质量分"],
        ["模型运营", "版本登记（ROUGE-L、人工分）、激活互斥、评测留档"],
        ["用户与组织", "停用/启用、重置密码、角色约束、依赖校验"],
        ["审计与导出", "关键操作留痕；成绩/掌握度/预警 CSV 导出并脱敏"]]
table(s, 0.66, 1.66, 6.55, 3.5, rows, [1.35, 5.2], 12, 10.5, first_bold=True)

rect(s, 7.55, 1.66, 5.12, 1.66, LIGHT)
txbox(s, 7.80, 1.82, 4.7, 0.3, "ETL 实测（1.8 万条作答）", 13, True, NAVY)
bullets(s, 7.80, 2.18, 4.7, 1.0,
        [(0, "有效 17991 / 总计 17998，质量分 1.000"),
         (0, "重复与异常按 error_tag 标记，原始数据不丢")], size=11, gap=6)
rect(s, 7.55, 3.48, 5.12, 1.68, LIGHT)
txbox(s, 7.80, 3.64, 4.7, 0.3, "安全与合规", 13, True, ORANGE)
bullets(s, 7.80, 4.00, 4.7, 1.05,
        [(0, "JWT + 角色注解 + 数据级 Guard 三重校验"),
         (0, "CSV 导出脱敏：手机号中间四位打码")], size=11, gap=6)
txbox(s, 0.66, 5.42, 12.0, 0.34, "演示数据一键可复现", 14, True, NAVY)
bullets(s, 0.66, 5.80, 12.0, 1.0,
        [(0, "固定随机种子播种：3 课程 / 6 班 / 300 学生 / 85 题 / 1.8 万作答 / 3 位教师"),
         (0, "管理员可 generate（增量）与 reset（重置），答辩现场 1 秒重建环境")],
        size=11.5, gap=6)

# ---------------------------------------------------------------- 11 质量保障
s = slide_base("九、质量保障：测试驱动，缺陷闭环",
               "12 项自动化测试 + 35 项接口冒烟 + 13 条缺陷全部关闭")
rows = [["层次", "内容", "结果"],
        ["单元测试", "掌握度收敛、ID 解析、分页边界", "6 项通过"],
        ["集成测试", "登录/鉴权、角色越权、看板聚合", "6 项通过"],
        ["接口冒烟", "三端主流程 + 导出 + 定时任务", "35/35 通过"],
        ["性能抽样", "7 个核心接口 5 次取中位数", "2.8–28.3 ms"]]
table(s, 0.66, 1.66, 6.3, 2.4, rows, [1.3, 3.6, 1.3], 11.5, 10.5, first_bold=True)

rect(s, 7.25, 1.66, 5.42, 2.4, LIGHT)
txbox(s, 7.50, 1.82, 5.0, 0.3, "缺陷分类（13 条）", 13, True, NAVY)
bullets(s, 7.50, 2.20, 5.0, 1.8,
        [(0, "跨库兼容 5 条：保留字、日期函数、别名大小写、自增回填"),
         (0, "契约不一致 3 条：base path、字段层级、错误码"),
         (0, "环境与部署 3 条：H2 只读、jar 占用、编码 BOM"),
         (0, "业务逻辑 2 条：统计口径、重复提交")], size=10.5, gap=5)

txbox(s, 0.66, 4.28, 12.0, 0.34, "性能实测（1.8 万作答，毫秒，中位数）", 14, True, NAVY)
perf = CategoryChartData()
perf.categories = ["画像", "今日路径", "推荐", "练习列表", "周报", "班级看板", "预警列表"]
perf.add_series("耗时 ms", (4.6, 3.4, 28.3, 4.1, 2.8, 13.5, 3.6))
gf = s.shapes.add_chart(XL_CHART_TYPE.BAR_CLUSTERED, Inches(0.66), Inches(4.66),
                        Inches(7.4), Inches(2.15), perf)
ch = gf.chart
ch.has_legend = False
ch.font.size = Pt(8.5)
ch.font.name = FONT
ch.has_title = False

rect(s, 8.30, 4.66, 4.37, 2.15, WHITE, line=RGBColor(0xD6, 0xDF, 0xE8))
txbox(s, 8.52, 4.78, 4.0, 0.3, "质量举措", 12.5, True, ORANGE)
bullets(s, 8.52, 5.12, 4.0, 1.6,
        [(0, "冒烟脚本纳入交付，改一行代码可全量回归"),
         (0, "统一错误码表，前端可按码做提示"),
         (0, "测试库与演示库分离，避免污染")], size=10, gap=4)

# ---------------------------------------------------------------- 12 项目管理
s = slide_base("十、项目管理：34 人天基线，实际 38 人天",
               "偏差集中在算法兼容与联调，均在计划缓冲内消化")
rows = [["工作包", "计划", "实际", "说明"],
        ["启动 / 规划 / 需求 / 设计", "9", "9", "按基线执行"],
        ["学生端 / 教师端", "11", "12", "SSE 流式与图表适配"],
        ["管理端", "2", "3", "导入回执与 ETL 返工"],
        ["算法与数据服务", "8", "9", "跨库兼容改写"],
        ["联调测试与文档", "5", "6", "冒烟脚本建设"],
        ["合计", "34", "38（+11.8%）", "在可接受范围"]]
table(s, 0.66, 1.66, 6.5, 3.4, rows, [2.7, 0.8, 1.5, 2.0], 11, 10.5, first_bold=True)

rect(s, 7.45, 1.66, 5.22, 1.55, LIGHT)
txbox(s, 7.70, 1.80, 4.8, 0.3, "团队分工", 13, True, NAVY)
bullets(s, 7.70, 2.14, 4.8, 1.0,
        [(0, "李世康：项目管理、系统设计、后端主体与交付"),
         (0, "臧鸣宇：学生端 + 教师端功能实现与测试"),
         (0, "邢文磊：算法与数据服务、自动化测试")], size=10.5, gap=4)
rect(s, 7.45, 3.37, 5.22, 1.69, WHITE, line=RGBColor(0xD6, 0xDF, 0xE8))
txbox(s, 7.70, 3.51, 4.8, 0.3, "过程机制", 13, True, ORANGE)
bullets(s, 7.70, 3.85, 4.8, 1.1,
        [(0, "周例会 + 风险台账，接口契约冻结后并行开发"),
         (0, "缺陷按「复现—定位—修复—回归」四步闭环"),
         (0, "文档与代码同源：契约、错误码、用例三处对齐")], size=10.5, gap=4)
txbox(s, 0.66, 5.35, 12.0, 0.9,
      "最大的一次教训：H2 与 MySQL 的方言差异在联调期集中暴露，导致两轮返工。"
      "若在选型阶段先写一组跨库冒烟 SQL，可提前 2 人天发现。", 12.5, False, GREY,
      line_spacing=1.35)

# ---------------------------------------------------------------- 13 总结与展望
s = slide_base("十一、总结与展望", "一个能跑、能讲、能复现的教学智能系统")
rect(s, 0.66, 1.66, 6.0, 2.55, LIGHT)
txbox(s, 0.92, 1.82, 5.5, 0.34, "交付总结", 14, True, NAVY)
bullets(s, 0.92, 2.22, 5.5, 1.9,
        [(0, "17 项功能、三端 26 个页面组件、27 张表全部交付"),
         (0, "七个算法服务可解释、可降级、可复现"),
         (0, "单 jar 同源部署，1 秒完成演示数据播种"),
         (0, "12 项自动化测试 + 35 项冒烟全绿，缺陷全部关闭")], size=11.5, gap=8)
rect(s, 6.85, 1.66, 5.83, 2.55, WHITE, line=RGBColor(0xD6, 0xDF, 0xE8))
txbox(s, 7.10, 1.82, 5.3, 0.34, "后续演进", 14, True, ORANGE)
bullets(s, 7.10, 2.22, 5.3, 1.9,
        [(0, "模型：引入 IRT / BKT，推荐加时间衰减与多样性"),
         (0, "检索：知识库向量化，提升答疑召回"),
         (0, "工程：Playwright UI 自动化 + CI/CD + 移动端"),
         (0, "集成：对接教务系统，多租户与权限下沉")], size=11.5, gap=8)
txbox(s, 0.66, 4.42, 12.0, 0.34, "可复用的方法论", 14, True, NAVY)
prac = [("竖切先行", "先打通一条数据闭环，再横向铺页面"),
        ("契约冻结", "接口文档先行，前后端真正并行"),
        ("演示即交付", "确定性播种让结果每次可复现"),
        ("回归脚本", "35 个用例把联调成本压到最低")]
for i, (t, body) in enumerate(prac):
    x = 0.66 + i * 3.10
    rect(s, x, 4.82, 2.92, 1.30, LIGHT)
    txbox(s, x + 0.22, 4.94, 2.5, 0.32, t, 13, True, NAVY)
    txbox(s, x + 0.22, 5.34, 2.5, 0.7, body, 10.5, False, GREY, line_spacing=1.25)

# ---------------------------------------------------------------- 14 结束
s = prs.slides.add_slide(BLANK)
rect(s, 0, 0, 13.333, 7.5, NAVY_D, shape=MSO_SHAPE.RECTANGLE)
rect(s, 0, 0, 13.333, 0.14, ORANGE, shape=MSO_SHAPE.RECTANGLE)
txbox(s, 0, 2.55, 13.333, 0.9, "感谢聆听 · 敬请指正", 44, True, WHITE, PP_ALIGN.CENTER)
txbox(s, 0, 3.60, 13.333, 0.5, "智学伴 EduMate 教育智能系统", 20, False, ORANGE,
      PP_ALIGN.CENTER)
txbox(s, 0, 4.60, 13.333, 1.2,
      "演示环境：http://localhost:8080    管理员 admin / admin123\n"
      "源码与文档：README.md · docs/API.md · docs/设计说明书.md · docs/测试记录.md",
      13, False, RGBColor(0xC9, 0xD5, 0xE2), PP_ALIGN.CENTER, line_spacing=1.6)

prs.save(r"E:\deepseekworkplace\软件开发实训\智学伴教育智能系统\docs\智学伴教育智能系统_答辩.pptx")
print("slides:", len(prs.slides._sldIdLst))
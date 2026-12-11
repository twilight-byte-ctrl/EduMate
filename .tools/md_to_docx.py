# -*- coding: utf-8 -*-
"""把 docs 下的 Markdown 交付文档转换为 DOCX（标题、表格、列表、代码块）。"""
import re
import sys
from pathlib import Path

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

ROOT = Path(r"E:\deepseekworkplace\软件开发实训\智学伴教育智能系统\docs")
FILES = ["设计说明书", "测试记录", "项目关闭总结", "个人总结-李世康", "个人总结-臧鸣宇",
         "个人总结-邢文磊"]

NAVY = RGBColor(0x1F, 0x3A, 0x5F)


def set_cn(run, size=None, bold=None, color=None, font="微软雅黑"):
    run.font.name = font
    run._element.rPr.rFonts.set(qn("w:eastAsia"), font)
    if size:
        run.font.size = Pt(size)
    if bold is not None:
        run.bold = bold
    if color is not None:
        run.font.color.rgb = color


def add_inline(par, text, size=10.5):
    for part in re.split(r"(\*\*[^*]+\*\*|`[^`]+`)", text):
        if not part:
            continue
        if part.startswith("**") and part.endswith("**"):
            r = par.add_run(part[2:-2])
            set_cn(r, size, True, NAVY)
        elif part.startswith("`") and part.endswith("`"):
            r = par.add_run(part[1:-1])
            set_cn(r, size - 1, False, RGBColor(0x8A, 0x3A, 0x1A), "Consolas")
        else:
            r = par.add_run(part)
            set_cn(r, size)


def convert(name):
    src = ROOT / f"{name}.md"
    lines = src.read_text(encoding="utf-8").splitlines()
    doc = Document()
    sec = doc.sections[0]
    sec.top_margin = sec.bottom_margin = Cm(2.2)
    sec.left_margin = sec.right_margin = Cm(2.4)
    st = doc.styles["Normal"]
    st.font.name = "微软雅黑"
    st.font.size = Pt(10.5)
    st.element.rPr.rFonts.set(qn("w:eastAsia"), "微软雅黑")

    i, in_code = 0, False
    while i < len(lines):
        ln = lines[i]
        s = ln.strip()
        if s.startswith("```"):
            in_code = not in_code
            i += 1
            continue
        if in_code:
            p = doc.add_paragraph()
            p.paragraph_format.left_indent = Cm(0.6)
            r = p.add_run(ln)
            set_cn(r, 9, False, None, "Consolas")
            i += 1
            continue
        if not s:
            i += 1
            continue
        if s.startswith("|") and i + 1 < len(lines) and re.match(r"^\|[\s:|-]+\|$", lines[i + 1].strip()):
            rows = []
            while i < len(lines) and lines[i].strip().startswith("|"):
                cells = [c.strip() for c in lines[i].strip().strip("|").split("|")]
                if not re.match(r"^[\s:|-]+$", "".join(cells)):
                    rows.append(cells)
                i += 1
            cols = max(len(r) for r in rows)
            table = doc.add_table(rows=len(rows), cols=cols)
            table.style = "Table Grid"
            table.alignment = WD_TABLE_ALIGNMENT.CENTER
            for ri, row in enumerate(rows):
                for ci in range(cols):
                    cell = table.cell(ri, ci)
                    cell.text = ""
                    par = cell.paragraphs[0]
                    par.paragraph_format.space_after = Pt(1)
                    txt = row[ci] if ci < len(row) else ""
                    for part in re.split(r"(\*\*[^*]+\*\*)", txt):
                        if not part:
                            continue
                        r = par.add_run(part.strip("*"))
                        set_cn(r, 9.5, ri == 0 or part.startswith("**"),
                               RGBColor(0xFF, 0xFF, 0xFF) if ri == 0 else None)
            doc.add_paragraph()
            continue
        m = re.match(r"^(#{1,4})\s+(.*)$", s)
        if m:
            level = len(m.group(1))
            p = doc.add_paragraph()
            p.paragraph_format.space_before = Pt(14 if level <= 2 else 10)
            p.paragraph_format.space_after = Pt(6)
            r = p.add_run(m.group(2))
            set_cn(r, {1: 20, 2: 15, 3: 12.5, 4: 11}[level], True, NAVY)
            if level == 1:
                p.alignment = WD_ALIGN_PARAGRAPH.CENTER
            i += 1
            continue
        if s.startswith(">"):
            p = doc.add_paragraph()
            p.paragraph_format.left_indent = Cm(0.4)
            add_inline(p, s.lstrip("> ").strip(), 9.5)
            for r in p.runs:
                r.font.color.rgb = RGBColor(0x55, 0x60, 0x6B)
            i += 1
            continue
        if re.match(r"^[-*]\s+", s):
            p = doc.add_paragraph(style="List Bullet")
            p.paragraph_format.space_after = Pt(3)
            add_inline(p, re.sub(r"^[-*]\s+", "", s))
            i += 1
            continue
        if re.match(r"^\d+\.\s+", s):
            p = doc.add_paragraph(style="List Number")
            p.paragraph_format.space_after = Pt(3)
            add_inline(p, re.sub(r"^\d+\.\s+", "", s))
            i += 1
            continue
        if s.startswith("---"):
            i += 1
            continue
        p = doc.add_paragraph()
        p.paragraph_format.space_after = Pt(4)
        p.paragraph_format.line_spacing = 1.35
        add_inline(p, s)
        i += 1

    out = ROOT / f"{name}.docx"
    doc.save(str(out))
    return out


for f in FILES:
    print(convert(f))
#!/usr/bin/env python3
"""Construit les livrables PDF d'AgriMarche avec ReportLab.

  python3 docs/tools/build_pdf.py            # rapport + presentation
  python3 docs/tools/build_pdf.py report     # rapport seulement
  python3 docs/tools/build_pdf.py deck       # presentation seulement

Dependances : pip install reportlab
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path

from reportlab.lib import colors
from reportlab.lib.enums import TA_JUSTIFY, TA_LEFT
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.units import mm
from reportlab.pdfbase.pdfmetrics import stringWidth
from reportlab.platypus import (
    BaseDocTemplate,
    Frame,
    HRFlowable,
    ListFlowable,
    ListItem,
    NextPageTemplate,
    PageBreak,
    PageTemplate,
    Paragraph,
    Preformatted,
    Spacer,
    Table,
    TableStyle,
)
from reportlab.platypus.tableofcontents import TableOfContents

ROOT = Path(__file__).resolve().parents[2]

GREEN_900 = colors.HexColor("#12291c")
GREEN_800 = colors.HexColor("#1a3d29")
GREEN_700 = colors.HexColor("#24563a")
GREEN_500 = colors.HexColor("#2f7d4a")
CREAM = colors.HexColor("#f8f4e9")
SAND = colors.HexColor("#efe6d3")
TERRACOTTA = colors.HexColor("#c4602c")
MUTED = colors.HexColor("#6d7568")
LINE = colors.HexColor("#d9d2c0")
CODE_BG = colors.HexColor("#12291c")


# --------------------------------------------------------------------------
# Markdown minimaliste : titres, paragraphes, listes, tableaux, code, citations
# --------------------------------------------------------------------------
def parse_markdown(text: str):
    lines = text.split("\n")
    blocks = []
    i = 0
    while i < len(lines):
        line = lines[i]

        if line.startswith("```"):
            i += 1
            code = []
            while i < len(lines) and not lines[i].startswith("```"):
                code.append(lines[i])
                i += 1
            i += 1
            blocks.append(("code", "\n".join(code)))
            continue

        if line.strip().startswith("|"):
            rows = []
            while i < len(lines) and lines[i].strip().startswith("|"):
                rows.append(lines[i].strip())
                i += 1
            blocks.append(("table", rows))
            continue

        if line.startswith("## "):
            blocks.append(("h2", line[3:].strip()))
            i += 1
            continue
        if line.startswith("### "):
            blocks.append(("h3", line[4:].strip()))
            i += 1
            continue
        if line.startswith("# "):
            blocks.append(("h1", line[2:].strip()))
            i += 1
            continue
        if line.strip() == "---":
            blocks.append(("hr", ""))
            i += 1
            continue

        if line.startswith("> "):
            quote = []
            while i < len(lines) and lines[i].startswith("> "):
                quote.append(lines[i][2:].strip())
                i += 1
            blocks.append(("quote", " ".join(quote)))
            continue

        ordered = re.match(r"^\d+\.\s+(.*)$", line)
        if ordered or line.startswith("- "):
            items = []
            kind = "ol" if ordered else "ul"
            while i < len(lines):
                current = lines[i]
                match = re.match(r"^\d+\.\s+(.*)$", current)
                if kind == "ol" and match:
                    items.append(match.group(1))
                elif kind == "ul" and current.startswith("- "):
                    items.append(current[2:].strip())
                else:
                    break
                i += 1
            blocks.append((kind, items))
            continue

        if not line.strip():
            i += 1
            continue

        paragraph = []
        while i < len(lines) and lines[i].strip():
            current = lines[i]
            if re.match(r"^(#{1,3}\s|\||```|>|---|\- |\d+\.\s)", current):
                break
            paragraph.append(current.strip())
            i += 1
        blocks.append(("p", " ".join(paragraph)))

    return blocks


def inline(text: str) -> str:
    text = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    # Le code inline est mis de cote : ses underscores ne doivent pas devenir
    # des italiques (PANIER_VIDE, stock_1, items.producerId...).
    codes: list[str] = []

    def stash(match):
        codes.append(match.group(1))
        return f"\x00{len(codes) - 1}\x00"

    text = re.sub(r"`([^`]+)`", stash, text)
    text = re.sub(r"\[([^\]]+)\]\(([^)]+)\)", r"\1", text)
    text = re.sub(r"\*\*([^*]+)\*\*", r"<b>\1</b>", text)
    text = re.sub(r"(?<![\w*])\*([^*\n]+)\*(?![\w*])", r"<i>\1</i>", text)
    text = re.sub(r"(?<![\w_])_([^_]+)_(?![\w_])", r"<i>\1</i>", text)

    def restore(match):
        value = codes[int(match.group(1))]
        return ('<font name="Courier" size="8.6" backColor="#efe8d8">'
                f"{value}</font>")

    return re.sub(r"\x00(\d+)\x00", restore, text)


# --------------------------------------------------------------------------
# Styles du rapport
# --------------------------------------------------------------------------
BODY = ParagraphStyle("Body", fontName="Helvetica", fontSize=10.6, leading=16,
                      alignment=TA_JUSTIFY, spaceAfter=7, textColor=colors.HexColor("#1c241e"))
BODY_LEFT = ParagraphStyle("BodyLeft", parent=BODY, alignment=TA_LEFT)
H1 = ParagraphStyle("H1", fontName="Times-Bold", fontSize=27, leading=31,
                    textColor=GREEN_900, spaceAfter=4)
H2 = ParagraphStyle("H2", fontName="Times-Bold", fontSize=16.5, leading=20,
                    textColor=GREEN_800, spaceBefore=6, spaceAfter=8, keepWithNext=1)
H2_NOTOC = ParagraphStyle("H2NoToc", parent=H2)
H3 = ParagraphStyle("H3", fontName="Times-Bold", fontSize=11.8, leading=15,
                    textColor=GREEN_700, spaceBefore=10, spaceAfter=4, keepWithNext=1)
COVER_TITLE = ParagraphStyle("CoverTitle", fontName="Times-Bold", fontSize=30, leading=36,
                             textColor=GREEN_900, spaceAfter=10)
COVER_SUB = ParagraphStyle("CoverSub", fontName="Helvetica", fontSize=13, leading=18,
                           textColor=GREEN_700, spaceAfter=14)
META = ParagraphStyle("Meta", fontName="Helvetica", fontSize=9.6, leading=14,
                      textColor=MUTED, alignment=TA_LEFT, spaceAfter=2)
CELL = ParagraphStyle("Cell", fontName="Helvetica", fontSize=8.4, leading=11.4,
                      textColor=colors.HexColor("#1c241e"))
CELL_HEAD = ParagraphStyle("CellHead", parent=CELL, fontName="Helvetica-Bold",
                           textColor=GREEN_900)
CODE = ParagraphStyle("Code", fontName="Courier", fontSize=7.6, leading=9.6,
                      textColor=colors.HexColor("#e6efe2"), backColor=CODE_BG,
                      borderPadding=(6, 8, 6, 8))
QUOTE = ParagraphStyle("Quote", fontName="Helvetica-Oblique", fontSize=9.6, leading=13.6,
                       textColor=colors.HexColor("#56604f"), leftIndent=10,
                       borderColor=TERRACOTTA, borderWidth=0, spaceAfter=8)

AVAILABLE_WIDTH = A4[0] - 34 * mm


def split_row(row: str):
    return [cell.strip() for cell in row.strip().strip("|").split("|")]


def make_table(rows):
    header = split_row(rows[0])
    body_rows = [split_row(row) for row in rows[2:]]
    columns = len(header)

    data = [[Paragraph(inline(cell), CELL_HEAD) for cell in header]]
    for row in body_rows:
        padded = row + [""] * (columns - len(row))
        data.append([Paragraph(inline(cell), CELL) for cell in padded[:columns]])

    weights = []
    for index in range(columns):
        longest = max([len(header[index])] + [len(r[index]) for r in body_rows if index < len(r)])
        weights.append(max(6, min(longest, 34)))
    total = sum(weights)
    widths = [AVAILABLE_WIDTH * weight / total for weight in weights]

    table = Table(data, colWidths=widths, repeatRows=1, hAlign="LEFT")
    table.setStyle(TableStyle([
        ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#eaf1e8")),
        ("GRID", (0, 0), (-1, -1), 0.5, LINE),
        ("VALIGN", (0, 0), (-1, -1), "TOP"),
        ("LEFTPADDING", (0, 0), (-1, -1), 4),
        ("RIGHTPADDING", (0, 0), (-1, -1), 4),
        ("TOPPADDING", (0, 0), (-1, -1), 3.5),
        ("BOTTOMPADDING", (0, 0), (-1, -1), 3.5),
        ("ROWBACKGROUNDS", (0, 1), (-1, -1), [colors.white, colors.HexColor("#fdfbf5")]),
    ]))
    return table


def make_code(code: str):
    pre = Preformatted(code, CODE, maxLineLength=100)
    wrapper = Table([[pre]], colWidths=[AVAILABLE_WIDTH], hAlign="LEFT")
    wrapper.setStyle(TableStyle([
        ("BACKGROUND", (0, 0), (-1, -1), CODE_BG),
        ("LEFTPADDING", (0, 0), (-1, -1), 7),
        ("RIGHTPADDING", (0, 0), (-1, -1), 7),
        ("TOPPADDING", (0, 0), (-1, -1), 6),
        ("BOTTOMPADDING", (0, 0), (-1, -1), 6),
    ]))
    return wrapper


class ReportDoc(BaseDocTemplate):
    def __init__(self, filename: str, **kwargs):
        super().__init__(
            filename, pagesize=A4,
            leftMargin=17 * mm, rightMargin=17 * mm,
            topMargin=20 * mm, bottomMargin=18 * mm,
            title="AgriMarché — rapport IFT533",
            author="Binôme IFT533 — IUT de Ngaoundéré",
            subject="Place de marché des produits vivriers — MongoDB + Redis",
            **kwargs,
        )
        frame = Frame(self.leftMargin, self.bottomMargin, self.width, self.height,
                      id="main", leftPadding=0, rightPadding=0, topPadding=0, bottomPadding=0)
        self.addPageTemplates([
            PageTemplate(id="cover", frames=[frame], onPage=self.decorate_cover),
            PageTemplate(id="main", frames=[frame], onPage=self.decorate),
        ])

    def decorate(self, canvas, doc):
        canvas.saveState()
        canvas.setStrokeColor(LINE)
        canvas.setLineWidth(0.5)
        canvas.line(17 * mm, A4[1] - 14 * mm, A4[0] - 17 * mm, A4[1] - 14 * mm)
        canvas.setFont("Helvetica", 7.4)
        canvas.setFillColor(MUTED)
        canvas.drawString(17 * mm, A4[1] - 12 * mm, "AgriMarché — rapport de projet IFT533")
        canvas.drawRightString(A4[0] - 17 * mm, A4[1] - 12 * mm, "IUT de Ngaoundéré · 2026-2027")
        canvas.line(17 * mm, 14 * mm, A4[0] - 17 * mm, 14 * mm)
        canvas.drawString(17 * mm, 9 * mm, "MongoDB 8.0 · Redis 7.4 · Java 21 · React 18")
        canvas.drawRightString(A4[0] - 17 * mm, 9 * mm, str(doc.page))
        canvas.restoreState()

    def decorate_cover(self, canvas, doc):
        canvas.saveState()
        canvas.setFillColor(GREEN_800)
        canvas.rect(0, A4[1] - 12 * mm, A4[0], 12 * mm, stroke=0, fill=1)
        canvas.setFillColor(TERRACOTTA)
        canvas.rect(0, 0, A4[0], 5 * mm, stroke=0, fill=1)
        canvas.restoreState()

    def afterFlowable(self, flowable):
        if isinstance(flowable, Paragraph) and flowable.style.name in ("H2", "H3"):
            level = 0 if flowable.style.name == "H2" else 1
            text = flowable.getPlainText()
            # Cle sans apostrophe ni guillemet : ReportLab relit la cle du TOC.
            key = "toc-" + hashlib.md5(text.encode("utf-8")).hexdigest()[:12]
            self.canv.bookmarkPage(key)
            self.notify("TOCEntry", (level, text, self.page, key))


def build_report():
    md = (ROOT / "docs/rapport/rapport.md").read_text(encoding="utf-8")
    blocks = parse_markdown(md)

    story = []
    index = 0

    # --- page de garde : tout ce qui precede le premier titre de niveau 2 ---
    story.append(Spacer(1, 38 * mm))
    while index < len(blocks) and blocks[index][0] != "h2":
        kind, value = blocks[index]
        if kind == "h1":
            story.append(Paragraph(inline(value), COVER_TITLE))
        elif kind == "h3":
            story.append(Paragraph(inline(value), COVER_SUB))
        elif kind == "p":
            story.append(Paragraph(inline(value), META))
        elif kind == "table":
            story.append(Spacer(1, 6))
            story.append(make_table(value))
        elif kind == "hr":
            story.append(Spacer(1, 4))
        index += 1

    story.append(Spacer(1, 10))
    story.append(HRFlowable(width="40%", thickness=2, color=TERRACOTTA, hAlign="LEFT"))
    story.append(Spacer(1, 14))
    story.append(Paragraph("Projet en binôme · sujet P01 · MongoDB + Redis", META))
    story.append(Paragraph("Dépôt : ift533-2026-p01-agrimarche · Licence MIT", META))

    story.append(NextPageTemplate("main"))
    story.append(PageBreak())

    toc = TableOfContents()
    toc.levelStyles = [
        ParagraphStyle("TOC1", fontName="Helvetica-Bold", fontSize=10.5, leading=17,
                       textColor=GREEN_800, leftIndent=0, firstLineIndent=0),
        ParagraphStyle("TOC2", fontName="Helvetica", fontSize=9.4, leading=14,
                       textColor=colors.HexColor("#3b453c"), leftIndent=16),
    ]
    story.append(Paragraph("Table des matières", H2_NOTOC))
    story.append(Spacer(1, 6))
    story.append(toc)
    story.append(PageBreak())

    # --- corps : chaque grande section commence sur une nouvelle page ---
    first_section = True
    while index < len(blocks):
        kind, value = blocks[index]

        if kind == "h2" and value.lower().startswith("table des matières"):
            index += 1
            while index < len(blocks) and blocks[index][0] != "h2":
                index += 1
            continue

        if kind == "h2":
            if not first_section:
                story.append(PageBreak())
            first_section = False
            story.append(Paragraph(inline(value), H2))
        elif kind == "h3":
            story.append(Paragraph(inline(value), H3))
        elif kind == "hr":
            story.append(Spacer(1, 3))
        elif kind == "p":
            story.append(Paragraph(inline(value), BODY))
        elif kind == "quote":
            story.append(Paragraph(inline(value), QUOTE))
        elif kind in ("ul", "ol"):
            items = [ListItem(Paragraph(inline(item), BODY), leftIndent=14) for item in value]
            story.append(ListFlowable(
                items,
                bulletType="bullet" if kind == "ul" else "1",
                start="•" if kind == "ul" else 1,
                leftIndent=14, bulletFontSize=9, bulletColor=GREEN_500,
                spaceAfter=8,
            ))
        elif kind == "code":
            story.append(make_code(value))
        elif kind == "table":
            story.append(make_table(value))
            story.append(Spacer(1, 4))

        index += 1

    out = ROOT / "docs/rapport/rapport.pdf"
    doc = ReportDoc(str(out))
    doc.multiBuild(story)
    return out, doc.page


# --------------------------------------------------------------------------
# Presentation 16:9 (memes contenus que slides.json / pptx)
# --------------------------------------------------------------------------
def wrap_text(text, font, size, max_width):
    words = text.split()
    lines, current = [], ""
    for word in words:
        candidate = f"{current} {word}".strip()
        if stringWidth(candidate, font, size) <= max_width or not current:
            current = candidate
        else:
            lines.append(current)
            current = word
    if current:
        lines.append(current)
    return lines


def build_deck():
    deck = json.loads((ROOT / "docs/presentation/slides.json").read_text(encoding="utf-8"))
    slides = deck["slides"]
    total = len(slides)

    from reportlab.pdfgen import canvas as pdfcanvas

    width, height = 13.333 * 72, 7.5 * 72
    out = ROOT / "docs/presentation/presentation.pdf"
    pdf = pdfcanvas.Canvas(str(out), pagesize=(width, height))
    pdf.setTitle("AgriMarché — présentation IFT533")

    navy = GREEN_800
    ink = colors.HexColor("#1c241e")

    def footer(index):
        pdf.setFont("Helvetica", 10)
        pdf.setFillColor(MUTED)
        pdf.drawString(1.05 * 72, 0.36 * 72, "AgriMarché · IFT533")
        pdf.drawRightString(width - 0.85 * 72, 0.36 * 72, f"{index} / {total}")

    for index, slide in enumerate(slides, start=1):
        pdf.setFillColor(CREAM)
        pdf.rect(0, 0, width, height, stroke=0, fill=1)
        pdf.setFillColor(navy)
        pdf.rect(0, 0, 0.3 * 72, height, stroke=0, fill=1)
        pdf.setFillColor(colors.Color(0.77, 0.38, 0.17, alpha=0.10))
        pdf.circle(width + 10, -30, 150, stroke=0, fill=1)

        if slide.get("layout") == "cover":
            pdf.setFillColor(navy)
            pdf.roundRect(width - 2.6 * 72, height - 2.5 * 72, 1.5 * 72, 1.5 * 72, 18,
                          stroke=0, fill=1)
            pdf.setFillColor(CREAM)
            pdf.setFont("Helvetica-Bold", 34)
            pdf.drawCentredString(width - 1.85 * 72, height - 1.82 * 72, "AM")

            pdf.setFillColor(TERRACOTTA)
            pdf.setFont("Helvetica-Bold", 12)
            pdf.drawString(1.05 * 72, height - 1.3 * 72,
                           (slide.get("kicker") or "").upper())

            pdf.setFillColor(GREEN_900)
            pdf.setFont("Times-Bold", 60)
            pdf.drawString(1.05 * 72, height - 2.7 * 72, slide["title"])

            pdf.setFillColor(GREEN_700)
            pdf.setFont("Helvetica", 19)
            y = height - 3.3 * 72
            for line in wrap_text(slide.get("subtitle", ""), "Helvetica", 19, 9.4 * 72):
                pdf.drawString(1.05 * 72, y, line)
                y -= 26

            pdf.setFillColor(ink)
            pdf.setFont("Helvetica", 14)
            y = height - 4.55 * 72
            for bullet in slide.get("bullets", []):
                for line_index, line in enumerate(
                        wrap_text(bullet, "Helvetica", 14, 10.2 * 72)):
                    pdf.setFillColor(GREEN_500)
                    if line_index == 0:
                        pdf.drawString(1.05 * 72, y, "•")
                    pdf.setFillColor(ink)
                    pdf.drawString(1.3 * 72, y, line)
                    y -= 20
                y -= 8

            pdf.setFillColor(MUTED)
            pdf.setFont("Helvetica", 11)
            pdf.drawString(1.05 * 72, 0.55 * 72, deck["meta"])
            pdf.drawRightString(width - 0.85 * 72, 0.55 * 72, f"{index} / {total}")
            pdf.showPage()
            continue

        pdf.setFillColor(TERRACOTTA)
        pdf.setFont("Helvetica-Bold", 12)
        pdf.drawString(1.05 * 72, height - 0.85 * 72, (slide.get("kicker") or "").upper())

        pdf.setFillColor(GREEN_900)
        pdf.setFont("Times-Bold", 32)
        y = height - 1.45 * 72
        for line in wrap_text(slide["title"], "Times-Bold", 32, 10.6 * 72):
            pdf.drawString(1.05 * 72, y, line)
            y -= 38

        y -= 16
        pdf.setFont("Helvetica", 16)
        for bullet in slide.get("bullets", []):
            lines = wrap_text(bullet, "Helvetica", 16, 10.2 * 72)
            for line_index, line in enumerate(lines):
                if line_index == 0:
                    pdf.setFillColor(GREEN_500)
                    pdf.drawString(1.05 * 72, y, "•")
                pdf.setFillColor(ink)
                pdf.drawString(1.3 * 72, y, line)
                y -= 22
            y -= 10

        stat = slide.get("stat")
        if stat:
            pdf.setFillColor(GREEN_500)
            pdf.rect(9.95 * 72, 5.5 * 72, 4, 1.0 * 72, stroke=0, fill=1)
            pdf.setFillColor(GREEN_800)
            pdf.setFont("Times-Bold", 34)
            pdf.drawRightString(width - 0.9 * 72, 5.95 * 72, str(stat["value"]))
            pdf.setFillColor(MUTED)
            pdf.setFont("Helvetica", 10)
            label_y = 5.62 * 72
            for line in wrap_text(stat["label"], "Helvetica", 10, 2.0 * 72):
                pdf.drawRightString(width - 0.9 * 72, label_y, line)
                label_y -= 13

        footer(index)
        pdf.showPage()

    pdf.save()
    return out, total


def main():
    target = sys.argv[1] if len(sys.argv) > 1 else "all"
    if target in ("report", "all"):
        path, pages = build_report()
        print(f"{path} ecrit ({pages} pages)")
    if target in ("deck", "all"):
        path, count = build_deck()
        print(f"{path} ecrit ({count} diapositives)")


if __name__ == "__main__":
    main()

"""Construit presentation.pptx a partir de slides.json (python-pptx)."""
import json
import sys
from pathlib import Path

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN
from pptx.util import Emu, Inches, Pt

CREAM = RGBColor(0xF8, 0xF4, 0xE9)
GREEN_900 = RGBColor(0x12, 0x29, 0x1C)
GREEN_800 = RGBColor(0x1A, 0x3D, 0x29)
GREEN_700 = RGBColor(0x24, 0x56, 0x3A)
GREEN_500 = RGBColor(0x2F, 0x7D, 0x4A)
TERRACOTTA = RGBColor(0xC4, 0x60, 0x2C)
MUTED = RGBColor(0x6D, 0x75, 0x68)
INK = RGBColor(0x1C, 0x24, 0x1E)

ROOT = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
deck = json.loads((ROOT / "docs/presentation/slides.json").read_text(encoding="utf-8"))

prs = Presentation()
prs.slide_width = Inches(13.333)
prs.slide_height = Inches(7.5)
blank = prs.slide_layouts[6]

FONT_TITLE = "Georgia"
FONT_BODY = "Arial"


def add_rect(slide, left, top, width, height, color):
    from pptx.enum.shapes import MSO_SHAPE
    shape = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, left, top, width, height)
    shape.fill.solid()
    shape.fill.fore_color.rgb = color
    shape.line.fill.background()
    return shape


def add_text(slide, left, top, width, height, text, size, color, bold=False,
             font=FONT_BODY, align=PP_ALIGN.LEFT, spacing=None):
    box = slide.shapes.add_textbox(left, top, width, height)
    frame = box.text_frame
    frame.word_wrap = True
    frame.margin_left = 0
    frame.margin_right = 0
    frame.margin_top = 0
    frame.margin_bottom = 0
    paragraph = frame.paragraphs[0]
    paragraph.alignment = align
    run = paragraph.add_run()
    run.text = text
    run.font.size = Pt(size)
    run.font.color.rgb = color
    run.font.bold = bold
    run.font.name = font
    if spacing is not None:
        run.font._rPr.set("spc", str(int(spacing * 100)))
    return box


def footer(slide, index, total):
    add_text(slide, Inches(1.05), Inches(7.05), Inches(5), Inches(0.3),
             "AgriMarché · IFT533", 10, MUTED)
    add_text(slide, Inches(11.6), Inches(7.05), Inches(1.2), Inches(0.3),
             f"{index} / {total}", 10, MUTED, align=PP_ALIGN.RIGHT)


total = len(deck["slides"])
for index, slide_data in enumerate(deck["slides"], start=1):
    slide = prs.slides.add_slide(blank)
    background = slide.background.fill
    background.solid()
    background.fore_color.rgb = CREAM

    # bande verticale
    add_rect(slide, 0, 0, Inches(0.28), prs.slide_height, GREEN_800)

    if slide_data.get("layout") == "cover":
        add_rect(slide, Inches(11.0), Inches(0.9), Inches(1.5), Inches(1.5), GREEN_800)
        add_text(slide, Inches(11.0), Inches(1.42), Inches(1.5), Inches(0.6), "AM", 34, CREAM,
                 bold=True, align=PP_ALIGN.CENTER)
        add_text(slide, Inches(1.05), Inches(1.15), Inches(9), Inches(0.4),
                 (slide_data.get("kicker") or "").upper(), 12, TERRACOTTA, bold=True, spacing=2)
        add_text(slide, Inches(1.05), Inches(1.6), Inches(9.6), Inches(1.2),
                 slide_data["title"], 58, GREEN_900, bold=True, font=FONT_TITLE)
        add_text(slide, Inches(1.05), Inches(2.85), Inches(9.2), Inches(0.9),
                 slide_data.get("subtitle", ""), 20, GREEN_700)
        bullets = slide_data.get("bullets", [])
        for offset, bullet in enumerate(bullets):
            add_text(slide, Inches(1.05), Inches(4.05 + offset * 0.62), Inches(10.4), Inches(0.5),
                     "•   " + bullet, 14, INK)
        add_text(slide, Inches(1.05), Inches(6.55), Inches(10.6), Inches(0.4), deck["meta"], 11, MUTED)
        add_text(slide, Inches(11.5), Inches(6.55), Inches(1.3), Inches(0.4),
                 f"{index} / {total}", 10, MUTED, align=PP_ALIGN.RIGHT)
        continue

    add_text(slide, Inches(1.05), Inches(0.72), Inches(9), Inches(0.4),
             (slide_data.get("kicker") or "").upper(), 12, TERRACOTTA, bold=True, spacing=2)
    add_text(slide, Inches(1.05), Inches(1.12), Inches(10.6), Inches(1.4),
             slide_data["title"], 32, GREEN_900, bold=True, font=FONT_TITLE)

    bullets = slide_data.get("bullets", [])
    top = 2.6
    for bullet in bullets:
        add_text(slide, Inches(1.05), Inches(top), Inches(10.5), Inches(0.8), "•   " + bullet, 16, INK)
        top += 0.78

    stat = slide_data.get("stat")
    if stat:
        add_rect(slide, Inches(10.55), Inches(5.55), Inches(0.05), Inches(1.0), GREEN_500)
        add_text(slide, Inches(10.75), Inches(5.45), Inches(2.1), Inches(0.6),
                 str(stat["value"]), 34, GREEN_800, bold=True, font=FONT_TITLE, align=PP_ALIGN.RIGHT)
        add_text(slide, Inches(10.75), Inches(6.12), Inches(2.1), Inches(0.5),
                 stat["label"], 10, MUTED, align=PP_ALIGN.RIGHT)

    footer(slide, index, total)

out = ROOT / "docs/presentation/presentation.pptx"
prs.save(out)
print(f"{out} ecrit ({total} diapositives)")

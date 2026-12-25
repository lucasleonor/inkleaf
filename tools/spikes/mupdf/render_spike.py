#!/usr/bin/env python3
"""
MuPDF engine spike (plan 1.2) — end-to-end proof.

Generates one test file in each of the three formats the reader must support
(CBZ = comic/manga, PDF, EPUB = novel), renders each with MuPDF (`mutool draw`,
exactly the same engine as the later Android JNI binding) to a PNG and
checks that the result has the expected dimensions and is NOT empty (real
dark pixels from the drawn content).

Retires the #1 project risk: "Does MuPDF render our three formats to pixels?"

Exit 0 = all formats passed, otherwise != 0.
"""
from __future__ import annotations

import io
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

PAGE_W, PAGE_H = 800, 1200          # Native fixture size
RENDER_DPI = 150
MIN_DIM = 200                        # Render must be at least this large
DARK_THRESHOLD = 80                  # pixels below this count as "dark content"
MIN_DARK_PIXELS = 500               # that many dark pixels = not empty


def make_page_image(label: str, n: int) -> Image.Image:
    """A recognizable page image: frame + bars + text → guaranteed not empty."""
    img = Image.new("RGB", (PAGE_W, PAGE_H), "white")
    d = ImageDraw.Draw(img)
    d.rectangle([10, 10, PAGE_W - 10, PAGE_H - 10], outline="black", width=6)
    d.rectangle([40, 40, PAGE_W - 40, 160], fill="black")
    for i in range(6):
        y = 220 + i * 150
        d.rectangle([60, y, PAGE_W - 60, y + 90], fill=(20, 20, 20))
    font = ImageFont.load_default()
    d.text((60, 90), f"{label} — page {n}", fill="white", font=font)
    return img


def make_cbz(path: Path) -> None:
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for n in (1, 2):
            buf = io.BytesIO()
            make_page_image("CBZ", n).save(buf, "PNG")
            z.writestr(f"page{n:02d}.png", buf.getvalue())


def make_pdf(path: Path) -> None:
    p1 = make_page_image("PDF", 1)
    p2 = make_page_image("PDF", 2)
    p1.save(path, "PDF", save_all=True, append_images=[p2], resolution=72.0)


def make_epub(path: Path) -> None:
    """Minimal valid EPUB3 with one text chapter (reflow path)."""
    container = (
        '<?xml version="1.0"?>\n'
        '<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">\n'
        '  <rootfiles><rootfile full-path="OEBPS/content.opf" '
        'media-type="application/oebps-package+xml"/></rootfiles>\n'
        "</container>\n"
    )
    opf = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid">\n'
        '  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">\n'
        '    <dc:identifier id="bookid">urn:uuid:spike-0001</dc:identifier>\n'
        "    <dc:title>MuPDF Spike Novel</dc:title>\n"
        '    <dc:language>de</dc:language>\n'
        "  </metadata>\n"
        "  <manifest>\n"
        '    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>\n'
        '    <item id="ch1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>\n'
        "  </manifest>\n"
        '  <spine><itemref idref="ch1"/></spine>\n'
        "</package>\n"
    )
    nav = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">\n'
        '<head><title>Nav</title></head><body><nav epub:type="toc">\n'
        '<ol><li><a href="chapter1.xhtml">Chapter 1</a></li></ol></nav></body></html>\n'
    )
    para = ("The sun rose over the ruined tower and painted the sky deep black on white. " * 12)
    chapter = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter 1</title></head>\n'
        f"<body><h1>Chapter 1</h1><p>{para}</p><p>{para}</p></body></html>\n"
    )
    with zipfile.ZipFile(path, "w") as z:
        # mimetype MUST be the first file and uncompressed (EPUB spec)
        zi = zipfile.ZipInfo("mimetype")
        zi.compress_type = zipfile.ZIP_STORED
        z.writestr(zi, "application/epub+zip")
        z.writestr("META-INF/container.xml", container)
        z.writestr("OEBPS/content.opf", opf)
        z.writestr("OEBPS/nav.xhtml", nav)
        z.writestr("OEBPS/chapter1.xhtml", chapter)


def render_page1(doc: Path, out_png: Path) -> None:
    subprocess.run(
        ["mutool", "draw", "-r", str(RENDER_DPI), "-o", str(out_png), str(doc), "1"],
        check=True, capture_output=True,
    )


def check_rendered(out_png: Path) -> tuple[bool, str]:
    if not out_png.exists() or out_png.stat().st_size == 0:
        return False, "no/empty PNG"
    img = Image.open(out_png).convert("L")
    w, h = img.size
    if w < MIN_DIM or h < MIN_DIM:
        return False, f"too small: {w}x{h}"
    dark = sum(1 for px in img.getdata() if px < DARK_THRESHOLD)
    if dark < MIN_DARK_PIXELS:
        return False, f"empty: only {dark} dark pixels"
    return True, f"{w}x{h}, {dark} dark pixels"


def main() -> int:
    if not shutil.which("mutool"):
        print("ERROR: mutool (MuPDF) not found", file=sys.stderr)
        return 2
    ver = subprocess.run(["mutool", "-v"], capture_output=True, text=True)
    print(f"MuPDF: {(ver.stdout + ver.stderr).strip()}")

    fmts = {"CBZ": make_cbz, "PDF": make_pdf, "EPUB": make_epub}
    exts = {"CBZ": "cbz", "PDF": "pdf", "EPUB": "epub"}
    work = Path(tempfile.mkdtemp(prefix="mupdf-spike-"))
    all_ok = True
    print(f"\nWorking directory: {work}\n")
    print(f"{'Format':6} {'Render':8} Detail")
    print("-" * 50)
    for fmt, builder in fmts.items():
        doc = work / f"sample.{exts[fmt]}"
        out = work / f"{fmt.lower()}-p1.png"
        try:
            builder(doc)
            render_page1(doc, out)
            ok, detail = check_rendered(out)
        except subprocess.CalledProcessError as e:
            ok, detail = False, f"mutool error: {e.stderr.decode(errors='replace')[:80]}"
        except Exception as e:  # noqa: BLE001 — spike should surface every error
            ok, detail = False, f"{type(e).__name__}: {e}"
        all_ok &= ok
        print(f"{fmt:6} {'OK' if ok else 'FAIL':8} {detail}")

    print("-" * 50)
    print("RESULT:", "ALL FORMATS PASSED ✓" if all_ok else "FAILED ✗")
    shutil.rmtree(work, ignore_errors=True)
    return 0 if all_ok else 1


if __name__ == "__main__":
    raise SystemExit(main())

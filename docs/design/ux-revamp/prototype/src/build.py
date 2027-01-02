#!/usr/bin/env python3
"""Joins src/ into offline pages, each one file: the page, the app's own font (subset) and the icons, all inside it.

    python3 build.py <folder of @material-design-icons/svg 0.14.15> <res/font folder>

Needs fonttools and brotli. The icons are Google's Material icons (Apache-2.0); the font is Plus Jakarta Sans (OFL),
from the app's own resources. The results are committed, so nobody needs to run this to open them:
../index.html, the first design, and ../../addendum/index.html, the same with days.js and days.css laid over it.
"""
import base64, io, json, pathlib, re, sys
from fontTools import subset
from fontTools.ttLib import TTFont

here = pathlib.Path(__file__).parent
icons_dir, fonts = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
face = ""
for weight, name in ((400, "regular"), (500, "medium"), (600, "semibold"), (700, "bold"), (800, "extrabold")):
    font = TTFont(fonts / f"plus_jakarta_sans_{name}.ttf", recalcTimestamp=False)
    s = subset.Subsetter(subset.Options(layout_features=["*"], flavor="woff2"))
    s.populate(text="".join(map(chr, range(32, 127))) + "·½“”’–—…×−★é°")
    s.subset(font)
    font.flavor = "woff2"
    out = io.BytesIO()
    font.save(out)
    face += f"@font-face{{font-family:Jakarta;font-weight:{weight};src:url(data:font/woff2;base64,{base64.b64encode(out.getvalue()).decode()})}}\n"


def build(out, title, extra=()):
    js = "\n".join((here / f).read_text() for f in ("data.js", "art.js", "app.js"))
    css = (here / "style.css").read_text()
    if extra:  # before the page starts itself
        at = js.index("window.addEventListener('hashchange'")
        js = js[:at] + "\n".join((here / f).read_text() for f in extra if f.endswith(".js")) + js[at:]
        css += "".join((here / f).read_text() for f in extra if f.endswith(".css"))
    names = set(re.findall(r"'([a-z][a-z0-9_]+)'", js))
    icons = {}
    for n in sorted(names):
        f = icons_dir / "round" / f"{n}.svg"
        if f.exists():
            icons[n] = re.search(r"<svg[^>]*>(.*)</svg>", f.read_text(), re.S).group(1).strip()
    html = f"""<!DOCTYPE html>
<html lang="en-GB"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; font-src data:; img-src data:">
<title>{title}</title>
<!-- Built by src/build.py. Font: Plus Jakarta Sans (SIL Open Font License 1.1). Icons: Material icons by Google (Apache License 2.0). -->
<style>
{face}{css}</style></head>
<body><div class="demobar"><span>Prototype, made-up data</span><button data-d="back">Back</button><button data-o="1">Demo</button></div>
<main class="stage"><aside class="side" aria-label="Demo controls"></aside><div class="phone"><div id="app"></div></div></main>
<script>
(() => {{
const ICONS = {json.dumps(icons)};
{js}}})();</script></body></html>
"""
    out.parent.mkdir(exist_ok=True)
    out.write_text(html)
    print(out.parent.name, len(html) // 1024, "KB,", len(icons), "icons")


build(here.parent / "index.html", "HyperShop UX prototype")
build(here.parents[1] / "addendum" / "index.html", "HyperShop UX prototype: eating days", ("days.js", "days.css"))

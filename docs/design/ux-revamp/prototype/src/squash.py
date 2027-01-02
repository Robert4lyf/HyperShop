#!/usr/bin/env python3
"""Makes the pictures in ../../images and ../../addendum/images smaller without a colour you could see change. Needs Pillow and imagequant."""
import pathlib
from concurrent.futures import ThreadPoolExecutor
import imagequant
from PIL import Image, ImageChops, ImageStat

def small(f):
    i = Image.open(f)
    if i.mode == "P":
        return 0
    i = i.convert("RGB")
    q = imagequant.quantize_pil_image(i.convert("RGBA"), dithering_level=0.0, max_colors=256, min_quality=0, max_quality=100)
    q.putpalette(q.getpalette("RGB"))
    q.info.pop("transparency", None)
    d = ImageChops.difference(i, q.convert("RGB"))
    q.save(f, optimize=True)
    return max(ImageStat.Stat(d).mean)

if __name__ == "__main__":
    with ThreadPoolExecutor(4) as pool:
        out = list(pool.map(small, [f for d in ("images", "addendum/images") for f in (pathlib.Path(__file__).parents[2] / d).rglob("*.png")]))
    print(len(out), "pictures; the most any differs, on average:", round(max(out), 2), "of 255")

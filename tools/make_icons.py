#!/usr/bin/env python3
"""Builds the launcher icon, splash icon, in-app logo and Play Store graphics
from the official Postal Achievers logo on postalachievers.in."""
import io, json, os, re, sys, urllib.request, urllib.parse
from PIL import Image, ImageDraw, ImageFont, ImageChops, ImageFilter

SITE = "https://postalachievers.in/"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res", "drawable-xxxhdpi")
STORE = os.path.join(ROOT, "store")
INDIGO, SAFFRON, CORAL, TEAL, INK = (59, 47, 201), (255, 176, 32), (255, 90, 95), (15, 168, 154), (21, 19, 43)
UA = {"User-Agent": "Mozilla/5.0 (PostalAchievers icon builder)"}

def get(url, limit=8_000_000):
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=25) as r:
        return r.read(limit)

def candidates():
    seen = []
    def add(u):
        if u:
            u = urllib.parse.urljoin(SITE, u.strip())
            if u not in seen: seen.append(u)
    for p in ["assets/logo.png", "assets/logo.jpg", "assets/logo.jpeg", "assets/logo.webp", "assets/img/logo.png", "assets/images/logo.png", "logo.png", "logo.jpg"]:
        add(p)
    for page in ["", "login.php"]:
        try:
            html = get(SITE + page).decode("utf-8", "ignore")
        except Exception as e:
            print("page", page, "failed:", e); continue
        for m in re.finditer(r'<img[^>]+src=["\']([^"\']+)["\'][^>]*>', html, re.I):
            tag = m.group(0).lower()
            if "logo" in tag or "brand" in tag: add(m.group(1))
        for m in re.finditer(r'<link[^>]+rel=["\'][^"\']*(apple-touch-icon|icon)[^"\']*["\'][^>]*>', html, re.I):
            h = re.search(r'href=["\']([^"\']+)', m.group(0)); add(h and h.group(1))
        m = re.search(r'<link[^>]+rel=["\']manifest["\'][^>]*href=["\']([^"\']+)', html, re.I) or re.search(r'href=["\']([^"\']+)["\'][^>]*rel=["\']manifest', html, re.I)
        if m:
            try:
                man = json.loads(get(urllib.parse.urljoin(SITE, m.group(1))).decode("utf-8", "ignore"))
                icons = sorted(man.get("icons", []), key=lambda i: -int((i.get("sizes", "0x0").split("x")[0] or 0) if i.get("sizes", "").split("x")[0].isdigit() else 0))
                for i in icons: add(urllib.parse.urljoin(urllib.parse.urljoin(SITE, m.group(1)), i.get("src", "")))
            except Exception as e: print("manifest failed:", e)
        m = re.search(r'<meta[^>]+property=["\']og:image["\'][^>]+content=["\']([^"\']+)', html, re.I); add(m and m.group(1))
    return seen

def load_logo():
    best = None
    for u in candidates():
        try:
            im = Image.open(io.BytesIO(get(u))); im.load()
            im = im.convert("RGBA")
            print(f"candidate {u}: {im.size}")
            if min(im.size) >= 96 and (best is None or min(im.size) > min(best[1].size) * 1.5):
                best = (u, im)
                if min(im.size) >= 400: break
        except Exception as e:
            print(f"skip {u}: {e}")
    if best:
        print("USING LOGO:", best[0]); return best[1], True
    print("WARNING: logo not reachable, using placeholder")
    im = Image.new("RGBA", (600, 600), (255, 255, 255, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((20, 20, 580, 580), 140, fill=INDIGO)
    d.ellipse((330, 40, 560, 270), fill=SAFFRON)
    d.text((300, 320), "PA", fill="white", font=font(260), anchor="mm")
    return im, False

def font(size):
    for f in ["/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf", "DejaVuSans-Bold.ttf"]:
        try: return ImageFont.truetype(f, size)
        except Exception: pass
    return ImageFont.load_default(size=size)

def trim(im):
    """Remove plain white / transparent margins around the logo."""
    rgb = Image.new("RGB", im.size, (255, 255, 255)); rgb.paste(im, mask=im.split()[3])
    diff = ImageChops.difference(rgb, Image.new("RGB", im.size, (255, 255, 255))).convert("L").point(lambda p: 255 if p > 18 else 0)
    alpha = im.split()[3].point(lambda p: 255 if p > 20 else 0)
    box = ImageChops.multiply(diff, alpha).getbbox()
    return im.crop(box) if box else im

def fit(im, box):
    im = im.copy(); im.thumbnail((box, box), Image.LANCZOS); return im

def paste_center(canvas, im, cy=None):
    x = (canvas.width - im.width) // 2; y = ((canvas.height - im.height) // 2) if cy is None else cy - im.height // 2
    canvas.alpha_composite(im, (x, y))

def circle(size, color):
    c = Image.new("RGBA", (size * 4, size * 4), (0, 0, 0, 0))
    ImageDraw.Draw(c).ellipse((0, 0, size * 4 - 1, size * 4 - 1), fill=color)
    return c.resize((size, size), Image.LANCZOS)

def main():
    os.makedirs(RES, exist_ok=True); os.makedirs(STORE, exist_ok=True)
    raw, real = load_logo()
    logo = trim(raw)
    print("trimmed logo:", logo.size)

    # Adaptive icon foreground: 108dp canvas (432px), safe zone 66dp → logo inside ~264px
    fg = Image.new("RGBA", (432, 432), (0, 0, 0, 0)); paste_center(fg, fit(logo, 262)); fg.save(os.path.join(RES, "ic_launcher_fg.png"))

    # Android 12+ splash icon: 288dp canvas (1152px), visible circle 192dp (768px)
    sp = Image.new("RGBA", (1152, 1152), (0, 0, 0, 0))
    paste_center(sp, circle(740, (255, 255, 255, 255)))
    paste_center(sp, fit(logo, 500)); sp.save(os.path.join(RES, "splash_icon.png"))

    # In-app logo
    pl = Image.new("RGBA", (512, 512), (0, 0, 0, 0)); paste_center(pl, fit(logo, 500)); pl.save(os.path.join(RES, "pa_logo.png"))

    # Play Store icon 512x512 (no transparency; Play adds its own rounding)
    ic = Image.new("RGBA", (512, 512), (255, 255, 255, 255)); paste_center(ic, fit(logo, 380))
    ic.convert("RGB").save(os.path.join(STORE, "icon-512.png"))

    # Feature graphic 1024x500
    fg2 = Image.new("RGBA", (1024, 500), INDIGO + (255,))
    d = ImageDraw.Draw(fg2)
    d.ellipse((760, -170, 1160, 230), fill=SAFFRON); d.ellipse((-90, 380, 130, 600), fill=(84, 73, 210))
    d.rounded_rectangle((860, 330, 960, 430), 28, fill=CORAL); d.ellipse((700, 400, 750, 450), fill=TEAL)
    card = Image.new("RGBA", (270, 270), (0, 0, 0, 0)); ImageDraw.Draw(card).rounded_rectangle((0, 0, 269, 269), 60, fill="white")
    paste_center(card, fit(logo, 220)); sh = Image.new("RGBA", (300, 300), (0, 0, 0, 0)); ImageDraw.Draw(sh).rounded_rectangle((15, 25, 285, 295), 60, fill=(0, 0, 0, 70))
    fg2.alpha_composite(sh.filter(ImageFilter.GaussianBlur(12)), (55, 95)); fg2.alpha_composite(card, (70, 115))
    d = ImageDraw.Draw(fg2)
    d.text((380, 170), "Postal Achievers", font=font(58), fill="white")
    d.text((382, 245), "Crack your postal exam", font=font(30), fill=(255, 255, 255, 220))
    d.rounded_rectangle((380, 300, 700, 352), 26, fill=SAFFRON)
    d.text((540, 326), "MTS · Postman · PA/SA", font=font(22), fill=INK, anchor="mm")
    fg2.convert("RGB").save(os.path.join(STORE, "feature-1024x500.png"))
    with open(os.path.join(STORE, "logo-source.txt"), "w") as f: f.write("real logo\n" if real else "PLACEHOLDER - logo was not reachable\n")
    print("icons done")

if __name__ == "__main__":
    main()

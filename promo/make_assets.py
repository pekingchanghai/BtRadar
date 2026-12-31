#!/usr/bin/env python3
"""生成推广素材：应用图标、商店宣传图、分享海报、带文案截图。

用法：/home/eric/.workbuddy/binaries/python/envs/default/bin/python promo/make_assets.py
依赖：Pillow、segno。输出到 promo/ 目录。
"""
from __future__ import annotations

import math
from pathlib import Path

import segno
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
PROMO = ROOT / "promo"
SHOTS = ROOT / "screenshots"
STORE_DIR = PROMO / "store"
SOCIAL_DIR = PROMO / "social"

FONT_BOLD = ("/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc", 2)
FONT_MED = ("/usr/share/fonts/opentype/noto/NotoSansCJK-Medium.ttc", 2)
FONT_REG = ("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc", 2)

BG = "#05080F"
CARD = "#101828"
STROKE = "#1E2D48"
TEXT = "#EAF2FF"
TEXT2 = "#8DA2C0"
TEXT3 = "#5D7190"
ACCENT = "#37E0C8"
WARN = "#FFB454"
DOWNLOAD_URL = "https://github.com/pekingchanghai/BtRadar/releases/latest"


def font(spec, size):
    path, index = spec
    return ImageFont.truetype(path, size, index=index)


def vertical_gradient(size, top, bottom):
    w, h = size
    img = Image.new("RGB", size, top)
    d = ImageDraw.Draw(img)
    t = tuple(int(top[i : i + 2], 16) for i in (1, 3, 5))
    b = tuple(int(bottom[i : i + 2], 16) for i in (1, 3, 5))
    for y in range(h):
        k = y / max(1, h - 1)
        d.line([(0, y), (w, y)], fill=tuple(int(t[i] + (b[i] - t[i]) * k) for i in range(3)))
    return img


def add_glow(img, center, radius, color, alpha=90):
    """在 RGB 图上叠加一团径向光晕。"""
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    r, g, b = tuple(int(color[i : i + 2], 16) for i in (1, 3, 5))
    for i in range(radius, 0, -2):
        a = int(alpha * (1 - i / radius) ** 2)
        d.ellipse(
            [center[0] - i, center[1] - i, center[0] + i, center[1] + i],
            fill=(r, g, b, a),
        )
    img.paste(Image.alpha_composite(img.convert("RGBA"), layer).convert("RGB"))


def draw_icon(size: int, rounded: bool = False) -> Image.Image:
    """按 ic_launcher_foreground.xml 的几何绘制应用图标（4x 超采样）。"""
    s = 4
    n = size * s
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # 背景（#07111C）加一点中心光晕
    bg = Image.new("RGB", (n, n), "#07111C")
    add_glow(bg, (n * 0.5, n * 0.5), int(n * 0.55), "#1F6B7A", alpha=105)
    img.paste(bg.convert("RGBA"), (0, 0))

    k = n / 108.0  # viewport 108 -> 像素
    cx = cy = n / 2

    def ring(r, color, width):
        rr = r * k
        w = max(1, int(round(width * k)))
        d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], outline=color, width=w)

    ring(30, "#1F4B5A", 3.0)
    ring(18, "#2BB8C4", 4.5)

    # 右上 90° 高亮弧（-90° → 0°），带圆头
    rr = 30 * k
    w = 4.5 * k
    d.arc([cx - rr, cy - rr, cx + rr, cy + rr], start=-90, end=0, fill="#7CF5E3", width=int(round(w)))
    for ang in (-90, 0):
        a = math.radians(ang)
        px, py = cx + rr * math.cos(a), cy + rr * math.sin(a)
        d.ellipse([px - w / 2, py - w / 2, px + w / 2, py + w / 2], fill="#7CF5E3")

    for r, color in ((8, "#5CF2D6"), (4.5, "#EFFFFB")):
        rr2 = r * k
        d.ellipse([cx - rr2, cy - rr2, cx + rr2, cy + rr2], fill=color)

    img = img.resize((size, size), Image.LANCZOS)
    if rounded:
        mask = Image.new("L", (size, size), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, size, size], radius=int(size * 0.22), fill=255)
        img.putalpha(mask)
    return img


def rounded_image(im: Image.Image, radius: int) -> Image.Image:
    im = im.convert("RGBA")
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, im.width, im.height], radius=radius, fill=255)
    out = Image.new("RGBA", im.size, (0, 0, 0, 0))
    out.paste(im, (0, 0), mask)
    return out


def phone(img: Image.Image, height: int, border="#2A3D5E") -> Image.Image:
    """把截图缩放到指定高度并加圆角边框投影。"""
    w = int(round(height * img.width / img.height))
    shot = img.convert("RGB").resize((w, height), Image.LANCZOS)
    radius = int(w * 0.075)
    shot = rounded_image(shot, radius)
    pad = max(2, int(w * 0.012))
    canvas = Image.new("RGBA", (w + pad * 2, height + pad * 2), (0, 0, 0, 0))
    ImageDraw.Draw(canvas).rounded_rectangle(
        [0, 0, canvas.width - 1, canvas.height - 1], radius=radius + pad, fill=border
    )
    canvas.paste(shot, (pad, pad), shot)
    return canvas


def paste_with_shadow(base: Image.Image, item: Image.Image, xy, blur=26, offset=(0, 18), alpha=140):
    shadow = Image.new("RGBA", base.size, (0, 0, 0, 0))
    a = item.getchannel("A")
    black = Image.new("RGBA", item.size, (0, 0, 0, alpha))
    shadow.paste(black, (xy[0] + offset[0], xy[1] + offset[1]), a)
    shadow = shadow.filter(ImageFilter.GaussianBlur(blur))
    base.alpha_composite(shadow)
    base.alpha_composite(item, dest=xy)


def qr_image(url: str, px: int, dark="#05080F") -> Image.Image:
    q = segno.make(url, error="m")
    from io import BytesIO

    buf = BytesIO()
    q.save(buf, kind="png", scale=12, border=2, dark=dark, light="#FFFFFF")
    buf.seek(0)
    return Image.open(buf).convert("RGB").resize((px, px), Image.NEAREST)


def draw_pill(d: ImageDraw.ImageDraw, xy, text, f, fg, bg, pad_x=20, pad_y=10):
    x, y = xy
    l, t, r, b = d.textbbox((0, 0), text, font=f)
    w, h = r - l, b - t
    d.rounded_rectangle([x, y, x + w + pad_x * 2, y + h + pad_y * 2], radius=(h + pad_y * 2) // 2, fill=bg)
    d.text((x + pad_x - l, y + pad_y - t), text, font=f, fill=fg)
    return w + pad_x * 2, h + pad_y * 2


# --------------------------------------------------------------------------
# 1. 应用图标
# --------------------------------------------------------------------------
def make_icons():
    icon = draw_icon(512)
    icon.save(PROMO / "icon-512.png")
    icon.save(STORE_DIR / "icon-512.png")
    draw_icon(192).save(PROMO / "icon-192.png")
    print("icon ok")


# --------------------------------------------------------------------------
# 2. 商店宣传图 1024x500
# --------------------------------------------------------------------------
def make_feature_graphic():
    W, H = 1024, 500
    img = vertical_gradient((W, H), "#0C1A2C", "#05080F").convert("RGBA")
    add_glow(img, (90, 30), 420, "#1FA898", alpha=110)
    add_glow(img, (960, 470), 320, "#1B5C8A", alpha=70)

    d = ImageDraw.Draw(img)
    icon = draw_icon(104)
    img.alpha_composite(icon, dest=(52, 46))

    d.text((176, 58), "蓝牙雷达 BtRadar", font=font(FONT_BOLD, 54), fill=TEXT)
    d.text((58, 178), "用信号强度找回蓝牙耳机、手环等小物件", font=font(FONT_MED, 27), fill="#C5D4EA")

    rows = [
        "实时 dBm · 越近越急促的变调提示音",
        "已连接 / 已配对设备一目了然",
        "免费 · 无广告 · 不联网 · 开源 MIT",
    ]
    f = font(FONT_REG, 23)
    y = 246
    for row in rows:
        d.ellipse([62, y + 9, 74, y + 21], fill=ACCENT)
        d.text((88, y), row, font=f, fill=TEXT2)
        y += 50

    # 右侧手机（雷达页）
    shot = Image.open(SHOTS / "03_radar_signal.png")
    ph = phone(shot, 430)
    paste_with_shadow(img, ph, (W - ph.width - 46, 34))

    # 底部小标签
    fp = font(FONT_MED, 17)
    draw_pill(d, (58, 420), "v1.1.6 · Android 8.0+ · 1.6 MB", fp, "#04121A", ACCENT, pad_x=16, pad_y=8)

    img.convert("RGB").save(STORE_DIR / "feature-graphic-1024x500.png")
    img.convert("RGB").save(PROMO / "feature-graphic-1024x500.png")
    print("feature graphic ok")


# --------------------------------------------------------------------------
# 3. 分享海报 1080x1620
# --------------------------------------------------------------------------
def make_poster():
    W, H = 1080, 1620
    img = vertical_gradient((W, H), "#0A1524", "#04070D").convert("RGBA")
    add_glow(img, (W // 2, -80), 760, "#1FA898", alpha=100)
    add_glow(img, (W - 60, H - 40), 520, "#1B4C7A", alpha=60)

    d = ImageDraw.Draw(img)

    # 顶部：图标 + 标题
    icon = draw_icon(118)
    img.alpha_composite(icon, dest=((W - 118) // 2, 52))
    t = "蓝牙雷达 BtRadar"
    f1 = font(FONT_BOLD, 62)
    l, tt, r, b = d.textbbox((0, 0), t, font=f1)
    d.text(((W - (r - l)) // 2 - l, 190), t, font=f1, fill=TEXT)

    t2 = "找不到耳机？用信号强度把它找回来"
    f2 = font(FONT_MED, 30)
    l, tt, r, b = d.textbbox((0, 0), t2, font=f2)
    d.text(((W - (r - l)) // 2 - l, 280), t2, font=f2, fill=TEXT2)

    # 中部两张截图
    shot1 = Image.open(SHOTS / "03_radar_signal.png")
    shot2 = Image.open(SHOTS / "01_device_list.png")
    ph_h = 760
    p1 = phone(shot1, ph_h)
    p2 = phone(shot2, ph_h)
    gap = 44
    total = p1.width + p2.width + gap
    x0 = (W - total) // 2
    y0 = 356
    img_rgba = img
    paste_with_shadow(img_rgba, p2, (x0, y0), blur=30, offset=(0, 22), alpha=160)
    paste_with_shadow(img_rgba, p1, (x0 + p2.width + gap, y0), blur=30, offset=(0, 22), alpha=160)

    # 底部：卖点 + 二维码
    y = 1176
    f3 = font(FONT_MED, 27)
    line = "实时 dBm  ·  变调提示音  ·  距离估算"
    l, tt, r, b = d.textbbox((0, 0), line, font=f3)
    d.text(((W - (r - l)) // 2 - l, y), line, font=f3, fill=TEXT)

    f4 = font(FONT_REG, 24)
    line2 = "免费 · 无广告 · 不联网 · 开源 MIT · 支持 简体 / 繁體 / English"
    l, tt, r, b = d.textbbox((0, 0), line2, font=f4)
    d.text(((W - (r - l)) // 2 - l, y + 46), line2, font=f4, fill=TEXT2)

    # 二维码卡片
    qr = qr_image(DOWNLOAD_URL, 176)
    card_w, card_h = 720, 236
    cx = (W - card_w) // 2
    cy = 1300
    d.rounded_rectangle([cx, cy, cx + card_w, cy + card_h], radius=30, fill="#111D31", outline=STROKE, width=2)
    d.rounded_rectangle([cx + 26, cy + 28, cx + 26 + 180, cy + 28 + 180], radius=18, fill="#FFFFFF")
    img.paste(qr, (cx + 28, cy + 30))

    tx = cx + 232
    d.text((tx, cy + 44), "扫码下载安装包", font=font(FONT_BOLD, 34), fill=TEXT)
    d.text((tx, cy + 102), "Android 8.0 及以上 · 约 1.6 MB", font=font(FONT_REG, 24), fill=TEXT2)
    d.text((tx, cy + 144), "github.com/pekingchanghai/BtRadar", font=font(FONT_REG, 21), fill=ACCENT)
    d.text((tx, cy + 178), "蓝牙雷达 BtRadar · 个人开发者 Eric", font=font(FONT_REG, 20), fill=TEXT3)

    img.convert("RGB").save(PROMO / "share-poster-1080x1620.png")
    print("poster ok")


# --------------------------------------------------------------------------
# 4. 带文案截图（小红书 / 朋友圈 / 酷安）1080x2600
# --------------------------------------------------------------------------
def make_social_cards():
    cards = [
        ("01_device_list.png", "打开就能看到 已连接 / 已配对设备", "点一下设备，进入雷达页"),
        ("03_radar_signal.png", "越靠近，读数越高、提示音越急", "实时 dBm · 变调提示音 · 60 秒曲线"),
        ("09_diagnostic_log.png", "读不到信号？内置诊断日志", "一键复制 / 分享，帮忙定位原因"),
        ("06_donate_wechat.png", "免费、无广告、不联网、开源", "觉得好用可以打赏，完全自愿"),
    ]
    f_title = font(FONT_BOLD, 42)
    f_sub = font(FONT_REG, 28)
    for name, title, sub in cards:
        shot = Image.open(SHOTS / name).convert("RGB")
        shot = shot.resize((1080, 2400), Image.LANCZOS)
        canvas = Image.new("RGB", (1080, 2600), BG)
        canvas.paste(shot, (0, 200))
        d = ImageDraw.Draw(canvas)
        # 顶部标题条 + 向截图过渡的渐隐
        d.text((56, 40), title, font=f_title, fill=TEXT)
        d.text((56, 112), sub, font=f_sub, fill=TEXT2)
        # 细分隔线
        d.rectangle([56, 172, 240, 176], fill=ACCENT)
        d.rectangle([0, 199, 1080, 200], fill=STROKE)
        out = SOCIAL_DIR / ("card_" + name.replace(".png", ".png"))
        canvas.save(out)
    print("social cards ok")


# --------------------------------------------------------------------------
# 5. 商店截图（干净版）
# --------------------------------------------------------------------------
def make_store_screenshots():
    for name in (
        "01_device_list.png",
        "03_radar_signal.png",
        "04_radar_searching.png",
        "09_diagnostic_log.png",
        "06_donate_wechat.png",
    ):
        img = Image.open(SHOTS / name).convert("RGB").resize((1080, 2400), Image.LANCZOS)
        img.save(STORE_DIR / ("screenshot_" + name))
    print("store screenshots ok")


if __name__ == "__main__":
    STORE_DIR.mkdir(parents=True, exist_ok=True)
    SOCIAL_DIR.mkdir(parents=True, exist_ok=True)
    make_icons()
    make_feature_graphic()
    make_poster()
    make_social_cards()
    make_store_screenshots()

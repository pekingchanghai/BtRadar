"""生成打赏页的占位收款码图片。

发布前请用真实收款码截图替换：
  app/src/main/res/drawable-nodpi/donate_wechat.png
  app/src/main/res/drawable-nodpi/donate_alipay.png
建议尺寸 600x600 以上的正方形 PNG，白底，二维码居中留白。
"""
from PIL import Image, ImageDraw, ImageFont

W = H = 600
FONT_DIR = "/usr/share/fonts/opentype/noto/"
OUT_DIR = "/home/eric/WorkBuddy/2026-12-31-12-15-06/BtRadar/app/src/main/res/drawable-nodpi"

SC_FILES = {
    "bold": (FONT_DIR + "NotoSansCJK-Bold.ttc", 2),
    "medium": (FONT_DIR + "NotoSansCJK-Medium.ttc", 2),
    "regular": (FONT_DIR + "NotoSansCJK-Regular.ttc", 2),
}


def font(weight: str, size: int) -> ImageFont.FreeTypeFont:
    path, index = SC_FILES[weight]
    return ImageFont.truetype(path, size, index=index)


def make(name: str, title: str, accent: str):
    img = Image.new("RGB", (W, H), "#FFFFFF")
    d = ImageDraw.Draw(img)

    # 四角取景框
    m, arm, wdt = 46, 52, 6
    for cx, cy, dx, dy in ((m, m, 1, 1), (W - m, m, -1, 1), (m, H - m, 1, -1), (W - m, H - m, -1, -1)):
        d.line([(cx, cy), (cx + dx * arm, cy)], fill="#C9D6EA", width=wdt)
        d.line([(cx, cy), (cx, cy + dy * arm)], fill="#C9D6EA", width=wdt)

    # 中心文案
    f_title = font("bold", 50)
    f_main = font("medium", 31)
    f_sub = font("regular", 22)

    def center(text, f, y, fill):
        box = d.textbbox((0, 0), text, font=f)
        d.text(((W - (box[2] - box[0])) / 2 - box[0], y), text, font=f, fill=fill)

    center(title, f_title, 208, "#101828")
    d.line([(W / 2 - 36, 292), (W / 2 + 36, 292)], fill=accent, width=6)
    center("请替换为你的收款码", f_main, 318, "#46587A")
    center("Replace with your QR code", f_sub, 368, "#8DA2C0")

    # 底部小字
    f_small = font("regular", 19)
    center("Bluetooth Radar · Tip the developer", f_small, 520, "#B4C1D6")

    img.save(f"{OUT_DIR}/{name}", "PNG", optimize=True)
    print("saved", name)


make("donate_wechat.png", "微信收款码", "#07C160")
make("donate_alipay.png", "支付宝收款码", "#1677FF")

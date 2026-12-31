"""把微信/支付宝收款码海报处理成应用内使用的方形白底收款码图。

处理内容：
 1. 自动定位二维码与二维码下方的姓名文字；
 2. 对姓名区域做马赛克（打码），去除真实姓名；
 3. 微信码额外对二维码中间的彩色头像 / 角标区域做马赛克，避免头像照片随码公开；
 4. 只保留二维码 + 打码后的姓名，居中合成到方形纯白画布，四周留出足够的静区。

用法：
  python prepare_donate_qr.py wechat <微信收款码原图> app/src/main/res/drawable-nodpi/donate_wechat.png
  python prepare_donate_qr.py alipay <支付宝收款码原图> app/src/main/res/drawable-nodpi/donate_alipay.png

收款码原图含个人信息，处理完请勿把原图留在仓库中。
"""
from __future__ import annotations

import sys

import numpy as np
from PIL import Image

OUT_SIZE = 1024          # 输出方形边长
QR_TARGET = 760          # 二维码在输出图中的边长，其余为静区与姓名
DARK_SUM = 240           # RGB 三通道之和小于该值视为深色像素（文字 / 码点）
NAME_PAD_X = 14          # 姓名区域左右外扩
NAME_PAD_Y = 12          # 姓名区域上下外扩


def find_runs(mask: np.ndarray, min_gap: int = 8) -> list[tuple[int, int]]:
    """返回 mask 中按行统计的连续有内容区间（合并小间隙）。"""
    row_count = mask.sum(axis=1)
    runs: list[tuple[int, int]] = []
    start = None
    for y, c in enumerate(row_count):
        if c > 3 and start is None:
            start = y
        elif c <= 3 and start is not None:
            runs.append((start, y - 1))
            start = None
    if start is not None:
        runs.append((start, len(row_count) - 1))
    merged: list[tuple[int, int]] = []
    for r in runs:
        if merged and r[0] - merged[-1][1] <= min_gap:
            merged[-1] = (merged[-1][0], r[1])
        else:
            merged.append(r)
    return merged


def bbox(mask: np.ndarray, y0: int, y1: int) -> tuple[int, int, int, int]:
    sub = mask[y0 : y1 + 1]
    cols = np.where(sub.any(axis=0))[0]
    return int(cols.min()), y0, int(cols.max()), y1


def mosaic(img: Image.Image, box: tuple[int, int, int, int], block: int) -> None:
    """就地对 box 区域做像素化马赛克。"""
    x0, y0, x1, y1 = box
    region = img.crop(box)
    w, h = region.size
    small = region.resize((max(1, round(w / block)), max(1, round(h / block))), Image.BOX)
    img.paste(small.resize((w, h), Image.NEAREST), (x0, y0))


def process(kind: str, src: str, dst: str) -> None:
    im = Image.open(src).convert("RGB")
    a = np.asarray(im).astype(int)
    dark = a.sum(axis=2) < DARK_SUM
    runs = find_runs(dark)

    # 面积最大的一段是二维码本体
    qr_run = max(runs, key=lambda r: r[1] - r[0])
    qr = bbox(dark, *qr_run)
    qw, qh = qr[2] - qr[0] + 1, qr[3] - qr[1] + 1
    if abs(qw - qh) > 6:
        raise SystemExit(f"二维码区域不是正方形: {qw}x{qh}")

    # 二维码下方紧邻的一段是姓名
    below = [r for r in runs if r[0] > qr[3] + 10]
    if not below:
        raise SystemExit("未找到二维码下方的姓名文字")
    name_run = min(below, key=lambda r: r[0])
    nb = bbox(dark, *name_run)
    name_box = (
        max(0, nb[0] - NAME_PAD_X),
        max(0, nb[1] - NAME_PAD_Y),
        min(im.width, nb[2] + NAME_PAD_X + 1),
        min(im.height, nb[3] + NAME_PAD_Y + 1),
    )

    # 微信码中间是彩色头像（人像）+ 绿色角标：找到二维码内部的彩色像素并整块打码。
    # 二维码本身只有黑白两色，彩色像素只可能来自头像 / 角标；覆盖面积与原头像相当，
    # 不会额外破坏纠错区，打码后可正常扫码。
    if kind == "wechat":
        qa = np.asarray(im).astype(int)
        sub = qa[qr[1] : qr[3] + 1, qr[0] : qr[2] + 1]
        sat = sub.max(axis=2) - sub.min(axis=2)
        ys, xs = np.where(sat > 40)
        if len(xs) == 0:
            raise SystemExit("未在二维码中找到彩色头像区域")
        # 彩色像素只覆盖照片中颜色鲜明的部分（灰白的天空不“彩色”），
        # 因此用彩色区域的水平宽度推算整个方形头像（头像宽高相等、底边与彩色区域底边对齐）。
        ax0 = qr[0] + int(xs.min())
        ax1 = qr[0] + int(xs.max())
        ay_bottom = qr[1] + int(ys.max())
        side = ax1 - ax0 + 1
        ay_top = ay_bottom - side + 1
        pad = 8
        avatar_box = (
            max(qr[0], ax0 - pad),
            max(qr[1], ay_top - pad),
            min(qr[2], ax1 + pad),
            min(qr[3], ay_bottom + pad),
        )
        aw = avatar_box[2] - avatar_box[0] + 1
        mosaic(im, avatar_box, max(16, round(aw / 7)))
        print(f"  avatar mosaic box={avatar_box} block={max(16, round(aw / 7))}")

    # 姓名打码：块大小约为字高的一半，确保无法辨认
    name_h = nb[3] - nb[1] + 1
    block = max(12, round(name_h * 0.42))
    mosaic(im, name_box, block)
    # 姓名区域外圈接近纯白的像素归一成纯白，避免与画布有接缝（JPEG 压缩常见）
    region = np.asarray(im.crop(name_box)).copy()
    lum = region.astype(int).sum(axis=2)
    region[lum > 735] = 255
    im.paste(Image.fromarray(region), name_box[:2])

    # 排版：二维码缩放到 QR_TARGET，边距按原图比例同步缩放
    f = QR_TARGET / qw
    gap = (nb[1] - (qr[3] + 1)) * f
    name_region = im.crop(name_box)
    name_w = round(name_region.width * f)
    name_h_out = round(name_region.height * f)
    content_h = QR_TARGET + gap + name_h_out
    top = round((OUT_SIZE - content_h) / 2)

    canvas = Image.new("RGB", (OUT_SIZE, OUT_SIZE), (255, 255, 255))
    qr_crop = im.crop((qr[0], qr[1], qr[2] + 1, qr[3] + 1)).resize(
        (QR_TARGET, QR_TARGET), Image.LANCZOS
    )
    canvas.paste(qr_crop, ((OUT_SIZE - QR_TARGET) // 2, top))
    canvas.paste(
        name_region.resize((name_w, name_h_out), Image.LANCZOS),
        ((OUT_SIZE - name_w) // 2, round(top + QR_TARGET + gap)),
    )

    canvas.save(dst, "PNG", optimize=True)
    print(
        f"{kind}: qr={qw}x{qh} name_box={name_box} mosaic_block={block} "
        f"top_margin={top} -> {dst} {canvas.size}"
    )


if __name__ == "__main__":
    if len(sys.argv) != 4 or sys.argv[1] not in ("wechat", "alipay"):
        raise SystemExit(__doc__)
    process(sys.argv[1], sys.argv[2], sys.argv[3])

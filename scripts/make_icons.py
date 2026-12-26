#!/usr/bin/env python3
"""从 artwork/appicon-1024.png 生成 Android 传统图标 + 自适应图标前景。

用法：python3 scripts/make_icons.py
输出：app/src/main/res/mipmap-*/ic_launcher*.png 与 ic_launcher_foreground.png
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
MASTER = ROOT / "artwork" / "appicon-1024.png"
RES = ROOT / "app" / "src" / "main" / "res"
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def round_mask(size: int, radius_ratio: float = 0.22) -> Image.Image:
    big = size * 4
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, big - 1, big - 1], radius=int(big * radius_ratio), fill=255
    )
    return mask.resize((size, size), Image.LANCZOS)


def circle_mask(size: int) -> Image.Image:
    big = size * 4
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, big - 1, big - 1], fill=255)
    return mask.resize((size, size), Image.LANCZOS)


def main() -> None:
    master = Image.open(MASTER).convert("RGB")
    assert master.size == (1024, 1024), master.size

    # 1) 自适应图标前景：108dp 画布，图标缩到中央 66dp 安全区（约 61.1%），
    #    四周留白透明、圆角透明，避免被桌面圆形/圆角矩形遮罩裁切，也为 Android 12+
    #    系统启动屏（108dp 前景取中央 72dp 视口）留出安全留白。
    fg_art_px = round(1024 * 66 / 108)  # 626px
    fg_off = (1024 - fg_art_px) // 2
    fg_art = master.resize((fg_art_px, fg_art_px), Image.LANCZOS).convert("RGBA")
    fg_art.putalpha(round_mask(fg_art_px))
    fg = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
    fg.alpha_composite(fg_art, (fg_off, fg_off))

    for name, px in DENSITIES.items():
        out = RES / f"mipmap-{name}"
        out.mkdir(parents=True, exist_ok=True)

        legacy = master.resize((px, px), Image.LANCZOS).convert("RGBA")
        legacy.putalpha(round_mask(px))
        legacy.save(out / "ic_launcher.png", "PNG", optimize=True)

        rounded = master.resize((px, px), Image.LANCZOS).convert("RGBA")
        rounded.putalpha(circle_mask(px))
        rounded.save(out / "ic_launcher_round.png", "PNG", optimize=True)

        fg_px = round(px * 108 / 48)
        fg.resize((fg_px, fg_px), Image.LANCZOS).save(
            out / "ic_launcher_foreground.png", "PNG", optimize=True
        )
        print(f"mipmap-{name}: legacy {px}px, foreground {fg_px}px")


if __name__ == "__main__":
    main()

"""生成 PWA / 主屏图标（行吟博客）。

用法（仓库根目录）：
    python frontend/scripts/generate-pwa-icons.py

依赖 Pillow。产物写入 frontend/public/icons/ 与 frontend/public/favicon.ico。
图标只包含基础几何图形，不依赖字体，跨平台渲染一致。
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
PUBLIC = ROOT / "public"
ICONS = PUBLIC / "icons"

TOP = (255, 122, 69)
BOTTOM = (212, 56, 13)


def gradient(size: int) -> Image.Image:
    image = Image.new("RGB", (size, size))
    draw = ImageDraw.Draw(image)
    for y in range(size):
        t = y / max(1, size - 1)
        color = tuple(round(TOP[i] + (BOTTOM[i] - TOP[i]) * t) for i in range(3))
        draw.line([(0, y), (size, y)], fill=color)
    return image


def draw_book(draw: ImageDraw.ImageDraw, size: int) -> None:
    """在 512 基准坐标系内绘制白色打开的书本。"""
    scale = size / 512

    def p(x: float, y: float) -> tuple[int, int]:
        return round(x * scale), round(y * scale)

    # 书页投影
    shadow = [(124, 184), (244, 164), (244, 352), (124, 372)]
    draw.polygon([p(x, y + 8) for x, y in shadow], fill=(0, 0, 0, 46))
    shadow_r = [(268, 164), (388, 184), (388, 372), (268, 352)]
    draw.polygon([p(x, y + 8) for x, y in shadow_r], fill=(0, 0, 0, 46))

    # 左右书页
    draw.polygon([p(124, 174), p(244, 154), p(244, 342), p(124, 362)], fill=(255, 255, 255, 255))
    draw.polygon([p(268, 154), p(388, 174), p(388, 362), p(268, 342)], fill=(255, 255, 255, 255))

    # 页面文字线
    line_color = (255, 163, 137, 255)
    width = max(2, round(7 * scale))
    for offset_y in (0, 38, 76):
        draw.line([p(148, 202 + offset_y), p(228, 188 + offset_y)], fill=line_color, width=width)
        draw.line([p(284, 188 + offset_y), p(364, 202 + offset_y)], fill=line_color, width=width)

    # 书脊
    draw.line([p(256, 154), p(256, 346)], fill=(255, 255, 255, 255), width=max(2, round(12 * scale)))


def render(size: int, rounded: bool) -> Image.Image:
    base = gradient(size).convert("RGBA")
    mask = Image.new("L", (size, size), 0)
    mask_draw = ImageDraw.Draw(mask)
    if rounded:
        mask_draw.rounded_rectangle([0, 0, size - 1, size - 1], radius=round(size * 0.22), fill=255)
    else:
        mask_draw.rectangle([0, 0, size, size], fill=255)

    icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    icon.paste(base, (0, 0), mask)
    draw = ImageDraw.Draw(icon)
    draw_book(draw, size)
    return icon


def main() -> None:
    ICONS.mkdir(parents=True, exist_ok=True)

    render(512, rounded=True).save(ICONS / "icon-512.png")
    render(192, rounded=True).save(ICONS / "icon-192.png")
    render(512, rounded=False).save(ICONS / "icon-maskable-512.png")
    render(192, rounded=False).save(ICONS / "icon-maskable-192.png")
    render(180, rounded=False).save(ICONS / "apple-touch-icon.png")
    render(64, rounded=True).save(ICONS / "favicon-64.png")

    ico_source = render(256, rounded=True)
    ico_source.save(
        PUBLIC / "favicon.ico",
        format="ICO",
        sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
    )

    print(f"Generated icons in {ICONS}")
    for path in sorted(ICONS.glob("*.png")):
        print(f"  {path.name}: {path.stat().st_size} bytes")


if __name__ == "__main__":
    main()

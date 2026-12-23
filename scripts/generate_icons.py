"""Generate Android launcher icons from the upstream QuietNext artwork."""
from pathlib import Path
import sys

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path(r"C:\Users\96302\Documents\QuietNext-src\assets\branding\app-icon.png")
MIPMAP = ROOT / "app" / "src" / "main" / "res"


def mark_alpha(source: Image.Image) -> Image.Image:
    """Extract the white mark from the dark source as a transparent white layer."""
    rgba = source.convert("RGBA")
    alpha = Image.new("L", rgba.size, 0)
    pixels = rgba.load()
    alpha_pixels = alpha.load()
    for y in range(rgba.height):
        for x in range(rgba.width):
            r, g, b, a = pixels[x, y]
            lum = (r * 299 + g * 587 + b * 114) // 1000
            alpha_pixels[x, y] = min(255, lum) * a // 255
    layer = Image.new("RGBA", rgba.size, (255, 255, 255, 0))
    layer.putalpha(alpha)
    bbox = layer.getbbox()
    return layer.crop(bbox)


def compose_legacy(mark: Image.Image, size: int) -> Image.Image:
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 255))
    target_w = round(size * 0.58)
    target_h = round(mark.height * target_w / mark.width)
    scaled = mark.resize((target_w, target_h), Image.Resampling.LANCZOS)
    canvas.alpha_composite(scaled, ((size - target_w) // 2, (size - target_h) // 2))
    return canvas.convert("RGB")


def compose_foreground(mark: Image.Image, size: int) -> Image.Image:
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    target_w = round(size * 0.58)
    target_h = round(mark.height * target_w / mark.width)
    scaled = mark.resize((target_w, target_h), Image.Resampling.LANCZOS)
    canvas.alpha_composite(
        scaled,
        ((size - target_w) // 2, (size - target_h) // 2),
    )
    return canvas


def main() -> None:
    source_path = Path(sys.argv[1]) if len(sys.argv) > 1 else SOURCE
    mark = mark_alpha(Image.open(source_path))
    densities = {
        "mdpi": (48, 108),
        "hdpi": (72, 162),
        "xhdpi": (96, 216),
        "xxhdpi": (144, 324),
        "xxxhdpi": (192, 432),
    }
    for density, (legacy, foreground) in densities.items():
        folder = MIPMAP / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        icon = compose_legacy(mark, legacy)
        icon.save(folder / "ic_launcher.png")
        icon.save(folder / "ic_launcher_round.png")
        compose_foreground(mark, foreground).save(folder / "ic_launcher_foreground.png")
    print(f"Generated launcher icons in {MIPMAP}")


if __name__ == "__main__":
    main()

"""Regression checks for the light reader chrome (WCAG 2.2 1.4.3/1.4.11)."""
from pathlib import Path
import re

source = (Path(__file__).resolve().parents[1] / "src" / "Main.java").read_text(
    encoding="utf-8"
)


def color(pattern):
    return re.search(pattern, source)[1]


def luminance(rgb):
    channels = [int(rgb[i : i + 2], 16) / 255 for i in (0, 2, 4)]
    linear = [
        c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in channels
    ]
    return sum(c * weight for c, weight in zip(linear, (0.2126, 0.7152, 0.0722)))


def contrast(foreground, background):
    low, high = sorted((luminance(foreground), luminance(background)))
    return (high + 0.05) / (low + 0.05)


ink, muted, accent, tint, card, bg = (
    color(r"\b" + name + r' = [^;]*?color\("([A-Fa-f0-9]{6})"')
    for name in ("ink", "muted", "accent", "tint", "card", "bg")
)
outline = color(r"LIGHT_CONTROL_OUTLINE = 0xff([a-f0-9]{6})")
link = color(r"LIGHT_LINK = 0xff([a-f0-9]{6})")
gutter = color(r'list\.setBackgroundColor.*?color\("([A-Fa-f0-9]{6})"')
for label, fg, surface, threshold in (
    ("Reader chrome text and glyphs", ink, bg, 4.5),
    ("Search and jump hints", muted, bg, 4.5),
    ("Page and mode chip labels", accent, tint, 4.5),
    ("PDF badge label", muted, card, 4.5),
    ("Primary button label and inset focus", "ffffff", accent, 4.5),
    ("Document links on tinted table cells", link, tint, 4.5),
    ("Chip boundary against chrome", outline, bg, 3.0),
    ("Chip boundary against fill", outline, tint, 3.0),
    ("PDF badge boundary against gutter", outline, gutter, 3.0),
    ("PDF badge boundary against fill", outline, card, 3.0),
):
    ratio = contrast(fg, surface)
    assert ratio >= threshold, f"{label}: {ratio:.2f} < {threshold}"
    print(f"{label}: {ratio:.2f}:1")

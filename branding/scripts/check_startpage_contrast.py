#!/usr/bin/env python3
"""
Computes WCAG 2.1 contrast ratios for Start Page text and frosted cards across
ambient gradients, #F2F2F7, white, and mid-gray wallpapers, and renders a
visual mockup (branding/preview/ambient_step1_cards_mockup.png).
"""

import os
from PIL import Image, ImageDraw


def hex_rgb(h: str) -> tuple[int, int, int]:
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))


def blend_rgb(base: tuple[int, int, int], top: tuple[int, int, int], t: float) -> tuple[int, int, int]:
    return tuple(int(round((1.0 - t) * base[i] + t * top[i])) for i in range(3))


def blend_rgba_over_rgb(fg: tuple[int, int, int, int], bg: tuple[int, int, int]) -> tuple[float, float, float]:
    a = fg[3] / 255.0
    return tuple(a * fg[i] + (1.0 - a) * bg[i] for i in range(3))


def srgb_lin(c: float) -> float:
    c /= 255.0
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def wcag_lum(rgb: tuple[float, float, float]) -> float:
    r, g, b = (srgb_lin(v) for v in rgb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast_ratio(c1: tuple[float, float, float], c2: tuple[float, float, float]) -> float:
    l1, l2 = wcag_lum(c1), wcag_lum(c2)
    hi, lo = max(l1, l2), min(l1, l2)
    return (hi + 0.05) / (lo + 0.05)


def main() -> None:
    light_base = hex_rgb("#F2F2F7")
    light_acc = hex_rgb("#007AFF")
    light_top = blend_rgb(light_base, light_acc, 0.28)
    light_mid = blend_rgb(light_base, light_acc, 0.12)

    dark_base = hex_rgb("#000000")
    dark_acc = hex_rgb("#0A84FF")
    dark_top = blend_rgb(dark_base, dark_acc, 0.44)
    dark_mid = blend_rgb(dark_base, dark_acc, 0.18)

    bgs = [
        ("Light Ambient (Top)", light_top),
        ("Light Ambient (Mid)", light_mid),
        ("Solid #F2F2F7", light_base),
        ("White #FFFFFF", hex_rgb("#FFFFFF")),
        ("Mid-Gray #808080", hex_rgb("#808080")),
    ]
    dark_bgs = [
        ("Dark Ambient (Top)", dark_top),
        ("Dark Ambient (Mid)", dark_mid),
        ("Solid #000000", dark_base),
        ("Mid-Gray + 40% Dim", tuple(int(round(0.6 * v)) for v in hex_rgb("#808080"))),
    ]

    black = hex_rgb("#000000")
    sec_light = hex_rgb("#1C1C1E")
    white = hex_rgb("#FFFFFF")
    sec_dark = hex_rgb("#E5E5EA")

    old_light_card = (0, 0, 0, 0x1A)      # #1A000000
    new_light_card = (255, 255, 255, 0xB8) # #B8FFFFFF (72% white)
    dark_card = (255, 255, 255, 0x26)      # #26FFFFFF (15% white)

    print("Light Mode Comparison (Greeting/Favs=#000000, Card Primary=#000000, Card Secondary=#1C1C1E)")
    for label, bg in bgs:
        old_c = blend_rgba_over_rgb(old_light_card, bg)
        new_c = blend_rgba_over_rgb(new_light_card, bg)
        print(
            f"  {label:20s} | Direct #000={contrast_ratio(black, bg):5.2f}:1"
            f" | Old #1A000000 pri/sec={contrast_ratio(black, old_c):5.2f}/{contrast_ratio(sec_light, old_c):5.2f}"
            f" | New #B8FFFFFF pri/sec={contrast_ratio(black, new_c):5.2f}/{contrast_ratio(sec_light, new_c):5.2f}"
        )

    print("\nDark Mode (Unchanged #26FFFFFF; Greeting/Favs/Primary=#FFFFFF, Secondary=#E5E5EA)")
    for label, bg in dark_bgs:
        comp = blend_rgba_over_rgb(dark_card, bg)
        print(
            f"  {label:20s} | Direct #FFF={contrast_ratio(white, bg):5.2f}:1"
            f" | Card #26FFFFFF pri/sec={contrast_ratio(white, comp):5.2f}/{contrast_ratio(sec_dark, comp):5.2f}"
        )

    # Render simple composited mockup comparing Old Light vs New Light vs Dark over Ambient TL->BR
    os.makedirs("branding/preview", exist_ok=True)
    w, h = 900, 420
    canvas = Image.new("RGB", (w, h), (18, 19, 24))

    def draw_panel(x0: int, top_c, mid_c, bot_c, card_rgba, border_rgba, text_rgb, sub_rgb, title: str):
        pw, ph = 276, 380
        panel = Image.new("RGBA", (pw, ph), (0, 0, 0, 255))
        ppx = panel.load()
        for py in range(ph):
            for px in range(pw):
                t = ((px / pw) + (py / ph)) * 0.5
                if t <= 0.5:
                    u = t / 0.5
                    c = tuple(int(round((1 - u) * top_c[i] + u * mid_c[i])) for i in range(3))
                else:
                    u = (t - 0.5) / 0.5
                    c = tuple(int(round((1 - u) * mid_c[i] + u * bot_c[i])) for i in range(3))
                ppx[px, py] = c + (255,)

        overlay = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
        d = ImageDraw.Draw(overlay)
        # Header label
        d.text((18, 16), title, fill=text_rgb + (255,))
        d.text((18, 42), "Good morning", fill=text_rgb + (255,))
        # Search pill
        d.rounded_rectangle((18, 72, pw - 18, 114), radius=21, fill=card_rgba, outline=border_rgba, width=2)
        d.text((34, 87), "Search or enter URL", fill=sub_rgb + (255,))
        # 4 Favorites squircles
        for i in range(4):
            fx = 22 + i * 62
            d.rounded_rectangle((fx, 134, fx + 46, 180), radius=14, fill=card_rgba, outline=border_rgba, width=2)
            d.text((fx + 18, 151), ["S", "W", "N", "C"][i], fill=text_rgb + (255,))
            d.text((fx + 6, 188), ["Search", "Wiki", "News", "Code"][i], fill=text_rgb + (255,))
        # Privacy Report card
        d.rounded_rectangle((18, 222, pw - 18, 288), radius=20, fill=card_rgba, outline=border_rgba, width=2)
        d.text((32, 236), "Privacy Report", fill=text_rgb + (255,))
        d.text((32, 258), "0 trackers blocked today", fill=sub_rgb + (255,))
        # Quick Access card
        d.rounded_rectangle((18, 304, pw - 18, 360), radius=20, fill=card_rgba, outline=border_rgba, width=2)
        d.text((32, 325), "Bookmarks  |  History  |  Downloads", fill=text_rgb + (255,))

        composed = Image.alpha_composite(panel, overlay).convert("RGB")
        canvas.paste(composed, (x0, 20))

    draw_panel(18, light_top, light_mid, light_base, old_light_card, (0, 0, 0, 0x15), black, sec_light, "BEFORE: Light #1A000000")
    draw_panel(312, light_top, light_mid, light_base, new_light_card, (0, 0, 0, 0x1F), black, sec_light, "AFTER: Light #B8FFFFFF")
    draw_panel(606, dark_top, dark_mid, dark_base, dark_card, (255, 255, 255, 0x30), white, sec_dark, "DARK: #26FFFFFF (unchanged)")

    out = "branding/preview/ambient_step1_cards_mockup.png"
    canvas.save(out, optimize=True)
    print(f"\nSaved mockup: {out}")


if __name__ == "__main__":
    main()

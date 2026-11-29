#!/usr/bin/env python3
"""Verify WCAG 2.1 contrast ratios (>= 4.5:1) for EvoThemeTokens Liquid Glass palette."""

import sys


def srgb_to_linear(channel_255: float) -> float:
    c = channel_255 / 255.0
    return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4


def relative_luminance(rgb: tuple[int, int, int]) -> float:
    r, g, b = (srgb_to_linear(ch) for ch in rgb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast_ratio(fg: tuple[int, int, int], bg: tuple[int, int, int]) -> float:
    l1 = relative_luminance(fg)
    l2 = relative_luminance(bg)
    lighter, darker = max(l1, l2), min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)


def alpha_over(fg_rgb: tuple[int, int, int], alpha_255: int, backdrop: tuple[int, int, int]) -> tuple[int, int, int]:
    a = alpha_255 / 255.0
    return tuple(round(fg_rgb[i] * a + backdrop[i] * (1.0 - a)) for i in range(3))


def hex_rgb(value: str) -> tuple[int, int, int]:
    h = value.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))


CASES = [
    # (label, scrim_hex, alpha_255, worst_backdrop_hex, primary_hex, secondary_hex)
    ("Light Blur (worst-case #000000)", "#FFFFFF", 214, "#000000", "#000000", "#48484E"),
    ("Light Blur (worst-case #FFFFFF)", "#FFFFFF", 214, "#FFFFFF", "#000000", "#48484E"),
    ("Light Fallback (no blur, a=242, #000000)", "#FFFFFF", 242, "#000000", "#000000", "#48484E"),
    ("Dark Blur (worst-case #FFFFFF)", "#18181C", 214, "#FFFFFF", "#FFFFFF", "#C7C7CC"),
    ("Dark Blur (worst-case #000000)", "#18181C", 214, "#000000", "#FFFFFF", "#C7C7CC"),
    ("Dark Fallback (no blur, a=242, #FFFFFF)", "#1C1C1E", 242, "#FFFFFF", "#FFFFFF", "#C7C7CC"),
    ("Light Incognito Blur (#000000)", "#EEECF8", 230, "#000000", "#000000", "#444250"),
    ("Light Incognito Fallback (a=242, #000000)", "#EEECF8", 242, "#000000", "#000000", "#444250"),
    ("Dark Incognito Blur (#FFFFFF)", "#1A142A", 228, "#FFFFFF", "#FFFFFF", "#CEC6E0"),
    ("Dark Incognito Fallback (a=242, #FFFFFF)", "#1A142A", 242, "#FFFFFF", "#FFFFFF", "#CEC6E0"),
]


def main() -> int:
    print(f"{'Surface':<44} | {'Composite':<9} | {'Primary':<8} | {'Secondary':<9} | Status")
    print("-" * 92)
    failed = False
    for label, scrim_h, alpha, back_h, pri_h, sec_h in CASES:
        comp = alpha_over(hex_rgb(scrim_h), alpha, hex_rgb(back_h))
        r_pri = contrast_ratio(hex_rgb(pri_h), comp)
        r_sec = contrast_ratio(hex_rgb(sec_h), comp)
        ok = r_pri >= 4.5 and r_sec >= 4.5
        if not ok:
            failed = True
        comp_hex = f"#{comp[0]:02X}{comp[1]:02X}{comp[2]:02X}"
        print(f"{label:<44} | {comp_hex:<9} | {r_pri:>6.2f}:1 | {r_sec:>7.2f}:1 | {'PASS' if ok else 'FAIL'}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())

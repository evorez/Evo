#!/usr/bin/env python3
"""
Unified Evo Browser branding asset generator.
Generates all Phase 1 (and future Phase 2, once cleared) assets directly from
branding/source/evo-logo-master.png without modifying the stored master file.
"""

import argparse
from collections import deque
import os
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter

DEFAULT_MASTER = "branding/source/evo-logo-master.png"
RES_DIR = "app/src/main/res"
PREVIEW_DIR = "branding/preview"


def load_cleaned_logo(master_path: str) -> Image.Image:
    """
    Load master RGBA and remove <=5/255 WebP edge compression dust on derived
    outputs only (never mutates the stored master). Returns tightly cropped RGBA.
    """
    raw = Image.open(master_path).convert("RGBA")
    r, g, b, a = raw.split()
    clean_a = a.point(lambda v: 0 if v <= 5 else v)
    cleaned = Image.merge("RGBA", (r, g, b, clean_a))
    bbox = cleaned.getbbox()
    if bbox is None:
        raise RuntimeError("Master image has no non-transparent pixels.")
    return cleaned.crop(bbox)


def build_cutout_masks(cropped: Image.Image) -> tuple[Image.Image, Image.Image]:
    """
    Derive (full_cutout_mask, wing_plus_v_cutout_mask) from the logo pixels.
    Keeps brushed metal surfaces + vivid red highlights while opening the recessed
    dark crevices between the E wing bars, E-V, and V-O so silhouettes stay crisp.
    """
    cw, ch = cropped.size
    work_w = 1200
    work_h = int(round(work_w * ch / cw))
    work = cropped.resize((work_w, work_h), Image.Resampling.LANCZOS)

    cut_mask = Image.new("L", (work_w, work_h), 0)
    wpx = work.load()
    cpx = cut_mask.load()
    for y in range(work_h):
        for x in range(work_w):
            pr, pg, pb, pa = wpx[x, y]
            if pa < 90:
                continue
            lum = 0.299 * pr + 0.587 * pg + 0.114 * pb
            redness = pr - max(pg, pb)
            if lum >= 58 or (redness >= 40 and pr >= 70):
                cpx[x, y] = 255

    cut_mask = cut_mask.filter(ImageFilter.MaxFilter(5)).filter(ImageFilter.MinFilter(5))
    mpx = cut_mask.load()
    visited = bytearray(work_w * work_h)
    for sy in range(work_h):
        for sx in range(work_w):
            idx = sy * work_w + sx
            if visited[idx] or mpx[sx, sy] > 0:
                continue
            q = deque([(sx, sy)])
            visited[idx] = 1
            comp = [(sx, sy)]
            touches_border = sx == 0 or sy == 0 or sx == work_w - 1 or sy == work_h - 1
            while q:
                cx, cy = q.popleft()
                for nx, ny in ((cx - 1, cy), (cx + 1, cy), (cx, cy - 1), (cx, cy + 1)):
                    if 0 <= nx < work_w and 0 <= ny < work_h:
                        nidx = ny * work_w + nx
                        if not visited[nidx] and mpx[nx, ny] == 0:
                            visited[nidx] = 1
                            q.append((nx, ny))
                            comp.append((nx, ny))
                            if nx == 0 or ny == 0 or nx == work_w - 1 or ny == work_h - 1:
                                touches_border = True
            if not touches_border and len(comp) < 2500:
                for hx, hy in comp:
                    mpx[hx, hy] = 255

    # Option 2 simplified notification silhouette: Left Wing + V (exclude O cleanly)
    wing_v = cut_mask.copy()
    vpx = wing_v.load()
    for y in range(work_h):
        t = y / work_h
        cutoff = int(work_w * (0.615 - 0.08 * t))
        for x in range(cutoff, work_w):
            vpx[x, y] = 0
    wb = wing_v.getbbox()
    if wb is not None:
        wing_v = wing_v.crop(wb)

    return cut_mask, wing_v


def center_on_square_rgba(src: Image.Image, canvas_px: int, logo_width_px: int) -> Image.Image:
    lw = logo_width_px
    lh = max(1, int(round(lw * src.height / src.width)))
    scaled = src.resize((lw, lh), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    canvas.alpha_composite(scaled, ((canvas_px - lw) // 2, (canvas_px - lh) // 2))
    return canvas


def white_alpha_only_from_mask(mask: Image.Image, canvas_px: int, target_w: int, target_h: int) -> Image.Image:
    ms = mask.resize((target_w, target_h), Image.Resampling.LANCZOS)
    white = Image.new("RGBA", (target_w, target_h), (255, 255, 255, 255))
    white.putalpha(ms)
    canvas = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    canvas.alpha_composite(white, ((canvas_px - target_w) // 2, (canvas_px - target_h) // 2))
    return canvas


def save_lossless_webp(img: Image.Image, path: str) -> int:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, format="WEBP", lossless=True, method=6)
    return os.path.getsize(path)


def make_mask(shape: str, size: int) -> Image.Image:
    ss = size * 4
    m = Image.new("L", (ss, ss), 0)
    if shape == "circle":
        ImageDraw.Draw(m).ellipse((0, 0, ss - 1, ss - 1), fill=255)
    elif shape == "roundedsquare":
        ImageDraw.Draw(m).rounded_rectangle((0, 0, ss - 1, ss - 1), radius=int(round(ss * 0.22)), fill=255)
    elif shape == "squircle":
        mp = m.load()
        half = (ss - 1) / 2.0
        n = 4.5
        for y in range(ss):
            ny = abs((y - half) / half) ** n
            for x in range(ss):
                if abs((x - half) / half) ** n + ny <= 1.0:
                    mp[x, y] = 255
    elif shape == "teardrop":
        d = ImageDraw.Draw(m)
        half = ss // 2
        d.ellipse((0, 0, ss - 1, ss - 1), fill=255)
        br_rad = int(round(ss * 0.14))
        d.rectangle((half, half, ss - 1 - br_rad, ss - 1), fill=255)
        d.rectangle((half, half, ss - 1, ss - 1 - br_rad), fill=255)
        d.pieslice((ss - 1 - 2 * br_rad, ss - 1 - 2 * br_rad, ss - 1, ss - 1), 0, 90, fill=255)
    else:
        raise ValueError(shape)
    return m.resize((size, size), Image.Resampling.LANCZOS)


def render_phase1_verification_from_shipped() -> None:
    """Render final verification images strictly by reading the shipped res/ files."""
    os.makedirs(PREVIEW_DIR, exist_ok=True)

    # 1. Adaptive icon under circle, squircle, teardrop at 48px (from shipped WebP)
    fg = Image.open(os.path.join(RES_DIR, "drawable-nodpi", "ic_launcher_foreground.webp")).convert("RGBA")
    bg = Image.new("RGBA", fg.size, (0, 0, 0, 255))
    bg.alpha_composite(fg)
    vp = 288  # inner 72dp of 108dp (432px)
    off = (fg.width - vp) // 2
    viewport = bg.crop((off, off, off + vp, off + vp)).resize((48, 48), Image.Resampling.LANCZOS)

    adaptive_sheet = Image.new("RGB", (340, 120), (32, 33, 36))
    for idx, shape in enumerate(["circle", "squircle", "teardrop"]):
        masked = Image.new("RGBA", (48, 48), (0, 0, 0, 0))
        masked.paste(viewport, (0, 0), make_mask(shape, 48))
        # Paste 1:1 (48px) + 1.5x (72px? no keep exact 48px on left and 2x nearest zoom on right? prompt says at 48px)
        adaptive_sheet.paste(masked, (24 + idx * 108, 36), masked)
    adaptive_sheet.save(os.path.join(PREVIEW_DIR, "phase1_final_adaptive_48px.png"), optimize=True)

    # 2. Themed monochrome preview (from shipped ic_launcher_monochrome.webp)
    mono = Image.open(os.path.join(RES_DIR, "drawable-nodpi", "ic_launcher_monochrome.webp")).convert("RGBA")
    mono_vp = mono.crop((off, off, off + vp, off + vp))
    mono_alpha = mono_vp.getchannel("A")

    def tint_mono(bg_rgb, fg_rgb, size):
        tile = Image.new("RGBA", (size, size), bg_rgb + (255,))
        fg_layer = Image.new("RGBA", (size, size), fg_rgb + (255,))
        fg_layer.putalpha(mono_alpha.resize((size, size), Image.Resampling.LANCZOS))
        tile.alpha_composite(fg_layer)
        out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        out.paste(tile, (0, 0), make_mask("circle", size))
        return out

    mono_sheet = Image.new("RGB", (360, 160), (24, 24, 28))
    # Dark Material You themed + Light Material You themed (both 96px and 48px)
    d96 = tint_mono((42, 47, 56), (206, 224, 255), 96)
    l96 = tint_mono((218, 229, 245), (32, 48, 72), 96)
    d48 = tint_mono((42, 47, 56), (206, 224, 255), 48)
    l48 = tint_mono((218, 229, 245), (32, 48, 72), 48)
    mono_sheet.paste(d96, (20, 32), d96)
    mono_sheet.paste(d48, (128, 56), d48)
    mono_sheet.paste(l96, (192, 32), l96)
    mono_sheet.paste(l48, (300, 56), l48)
    mono_sheet.save(os.path.join(PREVIEW_DIR, "phase1_final_monochrome.png"), optimize=True)

    # 3. Notification 24dp (from shipped mdpi 24px and xhdpi 48px)
    n24 = Image.open(os.path.join(RES_DIR, "drawable-mdpi", "ic_notif_evo.webp")).convert("RGBA")
    n48 = Image.open(os.path.join(RES_DIR, "drawable-xhdpi", "ic_notif_evo.webp")).convert("RGBA")
    notif_sheet = Image.new("RGB", (260, 140), (32, 33, 36))
    notif_sheet.paste(n24.resize((96, 96), Image.Resampling.NEAREST), (20, 22), n24.resize((96, 96), Image.Resampling.NEAREST))
    notif_sheet.paste(n24, (136, 58), n24)
    notif_sheet.paste(n48, (184, 46), n48)
    notif_sheet.save(os.path.join(PREVIEW_DIR, "phase1_final_notif_24dp.png"), optimize=True)

    # 4. Splash preview (from shipped ic_splash_logo.webp)
    sp = Image.open(os.path.join(RES_DIR, "drawable-nodpi", "ic_splash_logo.webp")).convert("RGBA")
    sp_bg = Image.new("RGBA", sp.size, (0, 0, 0, 255))
    sp_bg.alpha_composite(sp)
    sp_bg.resize((576, 576), Image.Resampling.LANCZOS).convert("RGB").save(
        os.path.join(PREVIEW_DIR, "phase1_final_splash.png"), optimize=True
    )


def build_phase1(master_path: str) -> None:
    cropped = load_cleaned_logo(master_path)
    full_cutout, wing_v_cutout = build_cutout_masks(cropped)

    # 1. Adaptive launcher foreground (Candidate B: 64dp inside 108dp = 256px inside 432x432)
    fg = center_on_square_rgba(cropped, canvas_px=432, logo_width_px=256)
    fg_bytes = save_lossless_webp(fg, os.path.join(RES_DIR, "drawable-nodpi", "ic_launcher_foreground.webp"))

    # 2. Adaptive launcher monochrome (cutout silhouette, exact same 64dp scale & placement)
    mono_w = 256
    mono_h = max(1, int(round(mono_w * full_cutout.height / full_cutout.width)))
    mono = white_alpha_only_from_mask(full_cutout, canvas_px=432, target_w=mono_w, target_h=mono_h)
    mono_bytes = save_lossless_webp(mono, os.path.join(RES_DIR, "drawable-nodpi", "ic_launcher_monochrome.webp"))

    # 3. Splash screen (152dp inside 288dp SplashScreen asset; rendered at 2x = 576x576, 304px logo)
    # Using 2x (576x576, 304px) stays ultra-sharp on SplashScreen while saving >115 KB over old PNG.
    splash = center_on_square_rgba(cropped, canvas_px=576, logo_width_px=304)
    splash_bytes = save_lossless_webp(splash, os.path.join(RES_DIR, "drawable-nodpi", "ic_splash_logo.webp"))

    # 4. Notification small icon (Option 2: Wing + V cutout, white-on-transparent alpha-only, 24dp buckets)
    notif_buckets = {
        "drawable-mdpi": 24,
        "drawable-hdpi": 36,
        "drawable-xhdpi": 48,
        "drawable-xxhdpi": 72,
        "drawable-xxxhdpi": 96,
    }
    notif_total = 0
    for folder, px in notif_buckets.items():
        max_dim = px * (21.0 / 24.0)
        sc = min(max_dim / wing_v_cutout.width, max_dim / wing_v_cutout.height)
        tw = max(1, int(round(wing_v_cutout.width * sc)))
        th = max(1, int(round(wing_v_cutout.height * sc)))
        notif_img = white_alpha_only_from_mask(wing_v_cutout, canvas_px=px, target_w=tw, target_h=th)
        b = save_lossless_webp(notif_img, os.path.join(RES_DIR, folder, "ic_notif_evo.webp"))
        notif_total += b
        print(f"  {folder}/ic_notif_evo.webp ({px}x{px}): {b} bytes")

    print(f"Built Phase 1 assets:")
    print(f"  drawable-nodpi/ic_launcher_foreground.webp (432x432): {fg_bytes} bytes")
    print(f"  drawable-nodpi/ic_launcher_monochrome.webp (432x432): {mono_bytes} bytes")
    print(f"  drawable-nodpi/ic_splash_logo.webp (576x576): {splash_bytes} bytes")
    print(f"  ic_notif_evo (mdpi..xxxhdpi total): {notif_total} bytes")
    print(f"  Total Phase 1 new assets: {fg_bytes + mono_bytes + splash_bytes + notif_total} bytes")

    render_phase1_verification_from_shipped()
    print("Rendered Phase 1 final verification images from shipped res/ files.")


def build_phase2_inapp(master_path: str) -> None:
    """
    Generate Phase 2 in-app brand drawables (ic_brand_mark.webp, ic_brand_square.webp)
    directly from the lossless master. Keeps external branding/export/ gated behind
    explicit LOGO CLEARED approval.
    """
    cropped = load_cleaned_logo(master_path)

    # 1. ic_brand_mark.webp (600x160 lossless WebP, tight 3.75:1 transparent horizontal mark)
    mark_w = 600
    mark_h = max(1, int(round(mark_w * cropped.height / cropped.width)))
    mark = cropped.resize((mark_w, mark_h), Image.Resampling.LANCZOS)
    mark_bytes = save_lossless_webp(mark, os.path.join(RES_DIR, "drawable-nodpi", "ic_brand_mark.webp"))

    # 2. ic_brand_square.webp (192x192 lossless WebP, 100% transparent background,
    #    edge-to-edge horizontal fit, bolded chrome + red V glow for 16dp-24dp micro scale)
    sq_size = 192
    work_w = sq_size * 4
    work_h = max(1, int(round(work_w * cropped.height / cropped.width)))
    hi = cropped.resize((work_w, work_h), Image.Resampling.LANCZOS)

    # Split alpha so background stays strictly alpha=0 while RGB gets bolded
    hr, hg, hb, ha = hi.split()
    rgb = Image.merge("RGB", (hr, hg, hb))
    rgb = ImageEnhance.Contrast(rgb).enhance(1.24)
    rgb = ImageEnhance.Brightness(rgb).enhance(1.10)
    rgb = ImageEnhance.Color(rgb).enhance(1.18)

    # Selective highlight lift on chrome peaks and red V core / wing accents
    rpx = rgb.load()
    apx = ha.load()
    for y in range(work_h):
        for x in range(work_w):
            if apx[x, y] == 0:
                continue
            pr, pg, pb = rpx[x, y]
            redness = pr - max(pg, pb)
            lum = 0.299 * pr + 0.587 * pg + 0.114 * pb
            if redness > 24:
                # Vivid red V core & wing highlights
                pr = min(255, int(pr * 1.18 + 18))
                pg = max(0, int(pg * 0.92))
                pb = max(0, int(pb * 0.92))
            elif lum > 115:
                # Bright metallic chrome shoulders
                pr = min(255, int(pr * 1.14 + 12))
                pg = min(255, int(pg * 1.14 + 12))
                pb = min(255, int(pb * 1.14 + 12))
            rpx[x, y] = (pr, pg, pb)

    rgb = rgb.filter(ImageFilter.UnsharpMask(radius=2.0, percent=135, threshold=2))
    hi_bold = Image.merge("RGBA", (*rgb.split(), ha))

    logo_sq_w = sq_size  # full 192px edge-to-edge horizontal fit
    logo_sq_h = max(1, int(round(logo_sq_w * cropped.height / cropped.width)))
    logo_sq = hi_bold.resize((logo_sq_w, logo_sq_h), Image.Resampling.LANCZOS)

    # Subtle micro-crisp pass on RGB only; keep alpha clean & transparent
    lr, lg, lb, la = logo_sq.split()
    lrgb = Image.merge("RGB", (lr, lg, lb)).filter(
        ImageFilter.UnsharpMask(radius=0.6, percent=55, threshold=2)
    )
    la_clean = la.point(lambda v: 0 if v <= 5 else v)
    logo_sq = Image.merge("RGBA", (*lrgb.split(), la_clean))

    plate = Image.new("RGBA", (sq_size, sq_size), (0, 0, 0, 0))
    plate.alpha_composite(logo_sq, (0, (sq_size - logo_sq_h) // 2))
    sq_bytes = save_lossless_webp(plate, os.path.join(RES_DIR, "drawable-nodpi", "ic_brand_square.webp"))

    print(f"Built Phase 2 in-app assets:")
    print(f"  drawable-nodpi/ic_brand_mark.webp ({mark_w}x{mark_h}): {mark_bytes} bytes")
    print(f"  drawable-nodpi/ic_brand_square.webp ({sq_size}x{sq_size}, mark={logo_sq_w}x{logo_sq_h}): {sq_bytes} bytes")

    # Render Phase 2 in-app verification sheet directly from shipped res/ files
    os.makedirs(PREVIEW_DIR, exist_ok=True)
    m_shipped = Image.open(os.path.join(RES_DIR, "drawable-nodpi", "ic_brand_mark.webp")).convert("RGBA")
    s_shipped = Image.open(os.path.join(RES_DIR, "drawable-nodpi", "ic_brand_square.webp")).convert("RGBA")

    sheet = Image.new("RGB", (680, 220), (20, 21, 24))
    # Dark panel (logo placed directly)
    dark_card = Image.new("RGBA", (320, 190), (0, 0, 0, 255))
    m_disp = m_shipped.resize((220, int(round(220 * m_shipped.height / m_shipped.width))), Image.Resampling.LANCZOS)
    dark_card.alpha_composite(m_disp, (24, 34))
    dark_card.alpha_composite(s_shipped.resize((48, 48), Image.Resampling.LANCZOS), (24, 114))
    dark_card.alpha_composite(s_shipped.resize((24, 24), Image.Resampling.LANCZOS), (92, 126))
    sheet.paste(dark_card.convert("RGB"), (15, 15))

    # Light panel (logo on dark rounded plate + transparent square mark)
    light_card = Image.new("RGBA", (320, 190), (242, 242, 247, 255))
    chip = Image.new("RGBA", (244, 76), (0, 0, 0, 0))
    ImageDraw.Draw(chip).rounded_rectangle((0, 0, 243, 75), radius=18, fill=(20, 22, 27, 236), outline=(0, 0, 0, 40), width=2)
    chip.alpha_composite(m_disp, (12, (76 - m_disp.height) // 2))
    light_card.alpha_composite(chip, (18, 26))
    light_card.alpha_composite(s_shipped.resize((48, 48), Image.Resampling.LANCZOS), (24, 114))
    light_card.alpha_composite(s_shipped.resize((24, 24), Image.Resampling.LANCZOS), (92, 126))
    sheet.paste(light_card.convert("RGB"), (345, 15))

    sheet.save(os.path.join(PREVIEW_DIR, "phase2_final_inapp.png"), optimize=True)
    print("Rendered branding/preview/phase2_final_inapp.png from shipped res/ files.")

    # Render simulated 32dp tab chip preview (dark frosted + light frosted, at 1x/2x/3x and zoomed)
    def render_tab_chip(chip_px: int, icon_px: int, frosted_bg: tuple, ring_col: tuple, outer_bg: tuple) -> Image.Image:
        tile = Image.new("RGBA", (chip_px, chip_px), outer_bg + (255,))
        d = ImageDraw.Draw(tile)
        d.ellipse((0, 0, chip_px - 1, chip_px - 1), fill=frosted_bg, outline=ring_col, width=max(1, chip_px // 16))
        ico = s_shipped.resize((icon_px, icon_px), Image.Resampling.LANCZOS)
        off = (chip_px - icon_px) // 2
        tile.alpha_composite(ico, (off, off))
        return tile

    tab_sheet = Image.new("RGB", (520, 210), (18, 19, 24))
    # Left half: Dark frosted strip background (#202026)
    dark_strip = Image.new("RGBA", (240, 180), (32, 32, 38, 255))
    # 1x (32px chip, 24px icon) + 2x (64px chip, 48px icon) + 3x (96px chip, 72px icon)
    c1d = render_tab_chip(32, 24, (44, 46, 56, 255), (10, 132, 255, 255), (32, 32, 38))
    c2d = render_tab_chip(64, 48, (44, 46, 56, 255), (10, 132, 255, 255), (32, 32, 38))
    c3d = render_tab_chip(96, 72, (44, 46, 56, 255), (10, 132, 255, 255), (32, 32, 38))
    dark_strip.alpha_composite(c1d, (16, 74))
    dark_strip.alpha_composite(c2d, (60, 58))
    dark_strip.alpha_composite(c3d, (134, 42))
    tab_sheet.paste(dark_strip.convert("RGB"), (12, 15))

    # Right half: Light frosted strip background (#EBEBF0)
    light_strip = Image.new("RGBA", (240, 180), (235, 235, 240, 255))
    c1l = render_tab_chip(32, 24, (220, 224, 234, 255), (10, 132, 255, 255), (235, 235, 240))
    c2l = render_tab_chip(64, 48, (220, 224, 234, 255), (10, 132, 255, 255), (235, 235, 240))
    c3l = render_tab_chip(96, 72, (220, 224, 234, 255), (10, 132, 255, 255), (235, 235, 240))
    light_strip.alpha_composite(c1l, (16, 74))
    light_strip.alpha_composite(c2l, (60, 58))
    light_strip.alpha_composite(c3l, (134, 42))
    tab_sheet.paste(light_strip.convert("RGB"), (268, 15))

    tab_sheet.save(os.path.join(PREVIEW_DIR, "phase2_tab_chip_preview.png"), optimize=True)
    print("Rendered branding/preview/phase2_tab_chip_preview.png from shipped res/ files.")


def main() -> None:
    parser = argparse.ArgumentParser(description="Build Evo Browser branding assets.")
    parser.add_argument("--master", default=DEFAULT_MASTER, help="Path to master RGBA PNG.")
    parser.add_argument("--phase", choices=["1", "2-inapp", "2"], required=True, help="Asset generation phase.")
    parser.add_argument("--logo-cleared", action="store_true", help="Required flag to unlock Phase 2 exports.")
    args = parser.parse_args()

    if args.phase == "1":
        build_phase1(args.master)
    elif args.phase == "2-inapp":
        build_phase2_inapp(args.master)
    elif args.phase == "2":
        if not args.logo_cleared:
            raise SystemExit("BLOCKED: Phase 2 external brand exports require explicit user clearance ('LOGO CLEARED').")
        build_phase2_inapp(args.master)
        raise SystemExit("Phase 2 external exports not yet enabled.")


if __name__ == "__main__":
    main()

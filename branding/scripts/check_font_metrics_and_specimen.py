import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
FONT_DIR = os.path.join(ROOT, "app", "src", "main", "res", "font")
OUT_PNG = os.path.join(ROOT, "branding", "preview", "font_step1_specimen.png")

BUNDLED = {
    "Courier Prime": {
        400: os.path.join(FONT_DIR, "courier_prime_regular.ttf"),
        500: os.path.join(FONT_DIR, "courier_prime_regular.ttf"),  # no 500 static face
        700: os.path.join(FONT_DIR, "courier_prime_bold.ttf"),
    },
    "Space Grotesk": {
        400: os.path.join(FONT_DIR, "space_grotesk_regular.ttf"),
        500: os.path.join(FONT_DIR, "space_grotesk_medium.ttf"),
        700: os.path.join(FONT_DIR, "space_grotesk_bold.ttf"),
    },
}

SYSTEM_PROXIES = {
    "System Default (DejaVu Sans proxy)": {
        400: "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        500: "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        700: "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    },
    "New Roman (DejaVu Serif proxy)": {
        400: "/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf",
        500: "/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf",
        700: "/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf",
    },
}


def text_width_dp(font_path: str, size_sp: float, text: str) -> float:
    # Render at 4x scale for subpixel accuracy, divide back to dp (1dp = 1px @ mdpi)
    f = ImageFont.truetype(font_path, int(round(size_sp * 4)))
    bbox = f.getbbox(text)
    if not bbox:
        return 0.0
    return (bbox[2] - bbox[0]) / 4.0


# 1. Width / Clipping Measurements
cases = [
    ("tvFavoriteLabel (4col / 5col)", "Wikipedia", 11.5, 700, 68.5, 55.2),
    ("tvFavoriteLabel (4col / 5col)", "DuckDuckGo", 11.5, 700, 68.5, 55.2),
    ("tvFavoriteLabel (4col / 5col)", "YouTube", 11.5, 700, 68.5, 55.2),
    ("tvQuickBookmarksLabel", "Bookmarks", 11.5, 500, 73.3, 84.3),
    ("tvQuickHistoryLabel", "History", 11.5, 500, 73.3, 84.3),
    ("tvQuickDownloadsLabel", "Downloads", 11.5, 500, 73.3, 84.3),
    ("tvPrivacyReportSummary", "1,234 Trackers Blocked", 15.0, 700, 172.0, 205.0),
    ("tvPrivacyReportSummary (long)", "128,450 Trackers Blocked", 15.0, 700, 172.0, 205.0),
    ("tvPrivacyReportDetail", "14.2 MB Saved  •  Shields Active", 12.0, 500, 172.0, 205.0),
    ("tvHomeEditorialGreeting", "Good afternoon, Alexander", 22.0, 700, 320.0, 353.0),
    ("tvHomeDateLabel", "Wednesday, November 25", 12.0, 700, 320.0, 353.0),
    ("tvUnifiedDomainDisplay", "youtube.com", 13.5, 400, 128.0, 161.0),
    ("tvUnifiedDomainDisplay (long)", "accounts.google.com", 13.5, 400, 128.0, 161.0),
]

print(f"{'Surface':<30} | {'String':<30} | {'sp':>4} | {'wt':>3} | {'Avail(360/393)':>14} | {'CourierPrime':>12} | {'SpaceGrotesk':>12}")
print("-" * 120)
for surf, s, sp, wt, avail_360, avail_393 in cases:
    cp_w = text_width_dp(BUNDLED["Courier Prime"][wt], sp, s)
    sg_w = text_width_dp(BUNDLED["Space Grotesk"][wt], sp, s)
    cp_flag = "!" if cp_w > avail_360 else " "
    sg_flag = "!" if sg_w > avail_360 else " "
    print(f"{surf:<30} | {s:<30} | {sp:4.1f} | {wt:3d} | {avail_360:5.1f}/{avail_393:5.1f}dp | {cp_w:6.1f}dp{cp_flag:>4} | {sg_w:6.1f}dp{sg_flag:>4}")

# 2. Specimen PNG
W, H = 1640, 1180
img = Image.new("RGB", (W, H), (16, 17, 22))
draw = ImageDraw.Draw(img)

ui_reg = ImageFont.truetype(BUNDLED["Space Grotesk"][400], 18)
ui_bold = ImageFont.truetype(BUNDLED["Space Grotesk"][700], 24)
ui_small = ImageFont.truetype(BUNDLED["Space Grotesk"][400], 15)

draw.text((40, 28), "Evo Browser — Font Step 1 Specimen (Unmodified Static TTFs + System Proxies)", font=ui_bold, fill=(255, 255, 255))
draw.text((40, 62), "Note: Sandbox has DejaVu Sans/Serif as proxies for Android System Default & New Roman; Courier Prime & Space Grotesk use exact bundled APK TTFs.", font=ui_small, fill=(170, 175, 190))

sections = [
    ("1. SYSTEM_DEFAULT (Android Roboto -> sandbox proxy: DejaVu Sans)", SYSTEM_PROXIES["System Default (DejaVu Sans proxy)"], (110, 190, 255)),
    ("2. NEW_ROMAN (Android Noto Serif -> sandbox proxy: DejaVu Serif)", SYSTEM_PROXIES["New Roman (DejaVu Serif proxy)"], (255, 200, 110)),
    ("3. TYPEWRITER (Bundled: Courier Prime v3.018 — 500 maps to 400)", BUNDLED["Courier Prime"], (95, 235, 160)),
    ("4. MODERN_DISPLAY (Bundled: Space Grotesk v2.0.0 — 400 / 500 / 700)", BUNDLED["Space Grotesk"], (210, 150, 255)),
]

y = 110
for title, font_map, accent in sections:
    draw.rounded_rectangle([36, y, W - 36, y + 244], radius=18, fill=(26, 28, 36), outline=(55, 58, 72), width=2)
    draw.text((58, y + 16), title, font=ui_reg, fill=accent)

    weights = [
        (400, "Regular 400"),
        (500, "Medium 500"),
        (700, "Bold 700"),
    ]
    ry = y + 54
    for wt, wt_label in weights:
        f_sample = ImageFont.truetype(font_map[wt], 24)
        draw.text((58, ry + 4), wt_label, font=ui_small, fill=(155, 160, 175))
        sample_line = "Welcome to Project EVO   |   Bookmarks History Downloads   |   0123456789   |   youtube.com"
        draw.text((195, ry), sample_line, font=f_sample, fill=(245, 246, 250))
        ry += 58
    y += 264

os.makedirs(os.path.dirname(OUT_PNG), exist_ok=True)
img.save(OUT_PNG)
print("Saved specimen:", OUT_PNG)

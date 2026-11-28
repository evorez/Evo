#!/usr/bin/env python3
"""
Static guard for hardcoded font families / Typeface overrides and raw AlertDialog.show() calls.
Proposed for optional CI integration in a future step (not wired into workflows in Step 2).
"""

import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
JAVA_ROOT = ROOT / "app" / "src" / "main" / "java"

# Exact allowlisted lines/contexts that intentionally bypass global app font:
# - FontManager.kt: font resolver itself
# - PrivacyAnalogArcView.kt: shield analog micro-label
# - BrowserActivity.kt tvUnifiedEvoLabel & makeProfileInitialsBitmap
# - SiteShortcutHelper.kt: adaptive icon canvas bitmap
# - StartPageSettingsActivity.kt: avatar canvas bitmaps
# - SavedPasswordsActivity.kt: revealed plaintext password (Typeface.MONOSPACE only when revealed == true)
TYPEFACE_ALLOWLIST = {
    "app/src/main/java/com/evo/evorez/ui/FontManager.kt",
    "app/src/main/java/com/evo/evorez/ui/PrivacyAnalogArcView.kt",
    "app/src/main/java/com/evo/evorez/browser/SiteShortcutHelper.kt",
}

TYPEFACE_LINE_ALLOWLIST = {
    ("app/src/main/java/com/evo/evorez/BrowserActivity.kt", "Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)"),
    ("app/src/main/java/com/evo/evorez/BrowserActivity.kt", "typeface = Typeface.DEFAULT_BOLD"),
    ("app/src/main/java/com/evo/evorez/StartPageSettingsActivity.kt", "typeface = Typeface.DEFAULT_BOLD"),
    ("app/src/main/java/com/evo/evorez/SavedPasswordsActivity.kt", "typeface = Typeface.MONOSPACE"),
}

TYPEFACE_PATTERNS = [
    re.compile(r"\bTypeface\.DEFAULT(_BOLD)?\b"),
    re.compile(r"\bTypeface\.SANS_SERIF\b"),
    re.compile(r"\bTypeface\.create\s*\("),
    re.compile(r"\bsetTypeface\s*\("),
]

RAW_DIALOG_SHOW = re.compile(r"\b(?:Material)?AlertDialogBuilder\b")


def main() -> int:
    violations: list[str] = []

    for kt_file in sorted(JAVA_ROOT.rglob("*.kt")):
        rel = kt_file.relative_to(ROOT).as_posix()
        text = kt_file.read_text(encoding="utf-8")
        lines = text.splitlines()

        if rel not in TYPEFACE_ALLOWLIST:
            for idx, line in enumerate(lines, start=1):
                stripped = line.strip()
                if stripped.startswith("//") or stripped.startswith("*"):
                    continue
                for pat in TYPEFACE_PATTERNS:
                    if pat.search(line):
                        if any(
                            rel == a_file and snippet in line
                            for a_file, snippet in TYPEFACE_LINE_ALLOWLIST
                        ):
                            continue
                        violations.append(f"{rel}:{idx}: disallowed Typeface usage -> {stripped}")

        # Check MaterialAlertDialogBuilder / AlertDialog.Builder chains for raw .show()
        if rel != "app/src/main/java/com/evo/evorez/ui/FontManager.kt":
            for idx, line in enumerate(lines, start=1):
                if RAW_DIALOG_SHOW.search(line) and "import " not in line:
                    window = "\n".join(lines[max(0, idx - 1) : min(len(lines), idx + 28)])
                    if ".show()" in window and "FontManager.showStyled" not in window and "FontManager.applyToDialog" not in window:
                        violations.append(
                            f"{rel}:{idx}: dialog builder uses .show() without FontManager.showStyled()"
                        )

    if violations:
        print("FAIL: Found font hardcoding or unstyled dialog violations:")
        for v in violations:
            print("  -", v)
        return 1

    print("PASS: Zero non-allowlisted Typeface hardcoding or unstyled AlertDialog.show() calls.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

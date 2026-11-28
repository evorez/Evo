# Evo Browser Branding Assets

- Source: user-provided, AI-generated (pipeline: Gemini [prompt: "I built a browser, give me logo images", 20-option grid, option 17 chosen] -> re-edited in ChatGPT [chrome/red render], date: 27-11-2026, reference image used: NO [no third-party logo was attached to either tool]).
- Reverse image search found a structurally similar concept: 99designs 'Evo logo concept' (red flat wordmark, 3-stripe E + V + slanted O). Status: UNDER REVIEW. Not cleared for public distribution.
- Licence status: UNCONFIRMED
- Distribution: Private repository and private releases only. External brand exports (`branding/export/` and public `README.md` banner) remain blocked until cleared (`LOGO CLEARED`).

## Master & Regeneration

- Master file: `branding/source/evo-logo-master.png` (`8000×2664`, lossless RGBA copy of user-provided `506.webp`).
- Asset generator script: `branding/scripts/build_assets.py`

```bash
python3 branding/scripts/build_assets.py --master branding/source/evo-logo-master.png --phase 1
python3 branding/scripts/build_assets.py --master branding/source/evo-logo-master.png --phase 2-inapp
```

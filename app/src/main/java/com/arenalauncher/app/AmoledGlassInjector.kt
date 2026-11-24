package com.arenalauncher.app

import android.webkit.WebView
import org.json.JSONObject

object AmoledGlassInjector {

    fun inject(
        webView: WebView?,
        isDark: Boolean,
        glossyBlur: Boolean,
        accentTheme: PrefsManager.AccentTheme
    ) {
        if (webView == null) return
        if (!isDark && !glossyBlur) {
            remove(webView)
            return
        }

        val css = buildCss(isDark, glossyBlur, accentTheme)
        val quotedCss = JSONObject.quote(css)

        val script = """
            (function() {
                var STYLE_ID = 'arena-amoled-glass-style';
                var cssText = $quotedCss;

                function markTopHeaderBars() {
                    var candidates = document.querySelectorAll('header, [role="banner"], nav, main > div, body > div > div');
                    for (var i = 0; i < candidates.length; i++) {
                        var el = candidates[i];
                        if (!el || el.tagName === 'ASIDE' || el.tagName === 'FORM') continue;
                        if (el.getAttribute('role') === 'dialog' || el.querySelector('textarea')) continue;
                        var rect = el.getBoundingClientRect();
                        if (rect.top >= -4 && rect.top <= 16 && rect.height >= 32 && rect.height <= 88 && rect.width >= window.innerWidth * 0.55) {
                            el.setAttribute('data-arena-top-bar', 'true');
                        }
                    }
                }

                function applyStyle() {
                    var target = document.head || document.documentElement;
                    if (!target) return;
                    var el = document.getElementById(STYLE_ID);
                    if (!el) {
                        el = document.createElement('style');
                        el.id = STYLE_ID;
                        target.appendChild(el);
                    }
                    if (el.textContent !== cssText) {
                        el.textContent = cssText;
                    }
                    markTopHeaderBars();
                }

                applyStyle();

                if (!window.__arenaGlassObserver) {
                    window.__arenaGlassObserver = true;
                    var observeTarget = document.documentElement || document.head;
                    if (observeTarget) {
                        var obs = new MutationObserver(function() {
                            if (!document.getElementById(STYLE_ID)) {
                                applyStyle();
                            } else {
                                markTopHeaderBars();
                            }
                        });
                        obs.observe(observeTarget, { childList: true, subtree: true });
                    }
                    window.addEventListener('popstate', applyStyle);
                }
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }

    fun remove(webView: WebView?) {
        webView?.evaluateJavascript(
            """
            (function() {
                var el = document.getElementById('arena-amoled-glass-style');
                if (el) el.remove();
            })();
            """.trimIndent(),
            null
        )
    }

    private data class ThemeTokens(
        val topGlowPrimary: String,
        val topGlowSecondary: String,
        val cardTint: String,
        val borderTint: String,
        val capsuleBorder: String,
        val rimHighlight: String,
        val accentSolid: String,
        val accentTextOnSolid: String,
        val activePillBg: String,
        val responseGradientBg: String,
        val responseBorder: String,
        val responseTextGradient: String,
        val responseFallbackColor: String,
        val recentChatGradientBg: String
    )

    private fun tokensFor(isDark: Boolean, accentTheme: PrefsManager.AccentTheme): ThemeTokens {
        return when (accentTheme) {
            PrefsManager.AccentTheme.BLACK_RED -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(185, 28, 28, 0.36)" else "rgba(239, 68, 68, 0.14)",
                topGlowSecondary = if (isDark) "rgba(127, 29, 29, 0.18)" else "rgba(239, 68, 68, 0.06)",
                cardTint = if (isDark) "rgba(14, 7, 9, 0.84)" else "rgba(255, 255, 255, 0.88)",
                borderTint = if (isDark) "rgba(248, 113, 113, 0.22)" else "rgba(239, 68, 68, 0.24)",
                capsuleBorder = if (isDark) "rgba(252, 165, 165, 0.26)" else "rgba(239, 68, 68, 0.26)",
                rimHighlight = if (isDark) "rgba(254, 202, 202, 0.18)" else "rgba(255, 255, 255, 0.92)",
                accentSolid = "#EF4444",
                accentTextOnSolid = "#FFFFFF",
                activePillBg = if (isDark) "rgba(239, 68, 68, 0.18)" else "rgba(239, 68, 68, 0.12)",
                responseGradientBg = if (isDark)
                    "linear-gradient(145deg, rgba(226, 232, 240, 0.08) 0%, rgba(248, 113, 113, 0.08) 48%, rgba(185, 28, 28, 0.12) 100%)"
                else
                    "linear-gradient(145deg, rgba(255, 255, 255, 0.92) 0%, rgba(254, 226, 226, 0.78) 100%)",
                responseBorder = if (isDark) "rgba(248, 113, 113, 0.26)" else "rgba(239, 68, 68, 0.26)",
                responseTextGradient = if (isDark)
                    "linear-gradient(135deg, #F8FAFC 0%, #E2E8F0 38%, #FCA5A5 78%, #EF4444 100%)"
                else
                    "linear-gradient(135deg, #0F172A 0%, #475569 42%, #B91C1C 100%)",
                responseFallbackColor = if (isDark) "#FEE2E2" else "#7F1D1D",
                recentChatGradientBg = if (isDark)
                    "linear-gradient(155deg, rgba(239, 68, 68, 0.16) 0%, rgba(14, 7, 9, 0.84) 55%, rgba(127, 29, 29, 0.14) 100%)"
                else
                    "linear-gradient(155deg, rgba(254, 226, 226, 0.65) 0%, rgba(255, 255, 255, 0.88) 65%, rgba(254, 202, 202, 0.45) 100%)"
            )
            PrefsManager.AccentTheme.BLACK_GREEN -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(16, 185, 129, 0.32)" else "rgba(34, 197, 94, 0.14)",
                topGlowSecondary = if (isDark) "rgba(6, 95, 70, 0.18)" else "rgba(34, 197, 94, 0.06)",
                cardTint = if (isDark) "rgba(7, 14, 11, 0.84)" else "rgba(255, 255, 255, 0.88)",
                borderTint = if (isDark) "rgba(74, 222, 128, 0.22)" else "rgba(34, 197, 94, 0.24)",
                capsuleBorder = if (isDark) "rgba(134, 239, 172, 0.26)" else "rgba(34, 197, 94, 0.26)",
                rimHighlight = if (isDark) "rgba(187, 247, 208, 0.18)" else "rgba(255, 255, 255, 0.92)",
                accentSolid = "#22C55E",
                accentTextOnSolid = "#052E16",
                activePillBg = if (isDark) "rgba(34, 197, 94, 0.18)" else "rgba(34, 197, 94, 0.12)",
                responseGradientBg = if (isDark)
                    "linear-gradient(145deg, rgba(226, 232, 240, 0.08) 0%, rgba(52, 211, 153, 0.08) 48%, rgba(5, 150, 105, 0.12) 100%)"
                else
                    "linear-gradient(145deg, rgba(255, 255, 255, 0.92) 0%, rgba(220, 252, 231, 0.78) 100%)",
                responseBorder = if (isDark) "rgba(74, 222, 128, 0.26)" else "rgba(34, 197, 94, 0.26)",
                responseTextGradient = if (isDark)
                    "linear-gradient(135deg, #F8FAFC 0%, #E2E8F0 38%, #86EFAC 78%, #22C55E 100%)"
                else
                    "linear-gradient(135deg, #0F172A 0%, #475569 42%, #15803D 100%)",
                responseFallbackColor = if (isDark) "#DCFCE7" else "#14532D",
                recentChatGradientBg = if (isDark)
                    "linear-gradient(155deg, rgba(34, 197, 94, 0.16) 0%, rgba(7, 14, 11, 0.84) 55%, rgba(6, 95, 70, 0.14) 100%)"
                else
                    "linear-gradient(155deg, rgba(220, 252, 231, 0.65) 0%, rgba(255, 255, 255, 0.88) 65%, rgba(187, 247, 208, 0.45) 100%)"
            )
            PrefsManager.AccentTheme.BLACK_PURPLE -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(147, 51, 234, 0.36)" else "rgba(168, 85, 247, 0.16)",
                topGlowSecondary = if (isDark) "rgba(88, 28, 135, 0.20)" else "rgba(168, 85, 247, 0.06)",
                cardTint = if (isDark) "rgba(11, 7, 17, 0.84)" else "rgba(255, 255, 255, 0.88)",
                borderTint = if (isDark) "rgba(192, 132, 252, 0.24)" else "rgba(168, 85, 247, 0.24)",
                capsuleBorder = if (isDark) "rgba(216, 180, 254, 0.28)" else "rgba(168, 85, 247, 0.26)",
                rimHighlight = if (isDark) "rgba(233, 213, 255, 0.18)" else "rgba(255, 255, 255, 0.92)",
                accentSolid = "#A855F7",
                accentTextOnSolid = "#FFFFFF",
                activePillBg = if (isDark) "rgba(168, 85, 247, 0.20)" else "rgba(168, 85, 247, 0.12)",
                responseGradientBg = if (isDark)
                    "linear-gradient(145deg, rgba(226, 232, 240, 0.08) 0%, rgba(192, 132, 252, 0.09) 48%, rgba(126, 34, 206, 0.14) 100%)"
                else
                    "linear-gradient(145deg, rgba(255, 255, 255, 0.92) 0%, rgba(243, 232, 255, 0.80) 100%)",
                responseBorder = if (isDark) "rgba(192, 132, 252, 0.28)" else "rgba(168, 85, 247, 0.26)",
                responseTextGradient = if (isDark)
                    "linear-gradient(135deg, #F8FAFC 0%, #E2E8F0 38%, #D8B4FE 76%, #A855F7 100%)"
                else
                    "linear-gradient(135deg, #0F172A 0%, #475569 42%, #7E22CE 100%)",
                responseFallbackColor = if (isDark) "#F3E8FF" else "#581C87",
                recentChatGradientBg = if (isDark)
                    "linear-gradient(155deg, rgba(168, 85, 247, 0.18) 0%, rgba(11, 7, 17, 0.84) 55%, rgba(88, 28, 135, 0.16) 100%)"
                else
                    "linear-gradient(155deg, rgba(243, 232, 255, 0.70) 0%, rgba(255, 255, 255, 0.88) 65%, rgba(233, 213, 255, 0.50) 100%)"
            )
            PrefsManager.AccentTheme.BLACK_BLUE -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(37, 99, 235, 0.36)" else "rgba(59, 130, 246, 0.16)",
                topGlowSecondary = if (isDark) "rgba(30, 64, 175, 0.20)" else "rgba(59, 130, 246, 0.06)",
                cardTint = if (isDark) "rgba(7, 11, 18, 0.84)" else "rgba(255, 255, 255, 0.88)",
                borderTint = if (isDark) "rgba(96, 165, 250, 0.24)" else "rgba(59, 130, 246, 0.24)",
                capsuleBorder = if (isDark) "rgba(147, 197, 253, 0.28)" else "rgba(59, 130, 246, 0.26)",
                rimHighlight = if (isDark) "rgba(219, 234, 254, 0.18)" else "rgba(255, 255, 255, 0.92)",
                accentSolid = "#3B82F6",
                accentTextOnSolid = "#FFFFFF",
                activePillBg = if (isDark) "rgba(59, 130, 246, 0.20)" else "rgba(59, 130, 246, 0.12)",
                responseGradientBg = if (isDark)
                    "linear-gradient(145deg, rgba(226, 232, 240, 0.08) 0%, rgba(56, 189, 248, 0.08) 48%, rgba(37, 99, 235, 0.13) 100%)"
                else
                    "linear-gradient(145deg, rgba(255, 255, 255, 0.92) 0%, rgba(219, 234, 254, 0.80) 100%)",
                responseBorder = if (isDark) "rgba(147, 197, 253, 0.26)" else "rgba(59, 130, 246, 0.26)",
                responseTextGradient = if (isDark)
                    "linear-gradient(135deg, #F8FAFC 0%, #CBD5E1 38%, #93C5FD 76%, #60A5FA 100%)"
                else
                    "linear-gradient(135deg, #0F172A 0%, #334155 42%, #1D4ED8 100%)",
                responseFallbackColor = if (isDark) "#DBEAFE" else "#1E3A8A",
                recentChatGradientBg = if (isDark)
                    "linear-gradient(155deg, rgba(59, 130, 246, 0.18) 0%, rgba(7, 11, 18, 0.84) 55%, rgba(30, 64, 175, 0.16) 100%)"
                else
                    "linear-gradient(155deg, rgba(219, 234, 254, 0.70) 0%, rgba(255, 255, 255, 0.88) 65%, rgba(191, 219, 254, 0.50) 100%)"
            )
            PrefsManager.AccentTheme.BLACK_WHITE -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(226, 232, 240, 0.16)" else "rgba(15, 23, 42, 0.10)",
                topGlowSecondary = if (isDark) "rgba(148, 163, 184, 0.08)" else "rgba(15, 23, 42, 0.04)",
                cardTint = if (isDark) "rgba(10, 10, 13, 0.86)" else "rgba(255, 255, 255, 0.90)",
                borderTint = if (isDark) "rgba(255, 255, 255, 0.16)" else "rgba(15, 23, 42, 0.14)",
                capsuleBorder = if (isDark) "rgba(255, 255, 255, 0.22)" else "rgba(15, 23, 42, 0.18)",
                rimHighlight = if (isDark) "rgba(255, 255, 255, 0.16)" else "rgba(255, 255, 255, 0.92)",
                accentSolid = if (isDark) "#FFFFFF" else "#0F172A",
                accentTextOnSolid = if (isDark) "#000000" else "#FFFFFF",
                activePillBg = if (isDark) "rgba(255, 255, 255, 0.14)" else "rgba(15, 23, 42, 0.10)",
                responseGradientBg = if (isDark)
                    "linear-gradient(145deg, rgba(255, 255, 255, 0.08) 0%, rgba(148, 163, 184, 0.06) 50%, rgba(255, 255, 255, 0.04) 100%)"
                else
                    "linear-gradient(145deg, rgba(255, 255, 255, 0.94) 0%, rgba(226, 232, 240, 0.72) 100%)",
                responseBorder = if (isDark) "rgba(255, 255, 255, 0.20)" else "rgba(15, 23, 42, 0.18)",
                responseTextGradient = if (isDark)
                    "linear-gradient(135deg, #FFFFFF 0%, #E2E8F0 45%, #94A3B8 100%)"
                else
                    "linear-gradient(135deg, #000000 0%, #334155 52%, #0F172A 100%)",
                responseFallbackColor = if (isDark) "#F8FAFC" else "#0F172A",
                recentChatGradientBg = if (isDark)
                    "linear-gradient(155deg, rgba(255, 255, 255, 0.12) 0%, rgba(10, 10, 13, 0.86) 55%, rgba(148, 163, 184, 0.10) 100%)"
                else
                    "linear-gradient(155deg, rgba(226, 232, 240, 0.70) 0%, rgba(255, 255, 255, 0.90) 65%, rgba(203, 213, 225, 0.45) 100%)"
            )
        }
    }

    private fun buildCss(
        isDark: Boolean,
        glossyBlur: Boolean,
        accentTheme: PrefsManager.AccentTheme
    ): String {
        val t = tokensFor(isDark, accentTheme)
        val sb = StringBuilder()

        if (isDark) {
            sb.append(
                """
                :root, html, body, .dark {
                    color-scheme: dark !important;
                    --background: #000000 !important;
                    --card: #08080B !important;
                    --popover: #0B0B0F !important;
                    --muted: #101014 !important;
                    --accent: ${t.activePillBg} !important;
                    --border: ${t.borderTint} !important;
                    --sidebar-background: #000000 !important;
                    --sidebar-accent: ${t.activePillBg} !important;
                    --sidebar-border: ${t.borderTint} !important;
                }
                html {
                    background-color: #000000 !important;
                }
                body {
                    background-color: #000000 !important;
                    background-image:
                        radial-gradient(ellipse 95% 42% at 50% 0%, ${t.topGlowPrimary} 0%, ${t.topGlowSecondary} 34%, rgba(0, 0, 0, 0) 72%) !important;
                    background-size: 100% 540px !important;
                    background-position: top center !important;
                    background-repeat: no-repeat !important;
                    min-height: 100vh !important;
                }
                """.trimIndent()
            )
            sb.append('\n')
        } else {
            sb.append(
                """
                :root, html, body {
                    color-scheme: light !important;
                    --background: #FFFFFF !important;
                    --foreground: #0F172A !important;
                    --card: #FFFFFF !important;
                    --popover: #FFFFFF !important;
                    --muted: #F1F5F9 !important;
                    --accent: ${t.activePillBg} !important;
                    --border: ${t.borderTint} !important;
                    --sidebar-background: #F8FAFC !important;
                    --sidebar-accent: ${t.activePillBg} !important;
                    --sidebar-border: ${t.borderTint} !important;
                }
                html {
                    background-color: #FFFFFF !important;
                }
                body {
                    background-color: #FFFFFF !important;
                    background-image:
                        radial-gradient(ellipse 95% 40% at 50% 0%, ${t.topGlowPrimary} 0%, ${t.topGlowSecondary} 32%, rgba(255, 255, 255, 0) 70%) !important;
                    background-size: 100% 500px !important;
                    background-position: top center !important;
                    background-repeat: no-repeat !important;
                    min-height: 100vh !important;
                }
                """.trimIndent()
            )
            sb.append('\n')
        }

        if (glossyBlur) {
            val drawerBg = if (isDark) "rgba(4, 4, 6, 0.92)" else "rgba(248, 250, 252, 0.94)"
            val capsuleBg = if (isDark) "rgba(12, 10, 14, 0.78)" else "rgba(255, 255, 255, 0.86)"
            val rowDivider = if (isDark) "rgba(255, 255, 255, 0.06)" else "rgba(15, 23, 42, 0.06)"

            val cardRim = "inset 0 1px 0 ${t.rimHighlight}, 0 8px 24px rgba(0, 0, 0, ${if (isDark) "0.65" else "0.06"})"
            val capsuleRim = "inset 0 1px 0 ${t.rimHighlight}, 0 10px 28px rgba(0, 0, 0, ${if (isDark) "0.75" else "0.08"})"

            sb.append(
                """
                /* Fully transparent top header bar (removes the grey strip behind Arena web / icons) */
                header,
                header > div,
                [role="banner"],
                [role="banner"] > div,
                nav[class*="sticky"],
                nav[class*="fixed"],
                div[class*="sticky"][class*="top-0"]:not(:has(textarea)),
                div[class*="fixed"][class*="top-0"]:not([role="dialog"]):not(:has(textarea)),
                [data-arena-top-bar="true"] {
                    background: transparent !important;
                    background-color: transparent !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: none !important;
                    backdrop-filter: none !important;
                    border-bottom-color: transparent !important;
                    border-color: transparent !important;
                    box-shadow: none !important;
                }

                header a, header button, [role="banner"] a, [role="banner"] button, [data-arena-top-bar="true"] button, [data-arena-top-bar="true"] a {
                    background-color: transparent !important;
                    border-radius: 9999px !important;
                    border-color: transparent !important;
                }

                /* Sidebar / drawer outer container */
                aside, [data-sidebar="sidebar"], [data-slot="sidebar-content"] {
                    background-color: $drawerBg !important;
                    background-image:
                        radial-gradient(ellipse 100% 38% at 50% 0%, ${t.topGlowPrimary} 0%, rgba(0,0,0,0) 72%) !important;
                    background-repeat: no-repeat !important;
                    border-color: ${t.borderTint} !important;
                }

                /* Recent chats & sidebar lists: gradient-style frosted blur */
                aside ul,
                aside [data-sidebar="menu"],
                aside [class*="history"],
                aside [class*="recent"] {
                    background-image: ${t.recentChatGradientBg} !important;
                    -webkit-backdrop-filter: blur(22px) saturate(165%) !important;
                    backdrop-filter: blur(22px) saturate(165%) !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 22px !important;
                    box-shadow: $cardRim !important;
                    padding: 5px !important;
                    overflow: hidden !important;
                }

                aside ul > li + li,
                aside [data-sidebar="menu"] > li + li {
                    border-top: 1px solid $rowDivider !important;
                }

                aside a, aside button {
                    border-radius: 14px !important;
                }

                aside ul a:hover,
                aside [data-sidebar="menu"] a:hover {
                    background-image: linear-gradient(90deg, ${t.activePillBg} 0%, transparent 100%) !important;
                }

                aside a[aria-current="page"],
                aside [data-active="true"],
                aside button[aria-selected="true"] {
                    background-image: linear-gradient(90deg, ${t.activePillBg} 0%, rgba(255, 255, 255, 0.03) 100%) !important;
                    -webkit-backdrop-filter: blur(14px) !important;
                    backdrop-filter: blur(14px) !important;
                    box-shadow: inset 0 1px 0 ${t.rimHighlight} !important;
                }

                /* Cards, auth footer, popovers, dialogs */
                aside [data-sidebar="footer"] > div,
                aside footer > div,
                [data-slot="card"],
                [role="dialog"],
                [role="menu"],
                [data-radix-popper-content-wrapper] > * {
                    background-color: ${t.cardTint} !important;
                    background-image: none !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 24px !important;
                    box-shadow: $cardRim !important;
                }

                /* Tabs section: floating liquid-glass capsule */
                [role="tablist"] {
                    background-color: $capsuleBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(18px) saturate(160%) !important;
                    backdrop-filter: blur(18px) saturate(160%) !important;
                    border: 1px solid ${t.capsuleBorder} !important;
                    border-radius: 9999px !important;
                    box-shadow: $capsuleRim !important;
                    padding: 4px !important;
                }

                [role="tab"] {
                    border-radius: 9999px !important;
                    background-image: none !important;
                }

                [role="tab"][aria-selected="true"] {
                    background-color: ${t.activePillBg} !important;
                    box-shadow: inset 0 1px 0 ${t.rimHighlight} !important;
                }

                /* Landing prompt suggestions: soft row dividers */
                main button[class*="border-b"],
                main div[class*="divide-y"] > button,
                main div[class*="divide-y"] > div {
                    border-color: $rowDivider !important;
                }

                /* Keep ONE clean outer box on incoming responses (no nested inner square on .prose) */
                [data-role="assistant"],
                [data-message-author-role="assistant"],
                [data-testid*="assistant"],
                [class*="assistant-message"],
                [class*="model-response"] {
                    background-image: ${t.responseGradientBg} !important;
                    border: 1px solid ${t.responseBorder} !important;
                    border-radius: 18px !important;
                    box-shadow: inset 0 1px 0 ${t.rimHighlight} !important;
                    box-sizing: border-box !important;
                    max-width: 100% !important;
                    width: 100% !important;
                }

                /* Never draw a second box/border inside .prose */
                main .prose {
                    background: transparent !important;
                    background-image: none !important;
                    border: none !important;
                    box-shadow: none !important;
                    border-radius: 0 !important;
                    padding: 0 !important;
                    max-width: 100% !important;
                    width: 100% !important;
                }

                /* Compact size, symmetric line alignment & theme-color gradient on incoming AI response text */
                :is([data-role="assistant"], [data-message-author-role="assistant"], [data-testid*="assistant"], [class*="assistant-message"], main .prose)
                    :is(p, li, h1, h2, h3, h4, blockquote) {
                    background-image: ${t.responseTextGradient} !important;
                    -webkit-background-clip: text !important;
                    background-clip: text !important;
                    -webkit-text-fill-color: transparent !important;
                    color: ${t.responseFallbackColor} !important;
                    font-size: 13.25px !important;
                    line-height: 1.48 !important;
                    letter-spacing: 0.005em !important;
                    text-align: start !important;
                    text-wrap: pretty !important;
                    margin-left: 0 !important;
                    margin-right: 0 !important;
                    margin-top: 0 !important;
                    margin-bottom: 6px !important;
                    max-width: 100% !important;
                    overflow-wrap: anywhere !important;
                }

                :is([data-role="assistant"], [data-message-author-role="assistant"], main .prose) :is(h1, h2, h3, h4) {
                    font-size: 14.5px !important;
                    line-height: 1.35 !important;
                    margin-top: 8px !important;
                    margin-bottom: 4px !important;
                }

                :is([data-role="assistant"], [data-message-author-role="assistant"], main .prose) :is(ul, ol) {
                    margin: 4px 0 6px 0 !important;
                    padding-inline-start: 16px !important;
                    padding-inline-end: 0 !important;
                }

                :is([data-role="assistant"], [data-message-author-role="assistant"], main .prose) :is(p, ul, ol, pre, blockquote):last-child {
                    margin-bottom: 0 !important;
                }

                :is([data-role="assistant"], [data-message-author-role="assistant"], main .prose) :is(a, code, pre, pre *) {
                    -webkit-text-fill-color: initial !important;
                    background-image: none !important;
                    font-size: 12px !important;
                    line-height: 1.42 !important;
                }

                /* Keep user messages crisp & single-boxed */
                [data-role="user"],
                [data-message-author-role="user"],
                [class*="user-message"] {
                    background-color: ${t.cardTint} !important;
                    background-image: none !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 18px !important;
                    box-shadow: none !important;
                }

                :is([data-role="user"], [data-message-author-role="user"], [class*="user-message"], [class*="ml-auto"], [class*="self-end"], [class*="justify-end"])
                    :is(p, li, h1, h2, h3, h4, blockquote, span, div) {
                    background-image: none !important;
                    -webkit-text-fill-color: initial !important;
                    color: inherit !important;
                }

                :is([data-role="user"], [data-message-author-role="user"], [class*="user-message"]) > div {
                    border: none !important;
                    box-shadow: none !important;
                    background: transparent !important;
                }

                /* Chat composer: ONE single outer capsule */
                form:has(textarea),
                div:has(> textarea):not(form div) {
                    background-color: $capsuleBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(18px) saturate(160%) !important;
                    backdrop-filter: blur(18px) saturate(160%) !important;
                    border: 1px solid ${t.capsuleBorder} !important;
                    border-radius: 24px !important;
                    box-shadow: $capsuleRim !important;
                }

                form:has(textarea) div:has(> textarea),
                form:has(textarea) textarea,
                div:has(> textarea) > textarea {
                    background: transparent !important;
                    background-image: none !important;
                    border: none !important;
                    box-shadow: none !important;
                }

                /* Primary submit button accent */
                button[type="submit"],
                button[aria-label*="Send" i] {
                    background-color: ${t.accentSolid} !important;
                    color: ${t.accentTextOnSolid} !important;
                    border-radius: 9999px !important;
                }

                pre {
                    background-color: ${if (isDark) "#060608" else "#F1F5F9"} !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 16px !important;
                }
                """.trimIndent()
            )
        }

        return sb.toString()
    }
}

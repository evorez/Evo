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
                }

                applyStyle();

                if (!window.__arenaGlassObserver) {
                    window.__arenaGlassObserver = true;
                    var observeTarget = document.head || document.documentElement;
                    if (observeTarget) {
                        var obs = new MutationObserver(function() {
                            if (!document.getElementById(STYLE_ID)) {
                                applyStyle();
                            }
                        });
                        obs.observe(observeTarget, { childList: true, subtree: false });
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
        val activePillBg: String
    )

    private fun tokensFor(isDark: Boolean, accentTheme: PrefsManager.AccentTheme): ThemeTokens {
        return when (accentTheme) {
            PrefsManager.AccentTheme.BLACK_RED -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(185, 28, 28, 0.36)" else "rgba(239, 68, 68, 0.12)",
                topGlowSecondary = if (isDark) "rgba(127, 29, 29, 0.18)" else "rgba(239, 68, 68, 0.05)",
                cardTint = if (isDark) "rgba(14, 7, 9, 0.84)" else "rgba(255, 255, 255, 0.88)",
                borderTint = if (isDark) "rgba(248, 113, 113, 0.20)" else "rgba(239, 68, 68, 0.20)",
                capsuleBorder = if (isDark) "rgba(252, 165, 165, 0.24)" else "rgba(239, 68, 68, 0.24)",
                rimHighlight = if (isDark) "rgba(254, 202, 202, 0.16)" else "rgba(255, 255, 255, 0.90)",
                accentSolid = "#EF4444",
                accentTextOnSolid = "#FFFFFF",
                activePillBg = if (isDark) "rgba(239, 68, 68, 0.18)" else "rgba(239, 68, 68, 0.12)"
            )
            PrefsManager.AccentTheme.BLACK_GREEN -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(16, 185, 129, 0.32)" else "rgba(34, 197, 94, 0.12)",
                topGlowSecondary = if (isDark) "rgba(6, 95, 70, 0.18)" else "rgba(34, 197, 94, 0.05)",
                cardTint = if (isDark) "rgba(7, 14, 11, 0.84)" else "rgba(255, 255, 255, 0.88)",
                borderTint = if (isDark) "rgba(74, 222, 128, 0.20)" else "rgba(34, 197, 94, 0.20)",
                capsuleBorder = if (isDark) "rgba(134, 239, 172, 0.24)" else "rgba(34, 197, 94, 0.24)",
                rimHighlight = if (isDark) "rgba(187, 247, 208, 0.16)" else "rgba(255, 255, 255, 0.90)",
                accentSolid = "#22C55E",
                accentTextOnSolid = "#052E16",
                activePillBg = if (isDark) "rgba(34, 197, 94, 0.18)" else "rgba(34, 197, 94, 0.12)"
            )
            PrefsManager.AccentTheme.BLACK_WHITE -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(226, 232, 240, 0.16)" else "rgba(15, 23, 42, 0.08)",
                topGlowSecondary = if (isDark) "rgba(148, 163, 184, 0.08)" else "rgba(15, 23, 42, 0.03)",
                cardTint = if (isDark) "rgba(10, 10, 13, 0.86)" else "rgba(255, 255, 255, 0.90)",
                borderTint = if (isDark) "rgba(255, 255, 255, 0.16)" else "rgba(15, 23, 42, 0.12)",
                capsuleBorder = if (isDark) "rgba(255, 255, 255, 0.20)" else "rgba(15, 23, 42, 0.16)",
                rimHighlight = if (isDark) "rgba(255, 255, 255, 0.14)" else "rgba(255, 255, 255, 0.92)",
                accentSolid = if (isDark) "#FFFFFF" else "#0F172A",
                accentTextOnSolid = if (isDark) "#000000" else "#FFFFFF",
                activePillBg = if (isDark) "rgba(255, 255, 255, 0.14)" else "rgba(15, 23, 42, 0.10)"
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
                    --background: #F8FAFC !important;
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
                    background-color: #F8FAFC !important;
                }
                body {
                    background-color: #F8FAFC !important;
                    background-image:
                        radial-gradient(ellipse 95% 42% at 50% 0%, ${t.topGlowPrimary} 0%, ${t.topGlowSecondary} 35%, rgba(248, 250, 252, 0) 72%) !important;
                    background-size: 100% 540px !important;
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
            val headerPillBg = if (isDark) "rgba(14, 14, 18, 0.76)" else "rgba(255, 255, 255, 0.82)"
            val rowDivider = if (isDark) "rgba(255, 255, 255, 0.06)" else "rgba(15, 23, 42, 0.06)"

            val cardRim = "inset 0 1px 0 ${t.rimHighlight}, 0 8px 24px rgba(0, 0, 0, ${if (isDark) "0.65" else "0.06"})"
            val capsuleRim = "inset 0 1px 0 ${t.rimHighlight}, 0 10px 28px rgba(0, 0, 0, ${if (isDark) "0.75" else "0.08"})"

            sb.append(
                """
                /* Transparent atmospheric top header with crisp pill buttons */
                header, [role="banner"] {
                    background-color: transparent !important;
                    background-image: none !important;
                    border-bottom-color: transparent !important;
                }

                header a, header button, [role="banner"] a, [role="banner"] button {
                    background-color: $headerPillBg !important;
                    border-radius: 9999px !important;
                    border-color: ${t.borderTint} !important;
                }

                /* Sidebar / drawer outer container */
                aside, [data-sidebar="sidebar"], [data-slot="sidebar-content"] {
                    background-color: $drawerBg !important;
                    background-image:
                        radial-gradient(ellipse 100% 38% at 50% 0%, ${t.topGlowPrimary} 0%, rgba(0,0,0,0) 72%) !important;
                    background-repeat: no-repeat !important;
                    border-color: ${t.borderTint} !important;
                }

                /* Prevent boxy per-row gradient bars inside sidebar & navigation */
                aside nav, aside ul, aside a, aside button,
                nav a, nav button, [role="navigation"] a, [role="navigation"] button {
                    background-image: none !important;
                    box-shadow: none !important;
                }

                /* Group sidebar navigation lists into MeeTube-style 22px rounded glass cards */
                aside ul, aside [data-sidebar="menu"] {
                    background-color: ${t.cardTint} !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 22px !important;
                    box-shadow: $cardRim !important;
                    padding: 4px !important;
                    overflow: hidden !important;
                }

                aside ul > li + li,
                aside [data-sidebar="menu"] > li + li {
                    border-top: 1px solid $rowDivider !important;
                }

                aside a, aside button {
                    border-radius: 16px !important;
                }

                aside a[aria-current="page"],
                aside [data-active="true"],
                aside button[aria-selected="true"] {
                    background-color: ${t.activePillBg} !important;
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

                /* Incoming AI responses: Compact size, symmetric text lines, Silver & Blue metallic gradient */
                [data-role="assistant"],
                [data-message-author-role="assistant"],
                [data-testid*="assistant"],
                [class*="assistant-message"],
                [class*="model-response"],
                main .prose:not([data-role="user"] *):not([class*="user-message"] *) {
                    background-image: ${if (isDark) "linear-gradient(145deg, rgba(226, 232, 240, 0.10) 0%, rgba(56, 189, 248, 0.09) 42%, rgba(37, 99, 235, 0.14) 100%)" else "linear-gradient(145deg, rgba(241, 245, 249, 0.92) 0%, rgba(219, 234, 254, 0.82) 55%, rgba(191, 219, 254, 0.72) 100%)"} !important;
                    border: 1px solid ${if (isDark) "rgba(147, 197, 253, 0.28)" else "rgba(59, 130, 246, 0.28)"} !important;
                    border-radius: 18px !important;
                    box-shadow: inset 0 1px 0 ${if (isDark) "rgba(241, 245, 249, 0.26)" else "rgba(255, 255, 255, 0.95)"}, 0 6px 20px ${if (isDark) "rgba(37, 99, 235, 0.14)" else "rgba(37, 99, 235, 0.07)"} !important;
                    padding: 10px 13px !important;
                    box-sizing: border-box !important;
                    max-width: 100% !important;
                    width: 100% !important;
                }

                /* Prevent double card padding/borders when .prose sits inside an assistant wrapper */
                [data-role="assistant"] .prose,
                [data-message-author-role="assistant"] .prose,
                [data-testid*="assistant"] .prose,
                [class*="assistant-message"] .prose,
                [class*="model-response"] .prose {
                    background-image: none !important;
                    background-color: transparent !important;
                    border: none !important;
                    box-shadow: none !important;
                    border-radius: 0 !important;
                    padding: 0 !important;
                    margin: 0 !important;
                    max-width: 100% !important;
                    width: 100% !important;
                }

                /* Symmetric line alignment, compact text sizing & Silver-Blue gradient */
                [data-role="assistant"] :is(p, li, h1, h2, h3, h4, blockquote),
                [data-message-author-role="assistant"] :is(p, li, h1, h2, h3, h4, blockquote),
                [data-testid*="assistant"] :is(p, li, h1, h2, h3, h4, blockquote),
                [class*="assistant-message"] :is(p, li, h1, h2, h3, h4, blockquote),
                main .prose:not([data-role="user"] *):not([class*="user-message"] *) :is(p, li, h1, h2, h3, h4, blockquote) {
                    background-image: ${if (isDark) "linear-gradient(135deg, #F8FAFC 0%, #CBD5E1 38%, #93C5FD 76%, #60A5FA 100%)" else "linear-gradient(135deg, #0F172A 0%, #334155 42%, #1D4ED8 100%)"} !important;
                    -webkit-background-clip: text !important;
                    background-clip: text !important;
                    -webkit-text-fill-color: transparent !important;
                    color: ${if (isDark) "#E2E8F0" else "#1E293B"} !important;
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

                [data-role="assistant"] :is(h1, h2, h3, h4),
                [data-message-author-role="assistant"] :is(h1, h2, h3, h4),
                main .prose:not([data-role="user"] *):not([class*="user-message"] *) :is(h1, h2, h3, h4) {
                    font-size: 14.5px !important;
                    line-height: 1.35 !important;
                    margin-top: 8px !important;
                    margin-bottom: 4px !important;
                }

                [data-role="assistant"] :is(ul, ol),
                [data-message-author-role="assistant"] :is(ul, ol),
                main .prose:not([data-role="user"] *):not([class*="user-message"] *) :is(ul, ol) {
                    margin: 4px 0 6px 0 !important;
                    padding-inline-start: 16px !important;
                    padding-inline-end: 0 !important;
                }

                [data-role="assistant"] :is(p, ul, ol, pre, blockquote):last-child,
                [data-message-author-role="assistant"] :is(p, ul, ol, pre, blockquote):last-child,
                main .prose:not([data-role="user"] *):not([class*="user-message"] *) :is(p, ul, ol, pre, blockquote):last-child {
                    margin-bottom: 0 !important;
                }

                [data-role="assistant"] :is(a, code, pre, pre *),
                [data-message-author-role="assistant"] :is(a, code, pre, pre *),
                main .prose :is(a, code, pre, pre *) {
                    -webkit-text-fill-color: initial !important;
                    background-image: none !important;
                    font-size: 12px !important;
                    line-height: 1.42 !important;
                }

                /* Chat section: rounded glass bubbles & floating liquid-glass composer */
                [data-role="user"],
                [data-message-author-role="user"],
                [class*="user-message"] {
                    background-color: ${t.cardTint} !important;
                    background-image: none !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 22px !important;
                    box-shadow: $cardRim !important;
                }

                [data-role="user"] .prose,
                [data-message-author-role="user"] .prose,
                [class*="user-message"] .prose {
                    background-image: none !important;
                    border: none !important;
                    box-shadow: none !important;
                    padding: 0 !important;
                }

                [data-role="user"] .prose :is(p, li, h1, h2, h3, h4, blockquote),
                [data-message-author-role="user"] .prose :is(p, li, h1, h2, h3, h4, blockquote),
                [class*="user-message"] .prose :is(p, li, h1, h2, h3, h4, blockquote) {
                    background-image: none !important;
                    -webkit-text-fill-color: initial !important;
                    color: inherit !important;
                }

                form:has(textarea),
                div:has(> textarea):not(:has(form)) {
                    background-color: $capsuleBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(18px) saturate(160%) !important;
                    backdrop-filter: blur(18px) saturate(160%) !important;
                    border: 1px solid ${t.capsuleBorder} !important;
                    border-radius: 26px !important;
                    box-shadow: $capsuleRim !important;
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
                    border-radius: 18px !important;
                }
                """.trimIndent()
            )
        }

        return sb.toString()
    }
}

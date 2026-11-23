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
                    var root = document.documentElement;
                    if (!root) return;
                    var el = document.getElementById(STYLE_ID);
                    if (!el) {
                        el = document.createElement('style');
                        el.id = STYLE_ID;
                        (document.head || root).appendChild(el);
                    }
                    if (el.textContent !== cssText) {
                        el.textContent = cssText;
                    }
                }

                applyStyle();

                if (!window.__arenaGlassObserver) {
                    window.__arenaGlassObserver = true;
                    var obs = new MutationObserver(function() {
                        if (!document.getElementById(STYLE_ID)) {
                            applyStyle();
                        }
                    });
                    obs.observe(document.documentElement, { childList: true, subtree: true });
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
                topGlowPrimary = if (isDark) "rgba(185, 28, 28, 0.38)" else "rgba(239, 68, 68, 0.14)",
                topGlowSecondary = if (isDark) "rgba(127, 29, 29, 0.20)" else "rgba(239, 68, 68, 0.06)",
                cardTint = if (isDark) "rgba(14, 7, 9, 0.78)" else "rgba(255, 255, 255, 0.78)",
                borderTint = if (isDark) "rgba(248, 113, 113, 0.20)" else "rgba(239, 68, 68, 0.20)",
                capsuleBorder = if (isDark) "rgba(252, 165, 165, 0.26)" else "rgba(239, 68, 68, 0.24)",
                rimHighlight = if (isDark) "rgba(254, 202, 202, 0.20)" else "rgba(255, 255, 255, 0.90)",
                accentSolid = "#EF4444",
                accentTextOnSolid = "#FFFFFF",
                activePillBg = if (isDark) "rgba(239, 68, 68, 0.18)" else "rgba(239, 68, 68, 0.12)"
            )
            PrefsManager.AccentTheme.BLACK_GREEN -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(16, 185, 129, 0.34)" else "rgba(34, 197, 94, 0.14)",
                topGlowSecondary = if (isDark) "rgba(6, 95, 70, 0.20)" else "rgba(34, 197, 94, 0.06)",
                cardTint = if (isDark) "rgba(7, 14, 11, 0.78)" else "rgba(255, 255, 255, 0.78)",
                borderTint = if (isDark) "rgba(74, 222, 128, 0.20)" else "rgba(34, 197, 94, 0.20)",
                capsuleBorder = if (isDark) "rgba(134, 239, 172, 0.26)" else "rgba(34, 197, 94, 0.24)",
                rimHighlight = if (isDark) "rgba(187, 247, 208, 0.20)" else "rgba(255, 255, 255, 0.90)",
                accentSolid = "#22C55E",
                accentTextOnSolid = "#052E16",
                activePillBg = if (isDark) "rgba(34, 197, 94, 0.18)" else "rgba(34, 197, 94, 0.12)"
            )
            PrefsManager.AccentTheme.BLACK_WHITE -> ThemeTokens(
                topGlowPrimary = if (isDark) "rgba(255, 255, 255, 0.18)" else "rgba(15, 23, 42, 0.09)",
                topGlowSecondary = if (isDark) "rgba(148, 163, 184, 0.10)" else "rgba(15, 23, 42, 0.04)",
                cardTint = if (isDark) "rgba(10, 10, 13, 0.78)" else "rgba(255, 255, 255, 0.78)",
                borderTint = if (isDark) "rgba(255, 255, 255, 0.16)" else "rgba(15, 23, 42, 0.12)",
                capsuleBorder = if (isDark) "rgba(255, 255, 255, 0.24)" else "rgba(15, 23, 42, 0.16)",
                rimHighlight = if (isDark) "rgba(255, 255, 255, 0.24)" else "rgba(255, 255, 255, 0.92)",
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
                    background-repeat: no-repeat !important;
                    background-attachment: fixed !important;
                }
                """.trimIndent()
            )
            sb.append('\n')
        } else {
            sb.append(
                """
                body {
                    background-image:
                        radial-gradient(ellipse 95% 42% at 50% 0%, ${t.topGlowPrimary} 0%, ${t.topGlowSecondary} 35%, rgba(255, 255, 255, 0) 72%) !important;
                    background-repeat: no-repeat !important;
                    background-attachment: fixed !important;
                }
                """.trimIndent()
            )
            sb.append('\n')
        }

        if (glossyBlur) {
            val drawerBg = if (isDark) "rgba(4, 4, 6, 0.84)" else "rgba(248, 250, 252, 0.84)"
            val capsuleBg = if (isDark) "rgba(12, 10, 14, 0.64)" else "rgba(255, 255, 255, 0.72)"
            val headerBg = "transparent"
            val rowDivider = if (isDark) "rgba(255, 255, 255, 0.06)" else "rgba(15, 23, 42, 0.06)"

            val cardRim = "inset 0 1px 0 ${t.rimHighlight}, 0 8px 28px rgba(0, 0, 0, ${if (isDark) "0.72" else "0.08"})"
            val capsuleRim = "inset 0 1px 0 ${t.rimHighlight}, inset 0 -1px 0 rgba(255, 255, 255, 0.05), 0 12px 34px rgba(0, 0, 0, ${if (isDark) "0.82" else "0.10"})"

            sb.append(
                """
                /* Transparent atmospheric top header with pill buttons like MeeTube */
                header, [role="banner"] {
                    background-color: $headerBg !important;
                    background-image: none !important;
                    border-bottom-color: transparent !important;
                }

                header a, header button, [role="banner"] a, [role="banner"] button {
                    border-radius: 9999px !important;
                    border-color: ${t.borderTint} !important;
                    -webkit-backdrop-filter: blur(20px) saturate(170%) !important;
                    backdrop-filter: blur(20px) saturate(170%) !important;
                }

                /* Sidebar / drawer outer container */
                aside, [data-sidebar="sidebar"], [data-slot="sidebar-content"] {
                    background-color: $drawerBg !important;
                    background-image:
                        radial-gradient(ellipse 100% 38% at 50% 0%, ${t.topGlowPrimary} 0%, rgba(0,0,0,0) 72%) !important;
                    -webkit-backdrop-filter: blur(30px) saturate(180%) !important;
                    backdrop-filter: blur(30px) saturate(180%) !important;
                    border-color: ${t.borderTint} !important;
                }

                /* Prevent boxy per-row gradient bars inside sidebar & navigation */
                aside nav, aside ul, aside a, aside button,
                nav a, nav button, [role="navigation"] a, [role="navigation"] button {
                    background-image: none !important;
                    box-shadow: none !important;
                }

                /* Group sidebar navigation lists into MeeTube-style 22px rounded dark glass cards */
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
                    -webkit-backdrop-filter: blur(28px) saturate(180%) !important;
                    backdrop-filter: blur(28px) saturate(180%) !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 24px !important;
                    box-shadow: $cardRim !important;
                }

                /* Tabs section: floating liquid-glass capsule */
                [role="tablist"] {
                    background-color: $capsuleBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(28px) saturate(185%) !important;
                    backdrop-filter: blur(28px) saturate(185%) !important;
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

                /* Landing prompt suggestions ("Build a website", etc.): soft rounded dark glass rows */
                main div:has(> button):not(:has(textarea)):not(:has(header)) {
                    border-color: $rowDivider !important;
                }

                main button[class*="border-b"],
                main div[class*="divide-y"] > button,
                main div[class*="divide-y"] > div {
                    border-color: $rowDivider !important;
                }

                /* Chat section: rounded dark glass bubbles & floating liquid-glass composer */
                [data-role="user"],
                [class*="user-message"] {
                    background-color: ${t.cardTint} !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 22px !important;
                    box-shadow: $cardRim !important;
                }

                form:has(textarea),
                div:has(> textarea):not(:has(form)) {
                    background-color: $capsuleBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(28px) saturate(185%) !important;
                    backdrop-filter: blur(28px) saturate(185%) !important;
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
                    background-color: #060608 !important;
                    border: 1px solid ${t.borderTint} !important;
                    border-radius: 18px !important;
                }
                """.trimIndent()
            )
        }

        return sb.toString()
    }
}

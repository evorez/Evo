package com.arenalauncher.app

import android.webkit.WebView
import org.json.JSONObject

object AmoledGlassInjector {

    fun inject(webView: WebView?, isDark: Boolean, glossyBlur: Boolean) {
        if (webView == null) return
        if (!isDark && !glossyBlur) {
            remove(webView)
            return
        }

        val css = buildCss(isDark, glossyBlur)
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

    private fun buildCss(isDark: Boolean, glossyBlur: Boolean): String {
        val sb = StringBuilder()

        if (isDark) {
            sb.append(
                """
                :root, html, body, .dark {
                    --background: #000000 !important;
                    --card: #08080B !important;
                    --popover: #0A0A0E !important;
                    --muted: #101014 !important;
                    --accent: #16161C !important;
                    --border: rgba(255, 255, 255, 0.10) !important;
                    --sidebar-background: #000000 !important;
                    --sidebar-accent: rgba(255, 255, 255, 0.08) !important;
                    --sidebar-border: rgba(255, 255, 255, 0.10) !important;
                }
                html, body {
                    background-color: #000000 !important;
                }
                """.trimIndent()
            )
            sb.append('\n')
        }

        if (glossyBlur) {
            val drawerBg = if (isDark) "rgba(0, 0, 0, 0.86)" else "rgba(248, 250, 252, 0.84)"
            val cardBg = if (isDark) "rgba(10, 10, 13, 0.78)" else "rgba(255, 255, 255, 0.76)"
            val capsuleBg = if (isDark) "rgba(14, 14, 18, 0.66)" else "rgba(255, 255, 255, 0.72)"
            val headerBg = if (isDark) "rgba(0, 0, 0, 0.56)" else "rgba(248, 250, 252, 0.66)"
            val cardBorder = if (isDark) "rgba(255, 255, 255, 0.11)" else "rgba(15, 23, 42, 0.10)"
            val capsuleBorder = if (isDark) "rgba(255, 255, 255, 0.20)" else "rgba(15, 23, 42, 0.14)"
            val rowDivider = if (isDark) "rgba(255, 255, 255, 0.06)" else "rgba(15, 23, 42, 0.06)"
            val activePillBg = if (isDark) "rgba(255, 255, 255, 0.10)" else "rgba(15, 23, 42, 0.08)"

            val cardRim = if (isDark) {
                "inset 0 1px 0 rgba(255, 255, 255, 0.16), 0 8px 28px rgba(0, 0, 0, 0.70)"
            } else {
                "inset 0 1px 0 rgba(255, 255, 255, 0.90), 0 8px 24px rgba(15, 23, 42, 0.06)"
            }

            val capsuleRim = if (isDark) {
                "inset 0 1px 0 rgba(255, 255, 255, 0.28), inset 0 -1px 0 rgba(255, 255, 255, 0.06), 0 12px 34px rgba(0, 0, 0, 0.80)"
            } else {
                "inset 0 1px 0 rgba(255, 255, 255, 0.95), 0 10px 28px rgba(15, 23, 42, 0.08)"
            }

            sb.append(
                """
                /* Top header: pure frosted glass */
                header, [role="banner"] {
                    background-color: $headerBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(26px) saturate(175%) !important;
                    backdrop-filter: blur(26px) saturate(175%) !important;
                    border-bottom: 1px solid $rowDivider !important;
                    padding-right: 42px !important;
                }

                /* Sidebar / drawer outer container */
                aside, [data-sidebar="sidebar"], [data-slot="sidebar-content"] {
                    background-color: $drawerBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(30px) saturate(180%) !important;
                    backdrop-filter: blur(30px) saturate(180%) !important;
                    border-color: $cardBorder !important;
                }

                /* Prevent boxy per-row gradient bars inside sidebar & navigation */
                aside nav, aside ul, aside a, aside button,
                nav a, nav button, [role="navigation"] a, [role="navigation"] button {
                    background-image: none !important;
                    box-shadow: none !important;
                }

                /* Group sidebar navigation lists into MeeTune-style 22px rounded glass cards */
                aside ul, aside [data-sidebar="menu"] {
                    background-color: $cardBg !important;
                    border: 1px solid $cardBorder !important;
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
                    background-color: $activePillBg !important;
                    box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.16) !important;
                }

                /* Sidebar footer / auth card ("Unlock more with Arena") */
                aside [data-sidebar="footer"] > div,
                aside footer > div,
                [data-slot="card"],
                [role="dialog"],
                [role="menu"],
                [data-radix-popper-content-wrapper] > * {
                    background-color: $cardBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(28px) saturate(180%) !important;
                    backdrop-filter: blur(28px) saturate(180%) !important;
                    border: 1px solid $cardBorder !important;
                    border-radius: 24px !important;
                    box-shadow: $cardRim !important;
                }

                /* Tabs section: floating liquid-glass capsule (like MeeTune bottom dock) */
                [role="tablist"] {
                    background-color: $capsuleBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(28px) saturate(185%) !important;
                    backdrop-filter: blur(28px) saturate(185%) !important;
                    border: 1px solid $capsuleBorder !important;
                    border-radius: 9999px !important;
                    box-shadow: $capsuleRim !important;
                    padding: 4px !important;
                }

                [role="tab"] {
                    border-radius: 9999px !important;
                    background-image: none !important;
                }

                [role="tab"][aria-selected="true"] {
                    background-color: $activePillBg !important;
                    box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.22) !important;
                }

                /* Chat section: rounded dark glass bubbles & floating liquid-glass composer */
                [data-role="user"],
                [class*="user-message"] {
                    background-color: $cardBg !important;
                    border: 1px solid $cardBorder !important;
                    border-radius: 22px !important;
                    box-shadow: $cardRim !important;
                }

                form:has(textarea),
                div:has(> textarea):not(:has(form)) {
                    background-color: $capsuleBg !important;
                    background-image: none !important;
                    -webkit-backdrop-filter: blur(28px) saturate(185%) !important;
                    backdrop-filter: blur(28px) saturate(185%) !important;
                    border: 1px solid $capsuleBorder !important;
                    border-radius: 26px !important;
                    box-shadow: $capsuleRim !important;
                }

                pre {
                    background-color: #060608 !important;
                    border: 1px solid $cardBorder !important;
                    border-radius: 18px !important;
                }
                """.trimIndent()
            )
        }

        return sb.toString()
    }
}

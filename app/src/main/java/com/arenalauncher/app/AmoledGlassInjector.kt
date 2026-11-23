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
                    --sidebar-background: #000000 !important;
                }
                html, body {
                    background-color: #000000 !important;
                }
                """.trimIndent()
            )
            sb.append('\n')
        }

        if (glossyBlur) {
            val glassBg = if (isDark) "rgba(14, 14, 18, 0.58)" else "rgba(255, 255, 255, 0.65)"
            val glassHeaderBg = if (isDark) "rgba(0, 0, 0, 0.52)" else "rgba(248, 250, 252, 0.62)"
            val glassBorder = if (isDark) "rgba(255, 255, 255, 0.14)" else "rgba(15, 23, 42, 0.10)"
            val glassGloss = if (isDark) {
                "linear-gradient(180deg, rgba(255,255,255,0.10) 0%, rgba(255,255,255,0.02) 45%, rgba(255,255,255,0.00) 100%)"
            } else {
                "linear-gradient(180deg, rgba(255,255,255,0.75) 0%, rgba(255,255,255,0.25) 100%)"
            }
            val topHighlight = if (isDark) {
                "inset 0 1px 0 rgba(255, 255, 255, 0.18), 0 8px 32px rgba(0, 0, 0, 0.55)"
            } else {
                "inset 0 1px 0 rgba(255, 255, 255, 0.85), 0 8px 28px rgba(15, 23, 42, 0.08)"
            }

            sb.append(
                """
                /* Glossy frosted glass for header, sidebars, dialogs, and popovers */
                header, [role="banner"] {
                    background-color: $glassHeaderBg !important;
                    background-image: $glassGloss !important;
                    -webkit-backdrop-filter: blur(22px) saturate(165%) !important;
                    backdrop-filter: blur(22px) saturate(165%) !important;
                    border-bottom: 1px solid $glassBorder !important;
                }

                aside, nav, [role="navigation"], [data-sidebar] {
                    background-color: $glassBg !important;
                    background-image: $glassGloss !important;
                    -webkit-backdrop-filter: blur(24px) saturate(170%) !important;
                    backdrop-filter: blur(24px) saturate(170%) !important;
                    border-color: $glassBorder !important;
                }

                [role="dialog"], [role="menu"], [data-radix-popper-content-wrapper] > * {
                    background-color: $glassBg !important;
                    background-image: $glassGloss !important;
                    -webkit-backdrop-filter: blur(24px) saturate(170%) !important;
                    backdrop-filter: blur(24px) saturate(170%) !important;
                    border: 1px solid $glassBorder !important;
                    box-shadow: $topHighlight !important;
                }

                /* Glossy frosted floating prompt composer */
                form:has(textarea),
                div:has(> textarea):not(:has(form)) {
                    background-color: $glassBg !important;
                    background-image: $glassGloss !important;
                    -webkit-backdrop-filter: blur(24px) saturate(175%) !important;
                    backdrop-filter: blur(24px) saturate(175%) !important;
                    border: 1px solid $glassBorder !important;
                    box-shadow: $topHighlight !important;
                }
                """.trimIndent()
            )
        }

        return sb.toString()
    }
}

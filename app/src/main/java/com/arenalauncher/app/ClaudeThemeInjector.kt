package com.arenalauncher.app

import android.webkit.WebView
import org.json.JSONObject

object ClaudeThemeInjector {

    fun inject(webView: WebView?, isDark: Boolean, cutoutTopDp: Int) {
        if (webView == null) return
        val css = buildCss(isDark, cutoutTopDp)
        val quotedCss = JSONObject.quote(css)

        val script = """
            (function() {
                var STYLE_ID = 'arena-claude-ui-style';
                var cssText = $quotedCss;

                function applyTheme() {
                    var root = document.documentElement;
                    if (!root) return;

                    if (${if (isDark) "true" else "false"}) {
                        root.classList.add('dark');
                        root.classList.remove('light');
                        root.style.colorScheme = 'dark';
                    } else {
                        root.classList.add('light');
                        root.classList.remove('dark');
                        root.style.colorScheme = 'light';
                    }

                    var existing = document.getElementById(STYLE_ID);
                    if (!existing) {
                        existing = document.createElement('style');
                        existing.id = STYLE_ID;
                        (document.head || root).appendChild(existing);
                    }
                    if (existing.textContent !== cssText) {
                        existing.textContent = cssText;
                    }
                }

                applyTheme();

                if (!window.__arenaClaudeObserver) {
                    window.__arenaClaudeObserver = true;
                    var obs = new MutationObserver(function() {
                        if (!document.getElementById(STYLE_ID)) {
                            applyTheme();
                        }
                    });
                    obs.observe(document.documentElement, { childList: true, subtree: true });
                    window.addEventListener('popstate', applyTheme);
                }
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }

    fun remove(webView: WebView?) {
        webView?.evaluateJavascript(
            """
            (function() {
                var el = document.getElementById('arena-claude-ui-style');
                if (el) el.remove();
            })();
            """.trimIndent(),
            null
        )
    }

    private fun buildCss(isDark: Boolean, cutoutTopDp: Int): String {
        val bg = if (isDark) "#191817" else "#FAF9F5"
        val bgElevated = if (isDark) "#22211F" else "#FFFFFF"
        val bgSidebar = if (isDark) "#141312" else "#F3F1EC"
        val bgComposer = if (isDark) "#262522" else "#FFFFFF"
        val bgCode = if (isDark) "#121110" else "#F1EFE9"
        val border = if (isDark) "#33312D" else "#E5E0D5"
        val text = if (isDark) "#F4F1EA" else "#1A1917"
        val textProse = if (isDark) "#ECE8DF" else "#24221F"
        val textMuted = if (isDark) "#A39E95" else "#6B665E"
        val accent = if (isDark) "#D97757" else "#C96442"
        val accentHover = if (isDark) "#E08B6D" else "#B85535"
        val userBubble = if (isDark) "#2B2926" else "#EEECE5"
        val safeTop = if (cutoutTopDp > 0) "${cutoutTopDp}px" else "env(safe-area-inset-top, 0px)"

        return """
            :root, html, body, .dark, .light {
                --claude-bg: $bg;
                --claude-surface: $bgElevated;
                --claude-sidebar: $bgSidebar;
                --claude-composer: $bgComposer;
                --claude-border: $border;
                --claude-text: $text;
                --claude-prose: $textProse;
                --claude-muted: $textMuted;
                --claude-accent: $accent;

                /* Override common Tailwind / shadcn / Next.js theme tokens */
                --background: $bg !important;
                --foreground: $text !important;
                --card: $bgElevated !important;
                --card-foreground: $text !important;
                --popover: $bgElevated !important;
                --popover-foreground: $text !important;
                --primary: $accent !important;
                --primary-foreground: #FFFFFF !important;
                --secondary: $bgComposer !important;
                --secondary-foreground: $text !important;
                --muted: $bgSidebar !important;
                --muted-foreground: $textMuted !important;
                --accent: $bgComposer !important;
                --accent-foreground: $text !important;
                --border: $border !important;
                --input: $border !important;
                --ring: $accent !important;
            }

            html, body {
                background-color: $bg !important;
                color: $text !important;
                box-sizing: border-box !important;
                font-family: -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif !important;
                -webkit-font-smoothing: antialiased !important;
            }

            /* Keep top controls neatly clear of punch-hole camera while background fills edge-to-edge */
            body {
                padding-top: $safeTop !important;
            }

            /* Claude-style editorial serif typography for headings & AI prose */
            h1, h2, h3, h4,
            .prose, .prose p, .prose li, .prose blockquote,
            [class*="markdown"] p, [class*="markdown"] li,
            [class*="message"] p, [data-testid*="message"] p {
                font-family: Georgia, "Noto Serif", "Liberation Serif", serif !important;
                color: $textProse !important;
                line-height: 1.65 !important;
                letter-spacing: -0.005em !important;
            }

            h1, h2, h3 {
                font-weight: 600 !important;
                letter-spacing: -0.02em !important;
                color: $text !important;
            }

            /* Code blocks stay crisp monospace */
            pre, code, kbd, samp, pre * {
                font-family: ui-monospace, "SFMono-Regular", Menlo, Monaco, Consolas, monospace !important;
            }

            pre {
                background-color: $bgCode !important;
                border: 1px solid $border !important;
                border-radius: 12px !important;
            }

            /* Sidebars & drawers */
            aside, nav, [role="navigation"], [data-sidebar] {
                background-color: $bgSidebar !important;
                border-color: $border !important;
            }

            /* Claude-style floating rounded prompt composer */
            form:has(textarea),
            div:has(> textarea):not(:has(form)) {
                background-color: $bgComposer !important;
                border-color: $border !important;
                border-radius: 22px !important;
                box-shadow: 0 4px 20px rgba(0, 0, 0, ${if (isDark) "0.28" else "0.06"}) !important;
            }

            textarea, input[type="text"], input[type="search"] {
                background-color: transparent !important;
                color: $text !important;
                font-family: -apple-system, BlinkMacSystemFont, "Inter", Roboto, sans-serif !important;
                caret-color: $accent !important;
            }

            textarea::placeholder, input::placeholder {
                color: $textMuted !important;
            }

            /* Primary & submit buttons in Claude terracotta */
            button[type="submit"],
            button[aria-label*="Send" i],
            button[aria-label*="Submit" i] {
                background-color: $accent !important;
                color: #FFFFFF !important;
                border-color: transparent !important;
                border-radius: 12px !important;
            }

            button[type="submit"]:hover,
            button[aria-label*="Send" i]:hover {
                background-color: $accentHover !important;
            }

            /* User message bubble warmth */
            [data-role="user"], [class*="user-message"] {
                background-color: $userBubble !important;
                border-radius: 18px !important;
            }

            /* Hairline warm borders */
            *, *::before, *::after {
                border-color: $border;
            }

            /* Leave space on top-right so Arena's controls don't collide with our top-right Settings pill */
            header, [role="banner"] {
                padding-right: 48px !important;
                background-color: transparent !important;
            }

            /* Clean minimal scrollbar */
            ::-webkit-scrollbar {
                width: 4px;
                height: 4px;
            }
            ::-webkit-scrollbar-thumb {
                background: $border;
                border-radius: 999px;
            }
        """.trimIndent()
    }
}

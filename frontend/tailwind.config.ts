import type { Config } from 'tailwindcss'

export default {
  "content": [
    "./index.html",
    "./src/**/*.{ts,tsx}"
  ],
  "theme": {
    "extend": {
      "colors": {
        "navy-sidebar": "var(--tg-navy-sidebar)",
        "sidebar-background": "var(--tg-navy-sidebar)",
        "navy-deep": "var(--tg-navy-deep)",
        "navy-inspector": "var(--tg-navy-deep)",
        "violet": "var(--tg-violet)",
        "primary": "var(--tg-violet)",
        "violet-dark": "var(--tg-violet-dark)",
        "primary-hover": "var(--tg-violet-dark)",
        "indigo": "var(--tg-indigo)",
        "ai-mid": "var(--tg-indigo)",
        "cyan": "var(--tg-cyan)",
        "ai-highlight": "var(--tg-cyan)",
        "lavender": "var(--tg-lavender)",
        "accent": "var(--tg-lavender)",
        "lavender-border": "var(--tg-lavender-border)",
        "accent-border": "var(--tg-lavender-border)",
        "bg": "var(--tg-bg)",
        "background": "var(--tg-bg)",
        "surface": "var(--tg-surface)",
        "card": "var(--tg-surface)",
        "surface-subtle": "var(--tg-surface-subtle)",
        "muted": "var(--tg-surface-subtle)",
        "text-primary": "var(--tg-text-primary)",
        "foreground": "var(--tg-text-primary)",
        "text-secondary": "var(--tg-text-secondary)",
        "secondary-foreground": "var(--tg-text-secondary)",
        "text-muted": "var(--tg-text-muted)",
        "decorative-foreground": "var(--tg-text-muted)",
        "border": "var(--tg-border)",
        "border-strong": "var(--tg-border-strong)",
        "input": "var(--tg-border-strong)",
        "emerald": "var(--tg-emerald)",
        "success": "var(--tg-emerald)",
        "emerald-soft": "var(--tg-emerald-soft)",
        "success-background": "var(--tg-emerald-soft)",
        "emerald-border": "var(--tg-emerald-border)",
        "success-border": "var(--tg-emerald-border)",
        "emerald-text": "var(--tg-emerald-text)",
        "success-foreground": "var(--tg-emerald-text)",
        "warning": "var(--tg-warning)",
        "warning-soft": "var(--tg-warning-soft)",
        "warning-background": "var(--tg-warning-soft)",
        "warning-border": "var(--tg-warning-border)",
        "warning-text": "var(--tg-warning-text)",
        "warning-foreground": "var(--tg-warning-text)",
        "error": "var(--tg-error)",
        "destructive": "var(--tg-error)",
        "error-soft": "var(--tg-error-soft)",
        "destructive-background": "var(--tg-error-soft)",
        "error-border": "var(--tg-error-border)",
        "destructive-border": "var(--tg-error-border)",
        "error-text": "var(--tg-error-text)",
        "destructive-foreground": "var(--tg-error-text)"
      },
      "borderRadius": {
        "r-sm": "var(--tg-r-sm)",
        "radius-sm": "var(--tg-r-sm)",
        "r-md": "var(--tg-r-md)",
        "radius-md": "var(--tg-r-md)",
        "r-lg": "var(--tg-r-lg)",
        "radius-lg": "var(--tg-r-lg)",
        "r-xl": "var(--tg-r-xl)",
        "radius-xl": "var(--tg-r-xl)"
      },
      "boxShadow": {
        "card": "var(--tg-shadow-card)",
        "elevation-card": "var(--tg-shadow-card)",
        "hero": "var(--tg-shadow-hero)",
        "elevation-hero": "var(--tg-shadow-hero)",
        "active": "var(--tg-shadow-active)",
        "elevation-active": "var(--tg-shadow-active)"
      },
      "fontFamily": {
        "display": [
          "\"Plus Jakarta Sans\"",
          "system-ui",
          "sans-serif"
        ],
        "sans": [
          "Inter",
          "system-ui",
          "sans-serif"
        ],
        "mono": [
          "\"JetBrains Mono\"",
          "ui-monospace",
          "monospace"
        ]
      }
    }
  }
} satisfies Config

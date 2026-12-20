import { useEffect, useRef, useState } from 'react'
import { Languages, Check } from 'lucide-react'
import { LANGUAGES, useI18n } from '../lib/i18n'

/** Picks the interface language (English, Hindi, Marathi, Bengali, Tamil); the choice is remembered. */
export default function LanguageSelector() {
  const { language, setLanguage, t } = useI18n()
  const [open, setOpen] = useState(false)
  const box = useRef<HTMLDivElement>(null)

  // Close when clicking anywhere else.
  useEffect(() => {
    if (!open) return
    const close = (e: MouseEvent) => {
      if (box.current && !box.current.contains(e.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', close)
    return () => document.removeEventListener('mousedown', close)
  }, [open])

  const current = LANGUAGES.find(l => l.code === language) ?? LANGUAGES[0]

  return (
    <div className="relative" ref={box}>
      <button
        type="button"
        onClick={() => setOpen(!open)}
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-label={t('nav.language')}
        title={t('nav.language')}
        className="flex items-center gap-1.5 p-2 rounded-lg glass hover:bg-white/20 transition-colors duration-200 text-sm text-muted-foreground"
      >
        <Languages className="w-5 h-5" />
        <span className="hidden sm:inline">{current.name}</span>
      </button>

      {open && (
        <ul
          role="listbox"
          aria-label={t('nav.language')}
          className="absolute right-0 mt-2 w-40 rounded-lg shadow-xl border border-border bg-background z-[100] py-1"
        >
          {LANGUAGES.map(l => (
            <li key={l.code}>
              <button
                type="button"
                role="option"
                aria-selected={l.code === language}
                lang={l.code}
                onClick={() => { setLanguage(l.code); setOpen(false) }}
                className={`w-full flex items-center justify-between px-4 py-2 text-sm text-left hover:bg-muted ${
                  l.code === language ? 'text-primary font-medium' : 'text-foreground'
                }`}
              >
                {l.name}
                {l.code === language && <Check className="w-4 h-4" />}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

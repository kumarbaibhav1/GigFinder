import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { messages, type MessageKey } from './messages'

export const LANGUAGES = [
  { code: 'en', name: 'English' },
  { code: 'hi', name: 'हिन्दी' },
  { code: 'mr', name: 'मराठी' },
  { code: 'bn', name: 'বাংলা' },
  { code: 'ta', name: 'தமிழ்' },
] as const

export type Language = (typeof LANGUAGES)[number]['code']

const STORAGE_KEY = 'preferredLanguage'

const isLanguage = (code: string | null | undefined): code is Language =>
  LANGUAGES.some(l => l.code === code)

// The visitor's earlier choice, else their browser's language if we have it, else English.
function initialLanguage(): Language {
  const saved = localStorage.getItem(STORAGE_KEY)
  if (isLanguage(saved)) return saved
  const browser = navigator.language?.slice(0, 2)
  return isLanguage(browser) ? browser : 'en'
}

type Vars = Record<string, string | number>

interface I18n {
  language: Language
  setLanguage: (language: Language) => void
  /** The text for key in the current language; {name} placeholders are filled from vars. */
  t: (key: MessageKey, vars?: Vars) => string
}

const I18nContext = createContext<I18n | null>(null)

export function I18nProvider({ children }: { children: ReactNode }) {
  const [language, setLanguageState] = useState<Language>(initialLanguage)

  useEffect(() => {
    document.documentElement.lang = language
  }, [language])

  const setLanguage = useCallback((next: Language) => {
    localStorage.setItem(STORAGE_KEY, next)
    setLanguageState(next)
  }, [])

  const t = useCallback((key: MessageKey, vars?: Vars) => {
    // Keys built at run time (e.g. from a job status) may be missing: show the key, don't crash.
    const entry = messages[key] as (typeof messages)[MessageKey] | undefined
    if (!entry) return String(key)
    const text: string = entry[language]
    if (!vars) return text
    return text.replace(/\{(\w+)\}/g, (match, name: string) => (name in vars ? String(vars[name]) : match))
  }, [language])

  const value = useMemo(() => ({ language, setLanguage, t }), [language, setLanguage, t])
  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>
}

export function useI18n(): I18n {
  const context = useContext(I18nContext)
  if (!context) throw new Error('useI18n must be used inside <I18nProvider>')
  return context
}

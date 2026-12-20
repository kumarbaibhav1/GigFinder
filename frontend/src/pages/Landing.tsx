import { Link, Navigate } from 'react-router-dom'
import { useState } from 'react'
import {
  Plug,
  Droplets,
  Hammer,
  Building2,
  Bug,
  Leaf,
  Paintbrush,
  Tv2,
  Home,
  Car,
  Boxes,
  ArrowRight,
  type LucideIcon,
} from 'lucide-react'
import { useAuth } from '../lib/auth'
import { useI18n } from '../lib/i18n'
import { dashboardPath } from '../lib/dashboard'
import type { MessageKey } from '../lib/messages'
import { Button } from '../components/ui/Button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '../components/ui/Card'

const categories: { key: MessageKey; description: MessageKey; icon: LucideIcon; color: string }[] = [
  { key: 'cat.electrical', description: 'cat.electrical.desc', icon: Plug, color: 'from-yellow-500 to-amber-600' },
  { key: 'cat.plumbing', description: 'cat.plumbing.desc', icon: Droplets, color: 'from-blue-500 to-cyan-600' },
  { key: 'cat.carpentry', description: 'cat.carpentry.desc', icon: Hammer, color: 'from-amber-600 to-orange-600' },
  { key: 'cat.construction', description: 'cat.construction.desc', icon: Building2, color: 'from-slate-600 to-slate-800' },
  { key: 'cat.cleaning', description: 'cat.cleaning.desc', icon: Bug, color: 'from-rose-500 to-pink-600' },
  { key: 'cat.gardening', description: 'cat.gardening.desc', icon: Leaf, color: 'from-green-500 to-emerald-600' },
  { key: 'cat.painting', description: 'cat.painting.desc', icon: Paintbrush, color: 'from-purple-500 to-fuchsia-600' },
  { key: 'cat.appliances', description: 'cat.appliances.desc', icon: Tv2, color: 'from-indigo-500 to-blue-600' },
  { key: 'cat.household', description: 'cat.household.desc', icon: Home, color: 'from-teal-500 to-emerald-600' },
  { key: 'cat.vehicles', description: 'cat.vehicles.desc', icon: Car, color: 'from-sky-500 to-blue-600' },
  { key: 'cat.misc', description: 'cat.misc.desc', icon: Boxes, color: 'from-stone-500 to-zinc-600' },
]

const steps: Record<'customer' | 'worker', MessageKey[]> = {
  customer: ['landing.customer.step1', 'landing.customer.step2', 'landing.customer.step3'],
  worker: ['landing.worker.step1', 'landing.worker.step2', 'landing.worker.step3'],
}

export default function Landing() {
  const { user, token } = useAuth()
  const { t } = useI18n()
  const [activeTab, setActiveTab] = useState<'customer' | 'worker'>('customer')

  // Signed-in visitors go straight to their dashboard.
  if (token && user) return <Navigate to={dashboardPath(user.role)} replace />

  return (
    <div className="min-h-screen bg-gradient-to-br from-background via-background to-muted/20">
      <section className="relative overflow-hidden py-10">
        <div className="absolute inset-0 bg-gradient-to-br from-primary/5 via-transparent to-secondary/5"></div>
        <div className="relative max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-8">
            {/* Left: how it works and how to start */}
            <div className="md:order-2">
              <h1 className="text-3xl md:text-4xl font-bold mb-3">{t('landing.title')}</h1>
              <p className="text-muted-foreground mb-6">{t('landing.subtitle')}</p>
              <div className="flex flex-wrap gap-2 mb-6">
                <Button variant={activeTab === 'customer' ? 'gradient' : 'outline'} onClick={() => setActiveTab('customer')}>
                  {t('landing.tab.customer')}
                </Button>
                <Button variant={activeTab === 'worker' ? 'gradient' : 'outline'} onClick={() => setActiveTab('worker')}>
                  {t('landing.tab.worker')}
                </Button>
              </div>

              <Card>
                <CardHeader>
                  <CardTitle>{t(activeTab === 'customer' ? 'landing.customer.title' : 'landing.worker.title')}</CardTitle>
                </CardHeader>
                <CardContent className="space-y-5">
                  <ol className="space-y-3">
                    {steps[activeTab].map((step, i) => (
                      <li key={step} className="flex gap-3">
                        <span className="w-6 h-6 shrink-0 rounded-full bg-primary/15 text-primary text-sm font-medium flex items-center justify-center">
                          {i + 1}
                        </span>
                        <span className="text-sm">{t(step)}</span>
                      </li>
                    ))}
                  </ol>
                  <div className="flex flex-col sm:flex-row gap-2">
                    <Button variant="gradient" className="flex-1" asChild>
                      <Link to={activeTab === 'customer' ? '/register' : '/register?role=WORKER'}>
                        {t(activeTab === 'customer' ? 'landing.registerCustomer' : 'landing.registerWorker')}
                        <ArrowRight className="w-4 h-4 ml-2" />
                      </Link>
                    </Button>
                    <Button variant="outline" className="flex-1" asChild>
                      <Link to="/login">{t('nav.login')}</Link>
                    </Button>
                  </div>
                  <p className="text-xs text-muted-foreground">{t('landing.otpHint')}</p>
                </CardContent>
              </Card>

              <Link to="/services" className="inline-flex items-center gap-1 mt-4 text-sm text-primary hover:underline">
                {t('landing.browseWorkers')}
                <ArrowRight className="w-4 h-4" />
              </Link>
            </div>

            {/* Right: categories */}
            <div className="md:order-1">
              <h2 className="text-2xl md:text-3xl font-bold mb-2">{t('landing.categoriesTitle')}</h2>
              <p className="text-muted-foreground mb-6">{t('landing.categoriesSubtitle')}</p>
              <div className="grid grid-cols-2 gap-4 max-h-[70vh] overflow-y-auto pr-2">
                {categories.map(c => {
                  const Icon = c.icon
                  return (
                    <Card key={c.key} className="group hover:shadow-md transition-all">
                      <CardHeader className="pb-2">
                        <div className={`w-12 h-12 rounded-md bg-gradient-to-r ${c.color} flex items-center justify-center text-white`}>
                          <Icon className="w-6 h-6" />
                        </div>
                        <CardTitle className="mt-2 text-base">{t(c.key)}</CardTitle>
                      </CardHeader>
                      <CardContent className="pt-0">
                        <CardDescription className="text-sm">{t(c.description)}</CardDescription>
                      </CardContent>
                    </Card>
                  )
                })}
              </div>
            </div>
          </div>
        </div>
      </section>
    </div>
  )
}

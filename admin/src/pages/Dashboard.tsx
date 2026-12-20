import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { motion } from 'framer-motion'
import { 
  Users, 
  Briefcase, 
  CheckCircle, 
  Clock, 
  TrendingUp, 
  AlertCircle,
  ArrowRight,
  DollarSign,
  MapPin,
  Star
} from 'lucide-react'
import axios from 'axios'

interface DashboardStats {
  totalJobs: number
  totalUsers: number
  totalWorkers: number
  verifiedWorkers: number
  pendingVerifications: number
  totalRevenue: number
  activeJobs: number
  timeseries?: { date: string; jobs: number }[]
}

interface LeaderboardRow {
  workerId: number
  name: string
  skills?: string
  ratingAvg: number
  completedJobs: number
}

interface HeatCell {
  lat: number
  lng: number
  count: number
}

function formatCell(c: HeatCell) {
  const lat = `${Math.abs(c.lat).toFixed(1)}°${c.lat >= 0 ? 'N' : 'S'}`
  const lng = `${Math.abs(c.lng).toFixed(1)}°${c.lng >= 0 ? 'E' : 'W'}`
  return `${lat}, ${lng}`
}

interface RecentJob {
  id: number
  title: string
  status: string
  clientName: string
  createdAt?: string
}

function timeAgo(iso: string): string {
  const minutes = Math.round((Date.now() - new Date(iso).getTime()) / 60000)
  if (minutes < 1) return 'just now'
  if (minutes < 60) return `${minutes} min ago`
  const hours = Math.round(minutes / 60)
  if (hours < 24) return `${hours} hour${hours === 1 ? '' : 's'} ago`
  return new Date(iso).toLocaleDateString()
}

export default function Dashboard() {
  const [stats, setStats] = useState<DashboardStats>({
    totalJobs: 0,
    totalUsers: 0,
    totalWorkers: 0,
    verifiedWorkers: 0,
    pendingVerifications: 0,
    totalRevenue: 0,
    activeJobs: 0
  })
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [recentJobs, setRecentJobs] = useState<RecentJob[]>([])
  const [leaderboard, setLeaderboard] = useState<LeaderboardRow[]>([])
  const [heatmap, setHeatmap] = useState<HeatCell[]>([])
  const [openReports, setOpenReports] = useState(0)

  useEffect(() => {
    const fetchStats = async () => {
      try {
        const token = localStorage.getItem('adminToken')
        if (token) {
          axios.defaults.headers.common['Authorization'] = `Bearer ${token}`
        }

        const [dashboardRes, pendingRes, jobsRes, leaderboardRes, heatmapRes, reportsRes] = await Promise.all([
          axios.get('/api/admin/dashboard'),
          axios.get('/api/admin/workers/pending'),
          axios.get('/api/admin/jobs'),
          axios.get('/api/admin/workers/leaderboard'),
          axios.get('/api/admin/jobs/heatmap'),
          axios.get('/api/admin/fraud/reports', { params: { status: 'OPEN' } })
        ])
        setLeaderboard(Array.isArray(leaderboardRes.data) ? leaderboardRes.data : [])
        setHeatmap(Array.isArray(heatmapRes.data) ? heatmapRes.data.slice(0, 6) : [])
        setOpenReports(Array.isArray(reportsRes.data) ? reportsRes.data.length : 0)
        const jobs: RecentJob[] = Array.isArray(jobsRes.data) ? jobsRes.data : []
        setRecentJobs([...jobs]
          .sort((a, b) => (b.createdAt || '').localeCompare(a.createdAt || ''))
          .slice(0, 5))

        setStats({
          ...dashboardRes.data,
          totalRevenue: Number(dashboardRes.data.totalRevenue ?? 0),
          pendingVerifications: pendingRes.data.length
        })
        setLoadError('')
      } catch (error) {
        console.error('Failed to fetch dashboard stats:', error)
        // Show the failure rather than invented numbers.
        setLoadError('Could not load platform statistics. Please refresh or sign in again.')
      } finally {
        setLoading(false)
      }
    }

    fetchStats()
  }, [])

  const statCards = [
    {
      title: 'Total Jobs',
      value: stats.totalJobs,
      icon: Briefcase,
      color: 'from-blue-500 to-cyan-500'
    },
    {
      title: 'Total Users',
      value: stats.totalUsers,
      icon: Users,
      color: 'from-green-500 to-emerald-500'
    },
    {
      title: 'Total Workers',
      value: stats.totalWorkers,
      icon: Users,
      color: 'from-purple-500 to-pink-500'
    },
    {
      title: 'Verified Workers',
      value: stats.verifiedWorkers,
      icon: CheckCircle,
      color: 'from-yellow-500 to-orange-500'
    },
    {
      title: 'Active Jobs',
      value: stats.activeJobs,
      icon: Clock,
      color: 'from-indigo-500 to-blue-500'
    },
    {
      title: 'Total Revenue',
      value: `₹${Number(stats.totalRevenue || 0).toLocaleString('en-IN')}`,
      icon: DollarSign,
      color: 'from-red-500 to-pink-500'
    }
  ]

  // The five most recently posted jobs (from /api/admin/jobs), newest first.
  const recentActivities = recentJobs.map(job => ({
    id: job.id,
    message: `${job.title} · posted by ${job.clientName}`,
    time: job.createdAt ? timeAgo(job.createdAt) : '',
    status: job.status === 'COMPLETED' ? 'completed'
      : job.status === 'OPEN' ? 'pending'
      : job.status === 'CANCELLED' ? 'cancelled'
      : 'in progress',
    icon: job.status === 'COMPLETED' ? CheckCircle : Briefcase
  }))

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="text-muted-foreground">Loading dashboard...</div>
      </div>
    )
  }

  return (
    <div className="max-w-7xl mx-auto py-6 sm:px-6 lg:px-8">
      <div className="px-4 py-6 sm:px-0">
        {/* Header */}
        <motion.div
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          className="mb-8"
        >
          <h1 className="text-3xl font-bold gradient-text mb-2">Admin Dashboard</h1>
          {loadError && <p className="text-sm text-red-500 mb-2">{loadError}</p>}
          <p className="text-muted-foreground">Monitor and manage your platform</p>
        </motion.div>
        
        {/* Stats Grid */}
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6 mb-8">
          {statCards.map((stat, index) => {
            const Icon = stat.icon
            return (
              <motion.div
                key={stat.title}
                initial={{ opacity: 0, y: 20 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ delay: index * 0.1 }}
                whileHover={{ y: -5 }}
                className="glass rounded-2xl p-6 card-hover"
              >
                <div className="flex items-center justify-between">
                  <div>
                    <p className="text-sm font-medium text-muted-foreground mb-1">
                      {stat.title}
                    </p>
                    <p className="text-3xl font-bold">{stat.value}</p>
                  </div>
                  <div className={`w-12 h-12 rounded-xl bg-gradient-to-r ${stat.color} flex items-center justify-center`}>
                    <Icon className="w-6 h-6 text-white" />
                  </div>
                </div>
              </motion.div>
            )
          })}
        </div>

        {/* Jobs posted per day: one series, so one colour and no legend; hover a bar for its value */}
        {stats.timeseries && stats.timeseries.length > 0 && (() => {
          const days = stats.timeseries
          const max = Math.max(1, ...days.map(d => d.jobs))
          const total = days.reduce((sum, d) => sum + d.jobs, 0)
          const label = (date: string) => new Date(date + 'T00:00:00').toLocaleDateString('en-IN', { day: 'numeric', month: 'short' })
          return (
            <div className="glass rounded-2xl p-6 mb-8">
              <h3 className="text-xl font-semibold mb-1">Jobs posted, last {days.length} days</h3>
              <p className="text-xs text-muted-foreground mb-4">{total} in total, at most {max} on one day</p>
              <div className="flex items-end gap-0.5 h-32 border-b border-border" aria-hidden="true">
                {days.map(d => (
                  <div key={d.date} className="group relative flex-1 h-full flex items-end">
                    <div
                      className="w-full rounded-t bg-blue-500 group-hover:bg-blue-600"
                      style={{ height: `${(d.jobs / max) * 100}%`, minHeight: d.jobs > 0 ? 4 : 0 }}
                    />
                    <div className="pointer-events-none absolute bottom-full left-1/2 -translate-x-1/2 mb-1 hidden group-hover:block whitespace-nowrap rounded bg-background border border-border px-2 py-1 text-xs shadow">
                      {label(d.date)}: {d.jobs} {d.jobs === 1 ? 'job' : 'jobs'}
                    </div>
                  </div>
                ))}
              </div>
              <div className="flex justify-between text-xs text-muted-foreground mt-2">
                <span>{label(days[0].date)}</span>
                <span>{label(days[days.length - 1].date)}</span>
              </div>
              <table className="sr-only">
                <caption>Jobs posted per day</caption>
                <tbody>
                  {days.map(d => <tr key={d.date}><th scope="row">{label(d.date)}</th><td>{d.jobs}</td></tr>)}
                </tbody>
              </table>
            </div>
          )
        })()}

        {/* Quick Actions */}
        <motion.div
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: 0.6 }}
          className="glass rounded-2xl p-6 mb-8"
        >
          <h3 className="text-xl font-semibold mb-6">Quick Actions</h3>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
            <Link
              to="/workers"
              className="group relative block w-full border-2 border-dashed border-white/20 rounded-xl p-6 text-center hover:border-primary/50 transition-all duration-300 hover:bg-white/5"
            >
              <div className="flex items-center justify-center mb-4">
                <div className="w-12 h-12 gradient-bg rounded-xl flex items-center justify-center group-hover:scale-110 transition-transform duration-300">
                  <Users className="w-6 h-6 text-white" />
                </div>
              </div>
              <div className="text-lg font-medium mb-2">Worker Verification</div>
              <div className="text-sm text-muted-foreground mb-4">
                {stats.pendingVerifications} workers pending verification
              </div>
              {stats.pendingVerifications > 0 && (
                <div className="absolute top-4 right-4 bg-red-500 text-white text-xs rounded-full h-6 w-6 flex items-center justify-center animate-pulse">
                  {stats.pendingVerifications}
                </div>
              )}
              <div className="flex items-center justify-center text-primary text-sm font-medium">
                Manage Workers
                <ArrowRight className="w-4 h-4 ml-1 group-hover:translate-x-1 transition-transform" />
              </div>
            </Link>

            <Link
              to="/disputes"
              className="group relative block w-full border-2 border-dashed border-white/20 rounded-xl p-6 text-center hover:border-primary/50 transition-all duration-300 hover:bg-white/5"
            >
              <div className="flex items-center justify-center mb-4">
                <div className="w-12 h-12 gradient-bg rounded-xl flex items-center justify-center group-hover:scale-110 transition-transform duration-300">
                  <TrendingUp className="w-6 h-6 text-white" />
                </div>
              </div>
              <div className="text-lg font-medium mb-2">User Reports</div>
              <div className="text-sm text-muted-foreground mb-4">
                {openReports} open {openReports === 1 ? 'report' : 'reports'} waiting for review
              </div>
              {openReports > 0 && (
                <div className="absolute top-4 right-4 bg-red-500 text-white text-xs rounded-full h-6 w-6 flex items-center justify-center">
                  {openReports}
                </div>
              )}
              <div className="flex items-center justify-center text-primary text-sm font-medium">
                Review Reports
                <ArrowRight className="w-4 h-4 ml-1 group-hover:translate-x-1 transition-transform" />
              </div>
            </Link>
          </div>
        </motion.div>

        {/* Leaderboard and demand */}
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6 mb-8">
          <div className="glass rounded-2xl p-6">
            <h3 className="text-xl font-semibold mb-4">Top-rated workers</h3>
            {leaderboard.length === 0 ? (
              <p className="text-sm text-muted-foreground">No verified worker has been rated yet.</p>
            ) : (
              <ol className="space-y-3">
                {leaderboard.map((w, i) => (
                  <li key={w.workerId} className="flex items-center justify-between text-sm">
                    <span>
                      <span className="text-muted-foreground mr-2">{i + 1}.</span>
                      <span className="font-medium">{w.name}</span>
                      {w.skills && <span className="text-xs text-muted-foreground ml-2">{w.skills}</span>}
                    </span>
                    <span className="text-muted-foreground">
                      ★ {Number(w.ratingAvg).toFixed(1)} · {w.completedJobs} done
                    </span>
                  </li>
                ))}
              </ol>
            )}
          </div>
          <div className="glass rounded-2xl p-6">
            <h3 className="text-xl font-semibold mb-1">Busiest areas</h3>
            <p className="text-xs text-muted-foreground mb-4">Jobs posted in the last 90 days, by ~11 km area</p>
            {heatmap.length === 0 ? (
              <p className="text-sm text-muted-foreground">No jobs with a location yet.</p>
            ) : (
              <ul className="space-y-3">
                {heatmap.map(c => (
                  <li key={`${c.lat},${c.lng}`} className="text-sm">
                    <div className="flex items-center justify-between mb-1">
                      <a
                        href={`https://www.openstreetmap.org/?mlat=${c.lat}&mlon=${c.lng}#map=11/${c.lat}/${c.lng}`}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="hover:underline"
                      >
                        {formatCell(c)}
                      </a>
                      <span className="text-muted-foreground">{c.count} {c.count === 1 ? 'job' : 'jobs'}</span>
                    </div>
                    <div className="h-2 rounded-full bg-white/10">
                      <div
                        className="h-2 rounded-full gradient-bg"
                        style={{ width: `${Math.max(4, (c.count / heatmap[0].count) * 100)}%` }}
                      />
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>

        {/* Recent Activity */}
        <motion.div
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: 0.8 }}
          className="glass rounded-2xl p-6"
        >
          <h3 className="text-xl font-semibold mb-6">Recent Activity</h3>
          {recentActivities.length === 0 && (
            <p className="text-sm text-muted-foreground">No jobs have been posted yet.</p>
          )}
          <div className="space-y-4">
            {recentActivities.map((activity, index) => {
              const Icon = activity.icon
              return (
                <motion.div
                  key={activity.id}
                  initial={{ opacity: 0, x: -20 }}
                  animate={{ opacity: 1, x: 0 }}
                  transition={{ delay: 0.9 + index * 0.1 }}
                  className="flex items-center space-x-4 p-4 rounded-lg hover:bg-white/5 transition-colors"
                >
                  <div className={`w-10 h-10 rounded-full flex items-center justify-center ${
                    activity.status === 'completed' ? 'bg-green-500/20' :
                    activity.status === 'pending' ? 'bg-yellow-500/20' :
                    'bg-blue-500/20'
                  }`}>
                    <Icon className={`w-5 h-5 ${
                      activity.status === 'completed' ? 'text-green-500' :
                      activity.status === 'pending' ? 'text-yellow-500' :
                      'text-blue-500'
                    }`} />
                  </div>
                  <div className="flex-1">
                    <p className="text-sm font-medium">{activity.message}</p>
                    <p className="text-xs text-muted-foreground">{activity.time}</p>
                  </div>
                  <div className={`text-xs px-2 py-1 rounded-full ${
                    activity.status === 'completed' ? 'bg-green-500/20 text-green-500' :
                    activity.status === 'pending' ? 'bg-yellow-500/20 text-yellow-500' :
                    'bg-blue-500/20 text-blue-500'
                  }`}>
                    {activity.status}
                  </div>
                </motion.div>
              )
            })}
          </div>
        </motion.div>
      </div>
    </div>
  )
}

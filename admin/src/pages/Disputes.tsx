import { useEffect, useState } from 'react'
import axios from 'axios'

interface Report {
  id: number
  reason: string
  status: 'OPEN' | 'UNDER_REVIEW' | 'RESOLVED' | 'DISMISSED'
  createdAt: string
  reporterName: string
  reportedUserId: number
  reportedName: string
  reportedEmail?: string
  reportedRole: string
  reportedBanned: boolean
  reportsAgainstUser: number
  jobId?: number
  jobTitle?: string
}

const STATUS_STYLE: Record<Report['status'], string> = {
  OPEN: 'bg-yellow-100 text-yellow-800',
  UNDER_REVIEW: 'bg-blue-100 text-blue-800',
  RESOLVED: 'bg-green-100 text-green-800',
  DISMISSED: 'bg-gray-100 text-gray-700'
}

const FILTERS = ['', 'OPEN', 'UNDER_REVIEW', 'RESOLVED', 'DISMISSED'] as const

function errorText(e: any, fallback: string) {
  const data = e?.response?.data
  return (typeof data === 'string' ? data : data?.error) || fallback
}

/** Reports users have filed against each other, and what the admins did about them. */
export default function Disputes() {
  const [reports, setReports] = useState<Report[]>([])
  const [filter, setFilter] = useState<(typeof FILTERS)[number]>('OPEN')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const load = async () => {
    setLoading(true)
    try {
      const res = await axios.get('/api/admin/fraud/reports', { params: filter ? { status: filter } : {} })
      setReports(res.data)
      setError('')
    } catch (e) {
      setError(errorText(e, 'Could not load reports.'))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [filter])

  const setStatus = async (r: Report, status: Report['status']) => {
    try {
      await axios.put(`/api/admin/fraud/reports/${r.id}/status`, { status })
      await load()
    } catch (e) {
      setError(errorText(e, 'Could not update the report.'))
    }
  }

  const ban = async (r: Report) => {
    if (!window.confirm(`Ban ${r.reportedName}? They will be signed out and can't log in until unbanned.`)) return
    try {
      await axios.post(`/api/admin/users/${r.reportedUserId}/ban`)
      await axios.put(`/api/admin/fraud/reports/${r.id}/status`, { status: 'RESOLVED' })
      await load()
    } catch (e) {
      setError(errorText(e, 'Could not ban the user.'))
    }
  }

  return (
    <div className="max-w-7xl mx-auto py-6 sm:px-6 lg:px-8">
      <div className="flex items-center justify-between mb-6">
        <h1 className="text-2xl font-bold">Reports</h1>
        <select
          value={filter}
          onChange={e => setFilter(e.target.value as (typeof FILTERS)[number])}
          className="border rounded px-3 py-2 text-sm bg-white"
        >
          {FILTERS.map(f => <option key={f} value={f}>{f ? f.replace('_', ' ') : 'All'}</option>)}
        </select>
      </div>
      {error && <p className="text-sm text-red-600 mb-4">{error}</p>}
      {loading ? (
        <div className="p-6">Loading reports...</div>
      ) : reports.length === 0 ? (
        <div className="p-6 text-gray-500">No reports{filter ? ` with status ${filter.replace('_', ' ')}` : ''}.</div>
      ) : (
        <div className="bg-white rounded-xl shadow border overflow-x-auto">
          <table className="w-full text-sm">
            <thead>
              <tr className="bg-gray-50 text-left">
                <th className="p-3">Reported</th>
                <th className="p-3">Reason</th>
                <th className="p-3">Job</th>
                <th className="p-3">By</th>
                <th className="p-3">Status</th>
                <th className="p-3">Filed</th>
                <th className="p-3">Actions</th>
              </tr>
            </thead>
            <tbody>
              {reports.map(r => (
                <tr key={r.id} className="border-t align-top">
                  <td className="p-3">
                    <div className="font-medium">{r.reportedName}</div>
                    <div className="text-xs text-gray-500">{r.reportedRole}{r.reportedEmail ? ` · ${r.reportedEmail}` : ''}</div>
                    {r.reportsAgainstUser > 1 && (
                      <div className="text-xs text-red-600 mt-1">{r.reportsAgainstUser} reports in total</div>
                    )}
                    {r.reportedBanned && <div className="text-xs text-red-600 mt-1">Banned</div>}
                  </td>
                  <td className="p-3 whitespace-pre-line max-w-xs">{r.reason}</td>
                  <td className="p-3">{r.jobTitle ? `#${r.jobId} ${r.jobTitle}` : '-'}</td>
                  <td className="p-3">{r.reporterName}</td>
                  <td className="p-3">
                    <span className={`px-2 py-0.5 rounded-full text-xs ${STATUS_STYLE[r.status]}`}>{r.status.replace('_', ' ')}</span>
                  </td>
                  <td className="p-3">{r.createdAt ? new Date(r.createdAt).toLocaleString() : '-'}</td>
                  <td className="p-3">
                    <div className="flex flex-wrap gap-2">
                      {r.status === 'OPEN' && (
                        <button onClick={() => setStatus(r, 'UNDER_REVIEW')} className="px-2 py-1 rounded bg-blue-600 text-white">Review</button>
                      )}
                      {(r.status === 'OPEN' || r.status === 'UNDER_REVIEW') && (
                        <>
                          <button onClick={() => setStatus(r, 'RESOLVED')} className="px-2 py-1 rounded bg-green-600 text-white">Resolve</button>
                          <button onClick={() => setStatus(r, 'DISMISSED')} className="px-2 py-1 rounded bg-gray-200">Dismiss</button>
                          {!r.reportedBanned && r.reportedRole !== 'ADMIN' && (
                            <button onClick={() => ban(r)} className="px-2 py-1 rounded bg-red-600 text-white">Ban user</button>
                          )}
                        </>
                      )}
                      {(r.status === 'RESOLVED' || r.status === 'DISMISSED') && (
                        <button onClick={() => setStatus(r, 'OPEN')} className="px-2 py-1 rounded bg-gray-200">Reopen</button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

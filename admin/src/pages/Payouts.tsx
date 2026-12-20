import { useEffect, useState } from 'react'
import axios from 'axios'

interface Payout {
  id: number
  amount: number
  status: 'PENDING' | 'COMPLETED' | 'REJECTED'
  createdAt: string
  processedAt?: string
  processedBy?: string
  note?: string
  userName: string
  userPhone?: string
  userEmail?: string
  destination?: string
  payoutAccount?: string
}

const FILTERS = ['PENDING', 'COMPLETED', 'REJECTED', 'ALL'] as const

function errorText(e: any, fallback: string) {
  const data = e?.response?.data
  return (typeof data === 'string' ? data : data?.error) || fallback
}

/**
 * Workers' withdrawal requests. There's no payout provider: send the money from the company bank
 * account, then record the bank reference (UTR) here. Rejecting returns the money to the wallet.
 */
export default function Payouts() {
  const [payouts, setPayouts] = useState<Payout[]>([])
  const [filter, setFilter] = useState<(typeof FILTERS)[number]>('PENDING')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const load = async () => {
    setLoading(true)
    try {
      const res = await axios.get('/api/admin/payouts', { params: { status: filter } })
      setPayouts(res.data)
      setError('')
    } catch (e) {
      setError(errorText(e, 'Could not load payout requests.'))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [filter])

  const markPaid = async (p: Payout) => {
    const reference = window.prompt(`Bank reference (UTR) for the ₹${p.amount} transfer to ${p.userName}:`)
    if (!reference) return
    try {
      await axios.post(`/api/admin/payouts/${p.id}/paid`, { reference })
      await load()
    } catch (e) {
      setError(errorText(e, 'Could not record the payout.'))
    }
  }

  const reject = async (p: Payout) => {
    const reason = window.prompt(`Why is this withdrawal rejected? ${p.userName} will see this, and the money goes back to their wallet.`)
    if (!reason) return
    try {
      await axios.post(`/api/admin/payouts/${p.id}/reject`, { reason })
      await load()
    } catch (e) {
      setError(errorText(e, 'Could not reject the payout.'))
    }
  }

  return (
    <div className="max-w-7xl mx-auto py-6 sm:px-6 lg:px-8">
      <div className="flex items-center justify-between mb-2">
        <h1 className="text-2xl font-bold">Payouts</h1>
        <select
          value={filter}
          onChange={e => setFilter(e.target.value as (typeof FILTERS)[number])}
          className="border rounded px-3 py-2 text-sm bg-white"
        >
          {FILTERS.map(f => <option key={f} value={f}>{f === 'ALL' ? 'All' : f.charAt(0) + f.slice(1).toLowerCase()}</option>)}
        </select>
      </div>
      <p className="text-sm text-gray-500 mb-6">
        Send each amount by bank transfer or UPI, then record the bank reference. Rejecting returns the money to the worker's wallet.
      </p>
      {error && <p className="text-sm text-red-600 mb-4">{error}</p>}
      {loading ? (
        <div className="p-6">Loading payouts...</div>
      ) : payouts.length === 0 ? (
        <div className="p-6 text-gray-500">No {filter === 'ALL' ? '' : filter.toLowerCase() + ' '}payout requests.</div>
      ) : (
        <div className="bg-white rounded-xl shadow border overflow-x-auto">
          <table className="w-full text-sm">
            <thead>
              <tr className="bg-gray-50 text-left">
                <th className="p-3">Requested</th>
                <th className="p-3">Worker</th>
                <th className="p-3">Amount</th>
                <th className="p-3">Send to</th>
                <th className="p-3">Status</th>
                <th className="p-3">Actions</th>
              </tr>
            </thead>
            <tbody>
              {payouts.map(p => (
                <tr key={p.id} className="border-t align-top">
                  <td className="p-3">{new Date(p.createdAt).toLocaleString()}</td>
                  <td className="p-3">
                    <div className="font-medium">{p.userName}</div>
                    <div className="text-xs text-gray-500">{p.userPhone}{p.userEmail ? ` · ${p.userEmail}` : ''}</div>
                  </td>
                  <td className="p-3 font-medium">₹{Number(p.amount).toLocaleString('en-IN')}</td>
                  <td className="p-3">{p.status === 'PENDING' ? (p.destination ?? p.payoutAccount) : p.payoutAccount}</td>
                  <td className="p-3">
                    <div>{p.status}</div>
                    {p.note && <div className="text-xs text-gray-500">{p.note}</div>}
                    {p.processedBy && (
                      <div className="text-xs text-gray-500">
                        by {p.processedBy}{p.processedAt ? `, ${new Date(p.processedAt).toLocaleDateString()}` : ''}
                      </div>
                    )}
                  </td>
                  <td className="p-3">
                    {p.status === 'PENDING' && (
                      <div className="flex gap-2">
                        <button onClick={() => markPaid(p)} className="px-2 py-1 rounded bg-green-600 text-white">Mark as sent</button>
                        <button onClick={() => reject(p)} className="px-2 py-1 rounded bg-gray-200">Reject</button>
                      </div>
                    )}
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

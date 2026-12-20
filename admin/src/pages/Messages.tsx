import { useEffect, useState } from 'react'
import axios from 'axios'

interface ContactMessage {
  id: number
  name: string
  email: string
  subject: string
  message: string
  status: 'NEW' | 'HANDLED'
  createdAt: string
  handledAt?: string
  handledBy?: string
  userId?: number
  userRole?: string
}

const FILTERS = ['NEW', 'HANDLED', 'ALL'] as const

function errorText(e: any, fallback: string) {
  const data = e?.response?.data
  return (typeof data === 'string' ? data : data?.error) || fallback
}

/** Messages sent with the customer site's Contact page. Reply by email, then mark them handled. */
export default function Messages() {
  const [messages, setMessages] = useState<ContactMessage[]>([])
  const [filter, setFilter] = useState<(typeof FILTERS)[number]>('NEW')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const load = async () => {
    setLoading(true)
    try {
      const res = await axios.get('/api/admin/contact-messages', { params: { status: filter } })
      setMessages(res.data)
      setError('')
    } catch (e) {
      setError(errorText(e, 'Could not load messages.'))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [filter])

  const setStatus = async (m: ContactMessage, status: ContactMessage['status']) => {
    try {
      await axios.put(`/api/admin/contact-messages/${m.id}/status`, { status })
      await load()
    } catch (e) {
      setError(errorText(e, 'Could not update the message.'))
    }
  }

  const replyLink = (m: ContactMessage) =>
    `mailto:${encodeURIComponent(m.email)}?subject=${encodeURIComponent('Re: ' + m.subject)}`

  return (
    <div className="max-w-7xl mx-auto py-6 sm:px-6 lg:px-8">
      <div className="flex items-center justify-between mb-2">
        <h1 className="text-2xl font-bold">Messages</h1>
        <select
          value={filter}
          onChange={e => setFilter(e.target.value as (typeof FILTERS)[number])}
          className="border rounded px-3 py-2 text-sm bg-white"
        >
          {FILTERS.map(f => <option key={f} value={f}>{f === 'ALL' ? 'All' : f.charAt(0) + f.slice(1).toLowerCase()}</option>)}
        </select>
      </div>
      <p className="text-sm text-gray-500 mb-6">
        Sent with the Contact page. Reply by email, then mark the message as handled.
      </p>
      {error && <p className="text-sm text-red-600 mb-4">{error}</p>}
      {loading ? (
        <div className="p-6">Loading messages...</div>
      ) : messages.length === 0 ? (
        <div className="p-6 text-gray-500">No {filter === 'ALL' ? '' : filter.toLowerCase() + ' '}messages.</div>
      ) : (
        <div className="space-y-4">
          {messages.map(m => (
            <div key={m.id} className="bg-white rounded-xl shadow border p-4">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <div className="font-semibold">{m.subject}</div>
                  <div className="text-sm text-gray-500">
                    {m.name} · {m.email}
                    {m.userRole ? ` · signed in as ${m.userRole.toLowerCase()} #${m.userId}` : ''}
                    {' · '}{new Date(m.createdAt).toLocaleString()}
                  </div>
                </div>
                <div className="flex gap-2 text-sm">
                  <a href={replyLink(m)} className="px-2 py-1 rounded bg-blue-600 text-white">Reply by email</a>
                  {m.status === 'NEW' ? (
                    <button onClick={() => setStatus(m, 'HANDLED')} className="px-2 py-1 rounded bg-green-600 text-white">Mark handled</button>
                  ) : (
                    <button onClick={() => setStatus(m, 'NEW')} className="px-2 py-1 rounded bg-gray-200">Mark as new</button>
                  )}
                </div>
              </div>
              <p className="mt-3 text-sm whitespace-pre-wrap break-words">{m.message}</p>
              {m.status === 'HANDLED' && (
                <p className="mt-2 text-xs text-gray-500">
                  Handled{m.handledBy ? ` by ${m.handledBy}` : ''}{m.handledAt ? `, ${new Date(m.handledAt).toLocaleString()}` : ''}
                </p>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

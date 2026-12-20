import { useState } from 'react'
import axios from 'axios'
import { Flag } from 'lucide-react'
import { Button } from './ui/Button'

const REASONS = [
  'Fake or suspicious job',
  'Asked to pay outside the app',
  'Rude, abusive or unsafe behaviour',
  'Did not show up',
  'Other'
]

/**
 * Reports the other person on a job to the admins (the worker, if you posted the job;
 * otherwise the customer who posted it). The server works out who that is.
 */
export default function ReportButton({ jobId, against }: { jobId: number; against: 'worker' | 'customer' }) {
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState(REASONS[0])
  const [details, setDetails] = useState('')
  const [sending, setSending] = useState(false)
  const [error, setError] = useState('')
  const [sent, setSent] = useState(false)

  const submit = async () => {
    setSending(true)
    setError('')
    try {
      await axios.post('/api/jobs/reports', { jobId, reason, additionalDetails: details.trim() || undefined })
      setSent(true)
    } catch (e: any) {
      const data = e?.response?.data
      setError((typeof data === 'string' ? data : data?.error || data?.message) || 'Could not send the report.')
    } finally {
      setSending(false)
    }
  }

  const close = () => {
    setOpen(false)
    setSent(false)
    setError('')
    setDetails('')
  }

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        className="inline-flex items-center gap-1 text-xs text-muted-foreground hover:text-red-500"
      >
        <Flag className="w-3 h-3" /> Report a problem
      </button>
      {open && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="glass rounded-xl p-6 w-full max-w-md">
            <h3 className="text-lg font-semibold mb-1">Report the {against}</h3>
            {sent ? (
              <>
                <p className="text-sm text-muted-foreground my-4">
                  Thanks. An admin will look into it. Your report is not shown to the {against}.
                </p>
                <div className="flex justify-end">
                  <Button variant="gradient" onClick={close}>Close</Button>
                </div>
              </>
            ) : (
              <div className="space-y-4">
                <p className="text-xs text-muted-foreground">Admins see this report; the {against} doesn't.</p>
                <div>
                  <label className="text-sm font-medium mb-1 block">What happened?</label>
                  <select
                    value={reason}
                    onChange={e => setReason(e.target.value)}
                    className="w-full bg-transparent border border-white/20 rounded-lg px-3 py-2"
                  >
                    {REASONS.map(r => <option key={r} value={r} className="text-black">{r}</option>)}
                  </select>
                </div>
                <div>
                  <label className="text-sm font-medium mb-1 block">Details (optional)</label>
                  <textarea
                    value={details}
                    onChange={e => setDetails(e.target.value)}
                    maxLength={500}
                    rows={3}
                    className="w-full bg-transparent border border-white/20 rounded-lg px-3 py-2"
                  />
                </div>
                {error && <p className="text-sm text-red-500">{error}</p>}
                <div className="flex justify-end gap-2">
                  <Button variant="outline" onClick={close}>Cancel</Button>
                  <Button variant="gradient" onClick={submit} disabled={sending}>
                    {sending ? 'Sending...' : 'Send report'}
                  </Button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}
    </>
  )
}

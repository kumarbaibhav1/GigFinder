import { useEffect, useState } from 'react'
import axios from 'axios'
import { CheckCircle, CreditCard, Star } from 'lucide-react'
import { Button } from './ui/Button'
import RatingModal from './RatingModal'
import ReportButton from './ReportModal'

export type PaymentInfo = { id: number; jobId: number; amount: number; status: string }
export type GatewayInfo = { available: boolean; mode: string; message: string }

function errorText(e: any, fallback: string) {
  const data = e?.response?.data
  return (typeof data === 'string' ? data : data?.error || data?.message) || fallback
}

/** What a client can do with one of their jobs once a worker has it: pay, rate, report. */
export default function ClientJobActions({ job, payment, gateway, onChanged }: {
  job: { id: number; status: string; budget?: number }
  payment?: PaymentInfo
  gateway: GatewayInfo | null
  onChanged: () => void
}) {
  const [canRate, setCanRate] = useState(false)
  const [ratingOpen, setRatingOpen] = useState(false)
  const [paying, setPaying] = useState(false)
  const [amount, setAmount] = useState(job.budget ? String(job.budget) : '')
  const [error, setError] = useState('')

  useEffect(() => {
    if (job.status !== 'COMPLETED') return
    axios.get(`/api/ratings/job/${job.id}/can-rate`)
      .then(r => setCanRate(!!r.data.canRate))
      .catch(() => setCanRate(false))
  }, [job.id, job.status])

  if (!['ASSIGNED', 'IN_PROGRESS', 'COMPLETED'].includes(job.status)) return null

  const pay = async () => {
    setPaying(true)
    setError('')
    try {
      let paymentId = payment?.status === 'PENDING' ? payment.id : undefined
      if (!paymentId) {
        const res = await axios.post('/api/payments', { jobId: job.id, amount: Number(amount), paymentMethod: 'UPI' })
        paymentId = res.data.id
      }
      await axios.put(`/api/payments/${paymentId}/process`)
      onChanged()
    } catch (e) {
      setError(errorText(e, 'Payment failed. Please try again.'))
    } finally {
      setPaying(false)
    }
  }

  const paid = payment?.status === 'COMPLETED'

  return (
    <div className="flex flex-col items-end gap-2 text-right">
      {job.status === 'COMPLETED' && (
        paid ? (
          <span className="inline-flex items-center gap-1 text-sm text-green-500">
            <CheckCircle className="w-4 h-4" /> Paid ₹{payment!.amount}
          </span>
        ) : gateway?.available ? (
          <div className="flex flex-col items-end gap-1">
            <div className="flex items-center gap-2">
              {!job.budget && (
                <input
                  className="w-24 bg-transparent border border-white/20 rounded-lg px-2 py-1 text-sm"
                  inputMode="decimal"
                  placeholder="Amount"
                  value={amount}
                  onChange={e => setAmount(e.target.value.replace(/[^0-9.]/g, ''))}
                />
              )}
              <Button variant="gradient" size="sm" onClick={pay} disabled={paying || !(Number(amount) > 0)}>
                <CreditCard className="w-4 h-4 mr-1" />
                {paying ? 'Paying...' : `Pay ₹${amount || ''}`}
              </Button>
            </div>
            {gateway.mode === 'TEST' && (
              <span className="text-xs text-muted-foreground">Test mode: no money is charged</span>
            )}
          </div>
        ) : gateway ? (
          <span className="text-xs text-muted-foreground max-w-[14rem]">
            Online payment isn't available yet. Please pay the worker directly.
          </span>
        ) : null
      )}
      {canRate && (
        <Button variant="outline" size="sm" onClick={() => setRatingOpen(true)}>
          <Star className="w-4 h-4 mr-1" /> Rate the worker
        </Button>
      )}
      <ReportButton jobId={job.id} against="worker" />
      {error && <span className="text-xs text-red-500 max-w-[14rem]">{error}</span>}
      <RatingModal
        jobId={job.id}
        isOpen={ratingOpen}
        onClose={() => setRatingOpen(false)}
        onRatingSubmitted={() => setCanRate(false)}
      />
    </div>
  )
}

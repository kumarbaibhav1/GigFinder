import React, { useState } from 'react'
import { Card, CardContent, CardHeader, CardTitle } from './ui/Card'
import { Button } from './ui/Button'
import { MapPin, IndianRupee, Clock, CheckCircle, Navigation, KeyRound } from 'lucide-react'
import axios from 'axios'
import ReportButton from './ReportModal'
import { useI18n } from '../lib/i18n'

export default function JobCard({ job, onUpdate, showActions = true }: { job: any; onUpdate?: () => void; showActions?: boolean }) {
  const { t } = useI18n()
  const [showCompleteModal, setShowCompleteModal] = useState(false)
  const [proofFile, setProofFile] = useState<File | null>(null)
  const [otp, setOtp] = useState('')
  const [completing, setCompleting] = useState(false)
  const [completeError, setCompleteError] = useState('')

  const acceptJob = async () => {
    await axios.put(`/api/jobs/${job.id}/accept`)
    onUpdate && onUpdate()
  }
  const onTheWay = async () => {
    await axios.put(`/api/jobs/${job.id}/on-the-way`)
    onUpdate && onUpdate()
  }
  const startJob = async () => {
    await axios.put(`/api/jobs/${job.id}/start`)
    onUpdate && onUpdate()
  }
  const openComplete = () => {
    setCompleteError('')
    setShowCompleteModal(true)
  }
  const uploadProof = async () => {
    if (!proofFile) return
    const fd = new FormData()
    fd.append('file', proofFile)
    fd.append('jobId', String(job.id))
    await axios.post('/api/upload/job-proof', fd, { headers: { 'Content-Type': 'multipart/form-data' } })
  }
  // The customer sees a completion code in their app and reads it to the worker.
  const completeJob = async () => {
    setCompleting(true)
    setCompleteError('')
    try {
      await uploadProof()
      await axios.put(`/api/jobs/${job.id}/complete`, { otp: otp.trim() })
      setShowCompleteModal(false)
      setOtp('')
      onUpdate && onUpdate()
    } catch (e: any) {
      setCompleteError(e?.response?.data?.error || t('job.completeFailed'))
    } finally {
      setCompleting(false)
    }
  }

  return (
    <Card className="glass rounded-xl">
      <CardHeader>
        <CardTitle className="flex items-center justify-between">
          <span className="flex items-center gap-2">
            {job.title}
            {job.urgent && job.status === 'OPEN' && (
              <span className="text-xs px-2 py-0.5 rounded-full bg-red-500/20 text-red-500">{t('job.urgent')}</span>
            )}
          </span>
          {job.budget && (
            <span className="text-sm flex items-center gap-1"><IndianRupee className="w-4 h-4" />{job.budget}</span>
          )}
        </CardTitle>
      </CardHeader>
      <CardContent>
        {job.description && <p className="text-sm text-muted-foreground mb-3">{job.description}</p>}
        <div className="flex items-center gap-4 text-sm text-muted-foreground mb-4">
          {job.address && (<span className="flex items-center gap-1"><MapPin className="w-4 h-4" />{job.address}</span>)}
          {job.scheduledAt && (<span className="flex items-center gap-1"><Clock className="w-4 h-4" />{new Date(job.scheduledAt).toLocaleString()}</span>)}
        </div>
        {showActions && (
          <div className="flex flex-wrap gap-2">
            {job.status === 'OPEN' && (<Button variant="gradient" onClick={acceptJob}>{t('job.accept')}</Button>)}
            {job.status === 'ASSIGNED' && (<Button variant="outline" onClick={onTheWay}><Navigation className="w-4 h-4 mr-1" />{t('job.onTheWay')}</Button>)}
            {job.status === 'ASSIGNED' && (<Button variant="gradient" onClick={startJob}>{t('job.start')}</Button>)}
            {job.status === 'IN_PROGRESS' && (
              <>
                <Button variant="gradient" onClick={openComplete}><CheckCircle className="w-4 h-4 mr-1" />{t('job.complete')}</Button>
              </>
            )}
          </div>
        )}
        {showActions && job.status !== 'CANCELLED' && (
          <div className="mt-3">
            <ReportButton jobId={job.id} against="customer" />
          </div>
        )}

        {showCompleteModal && (
          <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50">
            <div className="glass rounded-xl p-6 w-full max-w-md">
              <h3 className="text-lg font-semibold mb-4">{t('job.completeTitle')}</h3>
              <div className="space-y-4">
                <div>
                  <label className="text-sm font-medium mb-2 block">{t('job.proofPhoto')}</label>
                  <input type="file" accept="image/*" onChange={e => setProofFile((e.target.files && e.target.files[0]) || null)} />
                </div>
                <div>
                  <label className="text-sm font-medium mb-2 flex items-center gap-1"><KeyRound className="w-4 h-4" />{t('job.code')}</label>
                  <input className="w-full bg-transparent border border-white/20 rounded-lg px-3 py-2 tracking-widest" inputMode="numeric" maxLength={6} placeholder={t('job.codePlaceholder')} value={otp} onChange={e => setOtp(e.target.value.replace(/\D/g, ''))} />
                  <p className="text-xs text-muted-foreground mt-1">{t('job.codeHint')}</p>
                </div>
                {completeError && <p className="text-sm text-red-500">{completeError}</p>}
                <div className="flex justify-end gap-2 pt-2">
                  <Button variant="outline" onClick={() => setShowCompleteModal(false)}>{t('common.cancel')}</Button>
                  <Button variant="gradient" onClick={completeJob} disabled={completing || !proofFile || otp.length !== 6}><CheckCircle className="w-4 h-4 mr-1" />{t('job.complete')}</Button>
                </div>
              </div>
            </div>
          </div>
        )}
      </CardContent>
    </Card>
  )
}

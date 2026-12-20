import { useEffect, useState } from 'react'
import axios from 'axios'
import { CheckCircle, FileUp, MapPin, ShieldCheck } from 'lucide-react'
import { Button } from './ui/Button'

type Profile = {
  skills?: string
  experienceYears?: number
  radiusKm?: number
  address?: string
  locationLat?: number
  locationLng?: number
  isAvailable?: boolean
  verificationStatus?: string
  aadhaarNumber?: string
}

type Doc = { id: number; type: string; verificationStatus: string; createdAt: string }

const DOC_TYPES: Array<{ value: string; label: string }> = [
  { value: 'AADHAAR_CARD', label: 'Aadhaar card' },
  { value: 'ADDRESS_PROOF', label: 'Address proof (utility bill, rent agreement)' },
  { value: 'DRIVING_LICENSE', label: 'Driving licence' },
  { value: 'PASSPORT', label: 'Passport' },
  { value: 'PAN_CARD', label: 'PAN card' },
  { value: 'CERTIFICATE', label: 'Skill certificate' }
]

const STATUS_TEXT: Record<string, string> = {
  VERIFIED: 'Verified',
  PENDING: 'Waiting for review',
  PENDING_BASIC: 'Waiting for review',
  PENDING_FULL: 'Documents submitted, waiting for review',
  REJECTED: 'Rejected: please upload clearer documents and submit again',
  SUSPENDED: 'Suspended'
}

const field = 'w-full bg-transparent border border-white/20 rounded-lg px-3 py-2 text-sm'

function errorText(e: any, fallback: string) {
  const data = e?.response?.data
  return (typeof data === 'string' ? data : data?.error || data?.message) || fallback
}

/** A worker's own settings: availability, service area, and identity verification. */
export default function WorkerProfilePanel() {
  const [profile, setProfile] = useState<Profile | null>(null)
  const [docs, setDocs] = useState<Doc[]>([])
  const [form, setForm] = useState({ skills: '', experienceYears: '', radiusKm: '', address: '' })
  const [coords, setCoords] = useState<{ lat: number; lng: number } | null>(null)
  const [docType, setDocType] = useState('AADHAAR_CARD')
  const [file, setFile] = useState<File | null>(null)
  const [aadhaar, setAadhaar] = useState('')
  const [pan, setPan] = useState('')
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const load = async () => {
    try {
      const [me, documents] = await Promise.all([
        axios.get('/api/workers/me'),
        axios.get('/api/workers/me/documents')
      ])
      const p: Profile = me.data
      setProfile(p)
      setDocs(documents.data)
      setForm({
        skills: p.skills ?? '',
        experienceYears: p.experienceYears != null ? String(p.experienceYears) : '',
        radiusKm: p.radiusKm != null ? String(p.radiusKm) : '',
        address: p.address ?? ''
      })
      if (p.locationLat != null && p.locationLng != null) setCoords({ lat: Number(p.locationLat), lng: Number(p.locationLng) })
    } catch (e) {
      setError(errorText(e, 'Could not load your profile.'))
    }
  }

  useEffect(() => { load() }, [])

  const run = async (action: () => Promise<string>) => {
    setBusy(true)
    setError('')
    setMessage('')
    try {
      setMessage(await action())
      await load()
    } catch (e) {
      setError(errorText(e, 'Something went wrong.'))
    } finally {
      setBusy(false)
    }
  }

  const toggleAvailability = () => run(async () => {
    const next = !profile?.isAvailable
    await axios.put('/api/workers/availability', { isAvailable: next })
    return next ? 'You are online: new jobs near you will alert you.' : 'You are offline: you won\'t get job alerts.'
  })

  const useMyLocation = () => {
    if (!navigator.geolocation) {
      setError('Your browser cannot share its location.')
      return
    }
    navigator.geolocation.getCurrentPosition(
      pos => setCoords({ lat: Number(pos.coords.latitude.toFixed(6)), lng: Number(pos.coords.longitude.toFixed(6)) }),
      () => setError('Location permission was denied.')
    )
  }

  const saveProfile = () => run(async () => {
    await axios.post('/api/workers', {
      skills: form.skills.trim() || undefined,
      experienceYears: form.experienceYears ? Number(form.experienceYears) : undefined,
      radiusKm: form.radiusKm ? Number(form.radiusKm) : undefined,
      address: form.address.trim() || undefined,
      locationLat: coords?.lat,
      locationLng: coords?.lng
    })
    return 'Profile saved.'
  })

  const upload = () => run(async () => {
    if (!file) throw new Error('Choose a file first')
    const fd = new FormData()
    fd.append('file', file)
    fd.append('documentType', docType)
    await axios.post('/api/upload/document', fd, { headers: { 'Content-Type': 'multipart/form-data' } })
    setFile(null)
    return 'Document uploaded.'
  })

  const submitForVerification = () => run(async () => {
    await axios.put('/api/workers/verification', { aadhaarNumber: aadhaar, panNumber: pan || undefined })
    setAadhaar('')
    setPan('')
    return 'Submitted. An admin will review your documents.'
  })

  if (!profile) {
    return <div className="glass rounded-xl p-6 text-sm text-muted-foreground">{error || 'Loading your profile...'}</div>
  }

  const verified = profile.verificationStatus === 'VERIFIED'

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
      <div className="glass rounded-xl p-6 space-y-4">
        <div className="flex items-center justify-between">
          <div>
            <h3 className="text-lg font-semibold">Availability</h3>
            <p className="text-sm text-muted-foreground">
              {profile.isAvailable ? 'Online: you get alerts for jobs in your area.' : 'Offline: no job alerts.'}
            </p>
          </div>
          <Button variant={profile.isAvailable ? 'outline' : 'gradient'} onClick={toggleAvailability} disabled={busy}>
            {profile.isAvailable ? 'Go offline' : 'Go online'}
          </Button>
        </div>

        <h3 className="text-lg font-semibold pt-2">Your work</h3>
        <label className="block text-sm">Skills (comma separated)
          <input className={field} value={form.skills} placeholder="Plumbing, Electrical"
                 onChange={e => setForm({ ...form, skills: e.target.value })} />
        </label>
        <div className="grid grid-cols-2 gap-3">
          <label className="block text-sm">Years of experience
            <input className={field} inputMode="numeric" value={form.experienceYears}
                   onChange={e => setForm({ ...form, experienceYears: e.target.value.replace(/\D/g, '') })} />
          </label>
          <label className="block text-sm">Service radius (km)
            <input className={field} inputMode="numeric" value={form.radiusKm}
                   onChange={e => setForm({ ...form, radiusKm: e.target.value.replace(/\D/g, '') })} />
          </label>
        </div>
        <label className="block text-sm">Area / address
          <input className={field} value={form.address} onChange={e => setForm({ ...form, address: e.target.value })} />
        </label>
        <div className="flex items-center justify-between text-sm">
          <span className="text-muted-foreground flex items-center gap-1">
            <MapPin className="w-4 h-4" />
            {coords ? `${coords.lat.toFixed(4)}, ${coords.lng.toFixed(4)}` : 'No location set: you will see all open jobs'}
          </span>
          <Button variant="outline" size="sm" onClick={useMyLocation}>Use my location</Button>
        </div>
        <Button variant="gradient" onClick={saveProfile} disabled={busy}>Save profile</Button>
      </div>

      <div className="glass rounded-xl p-6 space-y-4">
        <div className="flex items-center gap-2">
          <ShieldCheck className={`w-5 h-5 ${verified ? 'text-green-500' : 'text-yellow-500'}`} />
          <h3 className="text-lg font-semibold">Verification</h3>
        </div>
        <p className="text-sm">
          Status: <span className="font-medium">{STATUS_TEXT[profile.verificationStatus ?? ''] ?? profile.verificationStatus}</span>
        </p>
        {!verified && (
          <p className="text-xs text-muted-foreground">
            Upload your Aadhaar card and an address proof, then submit. Only verified workers can accept jobs.
          </p>
        )}

        <div className="space-y-2">
          {docs.length === 0 ? (
            <p className="text-sm text-muted-foreground">No documents uploaded yet.</p>
          ) : docs.map(d => (
            <div key={d.id} className="flex items-center justify-between text-sm border-b border-white/10 pb-1">
              <span>{DOC_TYPES.find(t => t.value === d.type)?.label ?? d.type}</span>
              <span className="text-xs text-muted-foreground">{d.verificationStatus}</span>
            </div>
          ))}
        </div>

        {!verified && (
          <>
            <div className="flex flex-col gap-2">
              <select className={field} value={docType} onChange={e => setDocType(e.target.value)}>
                {DOC_TYPES.map(t => <option key={t.value} value={t.value} className="text-black">{t.label}</option>)}
              </select>
              <input type="file" accept=".jpg,.jpeg,.png,.webp,.pdf"
                     onChange={e => setFile((e.target.files && e.target.files[0]) || null)} />
              <Button variant="outline" onClick={upload} disabled={busy || !file}>
                <FileUp className="w-4 h-4 mr-1" /> Upload document
              </Button>
            </div>
            <div className="grid grid-cols-2 gap-3 pt-2">
              <label className="block text-sm">Aadhaar number
                <input className={field} inputMode="numeric" maxLength={12} value={aadhaar}
                       onChange={e => setAadhaar(e.target.value.replace(/\D/g, ''))} />
              </label>
              <label className="block text-sm">PAN (optional)
                <input className={field} maxLength={10} value={pan} onChange={e => setPan(e.target.value.toUpperCase())} />
              </label>
            </div>
            <Button variant="gradient" onClick={submitForVerification} disabled={busy || aadhaar.length !== 12}>
              <CheckCircle className="w-4 h-4 mr-1" /> Submit for verification
            </Button>
          </>
        )}
        {profile.aadhaarNumber && <p className="text-xs text-muted-foreground">Aadhaar on file: {profile.aadhaarNumber}</p>}
      </div>

      {(message || error) && (
        <div className="lg:col-span-2 text-sm">
          {message && <p className="text-green-500">{message}</p>}
          {error && <p className="text-red-500">{error}</p>}
        </div>
      )}
    </div>
  )
}

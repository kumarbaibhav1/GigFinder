import React, { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import axios from 'axios';
import { Search, Star, CheckCircle, Briefcase, MapPin } from 'lucide-react';
import { Input } from '../components/ui/Input';
import { Button } from '../components/ui/Button';
import { useAuth } from '../lib/auth';
import { useI18n } from '../lib/i18n';

interface Category {
  id: number;
  name: string;
}

export interface PublicWorker {
  id: number;
  name: string | null;
  skills: string | null;
  experienceYears: number | null;
  ratingAvg: number | null;
  photoUrl: string | null;
  radiusKm: number | null;
  isAvailable: boolean | null;
  verificationStatus: string | null;
}

export function skillList(skills: string | null): string[] {
  return (skills || '')
    .split(',')
    .map(s => s.trim())
    .filter(Boolean);
}

export function renderStars(rating: number, size = 'w-4 h-4') {
  return Array.from({ length: 5 }, (_, i) => (
    <Star
      key={i}
      className={`${size} ${
        i < Math.round(rating) ? 'text-yellow-400 fill-current' : 'text-gray-300'
      }`}
    />
  ));
}

/** Where "post a job" should send the visitor, depending on who is signed in. */
export function usePostJobLink(): { to: string; label: string } {
  const { user } = useAuth();
  const { t } = useI18n();
  if (!user) return { to: '/register', label: t('postJob.signup') };
  if (user.role === 'CLIENT' || user.role === 'ADMIN') return { to: '/client', label: t('client.postJob') };
  return { to: '/worker', label: t('postJob.dashboard') };
}

/**
 * Directory of verified workers on the platform. Clients don't book a specific worker:
 * they post a job and nearby verified workers accept it, so the call to action is
 * "post a job".
 */
const Services: React.FC = () => {
  const { t } = useI18n();
  const [workers, setWorkers] = useState<PublicWorker[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [searchTerm, setSearchTerm] = useState('');
  const [selectedCategory, setSelectedCategory] = useState('All');
  const [sortBy, setSortBy] = useState<'rating' | 'experience'>('rating');
  const [radiusKm, setRadiusKm] = useState(10);
  const [nearMe, setNearMe] = useState<{ lat: number; lng: number } | null>(null);
  const [locating, setLocating] = useState(false);
  const postJob = usePostJobLink();

  useEffect(() => {
    axios.get('/api/categories')
      .then(res => setCategories(Array.isArray(res.data) ? res.data : []))
      .catch(() => {});
  }, []);

  // Everyone verified, or (near me) only available verified workers within the radius.
  useEffect(() => {
    setLoading(true);
    const request = nearMe
      ? axios.get('/api/workers/available', { params: { latitude: nearMe.lat, longitude: nearMe.lng, radiusKm } })
      : axios.get('/api/workers');
    request
      .then(res => {
        const all: PublicWorker[] = Array.isArray(res.data) ? res.data : [];
        setWorkers(all.filter(w => w.verificationStatus === 'VERIFIED'));
        setLoadError('');
      })
      .catch(() => setLoadError('Could not load workers. Please try again later.'))
      .finally(() => setLoading(false));
  }, [nearMe, radiusKm]);

  const findNearMe = () => {
    if (!navigator.geolocation) {
      setLoadError('Your browser cannot share its location.');
      return;
    }
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      pos => {
        setNearMe({ lat: pos.coords.latitude, lng: pos.coords.longitude });
        setLocating(false);
      },
      () => {
        setLoadError('Location permission was denied.');
        setLocating(false);
      }
    );
  };

  const filtered = useMemo(() => {
    const term = searchTerm.trim().toLowerCase();
    const category = selectedCategory.toLowerCase();
    return workers
      .filter(w =>
        !term ||
        (w.name || '').toLowerCase().includes(term) ||
        (w.skills || '').toLowerCase().includes(term))
      .filter(w =>
        selectedCategory === 'All' ||
        skillList(w.skills).some(s => s.toLowerCase().includes(category) || category.includes(s.toLowerCase())))
      .sort((a, b) =>
        sortBy === 'rating'
          ? Number(b.ratingAvg || 0) - Number(a.ratingAvg || 0)
          : (b.experienceYears || 0) - (a.experienceYears || 0));
  }, [workers, searchTerm, selectedCategory, sortBy]);

  return (
    <div className="min-h-screen bg-gradient-to-br from-background via-background to-muted/20 pt-20">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
        <motion.div
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          className="text-center mb-12"
        >
          <h1 className="text-4xl md:text-5xl font-bold mb-4 gradient-text">
            {t('services.title')}
          </h1>
          <p className="text-xl text-muted-foreground max-w-2xl mx-auto">
            {t('services.subtitle')}
          </p>
          <div className="mt-6">
            <Link to={postJob.to}>
              <Button>
                <Briefcase className="w-4 h-4 mr-2" />
                {postJob.label}
              </Button>
            </Link>
          </div>
        </motion.div>

        <motion.div
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: 0.1 }}
          className="glass rounded-2xl p-6 mb-8"
        >
          <div className="flex flex-col lg:flex-row gap-4">
            <div className="flex-1 relative">
              <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-muted-foreground w-5 h-5" />
              <Input
                type="text"
                placeholder={t('services.search')}
                value={searchTerm}
                onChange={e => setSearchTerm(e.target.value)}
                className="pl-10"
              />
            </div>
            <select
              value={selectedCategory}
              onChange={e => setSelectedCategory(e.target.value)}
              className="px-4 py-2 rounded-lg border border-input bg-background"
            >
              <option value="All">{t('services.allCategories')}</option>
              {categories.map(c => (
                <option key={c.id} value={c.name}>{c.name}</option>
              ))}
            </select>
            {nearMe ? (
              <div className="flex items-center gap-2">
                <select
                  value={radiusKm}
                  onChange={e => setRadiusKm(Number(e.target.value))}
                  className="px-4 py-2 rounded-lg border border-input bg-background"
                >
                  {[5, 10, 25, 50].map(km => <option key={km} value={km}>Within {km} km</option>)}
                </select>
                <Button variant="outline" onClick={() => setNearMe(null)}>Show everyone</Button>
              </div>
            ) : (
              <Button variant="outline" onClick={findNearMe} disabled={locating}>
                <MapPin className="w-4 h-4 mr-2" />
                {locating ? 'Locating...' : 'Available near me'}
              </Button>
            )}
            <select
              value={sortBy}
              onChange={e => setSortBy(e.target.value as 'rating' | 'experience')}
              className="px-4 py-2 rounded-lg border border-input bg-background"
            >
              <option value="rating">Highest rated</option>
              <option value="experience">Most experienced</option>
            </select>
          </div>
        </motion.div>

        {loading && <p className="text-center text-muted-foreground">Loading workers...</p>}
        {loadError && <p className="text-center text-red-500">{loadError}</p>}
        {!loading && !loadError && filtered.length === 0 && (
          <p className="text-center text-muted-foreground">
            {workers.length === 0
              ? (nearMe ? `No available verified workers within ${radiusKm} km right now.` : 'No verified workers yet.')
              : 'No workers match your search.'}
          </p>
        )}

        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
          {filtered.map((worker, index) => (
            <motion.div
              key={worker.id}
              initial={{ opacity: 0, y: 20 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ delay: Math.min(index, 10) * 0.05 }}
            >
              <Link
                to={`/service/${worker.id}`}
                className="block glass rounded-2xl p-6 h-full hover:bg-white/10 transition-colors"
              >
                <div className="flex items-center gap-4 mb-4">
                  {worker.photoUrl ? (
                    <img src={worker.photoUrl} alt="" className="w-14 h-14 rounded-full object-cover" />
                  ) : (
                    <div className="w-14 h-14 rounded-full bg-primary/20 flex items-center justify-center text-xl font-semibold">
                      {(worker.name || '?').charAt(0).toUpperCase()}
                    </div>
                  )}
                  <div>
                    <div className="flex items-center gap-1 font-semibold">
                      {worker.name || 'Worker'}
                      <CheckCircle className="w-4 h-4 text-green-500" aria-label="Verified" />
                    </div>
                    <div className="flex items-center gap-1">
                      {renderStars(Number(worker.ratingAvg || 0))}
                      <span className="text-sm text-muted-foreground ml-1">
                        {Number(worker.ratingAvg || 0).toFixed(1)}
                      </span>
                    </div>
                  </div>
                </div>
                <div className="flex flex-wrap gap-2 mb-3">
                  {skillList(worker.skills).map(skill => (
                    <span key={skill} className="text-xs px-2 py-1 rounded-full bg-primary/10 text-primary">
                      {skill}
                    </span>
                  ))}
                </div>
                <div className="text-sm text-muted-foreground space-y-1">
                  {worker.experienceYears != null && <p>{worker.experienceYears} years of experience</p>}
                  {worker.radiusKm != null && (
                    <p className="flex items-center gap-1">
                      <MapPin className="w-4 h-4" /> Works within {worker.radiusKm} km
                    </p>
                  )}
                  <p className={worker.isAvailable ? 'text-green-500' : ''}>
                    {worker.isAvailable ? 'Available now' : 'Currently unavailable'}
                  </p>
                </div>
              </Link>
            </motion.div>
          ))}
        </div>
      </div>
    </div>
  );
};

export default Services;

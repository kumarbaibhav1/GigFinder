import React, { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { motion } from 'framer-motion';
import axios from 'axios';
import { ArrowLeft, Briefcase, CheckCircle, Clock, MapPin } from 'lucide-react';
import { Button } from '../components/ui/Button';
import { PublicWorker, renderStars, skillList, usePostJobLink } from './Services';

/** Public profile of one verified worker (GET /api/workers/{id}). */
const ServiceDetail: React.FC = () => {
  const { id } = useParams();
  const navigate = useNavigate();
  const postJob = usePostJobLink();
  const [worker, setWorker] = useState<PublicWorker | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!id || !/^\d+$/.test(id)) {
      setError('Worker not found.');
      setLoading(false);
      return;
    }
    axios
      .get(`/api/workers/${id}`)
      .then(res => setWorker(res.data))
      .catch(e => setError(e?.response?.status === 404
        ? 'Worker not found.'
        : 'Could not load this worker. Please try again later.'))
      .finally(() => setLoading(false));
  }, [id]);

  return (
    <div className="min-h-screen bg-gradient-to-br from-background via-background to-muted/20 pt-20">
      <div className="max-w-3xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
        <motion.button
          initial={{ opacity: 0, x: -20 }}
          animate={{ opacity: 1, x: 0 }}
          onClick={() => navigate('/services')}
          className="flex items-center gap-2 text-muted-foreground hover:text-foreground transition-colors mb-6"
        >
          <ArrowLeft className="w-4 h-4" />
          Back to Services
        </motion.button>

        {loading && <p className="text-muted-foreground">Loading...</p>}
        {error && <p className="text-red-500">{error}</p>}

        {worker && (
          <motion.div
            initial={{ opacity: 0, y: 20 }}
            animate={{ opacity: 1, y: 0 }}
            className="glass rounded-2xl p-8"
          >
            <div className="flex items-center gap-6 mb-6">
              {worker.photoUrl ? (
                <img src={worker.photoUrl} alt="" className="w-24 h-24 rounded-full object-cover" />
              ) : (
                <div className="w-24 h-24 rounded-full bg-primary/20 flex items-center justify-center text-3xl font-semibold">
                  {(worker.name || '?').charAt(0).toUpperCase()}
                </div>
              )}
              <div>
                <h1 className="text-3xl font-bold flex items-center gap-2">
                  {worker.name || 'Worker'}
                  <CheckCircle className="w-6 h-6 text-green-500" aria-label="Verified" />
                </h1>
                <div className="flex items-center gap-1 mt-1">
                  {renderStars(Number(worker.ratingAvg || 0), 'w-5 h-5')}
                  <span className="text-muted-foreground ml-2">
                    {Number(worker.ratingAvg || 0).toFixed(1)} average rating
                  </span>
                </div>
              </div>
            </div>

            <div className="flex flex-wrap gap-2 mb-6">
              {skillList(worker.skills).map(skill => (
                <span key={skill} className="text-sm px-3 py-1 rounded-full bg-primary/10 text-primary">
                  {skill}
                </span>
              ))}
            </div>

            <div className="space-y-2 text-muted-foreground mb-8">
              {worker.experienceYears != null && (
                <p className="flex items-center gap-2">
                  <Clock className="w-4 h-4" /> {worker.experienceYears} years of experience
                </p>
              )}
              {worker.radiusKm != null && (
                <p className="flex items-center gap-2">
                  <MapPin className="w-4 h-4" /> Works within {worker.radiusKm} km
                </p>
              )}
              <p className={worker.isAvailable ? 'text-green-500' : ''}>
                {worker.isAvailable ? 'Available now' : 'Currently unavailable'}
              </p>
            </div>

            <div className="border-t border-white/10 pt-6">
              <p className="text-sm text-muted-foreground mb-4">
                Jobs on GigFinder are posted openly: describe what you need and a verified
                worker near you, possibly this one, accepts it.
              </p>
              <Link to={postJob.to}>
                <Button>
                  <Briefcase className="w-4 h-4 mr-2" />
                  {postJob.label}
                </Button>
              </Link>
            </div>
          </motion.div>
        )}
      </div>
    </div>
  );
};

export default ServiceDetail;

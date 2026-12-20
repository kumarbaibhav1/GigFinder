import React, { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { motion } from 'framer-motion';
import { Eye, EyeOff, Mail, Lock, User, Phone, MapPin, ArrowRight, CheckCircle } from 'lucide-react';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { useAuth } from '../../lib/auth';
import { useI18n } from '../../lib/i18n';
import type { MessageKey } from '../../lib/messages';
import axios from 'axios';

const benefits: Record<'CLIENT' | 'WORKER', MessageKey[]> = {
  CLIENT: ['register.client.b1', 'register.client.b2', 'register.client.b3', 'register.client.b4'],
  WORKER: ['register.worker.b1', 'register.worker.b2', 'register.worker.b3', 'register.worker.b4'],
};

const Register: React.FC = () => {
  const { t } = useI18n();
  // /register?role=WORKER opens with "Provide services" chosen (linked from the home page).
  const [searchParams] = useSearchParams();
  const [formData, setFormData] = useState({
    name: '',
    email: '',
    password: '',
    confirmPassword: '',
    phone: '',
    address: '',
    role: (searchParams.get('role') === 'WORKER' ? 'WORKER' : 'CLIENT') as 'CLIENT' | 'WORKER'
  });
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  
  const navigate = useNavigate();
  const { login } = useAuth();

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setError('');

    if (formData.password !== formData.confirmPassword) {
      setError(t('register.mismatch'));
      setLoading(false);
      return;
    }

    try {
      await axios.post('/api/auth/register', {
        name: formData.name.trim(),
        email: formData.email.trim(),
        phone: formData.phone.trim(),
        password: formData.password,
        role: formData.role,
        address: formData.address.trim() || undefined
      });
      // Sign straight in and open the right dashboard, like the login page does.
      await login(formData.email.trim(), formData.password);
      navigate(formData.role === 'WORKER' ? '/worker' : '/client');
    } catch (err: any) {
      setError(err?.response?.data?.message || t('register.failed'));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-gradient-to-br from-background via-background to-muted/20 flex items-center justify-center px-4 py-8">
      <motion.div
        initial={{ opacity: 0, y: 20 }}
        animate={{ opacity: 1, y: 0 }}
        className="w-full max-w-4xl"
      >
        {/* Header */}
        <motion.div
          initial={{ opacity: 0, scale: 0.8 }}
          animate={{ opacity: 1, scale: 1 }}
          transition={{ delay: 0.2 }}
          className="text-center mb-8"
        >
          <div className="w-16 h-16 gradient-bg rounded-2xl flex items-center justify-center mx-auto mb-4">
            <span className="text-white font-bold text-2xl">G</span>
      </div>
          <h1 className="text-3xl font-bold gradient-text mb-2">{t('register.title')}</h1>
          <p className="text-muted-foreground">{t('register.subtitle')}</p>
        </motion.div>

        <div className="grid grid-cols-1 lg:grid-cols-2 gap-8">
          {/* Registration Form */}
          <motion.div
            initial={{ opacity: 0, x: -20 }}
            animate={{ opacity: 1, x: 0 }}
            transition={{ delay: 0.3 }}
            className="glass rounded-2xl p-8"
          >
            <h2 className="text-2xl font-semibold mb-6">{t('register.formTitle')}</h2>
            
            <form onSubmit={handleSubmit} className="space-y-6">
              {error && (
                <motion.div
                  initial={{ opacity: 0, y: -10 }}
                  animate={{ opacity: 1, y: 0 }}
                  className="bg-red-500/10 border border-red-500/20 rounded-lg p-3 text-red-500 text-sm"
                >
                  {error}
                </motion.div>
              )}

              {/* Role Selection */}
              <div>
                <label className="text-sm font-medium mb-3 block">{t('register.role')}</label>
                <div className="grid grid-cols-2 gap-3">
        <button 
          type="button"
                    onClick={() => setFormData({ ...formData, role: 'CLIENT' })}
                    className={`p-4 rounded-xl border-2 transition-all ${
                      formData.role === 'CLIENT'
                        ? 'border-primary bg-primary/10 text-primary'
                        : 'border-white/20 hover:border-white/40'
                    }`}
                  >
                    <div className="text-center">
                      <div className="text-lg font-medium mb-1">{t('register.hire')}</div>
                      <div className="text-xs text-muted-foreground">{t('register.hireHint')}</div>
      </div>
        </button>
        <button 
          type="button"
                    onClick={() => setFormData({ ...formData, role: 'WORKER' })}
                    className={`p-4 rounded-xl border-2 transition-all ${
                      formData.role === 'WORKER'
                        ? 'border-primary bg-primary/10 text-primary'
                        : 'border-white/20 hover:border-white/40'
                    }`}
                  >
                    <div className="text-center">
                      <div className="text-lg font-medium mb-1">{t('register.provide')}</div>
                      <div className="text-xs text-muted-foreground">{t('register.provideHint')}</div>
                    </div>
        </button>
      </div>
    </div>

              {/* Name */}
          <div>
                <label className="text-sm font-medium mb-2 block">{t('register.name')}</label>
                <div className="relative">
                  <User className="absolute left-3 top-1/2 transform -translate-y-1/2 text-muted-foreground w-5 h-5" />
                  <Input
                    type="text"
                    placeholder={t('register.namePlaceholder')}
                    value={formData.name}
                    onChange={(e) => setFormData({ ...formData, name: e.target.value })}
                    className="pl-10"
              required
            />
                </div>
          </div>
          
              {/* Email */}
          <div>
                <label className="text-sm font-medium mb-2 block">{t('common.email')}</label>
                <div className="relative">
                  <Mail className="absolute left-3 top-1/2 transform -translate-y-1/2 text-muted-foreground w-5 h-5" />
                  <Input
                    type="email"
                    placeholder={t('common.emailPlaceholder')}
                    value={formData.email}
                    onChange={(e) => setFormData({ ...formData, email: e.target.value })}
                    className="pl-10"
              required
            />
                </div>
          </div>
          
              {/* Phone */}
          <div>
                <label className="text-sm font-medium mb-2 block">{t('common.phone')}</label>
                <div className="relative">
                  <Phone className="absolute left-3 top-1/2 transform -translate-y-1/2 text-muted-foreground w-5 h-5" />
                  <Input
                    type="tel"
                    placeholder={t('common.phonePlaceholder')}
                    value={formData.phone}
                    onChange={(e) => setFormData({ ...formData, phone: e.target.value })}
                    className="pl-10"
              required
            />
                </div>
          </div>
          
              {/* Address */}
          <div>
                <label className="text-sm font-medium mb-2 block">{t('register.address')}</label>
                <div className="relative">
                  <MapPin className="absolute left-3 top-1/2 transform -translate-y-1/2 text-muted-foreground w-5 h-5" />
                  <Input
                    type="text"
                    placeholder={t('register.addressPlaceholder')}
                    value={formData.address}
                    onChange={(e) => setFormData({ ...formData, address: e.target.value })}
                    className="pl-10"
              required
            />
          </div>
        </div>
      
              {/* Password */}
      <div>
                <label className="text-sm font-medium mb-2 block">{t('common.password')}</label>
                <div className="relative">
                  <Lock className="absolute left-3 top-1/2 transform -translate-y-1/2 text-muted-foreground w-5 h-5" />
                  <Input
                    type={showPassword ? 'text' : 'password'}
                    placeholder={t('register.passwordPlaceholder')}
                    value={formData.password}
                    onChange={(e) => setFormData({ ...formData, password: e.target.value })}
                    className="pl-10 pr-10"
                    required
                  />
      <button 
        type="button"
                    onClick={() => setShowPassword(!showPassword)}
                    aria-label={t('common.showPassword')}
                    className="absolute right-3 top-1/2 transform -translate-y-1/2 text-muted-foreground hover:text-foreground"
      >
                    {showPassword ? <EyeOff className="w-5 h-5" /> : <Eye className="w-5 h-5" />}
      </button>
                </div>
        </div>

              {/* Confirm Password */}
              <div>
                <label className="text-sm font-medium mb-2 block">{t('register.confirm')}</label>
                <div className="relative">
                  <Lock className="absolute left-3 top-1/2 transform -translate-y-1/2 text-muted-foreground w-5 h-5" />
                  <Input
                    type={showConfirmPassword ? 'text' : 'password'}
                    placeholder={t('register.confirmPlaceholder')}
                    value={formData.confirmPassword}
                    onChange={(e) => setFormData({ ...formData, confirmPassword: e.target.value })}
                    className="pl-10 pr-10"
                    required
                  />
        <button 
          type="button"
                    onClick={() => setShowConfirmPassword(!showConfirmPassword)}
                    aria-label={t('common.showPassword')}
                    className="absolute right-3 top-1/2 transform -translate-y-1/2 text-muted-foreground hover:text-foreground"
                  >
                    {showConfirmPassword ? <EyeOff className="w-5 h-5" /> : <Eye className="w-5 h-5" />}
        </button>
      </div>
    </div>

              <Button
                type="submit"
                variant="gradient"
                className="w-full"
                disabled={loading}
              >
                {loading ? t('register.submitting') : t('register.formTitle')}
                <ArrowRight className="w-4 h-4 ml-2" />
              </Button>
            </form>

            <div className="mt-6 text-center">
              <p className="text-sm text-muted-foreground">
                {t('register.haveAccount')}{' '}
                <Link to="/login" className="text-primary hover:underline font-medium">
                  {t('nav.login')}
                </Link>
              </p>
            </div>
          </motion.div>

          {/* Benefits */}
          <motion.div
            initial={{ opacity: 0, x: 20 }}
            animate={{ opacity: 1, x: 0 }}
            transition={{ delay: 0.4 }}
            className="glass rounded-2xl p-8"
          >
            <h2 className="text-2xl font-semibold mb-6">
              {t(formData.role === 'CLIENT' ? 'register.whyClient' : 'register.whyWorker')}
            </h2>
            
            <div className="space-y-4">
              {benefits[formData.role].map((benefit, index) => (
                <motion.div
                  key={benefit}
                  initial={{ opacity: 0, x: 20 }}
                  animate={{ opacity: 1, x: 0 }}
                  transition={{ delay: 0.5 + index * 0.1 }}
                  className="flex items-center gap-3"
                >
                  <div className="w-8 h-8 bg-primary/20 rounded-full flex items-center justify-center">
                    <CheckCircle className="w-5 h-5 text-primary" />
                  </div>
                  <span className="text-muted-foreground">{t(benefit)}</span>
                </motion.div>
              ))}
            </div>

            <div className="mt-8 p-6 bg-primary/10 rounded-xl">
              <h3 className="font-semibold mb-2">{t('register.nextStep')}</h3>
              <p className="text-sm text-muted-foreground">
                {t(formData.role === 'CLIENT' ? 'register.client.next' : 'register.worker.next')}
              </p>
            </div>
          </motion.div>
        </div>
      </motion.div>
    </div>
  );
};

export default Register;



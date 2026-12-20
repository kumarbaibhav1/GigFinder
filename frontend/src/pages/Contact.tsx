import React, { useState } from 'react';
import { motion } from 'framer-motion';
import axios from 'axios';
import { Flag, Mail, CheckCircle } from 'lucide-react';
import { Button } from '../components/ui/Button';
import { useAuth } from '../lib/auth';

const inputClass =
  'w-full px-4 py-2 border border-border rounded-lg bg-background focus:ring-2 focus:ring-primary/50 focus:border-primary outline-none transition';

/** Messages go to the GigFinder admins (admin panel, "Messages"), who reply by email. */
const Contact: React.FC = () => {
  const { user } = useAuth();
  const [formData, setFormData] = useState({
    name: user?.name || '',
    email: user?.email || '',
    subject: '',
    message: '',
    website: '', // hidden field that only spam bots fill in
  });
  const [sending, setSending] = useState(false);
  const [sent, setSent] = useState(false);
  const [error, setError] = useState('');

  const handleChange = (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => {
    const { name, value } = e.target;
    setFormData(prev => ({ ...prev, [name]: value }));
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSending(true);
    setError('');
    try {
      await axios.post('/api/contact', formData);
      setSent(true);
      setFormData(prev => ({ ...prev, subject: '', message: '' }));
    } catch (err: any) {
      setError(err?.response?.data?.error || 'Your message could not be sent. Please try again.');
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="min-h-screen bg-background py-16">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
        <motion.div
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.5 }}
          className="text-center mb-16"
        >
          <h1 className="text-4xl font-bold text-foreground mb-4">Contact Us</h1>
          <p className="text-xl text-muted-foreground max-w-3xl mx-auto">
            Have a question or feedback? Send us a message.
          </p>
        </motion.div>

        <div className="grid md:grid-cols-2 gap-12">
          <motion.div
            initial={{ opacity: 0, x: -50 }}
            whileInView={{ opacity: 1, x: 0 }}
            viewport={{ once: true }}
            transition={{ duration: 0.6 }}
            className="space-y-8"
          >
            <div className="flex items-start space-x-4">
              <div className="flex-shrink-0 w-12 h-12 rounded-full bg-primary/10 flex items-center justify-center">
                <Mail className="h-6 w-6 text-primary" />
              </div>
              <div>
                <h3 className="font-medium text-foreground">We reply by email</h3>
                <p className="text-muted-foreground">
                  Your message goes to the GigFinder team, who answer at the email address you give.
                </p>
              </div>
            </div>

            <div className="flex items-start space-x-4">
              <div className="flex-shrink-0 w-12 h-12 rounded-full bg-primary/10 flex items-center justify-center">
                <Flag className="h-6 w-6 text-primary" />
              </div>
              <div>
                <h3 className="font-medium text-foreground">A problem with a job?</h3>
                <p className="text-muted-foreground">
                  If you're signed in, use the Report button on the job itself: the team then sees
                  which job and which person it is about.
                </p>
              </div>
            </div>
          </motion.div>

          <motion.div
            initial={{ opacity: 0, x: 50 }}
            whileInView={{ opacity: 1, x: 0 }}
            viewport={{ once: true }}
            transition={{ duration: 0.6, delay: 0.2 }}
            className="bg-card p-8 rounded-xl shadow-sm border border-border"
          >
            <h2 className="text-2xl font-semibold text-foreground mb-6">Send us a message</h2>

            {sent && (
              <div className="mb-6 flex items-start gap-2 rounded-lg bg-green-500/10 border border-green-500/20 p-3 text-sm text-green-600">
                <CheckCircle className="w-5 h-5 shrink-0" />
                <span>Thank you, your message has been sent. We'll reply by email.</span>
              </div>
            )}
            {error && (
              <div className="mb-6 rounded-lg bg-red-500/10 border border-red-500/20 p-3 text-sm text-red-500">
                {error}
              </div>
            )}

            <form onSubmit={handleSubmit} className="space-y-6">
              <div>
                <label htmlFor="name" className="block text-sm font-medium text-foreground mb-1">
                  Your name <span className="text-red-500">*</span>
                </label>
                <input type="text" id="name" name="name" value={formData.name} onChange={handleChange}
                  required maxLength={100} className={inputClass} />
              </div>

              <div>
                <label htmlFor="email" className="block text-sm font-medium text-foreground mb-1">
                  Email address <span className="text-red-500">*</span>
                </label>
                <input type="email" id="email" name="email" value={formData.email} onChange={handleChange}
                  required maxLength={255} className={inputClass} placeholder="you@example.com" />
              </div>

              <div>
                <label htmlFor="subject" className="block text-sm font-medium text-foreground mb-1">
                  Subject
                </label>
                <input type="text" id="subject" name="subject" value={formData.subject} onChange={handleChange}
                  maxLength={200} className={inputClass} placeholder="How can we help?" />
              </div>

              <div>
                <label htmlFor="message" className="block text-sm font-medium text-foreground mb-1">
                  Your message <span className="text-red-500">*</span>
                </label>
                <textarea id="message" name="message" rows={5} value={formData.message} onChange={handleChange}
                  required maxLength={5000} className={inputClass} placeholder="Type your message here..." />
              </div>

              {/* Spam trap: hidden from people, so only bots fill it in. */}
              <div aria-hidden="true" className="absolute -left-[10000px] w-px h-px overflow-hidden">
                <label htmlFor="website">Leave this empty</label>
                <input type="text" id="website" name="website" tabIndex={-1} autoComplete="off"
                  value={formData.website} onChange={handleChange} />
              </div>

              <div className="pt-2">
                <Button type="submit" className="w-full" disabled={sending}>
                  {sending ? 'Sending...' : 'Send message'}
                </Button>
              </div>
            </form>
          </motion.div>
        </div>
      </div>
    </div>
  );
};

export default Contact;

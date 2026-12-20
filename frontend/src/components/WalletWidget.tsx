import React, { useEffect, useState } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { Wallet, DollarSign, ChevronDown, ChevronUp } from 'lucide-react';
import axios from 'axios';
import { useAuth } from '../lib/auth';

interface WalletWidgetProps {
  className?: string;
}

interface WalletEntry {
  id: number;
  type: 'JOB_EARNING' | 'TOP_UP' | 'WITHDRAWAL' | 'REFUND';
  status: 'PENDING' | 'COMPLETED' | 'REJECTED';
  amount: number;
  description?: string;
  note?: string;
  createdAt: string;
}

const TYPE_LABEL: Record<WalletEntry['type'], string> = {
  JOB_EARNING: 'Job payment',
  TOP_UP: 'Added money',
  WITHDRAWAL: 'Withdrawal',
  REFUND: 'Returned'
};

function errorText(e: any, fallback: string) {
  const data = e?.response?.data;
  return (typeof data === 'string' ? data : data?.error || data?.message) || fallback;
}

const inputClass = 'w-full bg-transparent border border-white/20 rounded-lg px-2 py-1.5 text-sm';

/**
 * Balance, history and (for workers) withdrawals. Workers are credited when a client pays for a
 * completed job; a withdrawal holds the money until an admin sends it by bank transfer.
 */
export const WalletWidget: React.FC<WalletWidgetProps> = ({ className }) => {
  const { user } = useAuth();
  const [isOpen, setIsOpen] = useState(false);
  const [tab, setTab] = useState<'history' | 'withdraw'>('history');
  const [balance, setBalance] = useState(0);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [entries, setEntries] = useState<WalletEntry[]>([]);

  const [amount, setAmount] = useState('');
  const [method, setMethod] = useState<'upi' | 'bank'>('upi');
  const [upiId, setUpiId] = useState('');
  const [holder, setHolder] = useState('');
  const [accountNumber, setAccountNumber] = useState('');
  const [ifsc, setIfsc] = useState('');
  const [sending, setSending] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  const isWorker = user?.role === 'WORKER';

  const refresh = async () => {
    try {
      const [balanceRes, historyRes] = await Promise.all([
        axios.get('/api/wallet/balance'),
        axios.get('/api/wallet/transactions')
      ]);
      setBalance(Number(balanceRes.data.balance ?? 0));
      setEntries(Array.isArray(historyRes.data.transactions) ? historyRes.data.transactions : []);
      setFailed(false);
    } catch (e) {
      console.error('Failed to fetch wallet:', e);
      setFailed(true);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    refresh();
  }, []);

  useEffect(() => {
    if (isOpen) refresh();
  }, [isOpen]);

  const withdraw = async () => {
    setSending(true);
    setError('');
    setMessage('');
    try {
      const body = method === 'upi'
        ? { amount, upiId: upiId.trim() }
        : { amount, accountHolder: holder.trim(), accountNumber: accountNumber.trim(), ifsc: ifsc.trim() };
      const res = await axios.post('/api/wallet/withdraw', body);
      setMessage(res.data.message);
      setAmount('');
      await refresh();
      setTab('history');
    } catch (e) {
      setError(errorText(e, 'Could not request the withdrawal.'));
    } finally {
      setSending(false);
    }
  };

  const shown = loading ? '...' : failed ? '—' : `₹${balance.toLocaleString('en-IN')}`;

  return (
    <div className={`relative ${className ?? ''}`}>
      <motion.button
        whileHover={{ scale: 1.05 }}
        whileTap={{ scale: 0.95 }}
        onClick={() => setIsOpen(!isOpen)}
        className="flex items-center gap-2 p-2 rounded-lg glass hover:bg-white/20 transition-colors duration-200"
      >
        <Wallet className="w-5 h-5 text-muted-foreground" />
        <div className="flex items-center gap-1">
          <DollarSign className="w-4 h-4 text-green-500" />
          <span className="text-sm font-medium">{shown}</span>
        </div>
        {isOpen ? (
          <ChevronUp className="w-4 h-4 text-muted-foreground" />
        ) : (
          <ChevronDown className="w-4 h-4 text-muted-foreground" />
        )}
      </motion.button>

      <AnimatePresence>
        {isOpen && (
          <motion.div
            initial={{ opacity: 0, y: 10, scale: 0.95 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.95 }}
            className="absolute right-0 mt-2 w-80 glass rounded-lg shadow-xl border border-white/10 backdrop-blur-xl z-50"
          >
            <div className="p-4">
              <div className="flex items-center justify-between mb-3">
                <h3 className="text-sm font-medium">Wallet Balance</h3>
                <span className="text-lg font-bold text-green-500">{shown}</span>
              </div>
              {failed && <p className="text-xs text-red-500 mb-2">Could not load your wallet. Try again later.</p>}
              {message && <p className="text-xs text-green-500 mb-2">{message}</p>}

              {isWorker && (
                <div className="flex gap-2 mb-3 text-xs">
                  <button
                    onClick={() => setTab('history')}
                    className={`px-2 py-1 rounded ${tab === 'history' ? 'bg-white/20' : 'hover:bg-white/10'}`}
                  >
                    History
                  </button>
                  <button
                    onClick={() => setTab('withdraw')}
                    className={`px-2 py-1 rounded ${tab === 'withdraw' ? 'bg-white/20' : 'hover:bg-white/10'}`}
                  >
                    Withdraw
                  </button>
                </div>
              )}

              {tab === 'history' || !isWorker ? (
                <div className="max-h-64 overflow-auto space-y-2">
                  {entries.length === 0 ? (
                    <p className="text-xs text-muted-foreground">
                      {isWorker
                        ? 'No activity yet. Payments for your completed jobs will show up here.'
                        : 'No wallet activity yet.'}
                    </p>
                  ) : entries.map(t => {
                    const incoming = t.type !== 'WITHDRAWAL';
                    return (
                      <div key={t.id} className="text-xs border-b border-white/10 pb-2">
                        <div className="flex justify-between">
                          <span className="font-medium">{TYPE_LABEL[t.type]}</span>
                          <span className={incoming ? 'text-green-500' : ''}>
                            {incoming ? '+' : '−'}₹{Number(t.amount).toLocaleString('en-IN')}
                          </span>
                        </div>
                        {t.description && <div className="text-muted-foreground truncate">{t.description}</div>}
                        <div className="flex justify-between text-muted-foreground">
                          <span>{new Date(t.createdAt).toLocaleDateString()}</span>
                          {t.type === 'WITHDRAWAL' && (
                            <span className={t.status === 'REJECTED' ? 'text-red-500' : t.status === 'PENDING' ? 'text-yellow-500' : 'text-green-500'}>
                              {t.status === 'PENDING' ? 'Waiting to be sent' : t.status === 'COMPLETED' ? 'Sent' : 'Returned'}
                            </span>
                          )}
                        </div>
                        {t.note && <div className="text-muted-foreground">{t.note}</div>}
                      </div>
                    );
                  })}
                </div>
              ) : (
                <div className="space-y-2">
                  <input className={inputClass} inputMode="decimal" placeholder="Amount (₹)" value={amount}
                         onChange={e => setAmount(e.target.value.replace(/[^0-9.]/g, ''))} />
                  <div className="flex gap-3 text-xs">
                    <label className="flex items-center gap-1">
                      <input type="radio" checked={method === 'upi'} onChange={() => setMethod('upi')} /> UPI
                    </label>
                    <label className="flex items-center gap-1">
                      <input type="radio" checked={method === 'bank'} onChange={() => setMethod('bank')} /> Bank account
                    </label>
                  </div>
                  {method === 'upi' ? (
                    <input className={inputClass} placeholder="UPI id (name@bank)" value={upiId}
                           onChange={e => setUpiId(e.target.value)} />
                  ) : (
                    <>
                      <input className={inputClass} placeholder="Account holder name" value={holder}
                             onChange={e => setHolder(e.target.value)} />
                      <input className={inputClass} inputMode="numeric" placeholder="Account number" value={accountNumber}
                             onChange={e => setAccountNumber(e.target.value.replace(/\D/g, ''))} />
                      <input className={inputClass} placeholder="IFSC" value={ifsc}
                             onChange={e => setIfsc(e.target.value.toUpperCase())} />
                    </>
                  )}
                  {error && <p className="text-xs text-red-500">{error}</p>}
                  <button
                    onClick={withdraw}
                    disabled={sending || !(Number(amount) > 0)}
                    className="w-full gradient-bg text-white rounded-lg py-1.5 text-sm disabled:opacity-50"
                  >
                    {sending ? 'Requesting...' : 'Request withdrawal'}
                  </button>
                  <p className="text-xs text-muted-foreground">
                    The amount is held right away. An admin sends it to your account by bank
                    transfer, and you'll be notified with the bank reference.
                  </p>
                </div>
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};

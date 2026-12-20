import React, { useCallback, useEffect, useState } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { Bell } from 'lucide-react';
import axios from 'axios';
import { Button } from './ui/Button';

interface AppNotification {
  id: number;
  title?: string;
  message?: string;
  readStatus?: boolean;
  createdAt?: string;
}

const REFRESH_MS = 30_000;

function timeAgo(iso?: string): string {
  if (!iso) return '';
  const minutes = Math.round((Date.now() - new Date(iso).getTime()) / 60000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `${hours} hour${hours === 1 ? '' : 's'} ago`;
  return new Date(iso).toLocaleDateString();
}

/** The signed-in user's notifications from /api/notifications, refreshed periodically. */
export const NotificationBell: React.FC = () => {
  const [isOpen, setIsOpen] = useState(false);
  const [notifications, setNotifications] = useState<AppNotification[]>([]);

  const load = useCallback(async () => {
    try {
      const res = await axios.get<AppNotification[]>('/api/notifications');
      setNotifications(Array.isArray(res.data) ? res.data : []);
    } catch {
      // Not signed in or server unreachable: keep what we have.
    }
  }, []);

  useEffect(() => {
    load();
    const id = window.setInterval(load, REFRESH_MS);
    return () => window.clearInterval(id);
  }, [load]);

  const unreadCount = notifications.filter(n => !n.readStatus).length;

  const toggle = () => {
    if (!isOpen) load();
    setIsOpen(!isOpen);
  };

  const markRead = async (n: AppNotification) => {
    if (n.readStatus) return;
    setNotifications(list => list.map(x => (x.id === n.id ? { ...x, readStatus: true } : x)));
    try {
      await axios.put(`/api/notifications/${n.id}/read`);
    } catch {
      load();
    }
  };

  const markAllAsRead = async () => {
    setNotifications(list => list.map(x => ({ ...x, readStatus: true })));
    try {
      await axios.put('/api/notifications/read-all');
    } catch {
      load();
    }
  };

  return (
    <div className="relative">
      <motion.button
        whileHover={{ scale: 1.05 }}
        whileTap={{ scale: 0.95 }}
        onClick={toggle}
        className="p-2 rounded-lg glass hover:bg-white/20 transition-colors duration-200"
        aria-label={`Notifications${unreadCount ? ` (${unreadCount} unread)` : ''}`}
      >
        <Bell className="w-5 h-5 text-muted-foreground" />
        {unreadCount > 0 && (
          <motion.span
            initial={{ scale: 0 }}
            animate={{ scale: 1 }}
            className="absolute -top-1 -right-1 bg-red-500 text-white text-xs rounded-full h-5 w-5 flex items-center justify-center font-medium"
          >
            {unreadCount > 9 ? '9+' : unreadCount}
          </motion.span>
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
              <div className="flex items-center justify-between mb-4">
                <h3 className="text-sm font-medium">Notifications</h3>
                {unreadCount > 0 && (
                  <span className="text-xs bg-red-500 text-white px-2 py-1 rounded-full">
                    {unreadCount} new
                  </span>
                )}
              </div>

              <div className="space-y-2 max-h-64 overflow-y-auto">
                {notifications.length > 0 ? (
                  notifications.map(n => (
                    <button
                      key={n.id}
                      onClick={() => markRead(n)}
                      className={`w-full text-left p-3 rounded-lg ${n.readStatus ? 'bg-muted/20' : 'bg-primary/10 border border-primary/20'}`}
                    >
                      <p className="text-sm font-medium">{n.title || 'Notification'}</p>
                      {n.message && <p className="text-xs text-muted-foreground">{n.message}</p>}
                      <p className="text-xs text-muted-foreground mt-1">{timeAgo(n.createdAt)}</p>
                    </button>
                  ))
                ) : (
                  <div className="text-center py-8">
                    <Bell className="w-8 h-8 text-muted-foreground mx-auto mb-2" />
                    <p className="text-sm text-muted-foreground">No notifications yet</p>
                  </div>
                )}
              </div>

              {unreadCount > 0 && (
                <div className="mt-4 pt-4 border-t border-white/10">
                  <Button variant="outline" size="sm" className="w-full" onClick={markAllAsRead}>
                    Mark all as read
                  </Button>
                </div>
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};

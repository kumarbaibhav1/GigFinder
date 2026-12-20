-- Instant Hire: a client can mark a job urgent; available verified workers nearby are alerted
-- at once and see it at the top of their list.
ALTER TABLE jobs ADD COLUMN urgent BOOLEAN DEFAULT FALSE NOT NULL;
CREATE INDEX idx_jobs_status_urgent ON jobs (status, urgent);

-- Indexes for the app's common lookups. Columns with UNIQUE constraints (users.email,
-- users.phone, wallets.user_id, ...) are already indexed and not repeated here.

CREATE INDEX idx_jobs_status          ON jobs (status);
CREATE INDEX idx_jobs_client          ON jobs (client_id);
CREATE INDEX idx_jobs_category        ON jobs (category_id);
CREATE INDEX idx_jobs_created_at      ON jobs (created_at);
CREATE INDEX idx_jobs_status_location ON jobs (status, location_lat, location_lng);

CREATE INDEX idx_workers_verification ON workers (verification_status);
CREATE INDEX idx_workers_location     ON workers (location_lat, location_lng);
CREATE INDEX idx_workers_available    ON workers (is_available);

CREATE INDEX idx_clients_location     ON clients (location_lat, location_lng);

CREATE INDEX idx_ratings_reviewee     ON ratings (reviewee_id);

CREATE INDEX idx_documents_worker     ON documents (worker_id);

CREATE INDEX idx_notifications_user   ON notifications (user_id, read_status);

CREATE INDEX idx_messages_receiver    ON messages (receiver_id, is_read);
CREATE INDEX idx_messages_sender      ON messages (sender_id);

CREATE INDEX idx_payments_client      ON payments (client_id);
CREATE INDEX idx_payments_worker      ON payments (worker_id);
CREATE INDEX idx_payments_job         ON payments (job_id);

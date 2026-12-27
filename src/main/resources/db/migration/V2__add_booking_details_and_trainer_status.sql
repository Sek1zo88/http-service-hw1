ALTER TABLE trainers
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE bookings
    ADD COLUMN notes VARCHAR(500) NOT NULL DEFAULT '',
    ADD COLUMN created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX idx_bookings_client_id ON bookings (client_id);
CREATE INDEX idx_bookings_trainer_id ON bookings (trainer_id);
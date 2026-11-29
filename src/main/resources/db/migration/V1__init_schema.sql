CREATE TABLE trainers (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    specialty VARCHAR(255) NOT NULL,
    max_capacity INTEGER NOT NULL CHECK (max_capacity > 0)
);

CREATE TABLE clients (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    type VARCHAR(20) NOT NULL CHECK (type IN ('BASIC', 'PREMIUM'))
);

CREATE TABLE bookings (
    id VARCHAR(36) PRIMARY KEY,
    client_id VARCHAR(36) NOT NULL REFERENCES clients (id) ON DELETE CASCADE,
    trainer_id VARCHAR(36) NOT NULL REFERENCES trainers (id) ON DELETE CASCADE,
    CONSTRAINT uq_bookings_client_trainer UNIQUE (client_id, trainer_id)
);
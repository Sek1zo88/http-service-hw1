ALTER TABLE clients
    ADD COLUMN owner_id UUID REFERENCES users(id),
    ADD COLUMN ownership_status VARCHAR(12) NOT NULL DEFAULT 'UNASSIGNED',
    ADD CONSTRAINT chk_client_owner CHECK (
        (ownership_status = 'ASSIGNED' AND owner_id IS NOT NULL)
        OR (ownership_status = 'UNASSIGNED' AND owner_id IS NULL)
    );
CREATE INDEX idx_clients_owner ON clients(owner_id);

ALTER TABLE trainers ADD COLUMN user_id UUID UNIQUE REFERENCES users(id);

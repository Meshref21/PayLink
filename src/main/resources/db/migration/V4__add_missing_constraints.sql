-- Align database constraints with the user entity and hold/payment relationship.
ALTER TABLE users
    ADD CONSTRAINT uq_users_email UNIQUE (email);

ALTER TABLE holds
    ADD CONSTRAINT fk_holds_payment
    FOREIGN KEY (payment_id) REFERENCES payments (id);

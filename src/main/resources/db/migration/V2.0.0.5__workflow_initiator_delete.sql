ALTER TABLE workflow
    ADD COLUMN IF NOT EXISTS allow_delete_by_initiator BOOLEAN DEFAULT FALSE;

ALTER TABLE sign_book
    ADD COLUMN IF NOT EXISTS initiate_by_id BIGINT REFERENCES user_account(id);

ALTER TABLE sign_request
    ADD COLUMN IF NOT EXISTS initiate_by_id BIGINT REFERENCES user_account(id);

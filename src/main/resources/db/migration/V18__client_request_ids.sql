-- #101: a create that carries a client request id the account already used returns the record it created instead
-- of saving another one (INV-LED-23). The id is optional; NULLs are distinct, so records without one don't clash.
ALTER TABLE expense
    ADD COLUMN client_request_id VARCHAR(36);
ALTER TABLE expense
    ADD CONSTRAINT uk_expense_user_client_request UNIQUE (user_id, client_request_id);

ALTER TABLE profit
    ADD COLUMN client_request_id VARCHAR(36);
ALTER TABLE profit
    ADD CONSTRAINT uk_profit_user_client_request UNIQUE (user_id, client_request_id);

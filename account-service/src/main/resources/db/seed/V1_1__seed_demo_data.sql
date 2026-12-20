-- Demo data for local runs (default profile only; never loaded with the "postgres" profile).

INSERT INTO customer (id, first_name, last_name, email, created_at, version) VALUES
    ('11111111-1111-1111-1111-111111111111', 'Ada',  'Lovelace', 'ada@example.com',  TIMESTAMP WITH TIME ZONE '2026-01-05 09:00:00+00', 0),
    ('22222222-2222-2222-2222-222222222222', 'Alan', 'Turing',   'alan@example.com', TIMESTAMP WITH TIME ZONE '2026-02-10 14:30:00+00', 0);

INSERT INTO account (id, account_number, customer_id, type, status, currency, balance, opened_at, version) VALUES
    ('aaaaaaaa-0000-0000-0000-000000000001', '100000000001', '11111111-1111-1111-1111-111111111111', 'CHECKING', 'ACTIVE', 'USD', 2500.00, TIMESTAMP WITH TIME ZONE '2026-01-05 09:05:00+00', 0),
    ('aaaaaaaa-0000-0000-0000-000000000002', '100000000002', '11111111-1111-1111-1111-111111111111', 'SAVINGS',  'ACTIVE', 'USD', 10000.00, TIMESTAMP WITH TIME ZONE '2026-01-05 09:06:00+00', 0),
    ('aaaaaaaa-0000-0000-0000-000000000003', '100000000003', '22222222-2222-2222-2222-222222222222', 'CHECKING', 'FROZEN', 'USD', 75.50, TIMESTAMP WITH TIME ZONE '2026-02-10 14:35:00+00', 0);

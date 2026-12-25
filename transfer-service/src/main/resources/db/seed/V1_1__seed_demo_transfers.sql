-- Demo transfers for local runs only, one per status. They are samples: no account balance was changed.

INSERT INTO transfer (id, from_account_number, to_account_number, amount, currency, description, status,
                      rejection_reason, created_at, completed_at, version) VALUES
    ('ffffffff-0001-0000-0000-000000000001', '100000000001', '100000000002', 250.00, 'USD', 'Monthly savings',
     'POSTED', NULL, TIMESTAMP WITH TIME ZONE '2026-02-02 09:00:00+00', TIMESTAMP WITH TIME ZONE '2026-02-02 09:00:01+00', 1),
    ('ffffffff-0001-0000-0000-000000000002', '100000000001', '100000000002', 99999.00, 'USD', 'Too much',
     'REJECTED', 'INSUFFICIENT_FUNDS', TIMESTAMP WITH TIME ZONE '2026-02-03 09:00:00+00', TIMESTAMP WITH TIME ZONE '2026-02-03 09:00:01+00', 1),
    ('ffffffff-0001-0000-0000-000000000003', '100000000002', '100000000001', 40.00, 'USD', NULL,
     'PENDING', NULL, TIMESTAMP WITH TIME ZONE '2026-02-04 09:00:00+00', NULL, 0);

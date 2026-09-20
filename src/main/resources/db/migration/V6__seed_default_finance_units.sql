INSERT INTO finance_unit (name, user_id)
SELECT 'un.', u.id
FROM users u
WHERE NOT EXISTS (
    SELECT 1
    FROM finance_unit fu
    WHERE fu.user_id = u.id
      AND LOWER(fu.name) = LOWER('un.')
);

INSERT INTO finance_unit (name, user_id)
SELECT 'kg', u.id
FROM users u
WHERE NOT EXISTS (
    SELECT 1
    FROM finance_unit fu
    WHERE fu.user_id = u.id
      AND LOWER(fu.name) = LOWER('kg')
);

INSERT INTO finance_unit (name, user_id)
SELECT 'g', u.id
FROM users u
WHERE NOT EXISTS (
    SELECT 1
    FROM finance_unit fu
    WHERE fu.user_id = u.id
      AND LOWER(fu.name) = LOWER('g')
);

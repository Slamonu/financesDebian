-- #53: default units are now created once, at registration, and listing units no longer re-creates them.
-- Until now a user who registered after V6 got the defaults lazily, the first time the units were listed.
-- Give any user who is still missing one of them that unit, once. (A default could not be deleted for good
-- before this change, because the next listing brought it back, so this restores nothing a user removed.)
INSERT INTO finance_unit (name, user_id)
SELECT d.name, u.id
FROM users u
CROSS JOIN (VALUES ('un.'), ('kg'), ('g')) AS d(name)
WHERE NOT EXISTS (
    SELECT 1
    FROM finance_unit fu
    WHERE fu.user_id = u.id
      AND LOWER(fu.name) = d.name
);

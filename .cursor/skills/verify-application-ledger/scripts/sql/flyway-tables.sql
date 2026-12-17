SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'public'
  AND table_name IN ('applications', 'status_histories')
ORDER BY table_name;

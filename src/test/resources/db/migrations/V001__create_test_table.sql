CREATE TABLE test_table (
  id INTEGER PRIMARY KEY,
  name TEXT NOT NULL
);

INSERT INTO test_table (id, name) VALUES (1, 'from-migration');

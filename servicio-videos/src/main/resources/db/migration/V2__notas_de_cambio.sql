-- Qué cambió en cada versión respecto a la anterior.
ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS change_notes varchar(1000);

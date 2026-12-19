-- Cliente, descripción y fecha de entrega de cada proyecto.
ALTER TABLE project_records ADD COLUMN IF NOT EXISTS client varchar(255);
ALTER TABLE project_records ADD COLUMN IF NOT EXISTS description varchar(1000);
ALTER TABLE project_records ADD COLUMN IF NOT EXISTS due_date date;

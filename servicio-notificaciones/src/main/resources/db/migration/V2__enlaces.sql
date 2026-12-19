-- Enlace a la pantalla relacionada con el aviso (ruta interna de la app).
ALTER TABLE notification_records ADD COLUMN IF NOT EXISTS link varchar(255);

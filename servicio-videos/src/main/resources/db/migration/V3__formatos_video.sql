-- Soporte de múltiples formatos y metadatos técnicos de video (MP4, WEBM, MOV, MKV, AVI).
ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS original_format varchar(16) NOT NULL DEFAULT 'MP4';
ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS mime_type varchar(64) NOT NULL DEFAULT 'video/mp4';
ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS video_codec varchar(32);
ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS width integer;
ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS height integer;

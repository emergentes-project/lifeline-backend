ALTER TABLE consultation_submissions
    ADD COLUMN IF NOT EXISTS requester_phone varchar(30);
ALTER TABLE patients
    ADD COLUMN IF NOT EXISTS phone varchar(30);

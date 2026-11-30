ALTER TABLE patients ADD COLUMN IF NOT EXISTS allergies text;
ALTER TABLE patients ADD COLUMN IF NOT EXISTS blood_type varchar(3);
ALTER TABLE patients ADD COLUMN IF NOT EXISTS family_contacts jsonb NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE patients ADD CONSTRAINT patients_blood_type_ck
    CHECK (blood_type IS NULL OR blood_type IN ('A+','A-','B+','B-','AB+','AB-','O+','O-'))
    NOT VALID;
ALTER TABLE patients VALIDATE CONSTRAINT patients_blood_type_ck;

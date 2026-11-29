CREATE TABLE roles (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    code varchar(32) NOT NULL UNIQUE CHECK (code IN ('CIT1','MED2')),
    name varchar(80) NOT NULL UNIQUE CHECK (name IN ('CITIZEN','MEDICAL_PROFESSIONAL'))
);
CREATE TABLE users (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    role_id uuid NOT NULL REFERENCES roles(id), email varchar(254) NOT NULL UNIQUE,
    password varchar(255) NOT NULL, first_name varchar(100) NOT NULL,
    last_name varchar(100) NOT NULL, phone varchar(30)
);
CREATE TABLE citizen_profiles (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    user_id uuid NOT NULL UNIQUE REFERENCES users(id), date_of_birth date NOT NULL,
    city varchar(120) NOT NULL, district varchar(120) NOT NULL, address text NOT NULL,
    pre_existing_conditions text, allergies text,
    emergency_contact_name varchar(200), emergency_contact_phone varchar(30)
);
CREATE TABLE medical_profiles (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    user_id uuid NOT NULL UNIQUE REFERENCES users(id), professional_category varchar(40) NOT NULL,
    professional_license_number varchar(80) NOT NULL, specialty varchar(120),
    verification_status varchar(20) NOT NULL, verified_at timestamp(6)
);
CREATE TABLE consultation_submissions (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    mobile_consultation_id uuid NOT NULL UNIQUE, citizen_user_id uuid, input_text text,
    photo_storage_key text, help_requested boolean NOT NULL,
    consultation_recorded_at timestamp(6) NOT NULL, received_at timestamp(6) NOT NULL,
    idempotency_key uuid NOT NULL UNIQUE
);
CREATE TABLE patients (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    consultation_id uuid NOT NULL UNIQUE REFERENCES consultation_submissions(id),
    name varchar(150), age_years integer, location_description text, province varchar(120),
    latitude numeric(9,6), longitude numeric(9,6)
);
CREATE TABLE consultation_answers (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    consultation_id uuid NOT NULL UNIQUE REFERENCES consultation_submissions(id),
    guidance_text text, guidance_status varchar(20) NOT NULL,
    preliminary_priority varchar(16), professional_help_recommended boolean NOT NULL,
    source_references jsonb
);
CREATE TABLE cases (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    consultation_id uuid NOT NULL UNIQUE REFERENCES consultation_submissions(id),
    status varchar(20) NOT NULL, observation text, closed_at timestamp(6)
);
CREATE TABLE assignations (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    case_id uuid NOT NULL REFERENCES cases(id), professional_user_id uuid NOT NULL,
    assigned_at timestamp(6) NOT NULL, closed_at timestamp(6)
);
CREATE TABLE case_status_histories (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    case_id uuid NOT NULL REFERENCES cases(id), from_status varchar(20), to_status varchar(20) NOT NULL,
    actor_type varchar(16) NOT NULL, user_id uuid, occurred_at timestamp(6) NOT NULL
);
CREATE TABLE outbox_events (
    id uuid PRIMARY KEY, created_at timestamp(6) NOT NULL, updated_at timestamp(6) NOT NULL,
    aggregate_id uuid NOT NULL, event_type varchar(80) NOT NULL, payload jsonb NOT NULL,
    status varchar(16) NOT NULL, attempts integer NOT NULL, next_attempt_at timestamp(6),
    published_at timestamp(6)
);
CREATE TABLE revoked_access_tokens (
    token_hash varchar(64) PRIMARY KEY, expires_at timestamp(6) with time zone NOT NULL
);
ALTER TABLE roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE users ENABLE ROW LEVEL SECURITY;
ALTER TABLE citizen_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE medical_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE consultation_submissions ENABLE ROW LEVEL SECURITY;
ALTER TABLE patients ENABLE ROW LEVEL SECURITY;
ALTER TABLE consultation_answers ENABLE ROW LEVEL SECURITY;
ALTER TABLE cases ENABLE ROW LEVEL SECURITY;
ALTER TABLE assignations ENABLE ROW LEVEL SECURITY;
ALTER TABLE case_status_histories ENABLE ROW LEVEL SECURITY;
ALTER TABLE outbox_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE revoked_access_tokens ENABLE ROW LEVEL SECURITY;

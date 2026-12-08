CREATE TABLE employees (
 id UUID PRIMARY KEY, name VARCHAR(120) NOT NULL, email VARCHAR(254) NOT NULL UNIQUE,
 password_hash VARCHAR(100) NOT NULL, role VARCHAR(30) NOT NULL CHECK(role IN ('EMPLOYEE','MANAGER','SENIOR_MANAGER','ADMIN')),
 manager_id UUID REFERENCES employees(id), active BOOLEAN NOT NULL DEFAULT TRUE,
 CHECK(manager_id IS NULL OR manager_id <> id)
);
CREATE TABLE review_cycles (
 id UUID PRIMARY KEY, name VARCHAR(120) NOT NULL UNIQUE, starts_on DATE NOT NULL, ends_on DATE NOT NULL,
 CHECK(ends_on >= starts_on)
);
CREATE TABLE assessments (
 id UUID PRIMARY KEY, employee_id UUID NOT NULL REFERENCES employees(id), cycle_id UUID NOT NULL REFERENCES review_cycles(id),
 manager_id UUID NOT NULL REFERENCES employees(id), senior_id UUID NOT NULL REFERENCES employees(id),
 status VARCHAR(30) NOT NULL CHECK(status IN ('DRAFT','MANAGER_REVIEW','RETURNED','SENIOR_REVIEW','COMPLETED')),
 summary TEXT NOT NULL DEFAULT '', manager_feedback TEXT NOT NULL DEFAULT '', manager_rating INTEGER,
 senior_feedback TEXT NOT NULL DEFAULT '', senior_rating INTEGER,
 version BIGINT NOT NULL DEFAULT 0, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(employee_id,cycle_id), CHECK(manager_rating BETWEEN 1 AND 5), CHECK(senior_rating BETWEEN 1 AND 5),
 CHECK(employee_id <> manager_id AND employee_id <> senior_id AND manager_id <> senior_id)
);
CREATE TABLE goals (
 id UUID PRIMARY KEY, assessment_id UUID NOT NULL REFERENCES assessments(id) ON DELETE CASCADE,
 title VARCHAR(200) NOT NULL, description TEXT NOT NULL, progress INTEGER NOT NULL CHECK(progress BETWEEN 0 AND 100)
);
CREATE TABLE audit_events (
 id BIGSERIAL PRIMARY KEY, assessment_id UUID NOT NULL REFERENCES assessments(id), actor_id UUID NOT NULL REFERENCES employees(id),
 action VARCHAR(40) NOT NULL, from_status VARCHAR(30), to_status VARCHAR(30) NOT NULL, version BIGINT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE command_receipts (
 assessment_id UUID NOT NULL REFERENCES assessments(id), actor_id UUID NOT NULL REFERENCES employees(id),
 command_key VARCHAR(100) NOT NULL, fingerprint TEXT NOT NULL, response_json TEXT NOT NULL,
 PRIMARY KEY(assessment_id,actor_id,command_key)
);
CREATE TABLE workflow_outbox (
 id BIGSERIAL PRIMARY KEY, assessment_id UUID NOT NULL REFERENCES assessments(id), version BIGINT NOT NULL,
 status VARCHAR(30) NOT NULL, delivered BOOLEAN NOT NULL DEFAULT FALSE, attempts INTEGER NOT NULL DEFAULT 0,
 last_error VARCHAR(1000), created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE(assessment_id,version)
);
CREATE TABLE notifications (
 notification_key VARCHAR(200) PRIMARY KEY, assessment_id UUID NOT NULL REFERENCES assessments(id),
 recipient VARCHAR(254) NOT NULL, subject VARCHAR(200) NOT NULL, delivered_at TIMESTAMPTZ,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX assessment_manager ON assessments(manager_id,status);
CREATE INDEX assessment_senior ON assessments(senior_id,status);
CREATE INDEX audit_assessment ON audit_events(assessment_id,id);
CREATE INDEX outbox_pending ON workflow_outbox(id) WHERE delivered=FALSE;

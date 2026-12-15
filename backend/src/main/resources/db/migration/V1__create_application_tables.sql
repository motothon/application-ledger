CREATE TABLE applications (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_no VARCHAR NOT NULL,
    applicant_name VARCHAR(100) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    status VARCHAR(20) NOT NULL,
    version BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT applications_application_no_key UNIQUE (application_no),
    CONSTRAINT applications_application_no_format_check CHECK (application_no ~ '^A-[0-9]{6,}$'),
    CONSTRAINT applications_status_check CHECK (
        status IN ('RECEIVED', 'IN_REVIEW', 'APPROVED', 'RETURNED')
    )
);

CREATE TABLE status_histories (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_id BIGINT NOT NULL REFERENCES applications (id),
    from_status VARCHAR(20),
    to_status VARCHAR(20) NOT NULL,
    changed_by VARCHAR(100) NOT NULL,
    reason VARCHAR(500),
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT status_histories_from_status_check CHECK (
        from_status IS NULL
        OR from_status IN ('RECEIVED', 'IN_REVIEW', 'APPROVED', 'RETURNED')
    ),
    CONSTRAINT status_histories_to_status_check CHECK (
        to_status IN ('RECEIVED', 'IN_REVIEW', 'APPROVED', 'RETURNED')
    ),
    CONSTRAINT status_histories_returned_reason_check CHECK (
        to_status <> 'RETURNED'
        OR (
            reason IS NOT NULL
            AND regexp_replace(reason, '\s', '', 'g') <> ''
        )
    )
);
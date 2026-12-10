-- GCC Pulse (ADR-0028, module: pulse): GCC news and events from the daily sweep or shared by people.

CREATE TABLE pulse_item (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    kind           VARCHAR(20)   NOT NULL,
    title          VARCHAR(300)  NOT NULL,
    summary        VARCHAR(1000) NULL,
    company        VARCHAR(200)  NULL,
    city           VARCHAR(80)   NULL,
    happened_on    DATE          NULL,
    event_on       DATE          NULL,
    url            VARCHAR(1000) NULL,
    url_hash       CHAR(64)      NULL,
    title_hash     CHAR(64)      NOT NULL,
    source_name    VARCHAR(200)  NULL,
    why_it_matters VARCHAR(500)  NULL,
    account_id     BIGINT        NULL,
    origin         VARCHAR(10)   NOT NULL,
    shared_by      BIGINT        NULL,
    hidden         BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at     TIMESTAMP(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_pulse_item PRIMARY KEY (id),
    CONSTRAINT fk_pulse_account FOREIGN KEY (account_id) REFERENCES account (id) ON DELETE SET NULL,
    CONSTRAINT fk_pulse_shared_by FOREIGN KEY (shared_by) REFERENCES app_user (id),
    CONSTRAINT ck_pulse_kind CHECK (kind IN ('NEW_CENTRE','EXPANSION','LEADERSHIP','HIRING','EVENT','DEAL','OTHER')),
    CONSTRAINT ck_pulse_origin CHECK (origin IN ('SWEEP','SHARED')),
    CONSTRAINT uq_pulse_url UNIQUE (url_hash),
    CONSTRAINT uq_pulse_title UNIQUE (title_hash)
);
CREATE INDEX ix_pulse_created ON pulse_item (created_at);
CREATE INDEX ix_pulse_city ON pulse_item (city, created_at);

CREATE TABLE pulse_sweep (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    started_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    found      INT          NULL,
    added      INT          NULL,
    error      VARCHAR(500) NULL,
    started_by BIGINT       NULL,
    CONSTRAINT pk_pulse_sweep PRIMARY KEY (id),
    CONSTRAINT fk_pulse_sweep_user FOREIGN KEY (started_by) REFERENCES app_user (id)
);

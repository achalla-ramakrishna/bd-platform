-- Home (ADR-0029): the day's AI read of the dashboard, per person and scope (MINE or TEAM).

CREATE TABLE home_brief (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    day        DATE         NOT NULL,
    scope      VARCHAR(4)   NOT NULL,
    content    JSON         NOT NULL,
    model      VARCHAR(60)  NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT pk_home_brief PRIMARY KEY (id),
    CONSTRAINT fk_home_brief_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_home_brief_scope CHECK (scope IN ('MINE','TEAM'))
);
CREATE INDEX ix_home_brief_day ON home_brief (user_id, day, scope, id);

-- New lead (ADR-0027): where each opportunity came from, so the team can see which channels bring business.

ALTER TABLE opportunity
    ADD COLUMN lead_source        VARCHAR(20)  NULL,
    ADD COLUMN lead_source_detail VARCHAR(200) NULL,
    ADD CONSTRAINT ck_opportunity_lead_source CHECK (lead_source IS NULL OR lead_source IN
        ('INBOUND','REFERRAL','LINKEDIN','EVENT','NETWORK','PROSPECTING','SEQUENCE','PARTNER','OTHER'));
CREATE INDEX ix_opportunity_lead_source ON opportunity (lead_source, created_at);

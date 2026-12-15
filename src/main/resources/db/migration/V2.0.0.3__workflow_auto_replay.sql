ALTER TABLE workflow
    ADD COLUMN IF NOT EXISTS nb_days_before_auto_replay INTEGER;

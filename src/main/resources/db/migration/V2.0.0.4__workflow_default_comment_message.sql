ALTER TABLE workflow
    ADD COLUMN IF NOT EXISTS default_comment_message TEXT;

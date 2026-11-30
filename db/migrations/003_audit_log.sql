-- T5.6: audit trail for admin and money actions.
-- Idempotent: safe to run twice. Undo with 003_audit_log.rollback.sql.
-- One row per action, written by the application AFTER the action. A failed audit write is logged and never breaks the action.
-- actor_user_id has no foreign key on purpose: the trail must outlive the account (deleting a user must not erase what they did,
-- or what was done to them). NULL actor = the system (the Premium renewal scheduler).
-- outcome defaults to FAILED so a code path that forgets to set it never reports a success it did not have.
-- metadata is a small JSON object (ids, field names, before/after of non-personal values); never passwords, tokens or e-mail addresses.
USE ai_study_hub;
GO

IF OBJECT_ID('dbo.audit_log', 'U') IS NULL
BEGIN
    CREATE TABLE audit_log (
        audit_id BIGINT IDENTITY(1,1) PRIMARY KEY,
        occurred_at DATETIME2 NOT NULL DEFAULT CURRENT_TIMESTAMP,
        actor_user_id INT NULL,
        action VARCHAR(60) NOT NULL,
        target_type VARCHAR(30) NULL,
        target_id VARCHAR(100) NULL,
        outcome VARCHAR(10) NOT NULL DEFAULT 'FAILED',
        request_id VARCHAR(64) NULL,
        metadata NVARCHAR(MAX) NULL,
        CONSTRAINT CK_audit_log_outcome CHECK (outcome IN ('SUCCESS', 'FAILED'))
    );
    CREATE INDEX IX_audit_log_occurred ON audit_log(occurred_at DESC);
    CREATE INDEX IX_audit_log_actor ON audit_log(actor_user_id, occurred_at DESC);
    CREATE INDEX IX_audit_log_target ON audit_log(target_type, target_id);
    PRINT 'created audit_log';
END
ELSE
    PRINT 'audit_log already exists';
GO

SELECT COUNT(*) AS audit_log_rows FROM audit_log;
GO

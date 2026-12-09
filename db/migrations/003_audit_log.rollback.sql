-- Undo 003_audit_log.sql (DROPS THE WHOLE AUDIT TRAIL; export it first if you want to keep it).
USE ai_study_hub;
GO
IF OBJECT_ID('dbo.audit_log', 'U') IS NOT NULL
BEGIN
    DROP TABLE audit_log;
    PRINT 'dropped audit_log';
END
GO

-- Undo 002_unique_names.sql: drops the three constraints and the helper columns.
-- The folders / documents it renamed and the duplicate friendships it deleted are NOT restored.
USE ai_study_hub;
GO
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_folders_user_parent_name' AND object_id = OBJECT_ID('dbo.folders'))
    ALTER TABLE folders DROP CONSTRAINT UQ_folders_user_parent_name;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_documents_user_folder_title' AND object_id = OBJECT_ID('dbo.documents'))
    ALTER TABLE documents DROP CONSTRAINT UQ_documents_user_folder_title;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_friendships_pair' AND object_id = OBJECT_ID('dbo.friendships'))
    ALTER TABLE friendships DROP CONSTRAINT UQ_friendships_pair;
IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'IX_document_reports_reporter_doc' AND object_id = OBJECT_ID('dbo.document_reports'))
    DROP INDEX IX_document_reports_reporter_doc ON document_reports;
IF COL_LENGTH('dbo.friendships', 'pair_low') IS NOT NULL
    ALTER TABLE friendships DROP COLUMN pair_low;
IF COL_LENGTH('dbo.friendships', 'pair_high') IS NOT NULL
    ALTER TABLE friendships DROP COLUMN pair_high;
PRINT 'dropped the T4.6 constraints';
GO

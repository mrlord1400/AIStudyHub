-- T4.6 (F-25): named uniqueness constraints, so two concurrent requests cannot both create the same folder name,
-- document title or friendship pair. Idempotent: safe to run twice. Undo with 002_unique_names.rollback.sql
-- (the renames and deleted duplicate friendships below are NOT undone).
--
-- RUN 002_unique_names_report.sql FIRST and read it: this script renames duplicate folders / documents and DELETES
-- duplicate friendship rows before it creates the constraints.
--
-- Notes
--  * In SQL Server a UNIQUE constraint treats NULLs as equal, so one constraint on (user_id, parent_folder_id, folder_name)
--    also covers root folders (parent NULL). Same for documents.folder_id NULL. (D-25: no filtered pair of indexes needed.)
--  * Each section is one transaction. If a duplicate survives the clean-up, the constraint fails and the section rolls back.
--  * Run it with QUOTED_IDENTIFIER ON (SSMS default; with sqlcmd add -I). The script sets it, but the friendships trigger is
--    checked below because a trigger keeps the SET options it was created with, and a table with an indexed computed column
--    rejects writes from a trigger created with QUOTED_IDENTIFIER OFF (error 1934).
USE ai_study_hub;
GO
SET QUOTED_IDENTIFIER ON;
SET ANSI_NULLS ON;
SET XACT_ABORT ON;
GO

-- ------------------------------------------------------------------ folders
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_folders_user_parent_name' AND object_id = OBJECT_ID('dbo.folders'))
BEGIN
    BEGIN TRY
        BEGIN TRANSACTION;
        DECLARE @fRenamed INT = 0, @fN INT = 1, @fPass INT = 0;
        WHILE @fN > 0 AND @fPass < 10  -- a renamed name may itself collide with an existing "<name> (<id>)": go again
        BEGIN
            ;WITH d AS (
                SELECT folder_id, ROW_NUMBER() OVER (PARTITION BY user_id, parent_folder_id, folder_name ORDER BY folder_id) AS rn
                FROM folders
            )
            UPDATE f
            SET folder_name = LEFT(f.folder_name, 100 - LEN(N' (' + CAST(f.folder_id AS NVARCHAR(12)) + N')'))
                              + N' (' + CAST(f.folder_id AS NVARCHAR(12)) + N')'
            FROM folders f JOIN d ON d.folder_id = f.folder_id
            WHERE d.rn > 1;
            SET @fN = @@ROWCOUNT; SET @fRenamed += @fN; SET @fPass += 1;
        END
        ALTER TABLE folders ADD CONSTRAINT UQ_folders_user_parent_name UNIQUE (user_id, parent_folder_id, folder_name);
        COMMIT TRANSACTION;
        PRINT 'folders: renamed ' + CAST(@fRenamed AS VARCHAR(12)) + ' duplicate(s); created UQ_folders_user_parent_name';
    END TRY
    BEGIN CATCH
        IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
        THROW;
    END CATCH
END
ELSE
    PRINT 'UQ_folders_user_parent_name already exists';
GO

-- ---------------------------------------------------------------- documents
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_documents_user_folder_title' AND object_id = OBJECT_ID('dbo.documents'))
BEGIN
    BEGIN TRY
        BEGIN TRANSACTION;
        DECLARE @dRenamed INT = 0, @dN INT = 1, @dPass INT = 0;
        WHILE @dN > 0 AND @dPass < 10
        BEGIN
            ;WITH d AS (
                SELECT document_id, ROW_NUMBER() OVER (PARTITION BY user_id, folder_id, title ORDER BY document_id) AS rn
                FROM documents
            )
            UPDATE x
            SET title = LEFT(x.title, 255 - LEN(N' (' + CAST(x.document_id AS NVARCHAR(12)) + N')'))
                        + N' (' + CAST(x.document_id AS NVARCHAR(12)) + N')'
            FROM documents x JOIN d ON d.document_id = x.document_id
            WHERE d.rn > 1;
            SET @dN = @@ROWCOUNT; SET @dRenamed += @dN; SET @dPass += 1;
        END
        ALTER TABLE documents ADD CONSTRAINT UQ_documents_user_folder_title UNIQUE (user_id, folder_id, title);
        COMMIT TRANSACTION;
        PRINT 'documents: renamed ' + CAST(@dRenamed AS VARCHAR(12)) + ' duplicate(s); created UQ_documents_user_folder_title';
    END TRY
    BEGIN CATCH
        IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
        THROW;
    END CATCH
END
ELSE
    PRINT 'UQ_documents_user_folder_title already exists';
GO

-- --------------------------------------------------------------- friendships
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_friendships_pair' AND object_id = OBJECT_ID('dbo.friendships'))
BEGIN
    BEGIN TRY
        BEGIN TRANSACTION;
        DECLARE @frDeleted INT = 0;
        ;WITH d AS (
            SELECT friendship_id,
                   ROW_NUMBER() OVER (
                       PARTITION BY CASE WHEN requester_id < addressee_id THEN requester_id ELSE addressee_id END,
                                    CASE WHEN requester_id < addressee_id THEN addressee_id ELSE requester_id END
                       ORDER BY CASE status WHEN 'BLOCKED' THEN 0 WHEN 'ACCEPTED' THEN 1 ELSE 2 END, friendship_id) AS rn
            FROM friendships
        )
        DELETE f FROM friendships f JOIN d ON d.friendship_id = f.friendship_id WHERE d.rn > 1;
        SET @frDeleted = @@ROWCOUNT;

        -- recreate the updated_at trigger under the right SET options if it was created without them
        DECLARE @trg NVARCHAR(MAX) = OBJECT_DEFINITION(OBJECT_ID('dbo.trg_friendships_updated_at'));
        IF @trg IS NOT NULL AND OBJECTPROPERTY(OBJECT_ID('dbo.trg_friendships_updated_at'), 'ExecIsQuotedIdentOn') = 0
        BEGIN
            DROP TRIGGER dbo.trg_friendships_updated_at;
            EXEC(@trg);  -- runs with this session's QUOTED_IDENTIFIER ON
            PRINT 'recreated trg_friendships_updated_at with QUOTED_IDENTIFIER ON';
        END

        IF COL_LENGTH('dbo.friendships', 'pair_low') IS NULL
            EXEC('ALTER TABLE friendships ADD
                    pair_low  AS (CASE WHEN requester_id < addressee_id THEN requester_id ELSE addressee_id END) PERSISTED,
                    pair_high AS (CASE WHEN requester_id < addressee_id THEN addressee_id ELSE requester_id END) PERSISTED');
        EXEC('ALTER TABLE friendships ADD CONSTRAINT UQ_friendships_pair UNIQUE (pair_low, pair_high)');
        COMMIT TRANSACTION;
        PRINT 'friendships: deleted ' + CAST(@frDeleted AS VARCHAR(12)) + ' duplicate(s); created UQ_friendships_pair';
    END TRY
    BEGIN CATCH
        IF @@TRANCOUNT > 0 ROLLBACK TRANSACTION;
        THROW;
    END CATCH
END
ELSE
    PRINT 'UQ_friendships_pair already exists';
GO

SELECT (SELECT COUNT(*) FROM sys.indexes WHERE name = 'UQ_folders_user_parent_name') AS folders_constraint,
       (SELECT COUNT(*) FROM sys.indexes WHERE name = 'UQ_documents_user_folder_title') AS documents_constraint,
       (SELECT COUNT(*) FROM sys.indexes WHERE name = 'UQ_friendships_pair') AS friendships_constraint;
GO

-- ----------------------------------------------------- document_reports index
-- ReportService.createReport checks "no PENDING report by this user on this document" (NOT EXISTS) while it holds the document row:
-- without an index that is a full scan that can also wait on unrelated uncommitted report rows.
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'IX_document_reports_reporter_doc' AND object_id = OBJECT_ID('dbo.document_reports'))
BEGIN
    CREATE INDEX IX_document_reports_reporter_doc ON document_reports (reporter_id, document_id, status);
    PRINT 'created IX_document_reports_reporter_doc';
END
GO

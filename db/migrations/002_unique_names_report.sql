-- T4.6 dry run for 002_unique_names.sql: READ-ONLY. Lists what the migration would rename or delete. Run it first.
-- Nothing is written. "keep" rows stay as they are; "rename" / "delete" rows are the ones 002 changes.
USE ai_study_hub;
GO

PRINT '== folders: same (user, parent folder, name). The lowest folder_id keeps its name, the others become "<name> (<folder_id>)"';
;WITH d AS (
    SELECT folder_id, user_id, parent_folder_id, folder_name,
           ROW_NUMBER() OVER (PARTITION BY user_id, parent_folder_id, folder_name ORDER BY folder_id) AS rn,
           COUNT(*)     OVER (PARTITION BY user_id, parent_folder_id, folder_name) AS group_size
    FROM folders
)
SELECT CASE WHEN rn = 1 THEN 'keep' ELSE 'rename' END AS action, user_id, parent_folder_id, folder_id, folder_name
FROM d WHERE group_size > 1 ORDER BY user_id, parent_folder_id, folder_name, folder_id;
GO

PRINT '== documents: same (user, folder, title). The lowest document_id keeps its title, the others become "<title> (<document_id>)"';
;WITH d AS (
    SELECT document_id, user_id, folder_id, title,
           ROW_NUMBER() OVER (PARTITION BY user_id, folder_id, title ORDER BY document_id) AS rn,
           COUNT(*)     OVER (PARTITION BY user_id, folder_id, title) AS group_size
    FROM documents
)
SELECT CASE WHEN rn = 1 THEN 'keep' ELSE 'rename' END AS action, user_id, folder_id, document_id, title
FROM d WHERE group_size > 1 ORDER BY user_id, folder_id, title, document_id;
GO

PRINT '== friendships: A->B and B->A both present. One row per pair is kept (BLOCKED first, then ACCEPTED, then PENDING; lowest id on a tie), the others are DELETED';
;WITH d AS (
    SELECT friendship_id, requester_id, addressee_id, status, blocker_id,
           ROW_NUMBER() OVER (
               PARTITION BY CASE WHEN requester_id < addressee_id THEN requester_id ELSE addressee_id END,
                            CASE WHEN requester_id < addressee_id THEN addressee_id ELSE requester_id END
               ORDER BY CASE status WHEN 'BLOCKED' THEN 0 WHEN 'ACCEPTED' THEN 1 ELSE 2 END, friendship_id) AS rn,
           COUNT(*) OVER (
               PARTITION BY CASE WHEN requester_id < addressee_id THEN requester_id ELSE addressee_id END,
                            CASE WHEN requester_id < addressee_id THEN addressee_id ELSE requester_id END) AS group_size
    FROM friendships
)
SELECT CASE WHEN rn = 1 THEN 'keep' ELSE 'delete' END AS action, friendship_id, requester_id, addressee_id, status, blocker_id
FROM d WHERE group_size > 1 ORDER BY requester_id, addressee_id, rn;
GO

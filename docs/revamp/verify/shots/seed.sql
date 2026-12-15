SET NOCOUNT ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_NULLS ON;

IF (SELECT COUNT(*) FROM users) <> 2
    THROW 50000, 'expected exactly the two dev-seeded users', 1;

DECLARE @student INT = (SELECT user_id FROM users WHERE email = 'user@gmail.com');
DECLARE @admin INT = (SELECT user_id FROM users WHERE email = 'admin@gmail.com');
DECLARE @hash NVARCHAR(255) = (SELECT password_hash FROM users WHERE email = 'user@gmail.com');

IF @student <> 1 OR @admin <> 2
    THROW 50000, 'expected student id 1 and admin id 2', 1;

UPDATE users SET balance = 250000, created_at = '2026-01-10T08:00:00' WHERE user_id = @student;
UPDATE users SET created_at = '2026-01-05T08:00:00' WHERE user_id = @admin;

INSERT INTO users (username, email, password_hash, role, tier_id, balance, status, expires_at, created_at) VALUES
(N'friend_one', 'friend@example.test', @hash, 'STUDENT', 2, 0, 'ACTIVE', NULL, '2026-01-12T08:00:00'),
(N'stranger', 'stranger@example.test', @hash, 'STUDENT', 2, 0, 'ACTIVE', NULL, '2026-01-13T08:00:00'),
(N'requester', 'requester@example.test', @hash, 'STUDENT', 2, 0, 'ACTIVE', NULL, '2026-01-14T08:00:00'),
(N'blocked_one', 'blocked@example.test', @hash, 'STUDENT', 2, 0, 'ACTIVE', NULL, '2026-01-15T08:00:00'),
(N'banned_user', 'banned@example.test', @hash, 'STUDENT', 2, 0, 'BANNED', NULL, '2026-01-16T08:00:00'),
(N'premium_user', 'premium@example.test', @hash, 'STUDENT', 3, 500000, 'ACTIVE', '2027-06-01T00:00:00', '2026-01-17T08:00:00');

INSERT INTO folders (user_id, parent_folder_id, folder_name, sharing_permission, created_at) VALUES
(1, NULL, N'Toán cao cấp', 'PRIVATE', '2026-02-01T09:00:00');
INSERT INTO folders (user_id, parent_folder_id, folder_name, sharing_permission, created_at) VALUES
(1, 1, N'Chương 1 - Giới hạn', 'PRIVATE', '2026-02-02T09:00:00');
INSERT INTO folders (user_id, parent_folder_id, folder_name, sharing_permission, created_at) VALUES
(1, NULL, N'Lập trình Java', 'PRIVATE', '2026-02-03T09:00:00');

INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, share_link_token, created_at) VALUES
(1, 1, N'Ghi chú giải tích', 'txt', '1/00000000-0000-4000-8000-000000000001.txt', 0.01, 'READY', 'PRIVATE', 'seed-token-1', '2026-03-01T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, share_link_token, created_at) VALUES
(1, 2, N'Tóm tắt giới hạn', 'md', '1/00000000-0000-4000-8000-000000000002.md', 0.01, 'READY', 'PUBLIC', 'seed-token-2', '2026-03-02T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, share_link_token, created_at) VALUES
(1, 3, N'Bài tập Java', 'txt', '1/00000000-0000-4000-8000-000000000003.txt', 0.01, 'READY', 'FRIENDS_ONLY', 'seed-token-3', '2026-03-03T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, share_link_token, created_at) VALUES
(1, NULL, N'Danh sách việc cần làm', 'txt', '1/00000000-0000-4000-8000-000000000004.txt', 0.01, 'READY', 'PRIVATE', 'seed-token-4', '2026-03-04T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, share_link_token, created_at) VALUES
(3, NULL, N'Đề cương Cơ sở dữ liệu', 'md', '3/00000000-0000-4000-8000-000000000005.md', 0.01, 'READY', 'PUBLIC', 'seed-token-5', '2026-03-05T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, share_link_token, created_at) VALUES
(4, NULL, N'Slide Mạng máy tính', 'txt', '4/00000000-0000-4000-8000-000000000006.txt', 0.01, 'READY', 'PUBLIC', 'seed-token-6', '2026-03-06T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, share_link_token, created_at) VALUES
(3, NULL, N'Tài liệu chỉ bạn bè', 'txt', '3/00000000-0000-4000-8000-000000000007.txt', 0.01, 'READY', 'FRIENDS_ONLY', 'seed-token-7', '2026-03-07T09:30:00');
INSERT INTO documents (user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, ai_parsing_status, sharing_permission, share_link_token, created_at) VALUES
(4, NULL, N'Tài liệu thứ hai', 'md', '4/00000000-0000-4000-8000-000000000008.md', 0.01, 'READY', 'PUBLIC', 'seed-token-8', '2026-03-08T09:30:00');

IF (SELECT title FROM documents WHERE document_id = 6) <> N'Slide Mạng máy tính'
    THROW 50000, 'document ids are not in the expected order', 1;
IF (SELECT folder_name FROM folders WHERE folder_id = 3) <> N'Lập trình Java'
    THROW 50000, 'folder ids are not in the expected order', 1;

INSERT INTO document_extracted_text (document_id, extracted_text, created_at) VALUES
(1, N'Ghi chú mẫu cho ảnh chụp màn hình.', '2026-03-01T09:31:00'),
(2, N'Tóm tắt mẫu về giới hạn của hàm số.', '2026-03-02T09:31:00');

INSERT INTO bookmarks (user_id, document_id, created_at) VALUES (1, 5, '2026-03-09T10:00:00');
UPDATE documents SET bookmark_count = 1 WHERE document_id = 5;

INSERT INTO friendships (requester_id, addressee_id, status, blocker_id, created_at) VALUES
(3, 1, 'ACCEPTED', NULL, '2026-02-10T10:00:00'),
(5, 1, 'PENDING', NULL, '2026-02-11T10:00:00'),
(1, 6, 'BLOCKED', 1, '2026-02-12T10:00:00');

INSERT INTO chat_sessions (session_name, user_id, created_at, is_pinned) VALUES
(N'Ôn tập giải tích', 1, '2026-03-10T11:00:00', 1);
INSERT INTO chat_sessions (session_name, user_id, created_at, is_pinned) VALUES
(N'Câu hỏi về Java', 1, '2026-03-11T11:00:00', 0);

INSERT INTO chat_messages (session_id, sender, message_content, display, created_at) VALUES
(1, 'USER', N'Giải thích giới hạn của hàm số.', 1, '2026-03-10T11:01:00'),
(1, 'BOT', N'**Giới hạn** của hàm số mô tả giá trị mà hàm tiến tới.' + CHAR(10) + CHAR(10) + N'- Giới hạn trái' + CHAR(10) + N'- Giới hạn phải', 1, '2026-03-10T11:01:30');

INSERT INTO transactions (user_id, amount, type, status, started_at, completed_at) VALUES
(1, 100000, 'DEPOSIT', 'SUCCESS', '2026-02-20T10:00:00', '2026-02-20T10:05:00'),
(1, 50000, 'DEPOSIT', 'PENDING', '2026-03-12T10:00:00', NULL),
(1, -99000, 'WITHDRAW', 'SUCCESS', '2026-02-25T10:00:00', '2026-02-25T10:00:00'),
(8, 200000, 'DEPOSIT', 'PROCESSING', '2026-03-13T10:00:00', NULL);

INSERT INTO document_reports (document_id, reporter_id, reason_code, additional_details, status, created_at) VALUES
(6, 1, 'SPAM', N'Nội dung quảng cáo', 'PENDING', '2026-03-14T10:00:00');
UPDATE documents SET total_report_score = 1.0 WHERE document_id = 6;

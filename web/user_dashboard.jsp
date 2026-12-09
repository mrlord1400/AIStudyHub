<%@page import="Model.DTO.User"%>
<%@page import="Model.DAO.UserDAO"%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8"%>
<%@ page import="Model.DTO.Document" %>
<%@ page import="Model.DAO.DocumentDAO" %>
<%@ page import="Model.DTO.Folder" %>
<%@ page import="Model.DAO.FolderDAO" %>
<%@ page import="Model.DTO.Subscription" %>
<%@ page import="Model.DAO.SubscriptionDAO" %>
<%@ page import="java.util.List" %>
<%@ page import="java.util.ArrayList" %>
<%@ page import="java.time.format.DateTimeFormatter" %>
<%!
    // Hàm tìm ngược tất cả các ID thư mục tổ tiên để biết những nhánh nào cần mở rộng
    public List<Integer> getActivePathIds(Integer currentFolderId, List<Folder> allFolders) {
        List<Integer> pathIds = new ArrayList<>();
        if (currentFolderId == null || allFolders == null) {
            return pathIds;
        }

        Integer checkId = currentFolderId;
        while (checkId != null) {
            pathIds.add(checkId);
            Integer nextParentId = null;
            for (Folder f : allFolders) {
                if (f.getFolderId() == checkId) {
                    nextParentId = f.getParentFolderId();
                    break;
                }
            }
            checkId = nextParentId;
        }
        return pathIds;
    }

    // Hàm đệ quy thông minh: Chỉ hiển thị nội dung bên trong nếu thư mục cha (parentId) đang được mở rộng
    public void renderTree(JspWriter out, List<Folder> allFolders, List<Document> allDocs, Integer parentId, Integer currentFolderId, List<Integer> activePathIds, String contextPath) throws Exception {
        if (allFolders == null) {
            return;
        }

        // 1. QUÉT VÀ HIỂN THỊ FOLDER
        for (Folder f : allFolders) {
            boolean isChild = (parentId == null && f.getParentFolderId() == null)
                    || (parentId != null && f.getParentFolderId() != null && f.getParentFolderId().equals(parentId));

            if (isChild) {
                boolean isCurrent = currentFolderId != null && currentFolderId.equals(f.getFolderId());
                String activeClass = isCurrent
                        ? "bg-indigo-50 text-indigo-600 dark:bg-indigo-950/40 dark:text-indigo-400 font-semibold"
                        : "text-gray-600 hover:bg-gray-50 dark:text-gray-300 dark:hover:bg-gray-700/60";

                out.print("<div class='space-y-1'>");
                out.print("  <a href='" + contextPath + "/FolderController?action=viewFolder&folderId=" + f.getFolderId() + "' class='flex items-center space-x-2 px-2.5 py-1.5 rounded-xl text-sm font-medium transition-colors " + activeClass + "'>");
                out.print("    <svg class='w-4 h-4 text-amber-500 flex-shrink-0' fill='currentColor' viewBox='0 0 20 20'><path d='M2 6a2 2 0 012-2h5l2 2h5a2 2 0 012 2v6a2 2 0 01-2 2H4a2 2 0 01-2-2V6z'></path></svg>");
                out.print("    <span class='truncate flex-1'>" + Utils.Html.esc(f.getFolderName()) + "</span>");
                out.print("  </a>");

                if (activePathIds != null && activePathIds.contains(f.getFolderId())) {
                    out.print("  <div class='pl-4 border-l border-gray-100 dark:border-gray-700 space-y-1'>");
                    renderTree(out, allFolders, allDocs, f.getFolderId(), currentFolderId, activePathIds, contextPath);
                    out.print("  </div>");
                }
                out.print("</div>");
            }
        }

        // 2. QUÉT VÀ HIỂN THỊ DOCUMENT THUỘC THƯ MỤC NÀY
        if (allDocs != null) {
            for (Document doc : allDocs) {
                boolean isFileInFolder = (parentId == null && doc.getFolderId() == null)
                        || (parentId != null && doc.getFolderId() != null && doc.getFolderId().equals(parentId));

                if (isFileInFolder) {
                    out.print("<div class='space-y-0.5'>");
                    out.print("  <button onclick=\"window.open('" + contextPath + "/DocumentController?action=viewPage&docId=" + doc.getDocumentId() + "', '_blank')\" class='w-full flex items-center space-x-2 px-2.5 py-1 text-xs text-gray-500 hover:text-indigo-600 hover:bg-gray-50 dark:text-gray-400 dark:hover:text-indigo-400 dark:hover:bg-gray-700/40 transition-colors text-left rounded-lg'>");
                    out.print("    <svg class='w-3.5 h-3.5 text-gray-400 dark:text-gray-500 flex-shrink-0' fill='none' stroke='currentColor' stroke-width='2' viewBox='0 0 24 24'><path d='M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z'></path></svg>");
                    out.print("    <span class='truncate flex-1'>" + Utils.Html.esc(doc.getTitle()) + "</span>");
                    out.print("  </button>");
                    out.print("</div>");
                }
            }
        }
    }

// Lấy toàn bộ ID của thư mục con, cháu, chắt...
    public List<Integer> getAllSubFolderIds(Integer parentId, List<Folder> allFolders) {
        List<Integer> ids = new ArrayList<>();
        if (parentId == null) {
            return ids;
        }
        ids.add(parentId);

        if (allFolders != null) {
            for (Folder f : allFolders) {
                if (f.getParentFolderId() != null && f.getParentFolderId().equals(parentId)) {
                    ids.addAll(getAllSubFolderIds(f.getFolderId(), allFolders));
                }
            }
        }
        return ids;
    }

    // Đếm đệ quy tổng số Document bên trong nhánh thư mục
    public int getRecursiveDocCount(Integer folderId, List<Folder> allFolders, List<Document> allDocs) {
        if (allDocs == null || allDocs.isEmpty()) {
            return 0;
        }
        List<Integer> familyIds = getAllSubFolderIds(folderId, allFolders);
        int count = 0;
        for (Document doc : allDocs) {
            if (doc.getFolderId() != null && familyIds.contains(doc.getFolderId())) {
                count++;
            }
        }
        return count;
    }

    // Tính đệ quy tổng dung lượng (MB) bên trong nhánh thư mục
    public double getRecursiveSizeMb(Integer folderId, List<Folder> allFolders, List<Document> allDocs) {
        if (allDocs == null || allDocs.isEmpty()) {
            return 0.0;
        }
        List<Integer> familyIds = getAllSubFolderIds(folderId, allFolders);
        double totalSize = 0.0;
        for (Document doc : allDocs) {
            if (doc.getFolderId() != null && familyIds.contains(doc.getFolderId())) {
                totalSize += doc.getFileSizeMb();
            }
        }
        return totalSize;
    }
%>
<%
    // 1. Kiểm tra trạng thái đăng nhập của người dùng
    HttpSession userSession = request.getSession(false);
    if (userSession == null || userSession.getAttribute("userId") == null) {
        response.sendRedirect(request.getContextPath() + "/login.jsp");
        return;
    }

    Integer userId = (Integer) userSession.getAttribute("userId");
    String username = (String) userSession.getAttribute("username");
    String role = (String) userSession.getAttribute("role");

    // 🔥 SỬA LỖI TẠI ĐÂY: Lấy tierId từ Session như cũ cho an toàn tuyệt đối
    Integer tierId = (Integer) userSession.getAttribute("tierId");

    if (role == null || !"ADMIN".equalsIgnoreCase(role.trim())) {
        role = "STUDENT";
    } else {
        role = "ADMIN";
    }

    // 2. Lấy thông tin User
    UserDAO dao = new UserDAO();
    int userBalance = 0;
    if (userId != null) {
        User user = dao.getUserById((int) userId);
        if (user != null) {
            userBalance = user.getBalance();
            // Đã xóa phần gọi getTierId() dễ gây sập Web
        }
    }

    if (tierId == null || tierId < Model.DTO.Tier.FREE) {
        tierId = Model.DTO.Tier.FREE; // Mặc định gói Free
    }
    boolean isPremiumUser = (tierId >= Model.DTO.Tier.PREMIUM);

    // 3. Kéo thông số cấu hình gói (Subscriptions) ĐỘNG TỪ DB
    SubscriptionDAO subDao = new SubscriptionDAO();
    Subscription currentSub = null;

    List<Subscription> allSubs = subDao.getAllSubscriptions();
    if (allSubs != null) {
        for (Subscription s : allSubs) {
            if (s.getTierId() == tierId) {
                currentSub = s;
                break;
            }
        }
    }

    // 4. Fallback Cứu Hộ: Giá trị mặc định nếu Database sập hoặc rỗng
    long limitUploadMb = 50;
    double maxStorageGb = 5.0;
    String tierNameDisplay = "CƠ BẢN";

    if (currentSub != null) {
        limitUploadMb = currentSub.getMaxStorageMb();
        maxStorageGb = currentSub.getTotalStorageMb() / 1024.0;
        tierNameDisplay = currentSub.getTierName().toUpperCase();
    }
    long maxUploadSizeBytes = limitUploadMb * 1024 * 1024;

    // 5. Tiếp nhận dữ liệu thư mục & tài liệu
    FolderDAO folderDao = new FolderDAO();
    DocumentDAO docDao = new DocumentDAO();

    List<Folder> allFolders = (List<Folder>) request.getAttribute("allFolders");
    List<Folder> childFolders = (List<Folder>) request.getAttribute("childFolders");
    List<Document> myDocuments = (List<Document>) request.getAttribute("documents");
    Integer currentFolderId = (Integer) request.getAttribute("currentFolderId");
    Folder currentFolder = (Folder) request.getAttribute("currentFolder");

    if (allFolders == null) {
        allFolders = folderDao.getAllFoldersByUserId(userId);
        childFolders = folderDao.getChildFolders(userId, currentFolderId);
        myDocuments = docDao.getDocumentsByFolder(userId, currentFolderId);
        if (currentFolderId != null) {
            currentFolder = folderDao.getFolderById(currentFolderId);
        }
    }

    // 6. Tính toán dung lượng lưu trữ đang xài
    List<Document> allDocs = docDao.getDocumentsByUserId(userId);
    double totalSizeMb = 0.0;
    if (allDocs != null) {
        for (Document doc : allDocs) {
            totalSizeMb += doc.getFileSizeMb();
        }
    }
    double totalSizeGb = totalSizeMb / 1024.0;

    // 🔥 SỬA LỖI TẠI ĐÂY: Rào thêm vụ chia cho 0 lỡ Admin vô tình cấu hình maxStorage = 0
    double storagePercent = maxStorageGb > 0 ? (totalSizeGb / maxStorageGb) * 100.0 : 100.0;
    if (storagePercent > 100) {
        storagePercent = 100;
    }
%>
<!DOCTYPE html>
<html lang="vi" class="dark">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>Tài liệu của tôi - AI Study Hub</title>

        <script src="https://cdn.tailwindcss.com"></script>
        <script src="<%= request.getContextPath()%>/js/security.js"></script>
        <script>
            tailwind.config = {
                darkMode: 'class'
            }
        </script>
        <link rel="preconnect" href="https://fonts.googleapis.com">
        <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
        <link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700&display=swap" rel="stylesheet">

        <style type="text/tailwindcss">
            html.dark .page-body {
                background-color: #111827;
                color: #f3f4f6;
            }
            html.dark .sidebar {
                background-color: #1f2937;
                border-color: #374151;
            }
            html.dark .brand-text {
                color: #ffffff;
            }
            html.dark .nav-link {
                color: #d1d5db;
            }
            html.dark .nav-link:hover {
                background-color: #374151;
            }
            html.dark .nav-link-active {
                background-color: rgba(49, 46, 129, 0.6);
                color: #818cf8;
            }
            html.dark .user-name {
                color: #ffffff;
            }
            html.dark .user-profile-link:hover {
                background-color: #374151;
            }
            html.dark .logout-btn {
                color: #9ca3af;
            }
            html.dark .logout-btn:hover {
                background-color: rgba(127, 29, 29, 0.3);
                color: #f87171;
            }
            html.dark .btn-secondary {
                background-color: #1f2937;
                border-color: #374151;
                color: #e5e7eb;
            }
            html.dark .btn-secondary:hover {
                background-color: #374151;
            }
            html.dark .file-card {
                background-color: #1f2937;
                border-color: #374151;
            }
            html.dark .file-title {
                color: #f3f4f6;
            }
            html.dark .empty-state-box {
                background-color: #1f2937 !important;
                border-color: #374151 !important;
            }
            html.dark .empty-state-icon {
                background-color: #374151 !important;
                color: #d1d5db !important;
            }
            html.dark .empty-state-text {
                color: #9ca3af !important;
            }
            html.dark #welcomeModal > div {
                background-color: #1f2937 !important;
                border-color: #374151 !important;
            }
            html.dark #welcomeModal h2 {
                color: #ffffff !important;
            }
            html.dark #welcomeModal p {
                color: #9ca3af !important;
            }
            html.dark #welcomeModal h4 {
                color: #e5e7eb !important;
            }
            html.dark #welcomeModal span {
                color: #9ca3af !important;
            }
            html.dark #welcomeModal .bg-gray-50 {
                background-color: #2d3748 !important;
            }
            html.dark #welcomeModal .text-gray-800 {
                color: #f3f4f6 !important;
            }
            html.dark #welcomeModal .text-gray-500 {
                color: #cbd5e0 !important;
            }
            html.dark #createFolderModal > div {
                background-color: #1f2937;
                color: #ffffff;
            }
            html.dark #createFolderModal input {
                background-color: #374151;
                border-color: #4b5563;
                color: #ffffff;
            }
            html.dark #fileViewerModal > div {
                background-color: #1f2937;
            }
            html.dark #modalFileTitle {
                color: #ffffff;
            }

            @layer components {
                .page-body {
                    @apply flex min-h-screen w-full text-gray-800 bg-[#f8f9fa] font-sans transition-colors duration-200;
                }
                .sidebar {
                    @apply w-64 bg-white border-r border-gray-100 flex flex-col justify-between p-4 flex-shrink-0 min-h-screen shadow-sm z-10 transition-colors duration-200;
                }
                .brand-container {
                    @apply flex items-center space-x-3 px-2 py-1;
                }
                .brand-logo {
                    @apply w-9 h-9 bg-indigo-600 rounded-xl flex items-center justify-center text-white shadow-sm shadow-indigo-600/20;
                }
                .brand-text {
                    @apply font-bold text-gray-900 text-base tracking-tight;
                }
                .nav-link {
                    @apply flex items-center space-x-3 px-4 py-2.5 text-gray-600 hover:bg-gray-50 rounded-xl font-medium text-sm transition-all w-full text-left;
                }
                .nav-link-active {
                    @apply flex items-center space-x-3 px-4 py-2.5 bg-indigo-50 text-indigo-600 rounded-xl font-semibold text-sm transition-colors w-full text-left;
                }
                .wallet-widget {
                    @apply w-full bg-gradient-to-br from-purple-500 to-indigo-600 text-white p-4 rounded-2xl shadow-md shadow-indigo-600/10 relative overflow-hidden;
                }
                .wallet-header {
                    @apply flex justify-between items-center opacity-85;
                }
                .wallet-title {
                    @apply text-xs font-medium tracking-wide;
                }
                .wallet-balance {
                    @apply text-xl font-bold mt-2 tracking-tight;
                }
                .user-area {
                    @apply pt-2 border-t border-gray-100 flex flex-col gap-1;
                }
                .user-profile-link {
                    @apply flex items-center space-x-3 px-2 py-2 rounded-xl hover:bg-gray-50 transition-colors cursor-pointer;
                }
                .user-avatar {
                    @apply w-8 h-8 rounded-full bg-indigo-100 flex items-center justify-center text-indigo-700 flex-shrink-0 font-bold text-xs uppercase;
                }
                .user-name {
                    @apply text-sm font-bold text-gray-900 truncate;
                }
                .user-role {
                    @apply text-[11px] text-gray-400 font-medium;
                }
                .logout-btn {
                    @apply w-full flex items-center space-x-2.5 px-2 py-2 rounded-xl text-sm font-medium text-gray-500 hover:text-red-500 hover:bg-red-50 transition-colors text-left;
                }
                .main-content {
                    @apply flex-1 p-8 overflow-y-auto h-screen relative flex flex-col;
                }
                .header-container {
                    @apply flex justify-between items-center mb-6 flex-shrink-0;
                }
                .page-title {
                    @apply text-2xl font-bold text-gray-900 tracking-tight;
                }
                .btn-primary {
                    @apply flex items-center justify-center space-x-2 px-6 py-2.5 bg-[#5c3cf5] text-white rounded-xl font-semibold hover:bg-indigo-700 transition-colors text-sm shadow-sm shadow-indigo-100 cursor-pointer;
                }
                .btn-secondary {
                    @apply flex items-center justify-center space-x-2 px-6 py-2.5 bg-white border border-gray-200 text-gray-700 rounded-xl font-semibold hover:bg-gray-50 transition-colors text-sm shadow-sm cursor-pointer;
                }
                .file-grid {
                    @apply grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6 gap-6;
                }
                .file-card {
                    @apply bg-white border border-gray-100 rounded-2xl p-4 hover:shadow-md transition-all cursor-pointer flex flex-col items-center text-center justify-between aspect-square relative select-none;
                }
                .file-icon-box {
                    @apply w-20 h-20 rounded-2xl flex items-center justify-center mb-2 transition-transform duration-200 group-hover:scale-105;
                }
                .file-title {
                    @apply font-semibold text-gray-800 text-sm mb-1 w-full truncate px-1;
                }
                .file-size {
                    @apply text-[11px] text-gray-400 font-medium;
                }
                .file-date {
                    @apply text-[10px] text-gray-400 font-medium mt-1;
                }
            }
        </style>
    <%@ include file="/WEB-INF/jspf/csrf_head.jspf" %>
    </head>
    <body class="page-body">

        <div id="toastContainer" class="fixed top-5 right-5 z-[200] flex flex-col gap-3 pointer-events-none"></div>

        <aside class="sidebar">
            <div class="space-y-6 w-full">
                <div class="brand-container">
                    <div class="brand-logo">
                        <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21.42 10.922a1 1 0 0 0-.019-1.838L12.83 5.18a2 2 0 0 0-1.66 0L2.6 9.08a1 1 0 0 0 0 1.832l8.57 3.908a2 2 0 0 0 1.66 0z"/><path d="M6 18.8V13.5"/><path d="M18 13.5v5.3a2.1 2.1 0 0 1-2 2h-8a2.1 2.1 0 0 1-2-2v-5.3"/></svg>
                    </div>
                    <span class="brand-text">AI Study Hub</span>
                </div>

                <nav class="space-y-1 w-full">
                    <a href="<%= request.getContextPath()%>/FolderController?action=viewFolder" class="nav-link-active">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"/></svg>
                        <span>Tài liệu của tôi</span>
                    </a>
                    <a href="FileExplore.jsp" class="nav-link">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>
                        <span>Khám phá tài liệu</span>
                    </a>
                    <a href="<%= request.getContextPath()%>/MainController?action=chatMain" class="nav-link">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 8V4H8"/><rect width="16" height="12" x="4" y="8" rx="2"/><path d="M2 14h2"/><path d="M20 14h2"/><path d="M15 13v2"/><path d="M9 13v2"/></svg>
                        <span>AI Chatbot</span>
                    </a>
                    <a href="MainController?action=listTransactions" class="nav-link">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect width="20" height="14" x="2" y="5" rx="2"/><line x1="2" y1="10" x2="22" y2="10"/><path d="M16 14h2"/></svg>
                        <span>Ví cá nhân</span>
                    </a>
                    <a href="Membership.jsp" class="nav-link text-amber-600 !text-amber-600 hover:bg-amber-50 dark:!text-amber-500 dark:hover:bg-amber-950/30">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M2 4l3 12h14l3-12-6 7-4-7-4 7-6-7z"/><path d="M5 20h14"/></svg>
                        <span class="font-semibold">Nâng cấp Premium</span>
                    </a>
                </nav>
            </div>

            <div class="w-full space-y-4">
                <div class="wallet-widget">
                    <div class="wallet-header">
                        <span class="wallet-title">Số dư ví</span>
                    </div>
                    <div class="wallet-balance"><%= String.format("%,d", userBalance)%> Coin</div>
                </div>

                <div class="user-area">
                    <div class="flex items-center justify-between w-full gap-1">

                        <a href="<%= request.getContextPath()%>/MainController?action=profile" class="user-profile-link flex-1 min-w-0">
                            <div class="user-avatar">
                                <%= Utils.Html.esc(username != null && !username.trim().isEmpty() ? username.trim().substring(0, 1).toUpperCase() : "U")%>
                            </div>
                            <div class="user-info">
                                <div class="flex items-center gap-1.5 min-w-0">
                                    <p class="user-name"><%= Utils.Html.esc(username != null && !username.trim().isEmpty() ? username : "Học viên")%></p>
                                    <% if (isPremiumUser) { %>
                                    <span class="flex-shrink-0 px-1.5 py-0.5 bg-gradient-to-r from-amber-500 to-orange-500 text-white font-bold text-[9px] rounded-full shadow-sm scale-90 origin-left">PRO</span>
                                    <% } else { %>
                                    <span class="flex-shrink-0 px-2 py-0.5 bg-emerald-100 text-emerald-800 border border-emerald-300 dark:bg-emerald-900/60 dark:text-emerald-400 dark:border-emerald-700 font-bold text-[10px] rounded-full shadow-sm scale-90 origin-left tracking-wide">FREE</span>
                                    <% }%>
                                </div>
                                <p class="user-role">Quyền: <%= Utils.Html.esc(role)%></p>
                            </div>
                        </a>

                        <a href="<%= request.getContextPath()%>/MainController?action=friendList" 
                           class="p-2 text-gray-400 hover:text-indigo-600 hover:bg-indigo-50 rounded-xl transition-colors dark:hover:text-indigo-400 dark:hover:bg-indigo-950/40 flex-shrink-0" 
                           title="Danh sách bạn bè">
                            <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                            <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/>
                            <circle cx="9" cy="7" r="4"/>
                            <path d="M22 21v-2a4 4 0 0 0-3-3.87"/>
                            <path d="M16 3.13a4 4 0 0 1 0 7.75"/>
                            </svg>
                        </a>

                    </div>

                    <a href="<%= request.getContextPath()%>/MainController?action=logout" data-post class="logout-btn">
                        <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" x2="9" y1="12" y2="12"/></svg>
                        <span>Đăng xuất</span>
                    </a>
                </div>
            </div>
        </aside>

        <main class="main-content">
            <div class="header-container">
                <div class="flex items-center space-x-3">
                    <% if (currentFolderId != null) {%>
                    <a href="<%= request.getContextPath()%>/FolderController?action=viewFolder" class="p-2.5 bg-white border border-gray-200 rounded-xl hover:bg-gray-50 text-gray-600 transition-colors dark:bg-gray-800 dark:border-gray-700 dark:text-gray-300">
                        <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M10 19l-7-7m0 0l7-7m-7 7h18"></path></svg>
                    </a>
                    <h1 class="page-title dark:text-white">Thư mục: <span class="text-indigo-500"><%= Utils.Html.esc(currentFolder != null ? currentFolder.getFolderName() : "Đang tải...")%></span></h1>
                        <% } else { %>
                    <h1 class="page-title dark:text-white">Tài liệu của tôi (Gốc)</h1>
                    <% }%>
                </div>

                <form action="<%= request.getContextPath()%>/SearchController" method="GET" class="flex-1 min-w-[200px] max-w-md mx-2">
                    <div class="relative">
                        <svg class="w-4 h-4 text-gray-400 absolute left-3.5 top-1/2 -translate-y-1/2" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><circle cx="11" cy="11" r="8"/><path stroke-linecap="round" d="m21 21-4.3-4.3"/></svg>
                        <input type="text" name="keyword" placeholder="Tìm kiếm tài liệu, thư mục..."
                               class="w-full pl-10 pr-4 py-2.5 rounded-xl border border-gray-200 focus:ring-2 focus:ring-indigo-500 focus:border-indigo-500 outline-none transition-all bg-gray-50 focus:bg-white text-sm dark:bg-gray-700 dark:border-gray-600 dark:text-white" />
                    </div>
                </form>

                <div class="flex items-center gap-4">
                    <div class="flex gap-3">
                        <button onclick="document.getElementById('createFolderModal').classList.remove('hidden')" class="btn-secondary">
                            <svg class="w-4 h-4 text-gray-600 dark:text-gray-400" fill="none" stroke="currentColor" stroke-width="2.2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 13h6m-3-3v6m-9 1V7a2 2 0 012-2h6l2 2h6a2 2 0 012 2v8a2 2 0 01-2 2H5a2 2 0 01-2-2z"></path></svg>
                            <span>Tạo thư mục</span>
                        </button>

                        <form id="uploadForm" action="<%= request.getContextPath()%>/UploadController?action=upload" method="post" enctype="multipart/form-data" class="inline-block">
                            <input type="hidden" name="folderId" value="<%= currentFolderId != null ? currentFolderId : ""%>" />
                            <input type="file" name="file" id="fileUpload" class="hidden" onchange="handleFileSelect(this)" />
                            <button type="button" onclick="document.getElementById('fileUpload').click()" class="btn-primary">
                                <svg class="w-4 h-4" fill="none" stroke="currentColor" stroke-width="2.2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4"></path></svg>
                                <span>Tải lên tài liệu</span>
                            </button>
                        </form>
                    </div>
                </div>
            </div>

            <div class="mb-6 bg-white border border-gray-100 rounded-2xl p-5 shadow-sm transition-colors duration-200 dark:bg-gray-800 dark:border-gray-700 flex-shrink-0">
                <div class="flex items-center justify-between mb-2">
                    <span class="text-sm font-medium text-gray-600 dark:text-gray-300">Dung lượng đã sử dụng (<%= Utils.Html.esc(tierNameDisplay)%>)</span>
                    <span class="text-sm font-bold text-black dark:text-white"><%= String.format("%.2f", totalSizeGb)%> GB / <%= String.format("%.2f", maxStorageGb).replace(".00", "")%> GB</span>
                </div>
                <div class="w-full bg-gray-200 rounded-full h-2 dark:bg-gray-700">
                    <div class="bg-[#5c3cf5] h-2 rounded-full transition-all duration-500 ease-out" style="width: <%= storagePercent%>%"></div>
                </div>
            </div>

            <div class="flex-1 flex flex-row gap-6 min-h-0 w-full">
                <div class="w-64 bg-white border border-gray-100 rounded-2xl p-4 shadow-sm overflow-y-auto flex-shrink-0 dark:bg-gray-800 dark:border-gray-700 transition-colors duration-200">
                    <p class="text-xs font-bold text-gray-400 dark:text-gray-500 uppercase tracking-wider mb-3">Cấu trúc thư mục</p>
                    <div class="space-y-1.5">
                        <a href="<%= request.getContextPath()%>/FolderController?action=viewFolder" 
                           class="flex items-center space-x-2.5 px-3 py-2 rounded-xl text-sm font-medium transition-colors <%= currentFolderId == null ? "bg-indigo-50 text-indigo-600 dark:bg-indigo-950/40 dark:text-indigo-400 font-semibold" : "text-gray-600 hover:bg-gray-50 dark:text-gray-300 dark:hover:bg-gray-700/60"%>">
                            <svg class="w-4 h-4" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6"></path></svg>
                            <span>Thư mục gốc</span>
                        </a>

                        <div class="pl-2 space-y-1">
                            <%
                                if (allFolders != null) {
                                    List<Integer> activePathIds = getActivePathIds(currentFolderId, allFolders);
                                    renderTree(out, allFolders, allDocs, null, currentFolderId, activePathIds, request.getContextPath());
                                }
                            %>
                        </div>
                    </div>
                </div>

                <div class="flex-1 overflow-y-auto pr-2">
                    <div id="file-grid-list" class="file-grid"></div>
                </div>

            </div>

            <div id="fileViewerModal" class="fixed inset-0 z-50 hidden bg-gray-900/60 backdrop-blur-sm flex justify-center items-center">
                <div class="bg-white w-11/12 max-w-5xl h-[90vh] rounded-2xl flex flex-col shadow-2xl overflow-hidden dark:bg-gray-800">
                    <div class="flex justify-between items-center px-6 py-4 border-b border-gray-100 bg-gray-50/50 dark:bg-gray-800 dark:border-gray-700">
                        <h2 id="modalFileTitle" class="text-lg font-bold text-gray-800 truncate pr-4 dark:text-white">Đang tải...</h2>
                        <div class="flex items-center space-x-3">
                            <a id="modalDownloadBtn" href="#" class="flex items-center space-x-2 px-4 py-2 bg-indigo-50 text-indigo-700 hover:bg-indigo-100 hover:text-indigo-800 rounded-xl font-semibold text-sm transition-colors">
                                <svg class="w-4 h-4" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4"></path></svg>
                                <span>Tải xuống</span>
                            </a>
                            <button onclick="closeFileModal()" class="p-2 text-gray-400 hover:text-red-500 hover:bg-red-50 rounded-xl transition-colors">
                                <svg class="w-6 h-6" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12"></path></svg>
                            </button>
                        </div>
                    </div>
                    <div class="flex-1 bg-gray-100 dark:bg-gray-900">
                        <iframe id="modalIframe" src="" class="w-full h-full border-0"></iframe>
                    </div>
                </div>
            </div>

            <div id="createFolderModal" class="fixed inset-0 z-50 hidden bg-gray-900/60 backdrop-blur-sm flex justify-center items-center">
                <div class="bg-white w-full max-w-md rounded-2xl p-6 shadow-2xl dark:bg-gray-800">
                    <h2 class="text-xl font-bold text-gray-900 mb-4 dark:text-white">Tạo thư mục mới</h2>
                    <form action="<%= request.getContextPath()%>/FolderController" method="POST">
                        <input type="hidden" name="action" value="createFolder" />
                        <input type="hidden" name="currentFolderId" value="<%= currentFolderId != null ? currentFolderId : ""%>" />
                        <input type="text" name="folderName" required class="w-full px-4 py-3 rounded-xl border border-gray-200 focus:ring-2 focus:ring-indigo-500 focus:border-indigo-500 mb-6 outline-none transition-all bg-gray-50 focus:bg-white text-sm dark:bg-gray-700 dark:border-gray-600 dark:text-white" placeholder="Nhập tên thư mục..." />
                        <div class="flex justify-end space-x-3">
                            <button type="button" onclick="document.getElementById('createFolderModal').classList.add('hidden')" class="btn-secondary px-5 py-2">Hủy</button>
                            <button type="submit" class="btn-primary px-5 py-2">Tạo mới</button>
                        </div>
                    </form>
                </div>
            </div>
        </main>

        <div id="welcomeModal" class="fixed inset-0 z-[100] hidden bg-gray-950/70 backdrop-blur-md flex justify-center items-center p-4">
            <div class="bg-white rounded-3xl max-w-lg w-full shadow-2xl p-8 border border-gray-100 text-center transform scale-95 transition-all duration-300">
                <div class="w-20 h-20 bg-gradient-to-tr from-purple-500 to-indigo-600 rounded-2xl flex items-center justify-center text-white mx-auto mb-6 shadow-lg shadow-indigo-500/30">
                    <svg xmlns="http://www.w3.org/2000/svg" class="w-10 h-10" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9.663 17h4.673M12 3v1m6.364 1.636l-.707.707M21 12h-1M4 12H3m3.343-5.657l-.707-.707m2.828 9.9a5 5 0 117.072 0l-.548.547A3.374 3.374 0 0014 18.469V19a2 2 0 11-4 0v-.531c0-.895-.356-1.754-.988-2.386l-.548-.547z"/></svg>
                </div>

                <h2 class="text-2xl font-extrabold text-gray-900 mb-2 tracking-tight">
                    Chào mừng bạn, <span class="text-indigo-600"><%= Utils.Html.esc(username != null && !username.trim().isEmpty() ? username : "Học viên")%></span>! 👋
                </h2>
                <p class="text-sm text-gray-500 mb-6 font-medium">Khám phá không gian học tập công nghệ mới của riêng bạn tại AI Study Hub</p>

                <div class="space-y-4 text-left mb-6">
                    <div class="flex items-start space-x-3.5 p-3.5 bg-gray-50 rounded-2xl">
                        <div class="p-2 bg-blue-100 rounded-xl text-blue-600 flex-shrink-0">
                            <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M5 19a2 2 0 012-2h10a2 2 0 012 2v2H5v-2zM7 11V3a1 1 0 011-1h8a1 1 0 011 1v8M12 11V6"/></svg>
                        </div>
                        <div>
                            <h4 class="font-bold text-sm text-gray-800">Kho lưu trữ thông minh</h4>
                            <p class="text-xs text-gray-500 mt-0.5 leading-relaxed">Quản lý và lưu trữ dữ liệu tài liệu cá nhân đa định dạng hiệu quả, an toàn tuyệt đối.</p>
                        </div>
                    </div>

                    <div class="flex items-start space-x-3.5 p-3.5 bg-gray-50 rounded-2xl">
                        <div class="p-2 bg-purple-100 rounded-xl text-purple-600 flex-shrink-0">
                            <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M8 10h.01M12 10h.01M16 10h.01M9 16H5a2 2 0 01-2-2V6a2 2 0 012-2h14a2 2 0 012 2v8a2 2 0 01-2 2h-5l-5 5v-5z"/></svg>
                        </div>
                        <div>
                            <h4 class="font-bold text-sm text-gray-800">Tương tác AI chuyên sâu</h4>
                            <p class="text-xs text-gray-500 mt-0.5 leading-relaxed">Trò chuyện trực tiếp với AI Chatbot để tóm tách và bóc tách kiến thức dựa trên các tài liệu sẵn có.</p>
                        </div>
                    </div>
                </div>

                <div class="flex items-center justify-start px-2 mb-5">
                    <label class="flex items-center space-x-2.5 cursor-pointer select-none">
                        <input type="checkbox" id="dontShowAgainCheckbox" class="w-4 h-4 text-indigo-600 border-gray-300 rounded focus:ring-indigo-500 bg-gray-50">
                        <span class="text-xs text-gray-500 font-medium">Không hiển thị lại thông báo này lần sau</span>
                    </label>
                </div>

                <button onclick="closeWelcomeModal()" class="w-full py-3.5 bg-gradient-to-r from-indigo-600 to-purple-600 hover:from-indigo-700 hover:to-purple-700 text-white font-bold rounded-2xl text-sm transition-all shadow-md shadow-indigo-600/20">
                    Bắt đầu khám phá ngay
                </button>
            </div>
        </div>

        <script>
            // --- JAVASCRIPT ĐÃ ĐƯỢC KHỬ HARDCODE HOÀN TOÀN ---
            const MAX_FILE_SIZE_BYTES = <%= maxUploadSizeBytes%>;
            const USER_ROLE_STR = <%= new com.google.gson.Gson().toJson(tierNameDisplay)%>;
            const LIMIT_MB = <%= limitUploadMb%>;
            const CURRENT_USER_ID = "<%= userId%>";

            // Dữ liệu từ server đi qua Gson (đã escape < > & '), không nối chuỗi bằng tay (Conv §3).
            const dbItems = <%
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
                java.util.List<java.util.Map<String, Object>> itemRows = new java.util.ArrayList<java.util.Map<String, Object>>();
                if (childFolders != null) {
                    for (Folder f : childFolders) {
                        int fileCount = getRecursiveDocCount(f.getFolderId(), allFolders, allDocs);
                        double sizeMb = getRecursiveSizeMb(f.getFolderId(), allFolders, allDocs);
                        java.util.Map<String, Object> row = new java.util.LinkedHashMap<String, Object>();
                        row.put("id", String.valueOf(f.getFolderId()));
                        row.put("name", f.getFolderName() == null ? "" : f.getFolderName());
                        row.put("type", "folder");
                        row.put("size", sizeMb > 0 ? String.format("%.2f MB", sizeMb) : "--");
                        row.put("uploadDate", f.getCreatedAt() != null ? f.getCreatedAt().format(formatter) : "N/A");
                        row.put("isFolder", true);
                        row.put("fileCount", fileCount);
                        itemRows.add(row);
                    }
                }
                if (myDocuments != null) {
                    for (Document doc : myDocuments) {
                        java.util.Map<String, Object> row = new java.util.LinkedHashMap<String, Object>();
                        row.put("id", String.valueOf(doc.getDocumentId()));
                        row.put("name", doc.getTitle() != null ? doc.getTitle() : "Tài liệu");
                        row.put("type", (doc.getFileExtension() != null) ? doc.getFileExtension().toLowerCase().trim() : "file");
                        row.put("size", doc.getFileSizeMb() + " MB");
                        row.put("uploadDate", doc.getCreatedAt() != null ? doc.getCreatedAt().format(formatter) : "N/A");
                        row.put("isFolder", false);
                        itemRows.add(row);
                    }
                }
                out.print(new com.google.gson.Gson().toJson(itemRows));
            %>;

            function showToast(message, type = 'success') {
                const container = document.getElementById('toastContainer');
                if (!container)
                    return;

                const toast = document.createElement('div');
                toast.className = `flex items-center space-x-3 px-5 py-3.5 bg-white dark:bg-gray-800 text-gray-800 dark:text-white rounded-2xl shadow-xl border border-gray-100 dark:border-gray-700 pointer-events-auto transition-all duration-300 translate-x-20 opacity-0 min-w-[280px] max-w-md`;

                // Cập nhật logic render Icon hỗ trợ type: 'error' (Màu Đỏ)
                let iconHtml = '';
                if (type === 'success') {
                    iconHtml = `<div class="p-1.5 bg-emerald-100 dark:bg-emerald-950/50 text-emerald-600 dark:text-emerald-400 rounded-xl"><svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M5 13l4 4L19 7"></path></svg></div>`;
                } else if (type === 'error') {
                    iconHtml = `<div class="p-1.5 bg-red-100 dark:bg-red-950/50 text-red-600 dark:text-red-400 rounded-xl"><svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M6 18L18 6M6 6l12 12"></path></svg></div>`;
                } else {
                    iconHtml = `<div class="p-1.5 bg-blue-100 dark:bg-blue-950/50 text-blue-600 dark:text-blue-400 rounded-xl"><svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M13 16h-1v-4h-1m1-4h.01M21 12a9 9 0 11-18 0 9 9 0 0118 0z"></path></svg></div>`;
                }

                const msgSpan = document.createElement('span');
                msgSpan.className = 'text-sm font-semibold tracking-tight';
                msgSpan.textContent = message;
                toast.innerHTML = iconHtml;
                toast.appendChild(msgSpan);
                container.appendChild(toast);

                setTimeout(() => {
                    toast.classList.remove('translate-x-20', 'opacity-0');
                }, 50);
                setTimeout(() => {
                    toast.classList.add('opacity-0', 'translate-x-10');
                    setTimeout(() => {
                        toast.remove();
                    }, 300);
                }, 4000);
            }

            function checkWelcomeModal() {
                if (localStorage.getItem('blockWelcomeModalForever_User_' + CURRENT_USER_ID) === 'true') {
                    return;
                }
                document.getElementById('welcomeModal').classList.remove('hidden');
            }

            function handleFileSelect(input) {
                const file = input.files[0];
                if (!file)
                    return;

                const fileExtension = file.name.split('.').pop().toLowerCase();

                // CHẶN BẰNG DATA ĐỘNG TỪ DATABASE THAY VÌ HARDCODE 50/100
                if (file.size > MAX_FILE_SIZE_BYTES) {
                    let fileSizeMb = (file.size / (1024 * 1024)).toFixed(2);
                    alert("Tài khoản của bạn (Gói " + USER_ROLE_STR + ") bị giới hạn dung lượng tối đa là " + LIMIT_MB + "MB cho mỗi tài liệu.\n\nTập tin của bạn nặng: " + fileSizeMb + " MB.");
                    input.value = '';
                    return;
                }

                document.getElementById('uploadForm').submit();
            }

            function closeWelcomeModal() {
                document.getElementById('welcomeModal').classList.add('hidden');
                const checkbox = document.getElementById('dontShowAgainCheckbox');
                if (checkbox && checkbox.checked) {
                    localStorage.setItem('blockWelcomeModalForever_User_' + CURRENT_USER_ID, 'true');
                } else {
                    localStorage.removeItem('blockWelcomeModalForever_User_' + CURRENT_USER_ID);
                }
            }

            function initToastNotifications() {
                const urlParams = new URLSearchParams(window.location.search);

                if (urlParams.has('uploadSuccess'))
                    showToast("🎉 Đã tải lên tài liệu thành công!", "success");
                if (urlParams.has('folderSuccess')) {
                    const status = urlParams.get('folderSuccess');
                    if (status === 'created')
                        showToast("📁 Đã khởi tạo thư mục mới thành công!", "success");
                    if (status === 'deleted')
                        showToast("🗑 Đã xóa sạch thư mục và các tệp đính kèm!", "success");
                }
                if (urlParams.has('deleteSuccess'))
                    showToast("🗑 Đã loại bỏ tài liệu thành công!", "success");
                if (urlParams.has('depositSuccess'))
                    showToast("🔑 Đồng bộ số dư ví Coin thành công!", "success");
                if (urlParams.has('upgradeSuccess'))
                    showToast("👑 Kích hoạt tài khoản Premium thành công!", "success");
                if (urlParams.has('error')) {
                    const errorType = urlParams.get('error');
                    if (errorType === 'folder_exists') {
                        showToast("Tên thư mục đã tồn tại ở vị trí này. Vui lòng chọn tên khác!", "error");
                    } else if (errorType === 'create_folder_failed') {
                        showToast("Có lỗi xảy ra khi tạo thư mục hệ thống.", "error");
                    } else if (errorType === 'invalid_folder') {
                        showToast("Thư mục không hợp lệ.", "error");
                    } else if (errorType === 'not_found') {
                        showToast("Không tìm thấy nội dung yêu cầu.", "error");
                    }
                }
                if (<%= storagePercent%> >= 85.0) {
                    showToast("⚠ Cảnh báo: Dung lượng lưu trữ sắp đầy!", "info");
                }

                if (urlParams.toString() !== "") {
                    const cleanUrl = window.location.protocol + "//" + window.location.host + window.location.pathname + (urlParams.has('folderId') ? '?folderId=' + urlParams.get('folderId') : '');
                    window.history.replaceState({}, document.title, cleanUrl);
                }
            }

            function getFileStyle(item) {
                if (item.isFolder) {
                    return {
                        bg: "bg-amber-50 dark:bg-amber-950/20",
                        icon: `<svg class="w-10 h-10 text-amber-500" fill="currentColor" viewBox="0 0 20 20"><path d="M2 6a2 2 0 012-2h5l2 2h5a2 2 0 012 2v6a2 2 0 01-2 2H4a2 2 0 01-2-2V6z"></path></svg>`
                    };
                }

                switch (item.type) {
                    case 'pdf':
                        return {bg: "bg-red-50 dark:bg-red-950/20", icon: `<svg class="w-10 h-10 text-red-500" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M7 21h10a2 2 0 002-2V9.414a1 1 0 00-.293-.707l-5.414-5.414A1 1 0 0012.586 3H7a2 2 0 00-2 2v14a2 2 0 002 2z"></path><path stroke-linecap="round" stroke-linejoin="round" d="M9 9h1.5m1.5 0H14m-5 4h2.5m1.5 0H15m-6 4h4.5m1.5 0H16"></path></svg>`};
                    case 'docx':
                        return {bg: "bg-blue-50 dark:bg-blue-950/20", icon: `<svg class="w-10 h-10 text-blue-500" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 10h.01M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z"></path></svg>`};
                    case 'xlsx':
                        return {bg: "bg-emerald-50 dark:bg-emerald-950/20", icon: `<svg class="w-10 h-10 text-emerald-500" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 17v-2m3 2v-4m3 4v-6m2 10H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"></path></svg>`};
                    case 'pptx':
                        return {bg: "bg-orange-50 dark:bg-orange-950/20", icon: `<svg class="w-10 h-10 text-orange-500" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M7 12l3-3 3 3 4-4M8 21h8a2 2 0 002-2V5a2 2 0 00-2-2H8a2 2 0 00-2 2v14a2 2 0 002 2z"></path></svg>`};
                    case 'txt':
                        return {bg: "bg-slate-100 dark:bg-slate-800/40", icon: `<svg class="w-10 h-10 text-slate-500" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"></path><path stroke-linecap="round" stroke-linejoin="round" d="M9 8h4"></path></svg>`};
                    default:
                        return {bg: "bg-gray-50 dark:bg-gray-700/50", icon: `<svg class="w-10 h-10 text-gray-500" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"></path></svg>`};
                }
            }

            function renderFileGrid() {
                const gridContainer = document.getElementById('file-grid-list');
                if (!gridContainer)
                    return;

                if (dbItems.length === 0) {
                    gridContainer.innerHTML = `<div class="empty-state-box col-span-full flex flex-col items-center justify-center py-16 bg-white border border-gray-100 rounded-2xl shadow-sm transition-colors duration-200">
                    <div class="empty-state-icon w-16 h-16 bg-gray-50 rounded-full flex items-center justify-center text-gray-400 mb-4 transition-colors duration-200">
                        <svg class="w-8 h-8" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 13h6m-3-3v6m5 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"></path></svg>
                    </div>
                    <p class="empty-state-text text-gray-500 font-medium text-sm transition-colors duration-200">Thư mục trống. Hãy tải tài liệu hoặc tạo thư mục con tại đây!</p>
                </div>`;
                    return;
                }

                gridContainer.innerHTML = dbItems.map(item => {
                    const style = getFileStyle(item);

                    if (item.isFolder) {
                        return `
                    <div onclick="window.location.href='<%= request.getContextPath()%>/FolderController?action=viewFolder&folderId=\${escapeHtml(item.id)}'" class="file-card group">
                        <div class="file-icon-box \${style.bg}">\${style.icon}</div>
                        <h3 class="file-title dark:text-gray-200" title="\${escapeHtml(item.name)}">\${escapeHtml(item.name)}</h3>
                        <p class="text-[11px] font-bold text-indigo-500 dark:text-indigo-400">\${escapeHtml(item.fileCount)} tài liệu \${item.size !== '--' ? ' • ' + escapeHtml(item.size) : ''}</p>
                        
                        <p class="file-date">\${escapeHtml(item.uploadDate)}</p>
                        
                        <div class="absolute top-2 right-2 opacity-0 group-hover:opacity-100 transition-opacity duration-150">
                            <a data-post href="<%= request.getContextPath()%>/FolderController?action=deleteFolder&folderId=\${escapeHtml(item.id)}" data-confirm="CẢNH BÁO: Thao tác này sẽ xóa sạch thư mục con này và toàn bộ file bên trong. Xác nhận xóa?" class="p-1.5 bg-white dark:bg-gray-800 border border-gray-100 dark:border-gray-700 text-red-500 hover:bg-red-50 dark:hover:bg-red-950/30 rounded-xl block shadow-sm">
                                <svg class="w-3.5 h-3.5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16"></path></svg>
                            </a>
                        </div>
                                                
                        <div class="absolute top-2 right-2 flex space-x-1 opacity-0 group-hover:opacity-100 transition-opacity duration-150">
                            <a href="<%= request.getContextPath()%>/FolderController?action=editFolder&folderId=\${escapeHtml(item.id)}" onclick="event.stopPropagation();" class="p-1.5 bg-white dark:bg-gray-800 border border-gray-100 dark:border-gray-700 text-gray-400 hover:text-indigo-600 rounded-xl shadow-sm" title="Sửa thư mục">
                            <svg class="w-3.5 h-3.5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M11 5H6a2 2 0 00-2 2v11a2 2 0 002 2h11a2 2 0 002-2v-5m-1.414-9.414a2 2 0 112.828 2.828L11.828 15H9v-2.828l8.586-8.586z"></path></svg>
                            </a>
    
                            <a data-post href="<%= request.getContextPath()%>/FolderController?action=deleteFolder&folderId=\${escapeHtml(item.id)}" data-confirm="CẢNH BÁO: Thao tác này sẽ xóa sạch thư mục con này và toàn bộ file bên trong. Xác nhận xóa?" class="p-1.5 bg-white dark:bg-gray-800 border border-gray-100 dark:border-gray-700 text-red-500 hover:bg-red-50 dark:hover:bg-red-950/30 rounded-xl block shadow-sm">
                            <svg class="w-3.5 h-3.5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16"></path></svg>
                            </a>
                        </div>
                    </div>`;
                    }

                    return `
                <div onclick="window.open('<%= request.getContextPath()%>/DocumentController?action=viewPage&docId=\${escapeHtml(item.id)}', '_blank')" class="file-card group">
                    <div class="file-icon-box \${style.bg}">\${style.icon}</div>
                    <h3 class="file-title dark:text-gray-200" title="\${escapeHtml(item.name)}">\${escapeHtml(item.name)}</h3>
                    <p class="file-size">\${escapeHtml(item.size)}</p>
                    <p class="file-date">\${escapeHtml(item.uploadDate)}</p>
                    
                    <div class="absolute top-2 right-2 flex space-x-1 opacity-0 group-hover:opacity-100 transition-opacity duration-150">
                        <a href="<%= request.getContextPath()%>/DocumentController?action=editDoc&docId=\${escapeHtml(item.id)}" onclick="event.stopPropagation();" class="p-1.5 bg-white dark:bg-gray-800 border border-gray-100 dark:border-gray-700 text-gray-400 hover:text-indigo-600 rounded-xl shadow-sm" title="Sửa tên">
                            <svg class="w-3.5 h-3.5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M11 5H6a2 2 0 00-2 2v11a2 2 0 002 2h11a2 2 0 002-2v-5m-1.414-9.414a2 2 0 112.828 2.828L11.828 15H9v-2.828l8.586-8.586z"></path></svg>
                        </a>
                        <a data-post href="<%= request.getContextPath()%>/DocumentController?action=deleteDoc&docId=\${escapeHtml(item.id)}" data-confirm="Xác nhận xóa tài liệu này khỏi hệ thống?" class="p-1.5 bg-white dark:bg-gray-800 border border-gray-100 dark:border-gray-700 text-gray-400 hover:text-red-600 rounded-xl shadow-sm" title="Xóa file">
                            <svg class="w-3.5 h-3.5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16"></path></svg>
                        </a>
                    </div>
                </div>`;
                }).join('');
            }

            document.addEventListener("DOMContentLoaded", function () {
                renderFileGrid();
                checkWelcomeModal();
                initToastNotifications();
            });
        </script>
    </body>
</html>
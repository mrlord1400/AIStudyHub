<%@page import="Model.DTO.User"%>
<%@page import="Model.DAO.UserDAO"%>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8"%>
<%
    // 1. Kiểm tra trạng thái đăng nhập
    HttpSession userSession = request.getSession(false);
    if (userSession == null || userSession.getAttribute("userId") == null) {
        response.sendRedirect(request.getContextPath() + "/login.jsp");
        return;
    }

    Integer userId = (Integer) userSession.getAttribute("userId");
    String username = (String) userSession.getAttribute("username");
    String role = (String) userSession.getAttribute("role");
    Integer tierId = (Integer) userSession.getAttribute("tierId");

    // Quản lý quyền
    if (role == null || !"ADMIN".equalsIgnoreCase(role.trim())) {
        role = "STUDENT";
    } else {
        role = "ADMIN";
    }

    // Quản lý gói
    if (tierId == null || tierId < Model.DTO.Tier.FREE) {
        tierId = Model.DTO.Tier.FREE;
    }
    boolean isPremiumUser = (tierId >= Model.DTO.Tier.PREMIUM);

    // Lấy số dư ví Coin
    UserDAO dao = new UserDAO();
    int userBalance = 0;
    if (userId != null) {
        User user = dao.getUserById(userId);
        if (user != null) {
            userBalance = user.getBalance();
        }
    }
%>
<!DOCTYPE html>
<html lang="vi" class="dark">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title><c:out value="${currentChat.sessionName}"/> - AI Study Hub</title>

        <script src="https://cdn.tailwindcss.com?plugins=typography"></script>
        <script>
            tailwind.config = {
                darkMode: 'class'
            }
        </script>
        <script src="${pageContext.request.contextPath}/js/security.js"></script>
        <script src="https://cdn.jsdelivr.net/npm/marked@12.0.2/marked.min.js"
                integrity="sha384-/TQbtLCAerC3jgaim+N78RZSDYV7ryeoBCVqTuzRrFec2akfBkHS7ACQ3PQhvMVi" crossorigin="anonymous"></script>
        <script src="https://cdn.jsdelivr.net/npm/dompurify@3.5.0/dist/purify.min.js"
                integrity="sha384-DOUwTXbuiiQxlONuue5N42674XXDfjIJ/LTPtJMZ2ZV1Ir4NRQ3OnM/yM505YQAc" crossorigin="anonymous"></script>
        <link rel="preconnect" href="https://fonts.googleapis.com">
        <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
        <link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700&display=swap" rel="stylesheet">

        <style type="text/tailwindcss">
            ::-webkit-scrollbar {
                width: 6px;
                height: 6px;
            }
            ::-webkit-scrollbar-track {
                background: transparent;
            }
            ::-webkit-scrollbar-thumb {
                background: #4b5563;
                border-radius: 4px;
            }
            ::-webkit-scrollbar-thumb:hover {
                background: #6b7280;
            }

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

            .chat-container {
                background-color: #111827 !important;
            }
            .chat-header {
                background-color: #1f2937 !important;
                border-color: #374151 !important;
            }
            .chat-header h2, .chat-header h1 {
                color: #ffffff !important;
            }
            .chat-sub-header {
                background-color: #1f2937 !important;
                border-color: #374151 !important;
            }
            .chat-sub-header h3 {
                color: #ffffff !important;
            }
            .chat-bg-area {
                background-color: #111827 !important;
            }
            .bot-msg-box {
                background-color: #1f2937 !important;
                border-color: #374151 !important;
                color: #e5e7eb !important;
            }

            .chat-footer-input {
                background-color: #1f2937 !important;
                border-t-color: #374151 !important;
            }
            .chat-input-wrapper {
                background-color: #111827 !important;
                border-color: #374151 !important;
                color: #ffffff !important;
            }
            .chat-input-wrapper input {
                background-color: transparent !important;
                color: #ffffff !important;
            }
            .chat-footer-bar {
                background-color: #1f2937 !important;
                border-t-color: #374151 !important;
            }

            .suggest-btn-1 {
                background-color: rgba(30, 58, 138, 0.4) !important;
                border-color: rgba(59, 130, 246, 0.3) !important;
                color: #60a5fa !important;
            }
            .suggest-btn-2 {
                background-color: rgba(120, 53, 4, 0.4) !important;
                border-color: rgba(245, 158, 11, 0.3) !important;
                color: #fbbf24 !important;
            }
            .suggest-btn-3 {
                background-color: rgba(6, 78, 59, 0.4) !important;
                border-color: rgba(16, 185, 129, 0.3) !important;
                color: #34d399 !important;
            }
            .suggest-btn-4 {
                background-color: rgba(88, 28, 135, 0.4) !important;
                border-color: rgba(139, 92, 246, 0.3) !important;
                color: #c084fc !important;
            }

            #historyDrawer > div:nth-child(2) {
                background-color: #1f2937 !important;
                border-color: #374151 !important;
                color: #ffffff !important;
            }
            #historyDrawer h3 {
                color: #ffffff !important;
            }

            @layer components {
                .page-body {
                    @apply flex min-h-screen w-full font-sans transition-colors duration-200;
                }
                .sidebar {
                    @apply w-64 flex flex-col justify-between p-4 flex-shrink-0 min-h-screen border-r border-gray-100 shadow-sm z-10 transition-colors duration-200;
                }
                .brand-container {
                    @apply flex items-center space-x-3 px-2 py-1;
                }
                .brand-logo {
                    @apply w-9 h-9 bg-indigo-600 rounded-xl flex items-center justify-center text-white shadow-sm shadow-indigo-600/20;
                }
                .brand-text {
                    @apply font-bold text-base tracking-tight;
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
                .user-info {
                    @apply flex-1 min-w-0;
                }
                .user-name {
                    @apply text-sm font-bold truncate;
                }
                .user-role {
                    @apply text-[11px] text-gray-400 font-medium;
                }
                .logout-btn {
                    @apply w-full flex items-center space-x-2.5 px-2 py-2 rounded-xl text-sm font-medium text-gray-500 hover:text-red-500 hover:bg-red-50 transition-colors text-left;
                }

                .chat-container {
                    @apply flex-1 flex flex-col h-full relative transition-colors duration-200;
                }
                .chat-header {
                    @apply h-14 border-b px-6 flex items-center justify-between flex-shrink-0 transition-colors duration-200;
                }
                .chat-bg-area {
                    @apply flex-1 overflow-y-auto p-6 space-y-6 transition-colors duration-200;
                }

                .btn-secondary {
                    @apply flex items-center justify-center space-x-2 px-6 py-2.5 bg-white border border-gray-200 text-gray-700 rounded-xl font-semibold hover:bg-gray-50 transition-colors text-sm shadow-sm cursor-pointer;
                }
                .suggest-btn-1, .suggest-btn-2, .suggest-btn-3, .suggest-btn-4 {
                    @apply flex items-center space-x-3 p-3.5 rounded-xl border hover:opacity-90 font-semibold text-xs text-left transition-colors;
                }
                .bot-msg-box {
                    @apply border rounded-2xl p-4 max-w-[85%] text-sm shadow-sm relative transition-colors duration-200;
                }
                .chat-footer-input {
                    @apply p-4 border-t flex-shrink-0 transition-colors duration-200;
                }
                .chat-footer-bar {
                    @apply border-t px-6 py-2.5 flex-shrink-0 transition-colors duration-200;
                }
            }
        </style>
    <%@ include file="/WEB-INF/jspf/csrf_head.jspf" %>
    </head>
    <body class="page-body h-screen overflow-hidden select-none">

        <aside class="sidebar">
            <div class="space-y-6 w-full">
                <div class="brand-container">
                    <div class="brand-logo">
                        <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21.42 10.922a1 1 0 0 0-.019-1.838L12.83 5.18a2 2 0 0 0-1.66 0L2.6 9.08a1 1 0 0 0 0 1.832l8.57 3.908a2 2 0 0 0 1.66 0z"/><path d="M6 18.8V13.5"/><path d="M18 13.5v5.3a2.1 2.1 0 0 1-2 2h-8a2.1 2.1 0 0 1-2-2v-5.3"/></svg>
                    </div>
                    <span class="brand-text">AI Study Hub</span>
                </div>

                <nav class="space-y-1 w-full">
                    <a href="<%= request.getContextPath()%>/user_dashboard.jsp" class="nav-link">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"/></svg>
                        <span>Tài liệu của tôi</span>
                    </a>
                    <a href="FileExplore.jsp" class="nav-link">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>
                        <span>Khám phá tài liệu</span>
                    </a>
                    <a href="<%= request.getContextPath()%>/SessionController?action=chatMain" class="nav-link-active" aria-current="page">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 8V4H8"/><rect width="16" height="12" x="4" y="8" rx="2"/><path d="M2 14h2"/><path d="M20 14h2"/><path d="M15 13v2"/><path d="M9 13v2"/></svg>
                        <span>AI Chatbot</span>
                    </a>
                    <a href="MainController?action=listTransactions" class="nav-link">
                        <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect width="20" height="14" x="2" y="5" rx="2"/><line x1="2" x2="22" y1="10" y2="10"/><path d="M16 14h2"/></svg>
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
                    <div class="flex items-center justify-between w-full">
                        <a href="<%= request.getContextPath()%>/MainController?action=profile" class="user-profile-link flex-1 min-w-0">
                            <div class="user-avatar">
                                <%= Utils.Html.esc(username != null && !username.isEmpty() ? username.substring(0, 1) : "U")%>
                            </div>
                            <div class="user-info">
                                <div class="flex items-center gap-1.5 min-w-0">
                                    <p class="user-name"><%= Utils.Html.esc(username != null ? username : "Khách")%></p>
                                    <% if (isPremiumUser) { %>
                                    <span class="flex-shrink-0 px-1.5 py-0.5 bg-gradient-to-r from-amber-500 to-orange-500 text-white font-bold text-[9px] rounded-full shadow-sm scale-90 origin-left">PRO</span>
                                    <% } else { %>
                                    <span class="flex-shrink-0 px-2 py-0.5 bg-emerald-100 text-emerald-800 border border-emerald-300 dark:bg-emerald-900/60 dark:text-emerald-400 dark:border-emerald-700 font-bold text-[10px] rounded-full shadow-sm scale-90 origin-left tracking-wide">FREE</span>
                                    <% }%>
                                </div>
                                <p class="user-role">Quyền: <%= Utils.Html.esc(role != null ? role : "Free")%></p>
                            </div>
                        </a>

                        <a href="<%= request.getContextPath()%>/MainController?action=friendList" 
                           class="p-2 text-gray-400 hover:text-indigo-600 hover:bg-indigo-50 rounded-xl transition-colors dark:hover:text-indigo-400 dark:hover:bg-indigo-950/40 flex-shrink-0" 
                           title="Danh sách bạn bè" aria-label="Danh sách bạn bè">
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

        <main class="chat-container">
            <div class="chat-header">
                <h1 class="text-base font-bold tracking-tight">AI Chatbot</h1>
                <div aria-hidden="true" class="relative p-1.5 rounded-full">
                    <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="text-gray-300"><path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/></svg>
                    <span class="absolute top-1 right-1 w-4 h-4 bg-red-500 text-white text-[9px] font-bold rounded-full flex items-center justify-center scale-90 border border-gray-800">3</span>
                </div>
            </div>

            <div class="flex-1 flex flex-col min-h-0">
                <div class="chat-sub-header px-6 py-3.5 border-b border-gray-700 flex items-center justify-between flex-shrink-0 transition-colors">
                    <div class="flex items-center space-x-3">
                        <div class="w-9 h-9 bg-indigo-600 text-white rounded-full flex items-center justify-center shadow-sm shadow-indigo-600/10">
                            <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m12 3-1.912 5.886L4.2 10.8 10.088 12.714 12 18.6l1.912-5.886L19.8 10.8l-5.886-1.914Z"/></svg>
                        </div>
                        <div>
                            <h3 class="text-sm font-bold" id="currentSessionTitle"><c:out value="${currentChat.sessionName}"/></h3>
                            <p class="text-xs text-gray-400 font-medium mt-0.5">Tạo lúc: <c:out value="${currentChat.createdAt}"/></p>
                        </div>
                    </div>

                    <div class="flex items-center gap-2">
                        <button onclick="toggleHistoryDrawer(true)" class="btn-secondary">
                            <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/></svg>
                            <span>Lịch sử trò chuyện</span>
                        </button>
                        <button onclick="toggleCreateModal(true)" class="btn-secondary">
                            <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" class="text-gray-400"><line x1="12" y1="5" x2="12" y2="19"></line><line x1="5" y1="12" x2="19" y2="12"/></svg>
                            <span>Cuộc trò chuyện mới</span>
                        </button>
                    </div>
                </div>

                <div class="chat-bg-area" id="chatMessageLogs">
                    <div class="max-w-4xl mx-auto space-y-6" id="chatLogsContainer" role="log" aria-live="polite">
                        <c:choose>
                            <c:when test="${empty messageList}">
                                <div id="welcomeBubble" class="flex items-start gap-3">
                                    <div class="w-8 h-8 rounded-full bg-indigo-600 flex items-center justify-center text-white flex-shrink-0 shadow-sm">
                                        <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m12 3-1.912 5.886L4.2 10.8 10.088 12.714 12 18.6l1.912-5.886L19.8 10.8l-5.886-1.914Z"/></svg>
                                    </div>
                                    <div class="bot-msg-box">
                                        <p class="leading-relaxed font-medium">Xin chào! Bạn đang ở chủ đề <b><c:out value="${currentChat.sessionName}"/></b>. Tôi có thể giúp bạn giải đáp thắc mắc về tài liệu học tập, hoặc hỗ trợ làm bài tập. Bạn cần tôi giúp gì?</p>
                                    </div>
                                </div>
                            </c:when>

                            <c:otherwise>
                                <c:forEach var="msg" items="${messageList}">
                                    <c:choose>
                                        <c:when test="${msg.sender == 'USER'}">
                                            <div id="msg-container-${msg.messageId}" class="flex items-start gap-3 justify-end msg-container group" data-msg-id="${msg.messageId}">
                                                <div class="flex flex-col items-end gap-1 max-w-[85%]">
                                                    <div class="bg-indigo-600 text-white rounded-2xl p-4 text-sm shadow-sm relative msg-content">
                                                        <p class="leading-relaxed font-medium"><c:out value="${msg.messageContent}"/></p>
                                                    </div>
                                                    <div class="flex items-center gap-3 mr-1 text-gray-500 opacity-0 group-hover:opacity-100 group-focus-within:opacity-100 transition-opacity duration-200">
                                                        <button onclick="editPrompt(this)" class="flex items-center gap-1 hover:text-indigo-400 transition-colors text-[11px] font-medium" title="Sửa lời nhắc">
                                                            <svg xmlns="http://www.w3.org/2000/svg" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9"></path><path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z"></path></svg>
                                                            <span>Sửa & Gửi lại</span>
                                                        </button>
                                                        <button onclick="copyMessageContent(this)" class="flex items-center gap-1 hover:text-indigo-400 transition-colors text-[11px] font-medium" title="Copy">
                                                            <svg xmlns="http://www.w3.org/2000/svg" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"></rect><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path></svg>
                                                            <span class="copy-text">Copy</span>
                                                        </button>
                                                    </div>
                                                </div>
                                                <div class="w-8 h-8 rounded-full bg-indigo-900/60 text-indigo-300 flex items-center justify-center font-bold text-xs uppercase flex-shrink-0 shadow-sm">
                                                    <%= Utils.Html.esc(username != null && !username.isEmpty() ? username.substring(0, 1) : "U")%>
                                                </div>
                                            </div>
                                        </c:when>

                                        <c:otherwise>
                                            <div class="flex items-start gap-3 msg-container group">
                                                <div class="w-8 h-8 rounded-full bg-indigo-600 flex items-center justify-center text-white flex-shrink-0 shadow-sm">
                                                    <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m12 3-1.912 5.886L4.2 10.8 10.088 12.714 12 18.6l1.912-5.886L19.8 10.8l-5.886-1.914Z"/></svg>
                                                </div>
                                                <div class="flex flex-col items-start gap-1 max-w-[85%]">
                                                    <div class="bot-msg-box border rounded-2xl p-4 shadow-sm relative transition-colors duration-200">
                                                        <div class="prose prose-sm prose-invert max-w-none leading-relaxed font-medium markdown-content msg-content"><c:out value="${msg.messageContent}"/></div>
                                                    </div>
                                                    <div class="flex items-center gap-2 ml-2 text-gray-500 opacity-0 group-hover:opacity-100 group-focus-within:opacity-100 transition-opacity duration-200">
                                                        <button onclick="copyMessageContent(this)" class="flex items-center gap-1 hover:text-emerald-400 transition-colors text-[11px] font-medium" title="Copy câu trả lời">
                                                            <svg xmlns="http://www.w3.org/2000/svg" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"></rect><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path></svg>
                                                            <span class="copy-text">Copy</span>
                                                        </button>
                                                    </div>
                                                </div>
                                            </div>
                                        </c:otherwise>
                                    </c:choose>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </div>
                </div>

                <div class="chat-footer-input">
                    <div class="max-w-4xl mx-auto">
                        <div id="chatConfig" class="hidden" data-deadline="<%= Controller.ChatBotController.clientDeadlineSeconds() %>" data-attachment="<c:out value="${attachedDocName}"/>" data-initial="<%= Utils.Html.esc(username != null && !username.isEmpty() ? username.substring(0, 1) : "U")%>"></div>
                        <div id="filePreviewContainer" class="mb-2.5 flex flex-wrap gap-2 ${empty attachedDocName ? 'hidden' : ''}">
                            <c:if test="${not empty attachedDocName}">
                                <div id="attachment-chip" class="flex items-center space-x-2 bg-indigo-900/50 border border-indigo-500 text-indigo-300 px-3 py-1.5 rounded-xl text-xs font-semibold shadow-sm">
                                    <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z"/><path d="M14 2v4a2 2 0 0 0 2 2h4"/></svg>
                                    <span class="max-w-[200px] truncate"><c:out value="${attachedDocName}"/></span>
                                    <button type="button" aria-label="Bỏ tệp đính kèm" onclick="removeAttachedFile()" class="hover:text-red-400 transition-colors ml-1 p-0.5 rounded-full hover:bg-gray-700">
                                        <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="18" x2="18" y2="6"/></svg>
                                    </button>
                                </div>
                            </c:if>
                        </div>

                        <form id="chatUploadForm" action="<%= request.getContextPath()%>/UploadController?action=upload&sessionId=${currentChat.sessionId}" method="POST" enctype="multipart/form-data" class="hidden">
                            <input type="file" id="chatFileInput" aria-label="Chọn tệp đính kèm" name="file" accept=".docx, .pptx, .xlsx, .pdf, .txt" onchange="document.getElementById('chatUploadForm').submit();">
                        </form>

                        <p id="editHint" class="hidden text-xs text-amber-400 mb-1">Đang sửa tin nhắn, gửi sẽ thay tin cũ. Nhấn Esc để hủy.</p>
                        <div class="flex items-center gap-3">
                            <button id="attachBtn" type="button" aria-label="Đính kèm tài liệu mới" onclick="document.getElementById('chatFileInput').click()" class="p-2.5 text-gray-400 hover:text-indigo-400 hover:bg-gray-700 rounded-xl transition-all flex-shrink-0" title="Đính kèm tài liệu mới">
                                <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m21.44 11.05-9.19 9.19a6 6 0 0 1-8.49-8.49l8.57-8.57A4 4 0 1 1 18 8.84l-8.59 8.57a2 2 0 0 1-2.83-2.83l8.49-8.48"/></svg>
                            </button>

                            <div class="chat-input-wrapper flex-1 relative flex items-center border rounded-xl shadow-sm px-4 py-3">
                                <input type="text" id="userChatInput" aria-label="Câu hỏi cho AI" placeholder="Nhập câu hỏi của bạn... (Ấn Enter để gửi)" class="w-full bg-transparent border-none text-sm text-gray-200 placeholder-gray-500 focus:outline-none" onkeydown="handleInputKeyDown(event)"/>
                                <button id="sendBtn" type="button" aria-label="Gửi câu hỏi" onclick="processSendMessage()" class="disabled:opacity-50 absolute right-2 top-1/2 -translate-y-1/2 p-1.5 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 transition-colors shadow-sm flex items-center justify-center">
                                    <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><line x1="22" x2="11" y1="2" y2="13"/><polygon points="22 2 15 22 11 13 2 9 22 2"/></svg>
                                </button>
                            </div>
                        </div>
                        <p class="text-[11px] text-gray-500 font-medium mt-2 text-center tracking-wide">
                            AI có thể mắc lỗi. Hãy kiểm tra kỹ thông tin quan trọng.
                        </p>
                    </div>
                </div>

                <div class="chat-footer-bar">
                    <div class="max-w-4xl mx-auto flex items-center justify-center gap-4 text-xs font-semibold text-gray-400 tracking-wide">
                        <div class="flex items-center gap-1.5">
                            <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="text-indigo-400"><path d="m12 3-1.912 5.886L4.2 10.8 10.088 12.714 12 18.6l1.912-5.886L19.8 10.8l-5.886-1.914Z"/></svg>
                            <span>Hỗ trợ 24/7</span>
                        </div>
                        <span class="text-gray-600 font-light">•</span>
                        <div class="flex items-center gap-1.5">
                            <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="text-indigo-400"><path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z"/><path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z"/></svg>
                            <span>Phân tích tài liệu</span>
                        </div>
                        <span class="text-gray-600 font-light">•</span>
                        <div class="flex items-center gap-1.5">
                            <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="text-indigo-400"><polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/></svg>
                            <span>Hỗ trợ code</span>
                        </div>
                    </div>
                </div>

            </div>
        </main>

        <%@ include file="/WEB-INF/jspf/chat_history.jspf" %>

        <script src="${pageContext.request.contextPath}/js/ui.js"></script>
        <script src="${pageContext.request.contextPath}/js/chat-history.js"></script>
        <script>
            // ==============================================================================
            // CÁC HÀM XỬ LÝ GIAO DIỆN VÀ GỬI TIN NHẮN (ĐÃ CHUYỂN LOGIC ATTACHMENT SANG BACK-END)
            // ==============================================================================

            // Giá trị dạng chữ đi qua thuộc tính data-* (đã escape), không nối vào chuỗi JS.
            const chatConfig = document.getElementById('chatConfig').dataset;
            let currentAttachment = chatConfig.attachment;

            // Trạng thái giữ Id tin nhắn đang chỉnh sửa
            let editingMessageId = null;
            let editingContainer = null;

            function scrollToBottom() {
                const scrollArea = document.getElementById('chatMessageLogs');
                scrollArea.scrollTop = scrollArea.scrollHeight;
            }

            document.addEventListener("DOMContentLoaded", function () {
                document.querySelectorAll('.markdown-content').forEach(el => {
                    const rawText = el.textContent || el.innerText;
                    el.innerHTML = renderMarkdown(rawText);
                });
                scrollToBottom();
            });

            // Xóa đính kèm hiện tại ra khỏi UI và bộ nhớ
            function removeAttachedFile() {
                currentAttachment = "";
                document.getElementById('filePreviewContainer').classList.add('hidden');

                const chip = document.getElementById('attachment-chip');
                if (chip) {
                    chip.style.display = 'none';
                }
            }

            const sendGuard = UI.createGuard();
            const CHAT_URL = '<%= request.getContextPath()%>/ChatBotController';
            const DELETE_URL = '<%= request.getContextPath()%>/SessionController?action=deleteMessagesFrom';
            const CHAT_SESSION_ID = '${currentChat.sessionId}';
            const SYSTEM_ERROR = 'Đã xảy ra lỗi hệ thống. Vui lòng thử lại.';

            function handleInputKeyDown(event) {
                if (event.key === 'Enter') {
                    event.preventDefault();
                    processSendMessage();
                } else if (event.key === 'Escape' && editingContainer) {
                    event.preventDefault();
                    stopEditing();
                    document.getElementById('userChatInput').value = '';
                }
            }

            function startEditing(container) {
                stopEditing();
                editingContainer = container;
                editingMessageId = container.getAttribute('data-msg-id');
                container.style.opacity = '0.5';
                document.getElementById('editHint').classList.remove('hidden');
            }

            function stopEditing() {
                if (editingContainer) {
                    editingContainer.style.opacity = '';
                }
                editingContainer = null;
                editingMessageId = null;
                document.getElementById('editHint').classList.add('hidden');
            }

            function editPrompt(btnEl) {
                if (document.getElementById('userChatInput').disabled) {
                    return;   // đang gửi: không đổi tin đang được thay giữa chừng
                }
                const container = btnEl.closest('.msg-container');
                if (container.getAttribute('data-msg-id').startsWith('temp-')) {
                    alert('Hãy tải lại trang trước khi sửa tin nhắn này.');
                    return;
                }
                let text = container.querySelector('.msg-content').innerText.trim();
                text = text.split('📎 Đã đính kèm:')[0].trim();
                const input = document.getElementById('userChatInput');
                input.value = text;
                input.focus();
                startEditing(container);
            }

            function setSending(sending) {
                ['userChatInput', 'sendBtn', 'attachBtn'].forEach(id => document.getElementById(id).disabled = sending);
            }

            function restoreInput(text, attachment) {
                document.getElementById('userChatInput').value = text;
                if (attachment) {
                    currentAttachment = attachment;
                    document.getElementById('filePreviewContainer').classList.remove('hidden');
                    const chip = document.getElementById('attachment-chip');
                    if (chip) {
                        chip.style.display = '';
                    }
                }
            }

            function appendHtml(html) {
                const logs = document.getElementById('chatLogsContainer');
                logs.insertAdjacentHTML('beforeend', html);
                scrollToBottom();
                return logs.lastElementChild;
            }

            // Một lượt gửi tại một thời điểm, kể cả bước xóa tin cũ.
            function processSendMessage() {
                return sendGuard.run('send', sendMessage);
            }

            async function sendMessage() {
                const input = document.getElementById('userChatInput');
                const text = input.value.trim();
                const attachment = currentAttachment;
                if (!text && !attachment) {
                    return;
                }
                setSending(true);
                try {
                    if (editingContainer) {
                        const del = await UI.postJson(DELETE_URL, {messageId: editingMessageId, sessionId: CHAT_SESSION_ID}, 15000);
                        if (!del.ok) {
                            showChatError(del.message);   // chưa gửi gì: ô nhập và trạng thái sửa giữ nguyên
                            return;
                        }
                        while (editingContainer.nextElementSibling) {
                            editingContainer.nextElementSibling.remove();
                        }
                        editingContainer.remove();
                        stopEditing();
                    }
                    await deliver(text, attachment);
                } finally {
                    setSending(false);
                    input.focus();
                }
            }

            async function deliver(text, attachment) {
                let shown = escapeHtml(text);
                if (attachment) {
                    shown += '<span class="text-indigo-300 text-xs block mt-1">📎 Đã đính kèm: ' + escapeHtml(attachment) + '</span>';
                }
                const tempId = 'temp-' + Date.now();
                const bubble = appendHtml(userBubbleHtml(tempId, shown));
                document.getElementById('userChatInput').value = '';
                removeAttachedFile();
                const typing = appendHtml('<p class="text-xs text-gray-400 animate-pulse">AI đang trả lời...</p>');

                const body = new URLSearchParams({message: text, sessionId: CHAT_SESSION_ID});
                if (attachment) {
                    body.append('attachment', attachment);
                }
                let res;
                try {
                    res = await UI.fetchWithDeadline(CHAT_URL, {method: 'POST',
                        headers: {'Content-Type': 'application/x-www-form-urlencoded'}, body: body.toString()},
                            Number(chatConfig.deadline) * 1000);
                } catch (error) {
                    // Không biết máy chủ đã lưu hay trả lời chưa: giữ tin trên màn hình, trả lại nội dung, yêu cầu kiểm tra.
                    showChatError(error.name === 'TimeoutError' ? UI.MSG.timeout
                            : UI.MSG.offline + ' Hãy tải lại trang để kiểm tra trước khi gửi lại.');
                    restoreInput(text, attachment);
                    return;
                } finally {
                    typing.remove();
                }

                const storedId = res.headers.get('X-Message-Id');
                if (storedId) {
                    bubble.id = 'msg-container-' + storedId;
                    bubble.setAttribute('data-msg-id', storedId);
                }
                if (res.ok) {
                    const welcome = document.getElementById('welcomeBubble');
                    if (welcome) {
                        welcome.remove();
                    }
                    appendHtml(botBubbleHtml(renderMarkdown(res.body)));
                    return;
                }
                // Chỉ hiện thân text/plain của chính ứng dụng; trang HTML của proxy/máy chủ không được lên màn hình.
                const isText = (res.headers.get('Content-Type') || '').startsWith('text/plain');
                showChatError(isText && res.body.trim() ? res.body.trim() : SYSTEM_ERROR);
                restoreInput(text, attachment);
                if (storedId) {
                    startEditing(bubble);   // gửi lại sẽ thay tin đã lưu, không nhân đôi
                } else {
                    bubble.remove();
                }
            }

            function userBubbleHtml(tempMsgId, displayMessage) {
                return `
                <div id="msg-container-`+tempMsgId+`" class="flex items-start gap-3 justify-end msg-container group" data-msg-id="`+tempMsgId+`">
                    <div class="flex flex-col items-end gap-1 max-w-[85%]">
                        <div class="bg-indigo-600 text-white rounded-2xl p-4 text-sm shadow-sm relative msg-content">
                            <p class="leading-relaxed font-medium">` + displayMessage + `</p>
                        </div>
                        <div class="flex items-center gap-3 mr-1 text-gray-500 opacity-0 group-hover:opacity-100 group-focus-within:opacity-100 transition-opacity duration-200">
                            <button onclick="editPrompt(this)" class="flex items-center gap-1 hover:text-indigo-400 transition-colors text-[11px] font-medium" title="Sửa lời nhắc">
                                <svg xmlns="http://www.w3.org/2000/xl" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9"></path><path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z"></path></svg>
                                <span>Sửa & Gửi lại</span>
                            </button>
                            <button onclick="copyMessageContent(this)" class="flex items-center gap-1 hover:text-indigo-400 transition-colors text-[11px] font-medium" title="Copy">
                                <svg xmlns="http://www.w3.org/2000/svg" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"></rect><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path></svg>
                                <span class="copy-text">Copy</span>
                            </button>
                        </div>
                    </div>
                    <div class="w-8 h-8 rounded-full bg-indigo-900/60 text-indigo-300 flex items-center justify-center font-bold text-xs uppercase flex-shrink-0 shadow-sm">
                        ` + escapeHtml(chatConfig.initial) + `
                    </div>
                </div>`;
            }

            function botBubbleHtml(parsedHTML) {
                return `
                    <div class="flex items-start gap-3 msg-container group">
                        <div class="w-8 h-8 rounded-full bg-indigo-600 flex items-center justify-center text-white flex-shrink-0 shadow-sm">
                            <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m12 3-1.912 5.886L4.2 10.8 10.088 12.714 12 18.6l1.912-5.886L19.8 10.8l-5.886-1.914Z"/></svg>
                        </div>
                        <div class="flex flex-col items-start gap-1 max-w-[85%]">
                            <div class="bot-msg-box border rounded-2xl p-4 shadow-sm relative transition-colors duration-200">
                                <div class="prose prose-sm prose-invert max-w-none leading-relaxed font-medium markdown-content msg-content">` + parsedHTML + `</div>
                            </div>
                            <div class="flex items-center gap-2 ml-2 text-gray-500 opacity-0 group-hover:opacity-100 group-focus-within:opacity-100 transition-opacity duration-200">
                                <button onclick="copyMessageContent(this)" class="flex items-center gap-1 hover:text-emerald-400 transition-colors text-[11px] font-medium" title="Copy câu trả lời">
                                    <svg xmlns="http://www.w3.org/2000/svg" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"></rect><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path></svg>
                                    <span class="copy-text">Copy</span>
                                </button>
                            </div>
                        </div>
                    </div>`;
            }

            function showChatError(message) {
                const displayError = escapeHtml(message).replace(/\n/g, '<br>');
                appendHtml(`
                    <div role="alert" class="flex items-start gap-3">
                        <div class="w-8 h-8 rounded-full bg-red-600 flex items-center justify-center text-white flex-shrink-0 shadow-sm">
                            <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>
                        </div>
                        <div class="border border-red-500/30 bg-red-500/10 text-red-400 rounded-2xl p-4 max-w-[85%] text-sm shadow-sm relative">
                            <p class="leading-relaxed font-semibold">` + displayError + `</p>
                        </div>
                    </div>`);
            }

            // --- Xử lý tính năng Copy ---
            function copyMessageContent(btnEl) {
                const container = btnEl.closest('.msg-container');
                const contentEl = container.querySelector('.msg-content');
                
                let textToCopy = contentEl.innerText.trim();

                if(textToCopy.includes("📎 Đã đính kèm:")) {
                    textToCopy = textToCopy.split("📎 Đã đính kèm:")[0].trim();
                }

                navigator.clipboard.writeText(textToCopy).then(() => {
                    const spanEl = btnEl.querySelector('.copy-text');
                    const originalText = spanEl.innerText;
                    
                    spanEl.innerText = "Đã Copy!";
                    btnEl.classList.add('text-emerald-400');
                    
                    setTimeout(() => {
                        spanEl.innerText = originalText;
                        btnEl.classList.remove('text-emerald-400');
                    }, 2000);
                }).catch(err => {
                    console.error('Lỗi khi copy: ', err);
                    alert('Trình duyệt của bạn không hỗ trợ tính năng copy tự động.');
                });
            }
        </script>
    </body>
</html>
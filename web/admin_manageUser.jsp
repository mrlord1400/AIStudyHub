<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8"%>
<%@ page import="Model.DTO.User" %>
<%@ page import="java.util.List" %>
<%
    // 1. Ensure user is logged in AND is an Admin
    HttpSession userSession = request.getSession(false);
    if (userSession == null || userSession.getAttribute("userId") == null) {
        response.sendRedirect(request.getContextPath() + "/login.jsp");
        return;
    }

    String currentUserRole = (String) userSession.getAttribute("role");
    if (!"ADMIN".equalsIgnoreCase(currentUserRole)) {
        response.sendRedirect(request.getContextPath() + "/user_dashboard.jsp");
        return;
    }

    String currentUsername = (String) userSession.getAttribute("username");

    // Grab the user list passed from AdminController
    List<User> userList = (List<User>) request.getAttribute("user_list");
%>
<!DOCTYPE html>
<html lang="vi" class="dark">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>Quản lý người dùng - AI Study Hub Admin</title>

        <script src="https://cdn.tailwindcss.com"></script>
        <script>
            tailwind.config = {darkMode: 'class'}
        </script>
        <link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700&display=swap" rel="stylesheet">

        <style type="text/tailwindcss">
            @layer components {
                .page-body { @apply flex min-h-screen w-full text-gray-800 bg-[#f8f9fa] font-sans dark:bg-gray-900 dark:text-gray-100; }
                .sidebar { @apply w-64 bg-white border-r border-gray-100 flex flex-col justify-between p-4 flex-shrink-0 min-h-screen shadow-sm dark:bg-gray-800 dark:border-gray-700; }
                .nav-link { @apply flex items-center space-x-3 px-4 py-2.5 text-gray-600 hover:bg-gray-50 rounded-xl font-medium text-sm transition-all w-full text-left dark:text-gray-300 dark:hover:bg-gray-700; }
                .nav-link-active { @apply flex items-center space-x-3 px-4 py-2.5 bg-indigo-50 text-indigo-600 rounded-xl font-semibold text-sm transition-colors w-full text-left dark:bg-indigo-900/50 dark:text-indigo-400; }
                .btn-primary { @apply flex items-center justify-center space-x-2 px-5 py-2.5 bg-[#5c3cf5] text-white rounded-xl font-semibold hover:bg-indigo-700 transition-colors text-sm shadow-sm cursor-pointer; }
                .btn-secondary { @apply flex items-center justify-center space-x-2 px-5 py-2.5 bg-white border border-gray-200 text-gray-700 rounded-xl font-semibold hover:bg-gray-50 transition-colors text-sm shadow-sm cursor-pointer dark:bg-gray-800 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700; }
                .form-input { @apply w-full px-4 py-2.5 rounded-xl border border-gray-200 focus:ring-2 focus:ring-indigo-500 focus:border-indigo-500 outline-none transition-all bg-gray-50 focus:bg-white text-sm dark:bg-gray-700 dark:border-gray-600 dark:text-white dark:focus:bg-gray-800; }
                .form-label { @apply block text-sm font-medium text-gray-700 mb-1.5 dark:text-gray-300; }
            }
        </style>
    <%@ include file="/WEB-INF/jspf/csrf_head.jspf" %>
    </head>
    <body class="page-body">

        <aside class="sidebar">
            <div class="space-y-6 w-full">
                <a href="<%= request.getContextPath()%>/MainController?action=listDashboard" class="flex items-center space-x-3 px-2 py-1 transition-opacity hover:opacity-80 block w-full">
                    <div class="w-9 h-9 bg-red-600 rounded-xl flex items-center justify-center text-white shadow-sm">
                        <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z"></path></svg>
                    </div>
                    <span class="font-bold text-gray-900 text-base tracking-tight dark:text-white">Admin Panel</span>
                </a>

                <nav class="space-y-1 w-full">
                    <a href="<%= request.getContextPath()%>/MainController?action=listDashboard" class="nav-link">
                        <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path d="M4 6a2 2 0 012-2h2a2 2 0 012 2v2a2 2 0 01-2 2H6a2 2 0 01-2-2V6zM14 6a2 2 0 012-2h2a2 2 0 012 2v2a2 2 0 01-2 2h-2a2 2 0 01-2-2V6zM4 16a2 2 0 012-2h2a2 2 0 012 2v2a2 2 0 01-2 2H6a2 2 0 01-2-2v-2zM14 16a2 2 0 012-2h2a2 2 0 012 2v2a2 2 0 01-2 2h-2a2 2 0 01-2-2v-2z"/></svg>
                        <span>Dashboard</span>
                    </a>
                    <a href="<%= request.getContextPath()%>/MainController?action=listUsers" class="nav-link-active" aria-current="page">
                        <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M17 20h5v-2a3 3 0 00-5.356-1.857M17 20H7m10 0v-2c0-.656-.126-1.283-.356-1.857M7 20H2v-2a3 3 0 015.356-1.857M7 20v-2c0-.656.126-1.283.356-1.857m0 0a5.002 5.002 0 019.288 0M15 7a3 3 0 11-6 0 3 3 0 016 0zm6 3a2 2 0 11-4 0 2 2 0 014 0zM7 10a2 2 0 11-4 0 2 2 0 014 0z"></path></svg>
                        <span>Quản lý người dùng</span>
                    </a>
                    <a href="<%= request.getContextPath()%>/AdminController?action=listPublicDocs" class="nav-link">
                        <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z"></path></svg>
                        <span>Quản lý tài liệu</span>
                    </a>
                    <a href="<%= request.getContextPath()%>/MainController?action=adminListTransactions" class="nav-link">
                        <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><rect x="2" y="5" width="20" height="14" rx="2"/><line x1="2" y1="10" x2="22" y2="10"/></svg>
                        <span>Quản lý giao dịch</span>
                    </a>
                    <a href="<%= request.getContextPath()%>/admin/system-config" class="nav-link">
                        <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M10.325 4.317c.426-1.756 2.924-1.756 3.35 0a1.724 1.724 0 002.573 1.066c1.543-.94 3.31.826 2.37 2.37a1.724 1.724 0 001.065 2.572c1.756.426 1.756 2.924 0 3.35a1.724 1.724 0 00-1.066 2.573c.94 1.543-.826 3.31-2.37 2.37a1.724 1.724 0 00-2.572 1.065c-.426 1.756-2.924 1.756-3.35 0a1.724 1.724 0 00-2.573-1.066c-1.543.94-3.31-.826-2.37-2.37a1.724 1.724 0 00-1.065-2.572c-1.756-.426-1.756-2.924 0-3.35a1.724 1.724 0 001.066-2.573c-.94-1.543.826-3.31 2.37-2.37.996.608 2.296.07 2.572-1.065z"></path><path stroke-linecap="round" stroke-linejoin="round" d="M15 12a3 3 0 11-6 0 3 3 0 016 0z"></path></svg>
                        <span>Cấu hình hệ thống</span>
                    </a>
                    <a href="<%= request.getContextPath()%>/ReportConfigController" class="nav-link">
                        <svg class="w-5 h-5" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-3L13.732 4c-.77-1.333-2.694-1.333-3.464 0L3.34 16c-.77 1.333.192 3 1.732 3z"></path></svg>
                        <span>Cấu hình Báo cáo</span>
                    </a>
                </nav>
            </div>

            <div class="pt-4 border-t border-gray-100 dark:border-gray-700">
                <a href="<%= request.getContextPath()%>/admin_profile.jsp" class="flex items-center space-x-3 px-2 py-2 mb-2 rounded-xl hover:bg-gray-50 dark:hover:bg-gray-700/50 transition-colors cursor-pointer group">
                    <div class="w-8 h-8 rounded-full bg-red-100 flex items-center justify-center text-red-700 font-bold text-xs uppercase group-hover:bg-red-200 transition-colors"><%= Utils.Html.esc(currentUsername != null && !currentUsername.isEmpty() ? currentUsername.substring(0, 1) : "A")%></div>
                    <div class="flex-1 min-w-0">
                        <p class="text-sm font-bold text-gray-900 truncate dark:text-white group-hover:text-red-600 transition-colors"><%= Utils.Html.esc(currentUsername != null ? currentUsername : "Admin")%></p>
                        <p class="text-[11px] text-gray-400 font-medium">Hồ sơ cá nhân</p>
                    </div>
                </a>
                <a href="<%= request.getContextPath()%>/MainController?action=logout" data-post class="flex items-center space-x-2.5 px-2 py-2 rounded-xl text-sm font-medium text-gray-500 hover:text-red-500 hover:bg-red-50 transition-colors w-full dark:hover:bg-red-900/30">
                    <svg class="w-4 h-4" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" x2="9" y1="12" y2="12"/></svg>
                    <span>Đăng xuất</span>
                </a>
            </div>
        </aside>

        <main class="flex-1 p-8 overflow-y-auto h-screen relative">
            <%@ include file="/WEB-INF/jspf/admin_error_banner.jspf" %>
            <div class="flex justify-between items-center mb-6">
                <h1 class="text-2xl font-bold text-gray-900 tracking-tight dark:text-white">Danh sách người dùng</h1>
                <button onclick="openCreateModal()" class="btn-primary">
                    <svg class="w-4 h-4" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M12 4v16m8-8H4"></path></svg>
                    <span>Thêm tài khoản</span>
                </button>
            </div>

            <div class="bg-white border border-gray-100 rounded-2xl shadow-sm overflow-hidden dark:bg-gray-800 dark:border-gray-700">
                <div class="overflow-x-auto">
                    <table class="w-full text-left text-sm text-gray-600 dark:text-gray-300">
                        <thead class="bg-gray-50 text-xs text-gray-500 uppercase tracking-wider dark:bg-gray-900/50 dark:text-gray-400 border-b border-gray-100 dark:border-gray-700">
                            <tr>
                                <th class="px-6 py-4 font-semibold">ID</th>
                                <th class="px-6 py-4 font-semibold">Người dùng</th>
                                <th class="px-6 py-4 font-semibold">Ví / Tier</th>
                                <th class="px-6 py-4 font-semibold">Phân quyền</th>
                                <th class="px-6 py-4 font-semibold">Trạng thái</th>
                                <th class="px-6 py-4 font-semibold text-right">Thao tác</th>
                            </tr>
                        </thead>
                        <tbody class="divide-y divide-gray-100 dark:divide-gray-700">
                            <% if (userList != null && !userList.isEmpty()) {
                                for (User u : userList) {%>
                            <tr class="hover:bg-gray-50 dark:hover:bg-gray-700/50 transition-colors">
                                <td class="px-6 py-4 font-medium">#<%= u.getUserId()%></td>
                                <td class="px-6 py-4">
                                    <p class="font-bold text-gray-900 dark:text-white"><%= Utils.Html.esc(u.getUsername())%></p>
                                    <p class="text-xs text-gray-500"><%= Utils.Html.esc(u.getEmail() != null ? u.getEmail() : "N/A")%></p>
                                </td>
                                <td class="px-6 py-4">
                                    <p class="font-semibold text-amber-600 dark:text-amber-400"><%= String.format("%,d", u.getBalance())%> Coin</p>
                                    <% if (u.getTierId() < Model.DTO.Tier.PREMIUM) {%>
                                        <p class="text-[11px] text-gray-400 uppercase tracking-wide">Free</p>
                                    <% } else if (u.getTierId() >= Model.DTO.Tier.PREMIUM) {%>
                                        <p class="text-[11px] text-gray-400 uppercase tracking-wide">Premium</p>
                                    <% } %>
                                </td>
                                <td class="px-6 py-4">
                                    <% if ("ADMIN".equals(u.getRole())) { %>
                                    <span class="px-2.5 py-1 text-[11px] font-bold bg-red-100 text-red-700 rounded-lg dark:bg-red-900/30 dark:text-red-400">ADMIN</span>
                                    <% } else {%>
                                    <span class="px-2.5 py-1 text-[11px] font-bold bg-indigo-100 text-indigo-700 rounded-lg dark:bg-indigo-900/30 dark:text-indigo-400"><%= Utils.Html.esc(u.getRole())%></span>
                                    <% } %>
                                </td>
                                <td class="px-6 py-4">
                                    <% if ("ACTIVE".equals(u.getStatus())) { %>
                                    <span class="flex items-center space-x-1.5 text-emerald-600 dark:text-emerald-400 font-medium text-xs">
                                        <span class="w-1.5 h-1.5 bg-emerald-500 rounded-full animate-pulse"></span>
                                        <span>Hoạt động</span>
                                    </span>
                                    <% } else if ("SUSPENDED".equals(u.getStatus())) { %>
                                    <span class="flex items-center space-x-1.5 text-amber-500 font-medium text-xs">
                                        <span class="w-1.5 h-1.5 bg-amber-500 rounded-full"></span>
                                        <span>Tạm khóa</span>
                                    </span>
                                    <% } else { %>
                                    <span class="flex items-center space-x-1.5 text-rose-500 font-medium text-xs">
                                        <span class="w-1.5 h-1.5 bg-rose-500 rounded-full"></span>
                                        <span>Banned</span>
                                    </span>
                                    <% }%>
                                </td>
                                <td class="px-6 py-4 text-right space-x-2">
                                    <button type="button" class="js-edit-user p-2 text-gray-400 hover:text-indigo-600 hover:bg-indigo-50 rounded-lg transition-colors dark:hover:bg-gray-700 inline-flex" data-id="<%= u.getUserId()%>" data-username="<%= Utils.Html.esc(u.getUsername())%>" data-email="<%= Utils.Html.esc(u.getEmail() != null ? u.getEmail() : "")%>" data-balance="<%= u.getBalance()%>" data-role="<%= Utils.Html.esc(u.getRole())%>" data-tier="<%= u.getTierId()%>" data-status="<%= Utils.Html.esc(u.getStatus())%>" title="Chỉnh sửa" aria-label="Chỉnh sửa <%= Utils.Html.esc(u.getUsername())%>">
                                        <svg class="w-4 h-4" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M11 5H6a2 2 0 00-2 2v11a2 2 0 002 2h11a2 2 0 002-2v-5m-1.414-9.414a2 2 0 112.828 2.828L11.828 15H9v-2.828l8.586-8.586z"></path></svg>
                                    </button>

                                    <form action="<%= request.getContextPath()%>/AdminController" method="POST" class="inline-block" onsubmit="return confirm('CẢNH BÁO: Hành động này sẽ xóa vĩnh viễn người dùng này cùng toàn bộ tài liệu và lịch sử chat của họ. Bạn có chắc chắn?');">
                                        <input type="hidden" name="action" value="deleteUser" />
                                        <input type="hidden" name="user_id" value="<%= u.getUserId()%>" />
                                        <button type="submit" class="p-2 text-gray-400 hover:text-red-600 hover:bg-red-50 rounded-lg transition-colors dark:hover:bg-gray-700 inline-flex" title="Xóa tài khoản" aria-label="Xóa tài khoản <%= Utils.Html.esc(u.getUsername())%>">
                                            <svg class="w-4 h-4" fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16"></path></svg>
                                        </button>
                                    </form>
                                </td>
                            </tr>
                            <%  }
                            } else { %>
                                <tr>
                                    <td colspan="6" class="px-6 py-8 text-center text-gray-500">Chưa có dữ liệu người dùng.</td>
                                </tr>
                            <% }%>
                        </tbody>
                    </table>
                </div>
            </div>
            <%@ include file="/WEB-INF/jspf/pager.jspf" %>
        </main>

        <div id="createUserModal" role="dialog" aria-modal="true" aria-labelledby="createUserTitle" class="fixed inset-0 z-50 hidden bg-gray-900/60 backdrop-blur-sm flex justify-center items-center">
            <div class="bg-white w-full max-w-md rounded-2xl p-6 shadow-2xl dark:bg-gray-800">
                <h2 id="createUserTitle" class="text-xl font-bold text-gray-900 mb-6 dark:text-white">Thêm người dùng mới</h2>
                <form action="<%= request.getContextPath()%>/AdminController" method="POST" class="space-y-4">
                    <input type="hidden" name="action" value="createUser" />

                    <div>
                        <label for="newUserName" class="form-label">Tên đăng nhập</label>
                        <input id="newUserName" type="text" name="username" required class="form-input" placeholder="Nhập username..." />
                    </div>
                    <div>
                        <label for="newUserEmail" class="form-label">Email</label>
                        <input id="newUserEmail" type="email" name="email" required class="form-input" placeholder="example@mail.com" />
                    </div>
                    <div>
                        <label for="newUserPassword" class="form-label">Mật khẩu</label>
                        <input id="newUserPassword" type="password" name="password" required class="form-input" placeholder="••••••••" />
                    </div>
                    <div>
                        <label class="form-label" for="newAccountType">Loại tài khoản</label>
                        <select name="role" id="newAccountType" class="form-input cursor-pointer">
                            <option value="STUDENT">Học viên (Free)</option>
                            <option value="PREMIUM">Học viên (Premium)</option>
                            <option value="ADMIN">Admin (Quản trị viên)</option>
                        </select>
                    </div>

                    <div class="flex justify-end space-x-3 pt-4">
                        <button type="button" data-dialog-close onclick="closeCreateModal()" class="btn-secondary">Hủy</button>
                        <button type="submit" class="btn-primary">Tạo tài khoản</button>
                    </div>
                </form>
            </div>
        </div>

        <div id="editUserModal" role="dialog" aria-modal="true" aria-labelledby="editUserTitle" class="fixed inset-0 z-50 hidden bg-gray-900/60 backdrop-blur-sm flex justify-center items-center">
            <div class="bg-white w-full max-w-lg rounded-2xl p-6 shadow-2xl dark:bg-gray-800">
                <h2 id="editUserTitle" class="text-xl font-bold text-gray-900 mb-6 dark:text-white">Cập nhật thông tin</h2>
                <form action="<%= request.getContextPath()%>/AdminController" method="POST" class="space-y-4">
                    <input type="hidden" name="action" value="updateUser" />
                    <input type="hidden" name="user_id" id="editUserId" />

                    <div class="grid grid-cols-2 gap-4">
                        <div>
                            <label for="editUsername" class="form-label">Tên đăng nhập</label>
                            <input type="text" name="newUsername" id="editUsername" required class="form-input" />
                        </div>
                        <div>
                            <label for="editEmail" class="form-label">Email</label>
                            <input type="email" name="newEmail" id="editEmail" required class="form-input" />
                        </div>
                    </div>

                    <div class="grid grid-cols-2 gap-4">
                        <div>
                            <label for="editBalance" class="form-label">Số dư Coin</label>
                            <input type="number" name="newBalance" id="editBalance" required class="form-input" min="0" />
                        </div>
                        <div>
                            <label for="editTier" class="form-label">Cấp bậc (Tier ID)</label>
                            <select name="newTierId" id="editTier" class="form-input cursor-pointer">
                                <option value="2">Free</option>
                                <option value="3">Premium</option>
                            </select>
                        </div>
                    </div>

                    <div class="grid grid-cols-2 gap-4">
                        <div>
                            <label for="editRole" class="form-label">Phân quyền (Role)</label>
                            <select name="newRole" id="editRole" class="form-input cursor-pointer">
                                <option value="STUDENT">STUDENT</option>
                                <option value="ADMIN">ADMIN</option>
                            </select>
                        </div>
                        <div>
                            <label for="editStatus" class="form-label">Trạng thái</label>
                            <select name="newStatus" id="editStatus" class="form-input cursor-pointer">
                                <option value="ACTIVE">Hoạt động (ACTIVE)</option>
                                <option value="SUSPENDED">Tạm khóa (SUSPENDED)</option>
                                <option value="BANNED">Cấm (BANNED)</option>
                            </select>
                        </div>
                    </div>

                    <div class="flex justify-end space-x-3 pt-4 border-t border-gray-100 dark:border-gray-700 mt-6">
                        <button type="button" data-dialog-close onclick="closeEditModal()" class="btn-secondary">Hủy</button>
                        <button type="submit" class="btn-primary">Lưu thay đổi</button>
                    </div>
                </form>
            </div>
        </div>

        <script>
            function openCreateModal() {
                document.getElementById('createUserModal').classList.remove('hidden');
            }

            function closeCreateModal() {
                document.getElementById('createUserModal').classList.add('hidden');
            }

            // Giá trị của dòng nằm trong thuộc tính data-* (đã escape phía server), không nối vào onclick.
            function openEditModal(btn) {
                const d = btn.dataset;
                document.getElementById('editUserId').value = d.id;
                document.getElementById('editUsername').value = d.username;
                document.getElementById('editEmail').value = d.email;
                document.getElementById('editBalance').value = d.balance;
                document.getElementById('editRole').value = d.role;
                document.getElementById('editTier').value = d.tier;
                document.getElementById('editStatus').value = d.status;
                document.getElementById('editUserModal').classList.remove('hidden');
            }

            document.querySelectorAll('.js-edit-user').forEach(function (btn) {
                btn.addEventListener('click', function () {
                    openEditModal(btn);
                });
            });

            function closeEditModal() {
                document.getElementById('editUserModal').classList.add('hidden');
            }
        </script>
    </body>
</html>
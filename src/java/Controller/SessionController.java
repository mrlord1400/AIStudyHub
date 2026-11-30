package Controller;

import Model.DAO.ChatMessageDAO;
import Model.DTO.ChatSession;
import Model.DAO.ChatSessionDAO;
import Model.DTO.ChatMessage;

import Utils.Access;
import Utils.ApiResponse;
import Utils.Errors;
import com.google.gson.Gson;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet(name = "SessionController", urlPatterns = {"/SessionController"})
public class SessionController extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(SessionController.class.getName());

    private static final String MSG_LOGIN_REQUIRED = "Vui lòng đăng nhập";
    private static final String MSG_BAD_ID = "ID không hợp lệ";
    private static final String MSG_BAD_DATA = "Dữ liệu không hợp lệ";
    private static final String MSG_SESSION_NOT_FOUND = "Không tìm thấy phiên trò chuyện";

    protected void processRequest(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        request.setCharacterEncoding("UTF-8");
        String action = request.getParameter("action");

        if (action == null) {
            action = "chatMain";
        }

        try {
            switch (action) {
                case "chatMain":
                    handleChatMain(request, response);
                    break;

                case "createSession":
                    handleCreateSession(request, response);
                    break;

                case "viewSession":
                    handleViewSession(request, response);
                    break;

                case "updateSessionName":
                    handleUpdateSessionName(request, response);
                    break;

                case "deleteSession":
                    handleDeleteSession(request, response);
                    break;

                case "findSessionByName":
                    handleFindSessionByName(request, response);
                    break;

                case "pinSession":
                    handlePinSession(request, response);
                    break;

                case "deleteMessagesFrom":
                    handleDeleteMessagesFrom(request, response);
                    break;

                default:
                    response.sendRedirect(request.getContextPath() + "/SessionController?action=chatMain");
                    break;
            }
        } catch (Exception e) {
            Errors.systemError(request, response, LOG, "chat session request failed", e);
        }
    }

    private void handleChatMain(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }

        int userId = (int) session.getAttribute("userId");
        ChatSessionDAO dao = new ChatSessionDAO();

        List<ChatSession> chatHistory = dao.getAllSessionsByUserId(userId);
        request.setAttribute("chatHistory", chatHistory);

        request.getRequestDispatcher("/chat_main.jsp").forward(request, response);
    }

    private void handleViewSession(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }

        int userId = (int) session.getAttribute("userId");
        String sessionIdStr = request.getParameter("sessionId");

        try {
            int sessionId = Integer.parseInt(sessionIdStr);
            ChatSessionDAO dao = new ChatSessionDAO();

            ChatSession currentChat = dao.getSessionById(sessionId);

            if (currentChat == null || currentChat.getUserId() != userId) {
                response.sendRedirect(request.getContextPath() + "/SessionController?action=chatMain&error=unauthorized");
                return;
            }

            List<ChatSession> chatHistory = dao.getAllSessionsByUserId(userId);
            ChatMessageDAO messageDao = new ChatMessageDAO();
            List<ChatMessage> messageList = messageDao.getAllDisplayableMessage(sessionId);

            String isAttached = request.getParameter("attached");
            if ("true".equals(isAttached)) {
                String attachedDoc = (String) request.getSession().getAttribute("newAttachedDocTitle");
                if (attachedDoc != null) {
                    request.setAttribute("attachedDocName", attachedDoc);
                    request.getSession().removeAttribute("newAttachedDocTitle"); 
                }
            }

            request.setAttribute("messageList", messageList);
            request.setAttribute("currentChat", currentChat);
            request.setAttribute("chatHistory", chatHistory);
            request.getRequestDispatcher("/chat_session.jsp").forward(request, response);

        } catch (NumberFormatException e) {
            response.sendRedirect(request.getContextPath() + "/SessionController?action=chatMain&error=invalid_id");
        }
    }

    private void handleCreateSession(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }

        int userId = (int) session.getAttribute("userId");
        String sessionName = request.getParameter("sessionName");

        if (sessionName == null || sessionName.trim().isEmpty()) {
            sessionName = "Cuộc trò chuyện mới";
        }

        ChatSessionDAO dao = new ChatSessionDAO();
        ChatSession newChatSession = dao.createSession(sessionName, userId);

        if (newChatSession != null) {
            response.sendRedirect(request.getContextPath() + "/SessionController?action=viewSession&sessionId=" + newChatSession.getSessionId());
        } else {
            response.sendRedirect(request.getContextPath() + "/SessionController?action=chatMain&error=create_failed");
        }
    }

    // Các handler JSON dưới đây dùng ApiResponse (Conv §6): status HTTP thật + {"ok":..,"code":..,"message":..}.

    private void handleUpdateSessionName(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            ApiResponse.error(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", MSG_LOGIN_REQUIRED);
            return;
        }

        String sessionIdStr = request.getParameter("sessionId");
        String sessionNewName = request.getParameter("sessionNewName");

        if (sessionIdStr == null || sessionNewName == null || sessionNewName.trim().isEmpty()) {
            ApiResponse.error(response, HttpServletResponse.SC_BAD_REQUEST, "INVALID_INPUT", "Tên không hợp lệ");
            return;
        }

        int sessionId;
        try {
            sessionId = Integer.parseInt(sessionIdStr);
        } catch (NumberFormatException e) {
            ApiResponse.error(response, HttpServletResponse.SC_BAD_REQUEST, "INVALID_INPUT", MSG_BAD_ID);
            return;
        }

        if (new ChatSessionDAO().updateSessionNameForOwner(sessionId, userId, sessionNewName.trim())) {
            ApiResponse.ok(response, null);
        } else {
            // Không tồn tại HOẶC không phải của bạn: trả lời giống nhau (D-06)
            ApiResponse.error(response, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", MSG_SESSION_NOT_FOUND);
        }
    }

    private void handleDeleteSession(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            ApiResponse.error(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", MSG_LOGIN_REQUIRED);
            return;
        }

        int sessionId;
        try {
            sessionId = Integer.parseInt(request.getParameter("sessionId"));
        } catch (NumberFormatException e) {
            ApiResponse.error(response, HttpServletResponse.SC_BAD_REQUEST, "INVALID_INPUT", MSG_BAD_ID);
            return;
        }

        ChatSession sessionToDelete = new ChatSession();
        sessionToDelete.setSessionId(sessionId);
        sessionToDelete.setSessionName(request.getParameter("sessionName"));
        sessionToDelete.setUserId(userId);

        if (new ChatSessionDAO().deleteSession(sessionToDelete)) {
            ApiResponse.ok(response, null);
        } else {
            ApiResponse.error(response, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", MSG_SESSION_NOT_FOUND);
        }
    }

    private void handleFindSessionByName(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            ApiResponse.error(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", MSG_LOGIN_REQUIRED);
            return;
        }

        String searchName = request.getParameter("sessionName");
        if (searchName == null) {
            searchName = "";
        }

        List<ChatSession> searchResults = new ChatSessionDAO().findSessionByName(userId, searchName);

        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        for (ChatSession found : searchResults) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("sessionId", found.getSessionId());
            item.put("sessionName", found.getSessionName());
            items.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("sessions", items);
        ApiResponse.ok(response, data);
    }

    private void handlePinSession(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            ApiResponse.error(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", MSG_LOGIN_REQUIRED);
            return;
        }

        String sessionIdStr = request.getParameter("sessionId");
        String pinnedStr = request.getParameter("isPinned");

        if (sessionIdStr == null || pinnedStr == null) {
            ApiResponse.error(response, HttpServletResponse.SC_BAD_REQUEST, "INVALID_INPUT", MSG_BAD_DATA);
            return;
        }

        int sessionId;
        try {
            sessionId = Integer.parseInt(sessionIdStr);
        } catch (NumberFormatException e) {
            ApiResponse.error(response, HttpServletResponse.SC_BAD_REQUEST, "INVALID_INPUT", MSG_BAD_ID);
            return;
        }
        boolean isPinned = Boolean.parseBoolean(pinnedStr);

        if (new ChatSessionDAO().pinSessionForOwner(sessionId, userId, isPinned)) {
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("isPinned", isPinned);
            ApiResponse.ok(response, data);
        } else {
            ApiResponse.error(response, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", MSG_SESSION_NOT_FOUND);
        }
    }

    private void handleDeleteMessagesFrom(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            ApiResponse.error(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", MSG_LOGIN_REQUIRED);
            return;
        }

        String sessionIdStr = request.getParameter("sessionId");
        String messageIdStr = request.getParameter("messageId");

        if (sessionIdStr == null || messageIdStr == null) {
            ApiResponse.error(response, HttpServletResponse.SC_BAD_REQUEST, "INVALID_INPUT", MSG_BAD_DATA);
            return;
        }

        int sessionId;
        int messageId;
        try {
            sessionId = Integer.parseInt(sessionIdStr);
            messageId = Integer.parseInt(messageIdStr);
        } catch (NumberFormatException e) {
            ApiResponse.error(response, HttpServletResponse.SC_BAD_REQUEST, "INVALID_INPUT", MSG_BAD_ID);
            return;
        }

        if (new ChatMessageDAO().deleteMessagesFromId(messageId, sessionId, userId)) {
            ApiResponse.ok(response, null);
        } else {
            ApiResponse.error(response, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", MSG_SESSION_NOT_FOUND);
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        processRequest(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        processRequest(request, response);
    }
}
package Controller;

import Model.DAO.ChatMessageDAO;
import Model.DTO.ChatSession;
import Model.DAO.ChatSessionDAO;
import Model.DTO.ChatMessage;

import Utils.Access;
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
            LOG.log(Level.SEVERE, "chat session request failed", e);
            response.sendRedirect(request.getContextPath() + "/login.jsp?error=system_error");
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

    private void handleUpdateSessionName(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        PrintWriter out = response.getWriter();

        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            out.print("{\"success\": false, \"message\": \"Vui lòng đăng nhập\"}");
            return;
        }

        String sessionIdStr = request.getParameter("sessionId");
        String sessionNewName = request.getParameter("sessionNewName");

        if (sessionIdStr == null || sessionNewName == null || sessionNewName.trim().isEmpty()) {
            out.print("{\"success\": false, \"message\": \"Tên không hợp lệ\"}");
            return;
        }

        try {
            int sessionId = Integer.parseInt(sessionIdStr);

            ChatSessionDAO dao = new ChatSessionDAO();
            boolean success = dao.updateSessionNameForOwner(sessionId, userId, sessionNewName.trim());

            if (success) {
                out.print("{\"success\": true}");
            } else {
                // Không tồn tại HOẶC không phải của bạn: trả lời giống nhau (D-06)
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                out.print("{\"success\": false, \"message\": \"Không tìm thấy phiên trò chuyện\"}");
            }
        } catch (NumberFormatException e) {
            out.print("{\"success\": false, \"message\": \"ID không hợp lệ\"}");
        }
    }

    private void handleDeleteSession(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        PrintWriter out = response.getWriter();

        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            out.print("{\"success\": false}");
            return;
        }

        int userId = (int) session.getAttribute("userId");
        String sessionIdStr = request.getParameter("sessionId");
        String sessionName = request.getParameter("sessionName");

        try {
            int sessionId = Integer.parseInt(sessionIdStr);

            ChatSession sessionToDelete = new ChatSession();
            sessionToDelete.setSessionId(sessionId);
            sessionToDelete.setSessionName(sessionName);
            sessionToDelete.setUserId(userId);

            ChatSessionDAO dao = new ChatSessionDAO();
            boolean success = dao.deleteSession(sessionToDelete);

            out.print("{\"success\": " + success + "}");
        } catch (NumberFormatException e) {
            out.print("{\"success\": false}");
        }
    }

    private void handleFindSessionByName(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        PrintWriter out = response.getWriter();

        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            out.print("[]");
            return;
        }

        String searchName = request.getParameter("sessionName");
        if (searchName == null) {
            searchName = "";
        }

        ChatSessionDAO dao = new ChatSessionDAO();
        List<ChatSession> searchResults = dao.findSessionByName(userId, searchName);

        // Gson thoát đúng mọi ký tự đặc biệt (tên session do người dùng nhập)
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        for (ChatSession found : searchResults) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("sessionId", found.getSessionId());
            item.put("sessionName", found.getSessionName());
            items.add(item);
        }
        out.print(new Gson().toJson(items));
    }

    private void handlePinSession(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        PrintWriter out = response.getWriter();

        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            out.print("{\"success\": false, \"message\": \"Vui lòng đăng nhập\"}");
            return;
        }

        String sessionIdStr = request.getParameter("sessionId");
        String pinnedStr = request.getParameter("isPinned"); 

        if (sessionIdStr == null || pinnedStr == null) {
            out.print("{\"success\": false, \"message\": \"Dữ liệu không hợp lệ\"}");
            return;
        }

        try {
            int sessionId = Integer.parseInt(sessionIdStr);
            boolean isPinned = Boolean.parseBoolean(pinnedStr);

            ChatSessionDAO dao = new ChatSessionDAO();
            boolean success = dao.pinSessionForOwner(sessionId, userId, isPinned);

            if (success) {
                out.print("{\"success\": true, \"isPinned\": " + isPinned + "}");
            } else {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                out.print("{\"success\": false, \"message\": \"Không tìm thấy phiên trò chuyện\"}");
            }
        } catch (NumberFormatException e) {
            out.print("{\"success\": false, \"message\": \"ID không hợp lệ\"}");
        }
    }

    private void handleDeleteMessagesFrom(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        PrintWriter out = response.getWriter();

        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            out.print("{\"success\": false, \"message\": \"Vui lòng đăng nhập\"}");
            return;
        }

        String sessionIdStr = request.getParameter("sessionId");
        String messageIdStr = request.getParameter("messageId");

        if (sessionIdStr == null || messageIdStr == null) {
            out.print("{\"success\": false, \"message\": \"Dữ liệu không hợp lệ\"}");
            return;
        }

        try {
            int sessionId = Integer.parseInt(sessionIdStr);
            int messageId = Integer.parseInt(messageIdStr);

            ChatMessageDAO dao = new ChatMessageDAO();
            boolean success = dao.deleteMessagesFromId(messageId, sessionId, userId);

            if (success) {
                out.print("{\"success\": true}");
            } else {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                out.print("{\"success\": false, \"message\": \"Không tìm thấy phiên trò chuyện\"}");
            }
        } catch (NumberFormatException e) {
            out.print("{\"success\": false, \"message\": \"ID không hợp lệ\"}");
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
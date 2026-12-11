<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" isErrorPage="true" session="false"%>
<%
    // Trang lỗi chung (T5.3): không in exception, đường dẫn hay stack trace; chỉ câu chung và mã yêu cầu (Conv §6, §7).
    // Chi tiết nằm trong log, tìm theo mã này. Không gọi DAO/DB ở đây: trang lỗi không được tự lỗi.
    Object statusAttr = request.getAttribute("javax.servlet.error.status_code");
    int status = (statusAttr instanceof Integer) ? (Integer) statusAttr : 500;
    String title;
    String message;
    switch (status) {
        case 400:
            title = "Yêu cầu không hợp lệ";
            message = "Yêu cầu của bạn không hợp lệ. Vui lòng kiểm tra lại và thử lại.";
            break;
        case 401:
        case 403:
            title = "Không có quyền truy cập";
            message = "Bạn không có quyền truy cập trang này.";
            break;
        case 404:
            title = "Không tìm thấy";
            message = "Không tìm thấy trang hoặc tài liệu bạn yêu cầu.";
            break;
        case 405:
            title = "Thao tác không được phép";
            message = "Thao tác này không được phép.";
            break;
        default:
            title = "Đã xảy ra lỗi";
            message = Utils.Errors.SYSTEM_MESSAGE;
            status = 500;
    }
    String requestId = Utils.RequestContext.of(request);
%>
<!DOCTYPE html>
<html lang="vi">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <meta name="robots" content="noindex">
        <title>AI Study Hub - <%= Utils.Html.esc(title) %></title>
        <style>
            body { margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
                   background: #111827; color: #f3f4f6; font-family: Inter, system-ui, sans-serif; }
            .card { max-width: 28rem; margin: 1rem; padding: 2rem; background: #1f2937; border-radius: 1rem; text-align: center; }
            h1 { margin: 0 0 .5rem; font-size: 3rem; color: #a78bfa; }
            h2 { margin: 0 0 1rem; font-size: 1.25rem; }
            p { margin: .5rem 0; color: #d1d5db; }
            .rid { margin-top: 1.25rem; font-size: .8rem; color: #9ca3af; }
            .rid code { color: #e5e7eb; user-select: all; }
            a.btn { display: inline-block; margin-top: 1.5rem; padding: .6rem 1.4rem; border-radius: .5rem;
                    background: #5c3cf5; color: #fff; text-decoration: none; font-weight: 600; }
        </style>
    </head>
    <body>
        <main class="card">
        <div role="alert">
            <h1><%= status %></h1>
            <h2><%= Utils.Html.esc(title) %></h2>
            <p><%= Utils.Html.esc(message) %></p>
            <p class="rid">Mã yêu cầu: <code><%= Utils.Html.esc(requestId) %></code><br>Nếu lỗi lặp lại, hãy gửi mã này cho quản trị viên.</p>
            <a class="btn" href="<%= request.getContextPath() %>/login.jsp">Về trang chủ</a>
        </div>
        </main>
    </body>
</html>

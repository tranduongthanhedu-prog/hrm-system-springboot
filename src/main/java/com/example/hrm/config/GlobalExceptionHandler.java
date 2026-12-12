package com.example.hrm.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public String handleNotFound(HttpServletRequest request, HttpServletResponse response, Model model) {
        return renderError(
                HttpStatus.NOT_FOUND.value(),
                "Không tìm thấy trang",
                "Đường dẫn bạn truy cập không tồn tại hoặc đã bị thay đổi.",
                request,
                response,
                model
        );
    }

    @ExceptionHandler(ResponseStatusException.class)
    public String handleResponseStatus(
            ResponseStatusException ex,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model
    ) {
        int code = ex.getStatusCode().value();
        String title = switch (code) {
            case 403 -> "Không có quyền truy cập";
            case 404 -> "Không tìm thấy trang";
            case 400 -> "Yêu cầu không hợp lệ";
            default -> "Đã xảy ra lỗi hệ thống";
        };
        String message = (ex.getReason() != null && !ex.getReason().isBlank())
                ? ex.getReason()
                : defaultMessageForStatus(code);
        return renderError(code, title, message, request, response, model);
    }

    @ExceptionHandler({
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            IllegalArgumentException.class
    })
    public String handleBadRequest(HttpServletRequest request, HttpServletResponse response, Model model) {
        return renderError(
                HttpStatus.BAD_REQUEST.value(),
                "Yêu cầu không hợp lệ",
                "Dữ liệu hoặc tham số gửi lên chưa đúng định dạng. Vui lòng kiểm tra lại.",
                request,
                response,
                model
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public String handleDataIntegrity(HttpServletRequest request, HttpServletResponse response, Model model) {
        return renderError(
                HttpStatus.CONFLICT.value(),
                "Xung đột dữ liệu",
                "Dữ liệu bị trùng lặp hoặc đang được liên kết bởi bản ghi khác trong hệ thống.",
                request,
                response,
                model
        );
    }

    @ExceptionHandler(Exception.class)
    public String handleGenericException(HttpServletRequest request, HttpServletResponse response, Model model) {
        return renderError(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "Đã xảy ra lỗi hệ thống",
                "Hệ thống gặp sự cố ngoài ý muốn. Vui lòng quay lại và thử lại sau.",
                request,
                response,
                model
        );
    }

    private String renderError(
            int statusCode,
            String title,
            String message,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model
    ) {
        response.setStatus(statusCode);
        model.addAttribute("statusCode", statusCode);
        model.addAttribute("errorTitle", title);
        model.addAttribute("errorMessage", message);
        model.addAttribute("backUrl", resolveBackUrl(request));
        return "error";
    }

    private String resolveBackUrl(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            return "/login";
        }
        String role = String.valueOf(session.getAttribute("role"));
        if ("ADMIN".equalsIgnoreCase(role) || "HR".equalsIgnoreCase(role)) {
            return "/admin/dashboard";
        }
        return "/employee/attendance";
    }

    private String defaultMessageForStatus(int code) {
        return switch (code) {
            case 403 -> "Bạn không có quyền truy cập vào tài nguyên hoặc chức năng này.";
            case 404 -> "Đường dẫn bạn truy cập không tồn tại hoặc đã bị thay đổi.";
            case 400 -> "Dữ liệu hoặc tham số gửi lên chưa hợp lệ.";
            default -> "Hệ thống gặp sự cố ngoài ý muốn. Vui lòng thử lại sau.";
        };
    }
}

package com.example.hrm.config;

import com.example.hrm.entity.User;
import com.example.hrm.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.support.RequestContextUtils;

import java.util.Optional;

@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final UserRepository userRepository;

    public AuthInterceptor(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String contextPath = request.getContextPath();
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            response.sendRedirect(contextPath + "/login");
            return false;
        }

        Object userIdObj = session.getAttribute("userId");
        if (!(userIdObj instanceof Long userId)) {
            session.invalidate();
            response.sendRedirect(contextPath + "/login");
            return false;
        }

        Optional<User> userOpt = userRepository.findByIdWithEmployee(userId);
        if (userOpt.isEmpty() || !"ACTIVE".equalsIgnoreCase(userOpt.get().getStatus())) {
            session.invalidate();
            response.sendRedirect(contextPath + "/login?locked=true");
            return false;
        }

        User user = userOpt.get();
        String role = user.getRole() != null ? user.getRole().trim().toUpperCase() : "";
        String displayName = (user.getEmployee() != null && user.getEmployee().getFullName() != null)
                ? user.getEmployee().getFullName()
                : user.getUsername();

        // Đồng bộ lại thông tin mới nhất từ DB vào session
        session.setAttribute("role", role);
        session.setAttribute("displayName", displayName);
        if (user.getEmployee() != null) {
            session.setAttribute("employeeId", user.getEmployee().getId());
        } else {
            session.removeAttribute("employeeId");
        }

        String uri = request.getRequestURI();
        String path = uri.startsWith(contextPath) ? uri.substring(contextPath.length()) : uri;

        // Chỉ ADMIN mới được truy cập quản lý tài khoản /admin/users/**
        if (path.equals("/admin/users") || path.startsWith("/admin/users/") || path.startsWith("/admin/users;")) {
            if (!"ADMIN".equalsIgnoreCase(role)) {
                String target = "HR".equalsIgnoreCase(role) ? "/admin/dashboard" : "/employee/attendance";
                FlashMapManager flashMapManager = RequestContextUtils.getFlashMapManager(request);
                if (flashMapManager != null) {
                    FlashMap flashMap = new FlashMap();
                    flashMap.put("errorMessage", "Bạn không có quyền truy cập chức năng quản lý tài khoản.");
                    flashMapManager.saveOutputFlashMap(flashMap, request, response);
                }
                response.sendRedirect(contextPath + target);
                return false;
            }
        }

        // Khu vực /admin/** chỉ cho phép ADMIN và HR
        if (path.equals("/admin") || path.startsWith("/admin/") || path.startsWith("/admin;")) {
            if (!"ADMIN".equalsIgnoreCase(role) && !"HR".equalsIgnoreCase(role)) {
                response.sendRedirect(contextPath + "/employee/attendance");
                return false;
            }
        }

        return true;
    }
}

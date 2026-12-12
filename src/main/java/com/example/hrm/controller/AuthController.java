package com.example.hrm.controller;

import com.example.hrm.entity.User;
import com.example.hrm.repository.UserRepository;
import com.example.hrm.util.PasswordUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

@Controller
public class AuthController {

    private final UserRepository userRepository;

    public AuthController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/")
    public String home(HttpSession session) {
        if (session.getAttribute("userId") == null) {
            return "redirect:/login";
        }
        String role = String.valueOf(session.getAttribute("role"));
        if ("ADMIN".equalsIgnoreCase(role) || "HR".equalsIgnoreCase(role)) {
            return "redirect:/admin/dashboard";
        }
        return "redirect:/employee/attendance";
    }

    @GetMapping("/login")
    public String showLoginForm(
            @RequestParam(value = "locked", required = false) Boolean locked,
            HttpSession session,
            Model model
    ) {
        if (session.getAttribute("userId") != null) {
            return home(session);
        }
        if (Boolean.TRUE.equals(locked)) {
            model.addAttribute("error", "Tài khoản của bạn đang bị khóa hoặc phiên đăng nhập không còn hợp lệ.");
        }
        return "login";
    }

    @PostMapping("/login")
    public String processLogin(
            @RequestParam("username") String username,
            @RequestParam("password") String password,
            HttpServletRequest request,
            Model model
    ) {
        String trimmedUsername = username != null ? username.trim() : "";
        Optional<User> userOpt = userRepository.findByUsernameWithEmployee(trimmedUsername);

        if (userOpt.isEmpty() || !PasswordUtil.matches(password, userOpt.get().getPassword())) {
            model.addAttribute("error", "Tên đăng nhập hoặc mật khẩu không chính xác.");
            model.addAttribute("username", trimmedUsername);
            return "login";
        }

        User user = userOpt.get();
        if (!"ACTIVE".equalsIgnoreCase(user.getStatus())) {
            model.addAttribute("error", "Tài khoản của bạn đang bị khóa hoặc chưa kích hoạt.");
            model.addAttribute("username", trimmedUsername);
            return "login";
        }

        // Tự động nâng cấp mật khẩu mẫu dạng plain-text sang BCrypt khi đăng nhập thành công
        if (!PasswordUtil.isBcryptHash(user.getPassword())) {
            user.setPassword(PasswordUtil.encode(password));
            userRepository.save(user);
        }

        String displayName = (user.getEmployee() != null && user.getEmployee().getFullName() != null)
                ? user.getEmployee().getFullName()
                : user.getUsername();
        String normalizedRole = user.getRole() != null ? user.getRole().trim().toUpperCase() : "EMPLOYEE";

        // Tạo session mới để chống session fixation và tránh tồn dư thuộc tính cũ
        HttpSession oldSession = request.getSession(false);
        if (oldSession != null) {
            oldSession.invalidate();
        }
        HttpSession session = request.getSession(true);

        session.setAttribute("userId", user.getId());
        session.setAttribute("username", user.getUsername());
        session.setAttribute("displayName", displayName);
        session.setAttribute("role", normalizedRole);
        if (user.getEmployee() != null) {
            session.setAttribute("employeeId", user.getEmployee().getId());
        } else {
            session.removeAttribute("employeeId");
        }

        if ("ADMIN".equalsIgnoreCase(normalizedRole) || "HR".equalsIgnoreCase(normalizedRole)) {
            return "redirect:/admin/dashboard";
        }
        return "redirect:/employee/attendance";
    }

    @PostMapping("/admin/change-password")
    public String changeAdminPassword(
            @RequestParam("currentPassword") String currentPassword,
            @RequestParam("newPassword") String newPassword,
            @RequestParam("confirmPassword") String confirmPassword,
            @RequestParam(value = "returnUrl", required = false) String returnUrl,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        String safeRedirect = resolveSafeAdminRedirect(returnUrl);
        Object userIdObj = session.getAttribute("userId");
        if (!(userIdObj instanceof Long userId)) {
            return "redirect:/login";
        }

        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy thông tin tài khoản.");
            return "redirect:" + safeRedirect;
        }

        User user = userOpt.get();
        if (!PasswordUtil.matches(currentPassword, user.getPassword())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mật khẩu hiện tại không chính xác.");
            return "redirect:" + safeRedirect;
        }

        if (!PasswordUtil.isValidLength(newPassword)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Mật khẩu mới phải có ít nhất " + PasswordUtil.MIN_PASSWORD_LENGTH + " ký tự.");
            return "redirect:" + safeRedirect;
        }

        if (!newPassword.equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Xác nhận mật khẩu mới không khớp.");
            return "redirect:" + safeRedirect;
        }

        user.setPassword(PasswordUtil.encode(newPassword));
        userRepository.save(user);
        redirectAttributes.addFlashAttribute("successMessage", "Đổi mật khẩu thành công.");
        return "redirect:" + safeRedirect;
    }

    @GetMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }

    private String resolveSafeAdminRedirect(String returnUrl) {
        if (returnUrl != null
                && returnUrl.startsWith("/admin/")
                && !returnUrl.startsWith("//")
                && !returnUrl.contains("\r")
                && !returnUrl.contains("\n")) {
            return returnUrl;
        }
        return "/admin/dashboard";
    }
}

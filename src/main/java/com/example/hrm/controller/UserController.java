package com.example.hrm.controller;

import com.example.hrm.entity.Employee;
import com.example.hrm.entity.User;
import com.example.hrm.repository.EmployeeRepository;
import com.example.hrm.repository.UserRepository;
import com.example.hrm.util.PasswordUtil;
import jakarta.servlet.http.HttpSession;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin/users")
public class UserController {

    private static final Set<String> VALID_ROLES = Set.of("ADMIN", "HR", "EMPLOYEE");

    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;

    public UserController(UserRepository userRepository, EmployeeRepository employeeRepository) {
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
    }

    @GetMapping
    public String index(Model model) {
        List<User> users = userRepository.findAllWithEmployee();
        Set<Long> assignedEmployeeIds = users.stream()
                .filter(u -> u.getEmployee() != null)
                .map(u -> u.getEmployee().getId())
                .collect(Collectors.toSet());

        List<Employee> availableEmployees = employeeRepository.findAll(Sort.by(Sort.Direction.ASC, "fullName"))
                .stream()
                .filter(e -> !assignedEmployeeIds.contains(e.getId()))
                .filter(e -> e.getStatus() == null || !"DA_NGHI_VIEC".equalsIgnoreCase(e.getStatus()))
                .toList();

        model.addAttribute("users", users);
        model.addAttribute("availableEmployees", availableEmployees);
        return "admin/users";
    }

    @PostMapping("/create")
    public String createUser(
            @RequestParam("username") String username,
            @RequestParam("password") String password,
            @RequestParam("role") String role,
            @RequestParam(value = "employeeId", required = false) Long employeeId,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        String cleanUsername = username != null ? username.trim() : "";

        if (cleanUsername.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Tên đăng nhập không được để trống.");
            return "redirect:/admin/users";
        }

        if (!PasswordUtil.isValidLength(password)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Mật khẩu phải có ít nhất " + PasswordUtil.MIN_PASSWORD_LENGTH + " ký tự.");
            return "redirect:/admin/users";
        }

        String normalizedRole = role != null ? role.trim().toUpperCase() : "";
        if (!VALID_ROLES.contains(normalizedRole)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Vai trò không hợp lệ. Chỉ chấp nhận ADMIN, HR hoặc EMPLOYEE.");
            return "redirect:/admin/users";
        }

        if (!isCurrentUserAdmin(session) && "ADMIN".equals(normalizedRole)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bạn không có quyền cấp tài khoản ADMIN.");
            return "redirect:/admin/users";
        }

        if (userRepository.existsByUsername(cleanUsername)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Tên đăng nhập '" + cleanUsername + "' đã tồn tại.");
            return "redirect:/admin/users";
        }

        Employee employee = null;
        if (employeeId != null) {
            Optional<Employee> empOpt = employeeRepository.findById(employeeId);
            if (empOpt.isEmpty()) {
                redirectAttributes.addFlashAttribute("errorMessage", "Nhân viên được chọn không tồn tại.");
                return "redirect:/admin/users";
            }
            if ("DA_NGHI_VIEC".equalsIgnoreCase(empOpt.get().getStatus())) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Không thể cấp tài khoản hoạt động cho nhân viên đã nghỉ việc.");
                return "redirect:/admin/users";
            }
            if (userRepository.findByEmployeeId(employeeId).isPresent()) {
                redirectAttributes.addFlashAttribute("errorMessage", "Nhân viên này đã được cấp tài khoản.");
                return "redirect:/admin/users";
            }
            employee = empOpt.get();
        }

        User user = new User();
        user.setUsername(cleanUsername);
        user.setPassword(PasswordUtil.encode(password));
        user.setRole(normalizedRole);
        user.setStatus("ACTIVE");
        user.setEmployee(employee);

        userRepository.save(user);
        redirectAttributes.addFlashAttribute("successMessage", "Cấp tài khoản '" + cleanUsername + "' thành công.");
        return "redirect:/admin/users";
    }

    @PostMapping("/update-role/{id}")
    public String updateRole(
            @PathVariable("id") Long id,
            @RequestParam("role") String role,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        String newRole = role != null ? role.trim().toUpperCase() : "";
        if (!VALID_ROLES.contains(newRole)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Vai trò không hợp lệ. Chỉ chấp nhận ADMIN, HR hoặc EMPLOYEE.");
            return "redirect:/admin/users";
        }

        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy tài khoản.");
            return "redirect:/admin/users";
        }

        User user = userOpt.get();
        Long currentUserId = (Long) session.getAttribute("userId");

        if (currentUserId != null && currentUserId.equals(user.getId()) && !newRole.equalsIgnoreCase(user.getRole())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không thể tự thay đổi quyền tài khoản đang đăng nhập.");
            return "redirect:/admin/users";
        }

        if (!isCurrentUserAdmin(session) && ("ADMIN".equalsIgnoreCase(user.getRole()) || "ADMIN".equals(newRole))) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bạn không có quyền thao tác với tài khoản ADMIN.");
            return "redirect:/admin/users";
        }

        user.setRole(newRole);
        userRepository.save(user);
        redirectAttributes.addFlashAttribute("successMessage",
                "Đã cập nhật quyền cho tài khoản '" + user.getUsername() + "' thành " + newRole + ".");
        return "redirect:/admin/users";
    }

    @PostMapping("/toggle-status/{id}")
    public String toggleStatus(
            @PathVariable("id") Long id,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        Optional<User> userOpt = userRepository.findByIdWithEmployee(id);
        if (userOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy tài khoản.");
            return "redirect:/admin/users";
        }

        User user = userOpt.get();
        Long currentUserId = (Long) session.getAttribute("userId");
        if (currentUserId != null && currentUserId.equals(user.getId())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không thể tự khóa tài khoản đang đăng nhập.");
            return "redirect:/admin/users";
        }

        if (!isCurrentUserAdmin(session) && "ADMIN".equalsIgnoreCase(user.getRole())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bạn không có quyền khóa/mở khóa tài khoản ADMIN.");
            return "redirect:/admin/users";
        }

        boolean isActive = "ACTIVE".equalsIgnoreCase(user.getStatus());
        if (!isActive && user.getEmployee() != null
                && "DA_NGHI_VIEC".equalsIgnoreCase(user.getEmployee().getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không thể mở khóa tài khoản '" + user.getUsername()
                            + "' vì nhân viên liên kết đang ở trạng thái Đã nghỉ việc.");
            return "redirect:/admin/users";
        }

        user.setStatus(isActive ? "LOCKED" : "ACTIVE");
        userRepository.save(user);

        redirectAttributes.addFlashAttribute("successMessage",
                isActive ? "Đã khóa tài khoản '" + user.getUsername() + "'."
                         : "Đã mở khóa tài khoản '" + user.getUsername() + "'.");
        return "redirect:/admin/users";
    }

    @PostMapping("/reset-password/{id}")
    public String resetPassword(
            @PathVariable("id") Long id,
            @RequestParam("newPassword") String newPassword,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy tài khoản.");
            return "redirect:/admin/users";
        }

        User user = userOpt.get();
        if (!isCurrentUserAdmin(session) && "ADMIN".equalsIgnoreCase(user.getRole())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bạn không có quyền đặt lại mật khẩu tài khoản ADMIN.");
            return "redirect:/admin/users";
        }

        if (!PasswordUtil.isValidLength(newPassword)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Mật khẩu mới phải có ít nhất " + PasswordUtil.MIN_PASSWORD_LENGTH + " ký tự.");
            return "redirect:/admin/users";
        }

        user.setPassword(PasswordUtil.encode(newPassword));
        userRepository.save(user);

        redirectAttributes.addFlashAttribute("successMessage",
                "Đã đặt lại mật khẩu cho tài khoản '" + user.getUsername() + "'.");
        return "redirect:/admin/users";
    }

    private boolean isCurrentUserAdmin(HttpSession session) {
        Object roleObj = session.getAttribute("role");
        return roleObj != null && "ADMIN".equalsIgnoreCase(String.valueOf(roleObj));
    }
}

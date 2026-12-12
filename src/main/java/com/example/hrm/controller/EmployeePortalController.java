package com.example.hrm.controller;

import com.example.hrm.entity.*;
import com.example.hrm.repository.*;
import com.example.hrm.util.PasswordUtil;
import jakarta.servlet.http.HttpSession;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Controller
@RequestMapping("/employee")
public class EmployeePortalController {

    private static final LocalTime LATE_THRESHOLD = LocalTime.of(8, 30);
    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;
    private static final Set<String> VALID_LEAVE_TYPES = Set.of("PHEP_NAM", "NGHI_OM", "KHONG_LUONG");
    private static final String MISSING_CHECKOUT_NOTE = "Chưa check-out (tạm tính 0.5 công)";

    private final EmployeeRepository employeeRepository;
    private final AttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final PayrollRepository payrollRepository;
    private final ContractRepository contractRepository;
    private final UserRepository userRepository;

    public EmployeePortalController(
            EmployeeRepository employeeRepository,
            AttendanceRepository attendanceRepository,
            LeaveRequestRepository leaveRequestRepository,
            PayrollRepository payrollRepository,
            ContractRepository contractRepository,
            UserRepository userRepository
    ) {
        this.employeeRepository = employeeRepository;
        this.attendanceRepository = attendanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.payrollRepository = payrollRepository;
        this.contractRepository = contractRepository;
        this.userRepository = userRepository;
    }

    // ==================== 1. CHẤM CÔNG ====================

    @GetMapping("/attendance")
    public String attendance(
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "year", required = false) Integer year,
            HttpSession session,
            Model model
    ) {
        Employee employee = getCurrentEmployee(session);
        LocalDate today = LocalDate.now();
        int selectedMonth = (month != null && month >= 1 && month <= 12) ? month : today.getMonthValue();
        int selectedYear = (year != null && year >= MIN_YEAR && year <= MAX_YEAR) ? year : today.getYear();
        YearMonth selectedYm = YearMonth.of(selectedYear, selectedMonth);

        model.addAttribute("employee", employee);
        model.addAttribute("currentMonth", selectedMonth);
        model.addAttribute("currentYear", selectedYear);

        if (employee == null) {
            model.addAttribute("todayAttendance", null);
            model.addAttribute("isOnLeaveToday", false);
            model.addAttribute("isResigned", false);
            model.addAttribute("attendances", Collections.emptyList());
            return "employee/attendance";
        }

        Optional<Attendance> todayAtt = attendanceRepository.findByEmployeeIdAndWorkDate(employee.getId(), today);
        List<Attendance> history = attendanceRepository.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateDesc(
                employee.getId(), selectedYm.atDay(1), selectedYm.atEndOfMonth()
        );

        boolean isOnLeaveToday = todayAtt.isPresent() && isLeaveOrAbsentStatus(todayAtt.get().getStatus());
        boolean isResigned = "DA_NGHI_VIEC".equalsIgnoreCase(employee.getStatus());

        model.addAttribute("todayAttendance", todayAtt.orElse(null));
        model.addAttribute("isOnLeaveToday", isOnLeaveToday);
        model.addAttribute("isResigned", isResigned);
        model.addAttribute("attendances", history);
        return "employee/attendance";
    }

    @PostMapping("/attendance/check-in")
    public String checkIn(HttpSession session, RedirectAttributes redirectAttributes) {
        Employee employee = getCurrentEmployee(session);
        if (employee == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Tài khoản chưa được liên kết với hồ sơ nhân viên.");
            return "redirect:/employee/attendance";
        }

        if ("DA_NGHI_VIEC".equalsIgnoreCase(employee.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nhân viên đã nghỉ việc không thể chấm công.");
            return "redirect:/employee/attendance";
        }

        LocalDate today = LocalDate.now();
        if (isPayrollLockedForDate(employee.getId(), today)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Bảng lương tháng " + today.getMonthValue() + "/" + today.getYear()
                            + " đã chốt/chi trả, không thể chấm công.");
            return "redirect:/employee/attendance";
        }

        Optional<Attendance> existingOpt = attendanceRepository.findByEmployeeIdAndWorkDate(employee.getId(), today);
        if (existingOpt.isPresent() && isLeaveOrAbsentStatus(existingOpt.get().getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Hôm nay bạn đang ở trạng thái nghỉ phép/vắng mặt, không thể Check-in.");
            return "redirect:/employee/attendance";
        }
        if (existingOpt.isPresent() && existingOpt.get().getCheckIn() != null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bạn đã Check-in hôm nay rồi.");
            return "redirect:/employee/attendance";
        }

        LocalTime now = LocalTime.now().withNano(0);
        Attendance attendance = existingOpt.orElseGet(Attendance::new);
        attendance.setEmployee(employee);
        attendance.setWorkDate(today);
        attendance.setCheckIn(now);
        attendance.setStatus(now.isAfter(LATE_THRESHOLD) ? "DI_MUON" : "DU_CONG");
        if (attendance.getCheckOut() == null && (attendance.getNote() == null || attendance.getNote().isBlank())) {
            attendance.setNote(MISSING_CHECKOUT_NOTE);
        }

        attendanceRepository.save(attendance);
        redirectAttributes.addFlashAttribute("successMessage",
                "Check-in thành công lúc " + now.toString().substring(0, 5) + ".");
        return "redirect:/employee/attendance";
    }

    @PostMapping("/attendance/check-out")
    public String checkOut(HttpSession session, RedirectAttributes redirectAttributes) {
        Employee employee = getCurrentEmployee(session);
        if (employee == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Tài khoản chưa được liên kết với hồ sơ nhân viên.");
            return "redirect:/employee/attendance";
        }

        if ("DA_NGHI_VIEC".equalsIgnoreCase(employee.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nhân viên đã nghỉ việc không thể chấm công.");
            return "redirect:/employee/attendance";
        }

        LocalDate today = LocalDate.now();
        if (isPayrollLockedForDate(employee.getId(), today)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Bảng lương tháng " + today.getMonthValue() + "/" + today.getYear()
                            + " đã chốt/chi trả, không thể chấm công.");
            return "redirect:/employee/attendance";
        }

        Optional<Attendance> existingOpt = attendanceRepository.findByEmployeeIdAndWorkDate(employee.getId(), today);
        if (existingOpt.isPresent() && isLeaveOrAbsentStatus(existingOpt.get().getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Hôm nay bạn đang ở trạng thái nghỉ phép/vắng mặt, không thể Check-out.");
            return "redirect:/employee/attendance";
        }
        if (existingOpt.isEmpty() || existingOpt.get().getCheckIn() == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bạn cần Check-in trước khi Check-out.");
            return "redirect:/employee/attendance";
        }

        Attendance attendance = existingOpt.get();
        if (attendance.getCheckOut() != null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bạn đã Check-out hôm nay rồi.");
            return "redirect:/employee/attendance";
        }

        LocalTime now = LocalTime.now().withNano(0);
        attendance.setCheckOut(now);
        if (MISSING_CHECKOUT_NOTE.equals(attendance.getNote())) {
            attendance.setNote(null);
        }
        attendanceRepository.save(attendance);

        redirectAttributes.addFlashAttribute("successMessage",
                "Check-out thành công lúc " + now.toString().substring(0, 5) + ".");
        return "redirect:/employee/attendance";
    }

    // ==================== 2. ĐƠN XIN NGHỈ PHÉP ====================

    @GetMapping("/leaves")
    public String leaves(HttpSession session, Model model) {
        Employee employee = getCurrentEmployee(session);
        model.addAttribute("employee", employee);

        if (employee == null) {
            model.addAttribute("totalAnnualLeave", 0);
            model.addAttribute("usedAnnualLeave", 0);
            model.addAttribute("remainingAnnualLeave", 0);
            model.addAttribute("leaves", Collections.emptyList());
            return "employee/leaves";
        }

        int currentYear = LocalDate.now().getYear();
        int remaining = employee.getAnnualLeaveBalance() != null ? employee.getAnnualLeaveBalance() : 0;
        List<LeaveRequest> leaves = leaveRequestRepository.findByEmployeeIdOrderByCreatedAtDesc(employee.getId());

        int used = leaves.stream()
                .filter(lr -> "PHEP_NAM".equalsIgnoreCase(lr.getLeaveType()))
                .filter(lr -> "DA_DUYET".equalsIgnoreCase(lr.getStatus()) || "APPROVED".equalsIgnoreCase(lr.getStatus()))
                .filter(lr -> lr.getStartDate() != null && lr.getStartDate().getYear() == currentYear)
                .mapToInt(lr -> lr.getTotalDays() != null ? lr.getTotalDays() : 0)
                .sum();
        int totalAnnual = used + remaining;

        model.addAttribute("totalAnnualLeave", totalAnnual);
        model.addAttribute("usedAnnualLeave", used);
        model.addAttribute("remainingAnnualLeave", remaining);
        model.addAttribute("leaves", leaves);
        return "employee/leaves";
    }

    @PostMapping("/leaves/create")
    public String createLeave(
            @RequestParam("leaveType") String leaveType,
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam("reason") String reason,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        Employee employee = getCurrentEmployee(session);
        if (employee == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Tài khoản chưa được liên kết với hồ sơ nhân viên.");
            return "redirect:/employee/leaves";
        }

        if ("DA_NGHI_VIEC".equalsIgnoreCase(employee.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nhân viên đã nghỉ việc không thể gửi đơn xin nghỉ phép.");
            return "redirect:/employee/leaves";
        }

        String normalizedLeaveType = leaveType != null ? leaveType.trim().toUpperCase() : "";
        if (!VALID_LEAVE_TYPES.contains(normalizedLeaveType)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Loại nghỉ phép không hợp lệ. Chỉ chấp nhận Phép năm, Nghỉ ốm hoặc Nghỉ không lương.");
            return "redirect:/employee/leaves";
        }

        if (endDate.isBefore(startDate)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu.");
            return "redirect:/employee/leaves";
        }

        int totalDays = countWorkingDays(startDate, endDate);
        if (totalDays <= 0) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Khoảng ngày chọn chỉ gồm Thứ 7/Chủ nhật, không có ngày làm việc nào.");
            return "redirect:/employee/leaves";
        }

        List<LeaveRequest> existingLeaves = leaveRequestRepository.findByEmployeeIdOrderByCreatedAtDesc(employee.getId());

        boolean hasOverlap = existingLeaves.stream()
                .filter(lr -> isPendingOrApproved(lr.getStatus()))
                .anyMatch(lr -> lr.getStartDate() != null && lr.getEndDate() != null
                        && !startDate.isAfter(lr.getEndDate())
                        && !endDate.isBefore(lr.getStartDate()));
        if (hasOverlap) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Khoảng thời gian xin nghỉ bị trùng với đơn nghỉ phép đang chờ duyệt hoặc đã được duyệt.");
            return "redirect:/employee/leaves";
        }

        int remaining = employee.getAnnualLeaveBalance() != null ? employee.getAnnualLeaveBalance() : 0;
        if ("PHEP_NAM".equalsIgnoreCase(normalizedLeaveType)) {
            int pendingAnnualDays = existingLeaves.stream()
                    .filter(lr -> "PHEP_NAM".equalsIgnoreCase(lr.getLeaveType()))
                    .filter(lr -> "CHO_DUYET".equalsIgnoreCase(lr.getStatus()) || "PENDING".equalsIgnoreCase(lr.getStatus()))
                    .mapToInt(lr -> lr.getTotalDays() != null ? lr.getTotalDays() : 0)
                    .sum();
            int available = Math.max(0, remaining - pendingAnnualDays);
            if (totalDays > available) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Số ngày xin nghỉ (" + totalDays + " ngày làm việc) vượt quá quỹ phép năm khả dụng ("
                                + available + " ngày, đã trừ " + pendingAnnualDays + " ngày đang chờ duyệt).");
                return "redirect:/employee/leaves";
            }
        }

        LeaveRequest request = new LeaveRequest();
        request.setEmployee(employee);
        request.setLeaveType(normalizedLeaveType);
        request.setStartDate(startDate);
        request.setEndDate(endDate);
        request.setTotalDays(totalDays);
        request.setReason(reason != null ? reason.trim() : "");
        request.setStatus("CHO_DUYET");
        request.setCreatedAt(LocalDateTime.now());

        leaveRequestRepository.save(request);
        redirectAttributes.addFlashAttribute("successMessage",
                "Gửi đơn xin nghỉ phép thành công (" + totalDays + " ngày làm việc).");
        return "redirect:/employee/leaves";
    }

    @PostMapping("/leaves/cancel/{id}")
    public String cancelLeave(
            @PathVariable("id") Long id,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        Employee employee = getCurrentEmployee(session);
        if (employee == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Tài khoản chưa được liên kết với hồ sơ nhân viên.");
            return "redirect:/employee/leaves";
        }

        Optional<LeaveRequest> lrOpt = leaveRequestRepository.findById(id);
        if (lrOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy đơn xin nghỉ phép.");
            return "redirect:/employee/leaves";
        }

        LeaveRequest leave = lrOpt.get();
        if (leave.getEmployee() == null || !leave.getEmployee().getId().equals(employee.getId())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bạn không có quyền hủy đơn xin nghỉ này.");
            return "redirect:/employee/leaves";
        }

        if (!"CHO_DUYET".equalsIgnoreCase(leave.getStatus()) && !"PENDING".equalsIgnoreCase(leave.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Chỉ có thể hủy đơn đang ở trạng thái Chờ duyệt.");
            return "redirect:/employee/leaves";
        }

        leave.setStatus("DA_HUY");
        leaveRequestRepository.save(leave);
        redirectAttributes.addFlashAttribute("successMessage", "Đã hủy đơn xin nghỉ phép thành công.");
        return "redirect:/employee/leaves";
    }

    // ==================== 3. PHIẾU LƯƠNG CỦA TÔI ====================

    @GetMapping("/payrolls")
    public String payrolls(HttpSession session, Model model) {
        Employee employee = getCurrentEmployee(session);
        model.addAttribute("employee", employee);

        if (employee == null) {
            model.addAttribute("payrolls", Collections.emptyList());
            model.addAttribute("proratedSalaryMap", Collections.emptyMap());
            return "employee/payrolls";
        }

        List<Payroll> payrolls = payrollRepository.findByEmployeeIdOrderByYearDescMonthDesc(employee.getId())
                .stream()
                .filter(p -> p.getStatus() != null &&
                        ("DA_CHOT".equalsIgnoreCase(p.getStatus()) || "DA_TRA".equalsIgnoreCase(p.getStatus())))
                .toList();

        Map<Long, BigDecimal> proratedSalaryMap = new HashMap<>();
        for (Payroll p : payrolls) {
            proratedSalaryMap.put(p.getId(), calculateProratedSalary(p));
        }

        model.addAttribute("payrolls", payrolls);
        model.addAttribute("proratedSalaryMap", proratedSalaryMap);
        return "employee/payrolls";
    }

    // ==================== 4. HỒ SƠ CÁ NHÂN ====================

    @GetMapping("/profile")
    public String profile(HttpSession session, Model model) {
        Employee employee = getCurrentEmployee(session);
        model.addAttribute("employee", employee);

        Contract currentContract = null;
        if (employee != null) {
            List<Contract> contracts = contractRepository.findByEmployeeIdOrderByStartDateDesc(employee.getId());
            currentContract = contracts.stream()
                    .filter(c -> c.getStatus() != null &&
                            ("HIEU_LUC".equalsIgnoreCase(c.getStatus()) || "ACTIVE".equalsIgnoreCase(c.getStatus())))
                    .findFirst()
                    .orElse(contracts.isEmpty() ? null : contracts.get(0));
        }

        model.addAttribute("currentContract", currentContract);
        return "employee/profile";
    }

    @PostMapping("/profile/change-password")
    public String changePassword(
            @RequestParam("currentPassword") String currentPassword,
            @RequestParam("newPassword") String newPassword,
            @RequestParam("confirmPassword") String confirmPassword,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        Long userId = (Long) session.getAttribute("userId");
        if (userId == null) {
            return "redirect:/login";
        }

        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy thông tin tài khoản.");
            return "redirect:/employee/profile";
        }

        User user = userOpt.get();
        if (!PasswordUtil.matches(currentPassword, user.getPassword())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mật khẩu hiện tại không chính xác.");
            return "redirect:/employee/profile";
        }

        if (!PasswordUtil.isValidLength(newPassword)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Mật khẩu mới phải có ít nhất " + PasswordUtil.MIN_PASSWORD_LENGTH + " ký tự.");
            return "redirect:/employee/profile";
        }

        if (!newPassword.equals(confirmPassword)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Xác nhận mật khẩu mới không khớp.");
            return "redirect:/employee/profile";
        }

        user.setPassword(PasswordUtil.encode(newPassword));
        userRepository.save(user);
        redirectAttributes.addFlashAttribute("successMessage", "Đổi mật khẩu thành công.");
        return "redirect:/employee/profile";
    }

    private Employee getCurrentEmployee(HttpSession session) {
        Long employeeId = (Long) session.getAttribute("employeeId");
        if (employeeId != null) {
            return employeeRepository.findByIdWithDetails(employeeId).orElse(null);
        }
        Long userId = (Long) session.getAttribute("userId");
        if (userId != null) {
            Optional<User> userOpt = userRepository.findByIdWithEmployee(userId);
            if (userOpt.isPresent() && userOpt.get().getEmployee() != null) {
                Long id = userOpt.get().getEmployee().getId();
                session.setAttribute("employeeId", id);
                return employeeRepository.findByIdWithDetails(id).orElse(null);
            }
        }
        return null;
    }

    private int countWorkingDays(LocalDate start, LocalDate end) {
        int count = 0;
        LocalDate current = start;
        while (!current.isAfter(end)) {
            DayOfWeek dow = current.getDayOfWeek();
            if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
                count++;
            }
            current = current.plusDays(1);
        }
        return count;
    }

    private boolean isPendingOrApproved(String status) {
        if (status == null) {
            return false;
        }
        return "CHO_DUYET".equalsIgnoreCase(status)
                || "PENDING".equalsIgnoreCase(status)
                || "DA_DUYET".equalsIgnoreCase(status)
                || "APPROVED".equalsIgnoreCase(status);
    }

    private boolean isLeaveOrAbsentStatus(String status) {
        String sym = AttendanceController.toSymbol(status);
        return "P".equals(sym) || "K".equals(sym);
    }

    private boolean isPayrollLockedForDate(Long employeeId, LocalDate date) {
        return payrollRepository.findByEmployeeIdAndMonthAndYear(employeeId, date.getMonthValue(), date.getYear())
                .map(p -> "DA_CHOT".equalsIgnoreCase(p.getStatus()) || "DA_TRA".equalsIgnoreCase(p.getStatus()))
                .orElse(false);
    }

    private BigDecimal calculateProratedSalary(Payroll payroll) {
        BigDecimal base = payroll.getBaseSalary() != null ? payroll.getBaseSalary() : BigDecimal.ZERO;
        double actual = payroll.getActualDays() != null ? payroll.getActualDays() : 0.0;
        int standard = (payroll.getStandardDays() != null && payroll.getStandardDays() > 0)
                ? payroll.getStandardDays()
                : 26;
        if (actual <= 0) {
            return BigDecimal.ZERO;
        }
        return base.multiply(BigDecimal.valueOf(actual))
                .divide(BigDecimal.valueOf(standard), 0, RoundingMode.HALF_UP);
    }
}

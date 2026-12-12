package com.example.hrm.controller;

import com.example.hrm.entity.Attendance;
import com.example.hrm.entity.Employee;
import com.example.hrm.entity.LeaveRequest;
import com.example.hrm.entity.Payroll;
import com.example.hrm.repository.AttendanceRepository;
import com.example.hrm.repository.EmployeeRepository;
import com.example.hrm.repository.LeaveRequestRepository;
import com.example.hrm.repository.PayrollRepository;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;

@Controller
@RequestMapping("/admin/leaves")
public class LeaveController {

    private final LeaveRequestRepository leaveRequestRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceRepository attendanceRepository;
    private final PayrollRepository payrollRepository;

    public LeaveController(
            LeaveRequestRepository leaveRequestRepository,
            EmployeeRepository employeeRepository,
            AttendanceRepository attendanceRepository,
            PayrollRepository payrollRepository
    ) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.employeeRepository = employeeRepository;
        this.attendanceRepository = attendanceRepository;
        this.payrollRepository = payrollRepository;
    }

    @GetMapping
    public String index(
            @RequestParam(value = "status", required = false) String status,
            Model model
    ) {
        String cleanStatus = (status != null && !status.trim().isEmpty()) ? status.trim() : null;
        model.addAttribute("leaves", leaveRequestRepository.findAllWithEmployeeByStatus(cleanStatus));
        model.addAttribute("status", status != null ? status : "");
        return "admin/leaves";
    }

    @PostMapping("/approve/{id}")
    @Transactional
    public String approve(
            @PathVariable("id") Long id,
            @RequestParam(value = "filterStatus", required = false) String filterStatus,
            RedirectAttributes redirectAttributes
    ) {
        Optional<LeaveRequest> lrOpt = leaveRequestRepository.findById(id);
        if (lrOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy đơn xin nghỉ.");
            return buildRedirect(filterStatus, redirectAttributes);
        }

        LeaveRequest leave = lrOpt.get();
        if (!"CHO_DUYET".equalsIgnoreCase(leave.getStatus()) && !"PENDING".equalsIgnoreCase(leave.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Đơn này đã được xử lý trước đó.");
            return buildRedirect(filterStatus, redirectAttributes);
        }

        Employee emp = leave.getEmployee();
        if (emp != null && "DA_NGHI_VIEC".equalsIgnoreCase(emp.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không thể duyệt đơn nghỉ phép của nhân viên đã nghỉ việc.");
            return buildRedirect(filterStatus, redirectAttributes);
        }

        // Chặn duyệt nếu khoảng nghỉ thuộc tháng đã có bảng lương DA_CHOT hoặc DA_TRA
        if (emp != null && leave.getStartDate() != null && leave.getEndDate() != null) {
            YearMonth startYm = YearMonth.from(leave.getStartDate());
            YearMonth endYm = YearMonth.from(leave.getEndDate());
            for (YearMonth ym = startYm; !ym.isAfter(endYm); ym = ym.plusMonths(1)) {
                Optional<Payroll> payrollOpt = payrollRepository.findByEmployeeIdAndMonthAndYear(
                        emp.getId(), ym.getMonthValue(), ym.getYear()
                );
                if (payrollOpt.isPresent() && isLockedPayrollStatus(payrollOpt.get().getStatus())) {
                    redirectAttributes.addFlashAttribute("errorMessage",
                            "Không thể duyệt đơn vì bảng lương tháng " + ym.getMonthValue() + "/"
                                    + ym.getYear() + " của nhân viên này đã được chốt hoặc chi trả.");
                    return buildRedirect(filterStatus, redirectAttributes);
                }
            }
        }

        if ("PHEP_NAM".equalsIgnoreCase(leave.getLeaveType()) && emp != null) {
            int currentBalance = emp.getAnnualLeaveBalance() != null ? emp.getAnnualLeaveBalance() : 0;
            int days = leave.getTotalDays() != null ? leave.getTotalDays() : 0;
            if (currentBalance < days) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Không thể duyệt đơn: nhân viên chỉ còn " + currentBalance
                                + " ngày phép năm, không đủ cho đơn " + days + " ngày.");
                return buildRedirect(filterStatus, redirectAttributes);
            }
            emp.setAnnualLeaveBalance(currentBalance - days);
            employeeRepository.save(emp);
        }

        leave.setStatus("DA_DUYET");
        leave.setRejectReason(null);
        leaveRequestRepository.save(leave);

        // Tự động đồng bộ từng ngày làm việc (bỏ Thứ 7, Chủ nhật) vào bảng chấm công và reset giờ vào/ra
        if (emp != null && leave.getStartDate() != null && leave.getEndDate() != null) {
            String attStatus = "KHONG_LUONG".equalsIgnoreCase(leave.getLeaveType())
                    ? "KHONG_PHEP"
                    : "CO_PHEP";
            String leaveLabel = formatLeaveTypeLabel(leave.getLeaveType());

            LocalDate current = leave.getStartDate();
            while (!current.isAfter(leave.getEndDate())) {
                DayOfWeek dow = current.getDayOfWeek();
                if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
                    Attendance attendance = attendanceRepository
                            .findByEmployeeIdAndWorkDate(emp.getId(), current)
                            .orElseGet(Attendance::new);
                    attendance.setEmployee(emp);
                    attendance.setWorkDate(current);
                    attendance.setCheckIn(null);
                    attendance.setCheckOut(null);
                    attendance.setStatus(attStatus);
                    attendance.setNote("Tự động đồng bộ từ đơn " + leaveLabel + " (#" + leave.getId() + ")");
                    attendanceRepository.save(attendance);
                }
                current = current.plusDays(1);
            }
        }

        redirectAttributes.addFlashAttribute("successMessage",
                "Đã duyệt đơn xin nghỉ và đồng bộ vào bảng chấm công thành công.");
        return buildRedirect(filterStatus, redirectAttributes);
    }

    private boolean isLockedPayrollStatus(String status) {
        return status != null && ("DA_CHOT".equalsIgnoreCase(status) || "DA_TRA".equalsIgnoreCase(status));
    }

    @PostMapping("/reject/{id}")
    @Transactional
    public String reject(
            @PathVariable("id") Long id,
            @RequestParam("rejectReason") String rejectReason,
            @RequestParam(value = "filterStatus", required = false) String filterStatus,
            RedirectAttributes redirectAttributes
    ) {
        Optional<LeaveRequest> lrOpt = leaveRequestRepository.findById(id);
        if (lrOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy đơn xin nghỉ.");
            return buildRedirect(filterStatus, redirectAttributes);
        }

        LeaveRequest leave = lrOpt.get();
        if (!"CHO_DUYET".equalsIgnoreCase(leave.getStatus()) && !"PENDING".equalsIgnoreCase(leave.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Đơn này đã được xử lý trước đó.");
            return buildRedirect(filterStatus, redirectAttributes);
        }

        String reason = rejectReason != null ? rejectReason.trim() : "";
        if (reason.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Vui lòng nhập lý do từ chối.");
            return buildRedirect(filterStatus, redirectAttributes);
        }

        leave.setStatus("TU_CHOI");
        leave.setRejectReason(reason);
        leaveRequestRepository.save(leave);

        redirectAttributes.addFlashAttribute("successMessage", "Đã từ chối đơn xin nghỉ.");
        return buildRedirect(filterStatus, redirectAttributes);
    }

    private String formatLeaveTypeLabel(String leaveType) {
        if (leaveType == null) {
            return "nghỉ phép";
        }
        return switch (leaveType.trim().toUpperCase()) {
            case "PHEP_NAM" -> "phép năm";
            case "NGHI_OM" -> "nghỉ ốm";
            case "KHONG_LUONG" -> "nghỉ không lương";
            default -> leaveType;
        };
    }

    private String buildRedirect(String filterStatus, RedirectAttributes redirectAttributes) {
        if (filterStatus != null && !filterStatus.isBlank()) {
            redirectAttributes.addAttribute("status", filterStatus.trim());
        }
        return "redirect:/admin/leaves";
    }
}

package com.example.hrm.controller;

import com.example.hrm.entity.Attendance;
import com.example.hrm.entity.Contract;
import com.example.hrm.entity.Employee;
import com.example.hrm.entity.LeaveRequest;
import com.example.hrm.entity.Payroll;
import com.example.hrm.repository.AttendanceRepository;
import com.example.hrm.repository.ContractRepository;
import com.example.hrm.repository.EmployeeRepository;
import com.example.hrm.repository.LeaveRequestRepository;
import com.example.hrm.repository.PayrollRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Controller
@RequestMapping("/admin")
public class DashboardController {

    private final EmployeeRepository employeeRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final ContractRepository contractRepository;
    private final PayrollRepository payrollRepository;
    private final AttendanceRepository attendanceRepository;

    public DashboardController(
            EmployeeRepository employeeRepository,
            LeaveRequestRepository leaveRequestRepository,
            ContractRepository contractRepository,
            PayrollRepository payrollRepository,
            AttendanceRepository attendanceRepository
    ) {
        this.employeeRepository = employeeRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.contractRepository = contractRepository;
        this.payrollRepository = payrollRepository;
        this.attendanceRepository = attendanceRepository;
    }

    @GetMapping("/dashboard")
    public String dashboard(@RequestParam(value = "year", required = false) Integer year, Model model) {
        LocalDate today = LocalDate.now();
        int selectedYear = (year != null && year >= 2000 && year <= 2100) ? year : today.getYear();
        YearMonth currentMonth = YearMonth.from(today);
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthEnd = currentMonth.atEndOfMonth();

        // 1. Tổng nhân viên đang làm việc (không tính DA_NGHI_VIEC)
        List<Employee> allEmployees = employeeRepository.findAll();
        List<Employee> activeEmployees = allEmployees.stream()
                .filter(e -> e.getStatus() == null || !"DA_NGHI_VIEC".equalsIgnoreCase(e.getStatus()))
                .toList();
        long totalEmployees = activeEmployees.size();

        // 2. Nhân viên mới trong tháng hiện tại (loại bỏ DA_NGHI_VIEC)
        long newEmployeesThisMonth = activeEmployees.stream()
                .filter(e -> e.getHireDate() != null
                        && !e.getHireDate().isBefore(monthStart)
                        && !e.getHireDate().isAfter(monthEnd))
                .count();

        // 3. Nghỉ hôm nay (theo employeeId duy nhất từ cả đơn đã duyệt lẫn bảng attendance) & 4. Đơn chờ duyệt
        List<LeaveRequest> allLeaves = leaveRequestRepository.findAllWithEmployeeByStatus(null);
        Set<Long> onLeaveEmployeeIds = new HashSet<>();
        for (LeaveRequest lr : allLeaves) {
            if (lr.getEmployee() == null || "DA_NGHI_VIEC".equalsIgnoreCase(lr.getEmployee().getStatus())) {
                continue;
            }
            if (lr.getStatus() != null
                    && ("DA_DUYET".equalsIgnoreCase(lr.getStatus()) || "APPROVED".equalsIgnoreCase(lr.getStatus()))
                    && lr.getStartDate() != null && lr.getEndDate() != null
                    && !today.isBefore(lr.getStartDate()) && !today.isAfter(lr.getEndDate())) {
                onLeaveEmployeeIds.add(lr.getEmployee().getId());
            }
        }

        List<Attendance> todayAttendances = attendanceRepository.findByWorkDateWithEmployee(today);
        for (Attendance att : todayAttendances) {
            if (att.getEmployee() == null || "DA_NGHI_VIEC".equalsIgnoreCase(att.getEmployee().getStatus())) {
                continue;
            }
            String symbol = AttendanceController.toSymbol(att.getStatus());
            if ("P".equals(symbol) || "K".equals(symbol)) {
                onLeaveEmployeeIds.add(att.getEmployee().getId());
            }
        }
        long onLeaveToday = onLeaveEmployeeIds.size();

        long pendingLeaveRequests = allLeaves.stream()
                .filter(lr -> lr.getStatus() != null &&
                        ("CHO_DUYET".equalsIgnoreCase(lr.getStatus()) || "PENDING".equalsIgnoreCase(lr.getStatus())))
                .count();

        // Quỹ lương 12 tháng theo năm (chỉ cộng bản ghi DA_CHOT hoặc DA_TRA)
        List<Payroll> yearPayrolls = payrollRepository.findByYear(selectedYear);
        BigDecimal[] monthlyTotals = new BigDecimal[12];
        for (int i = 0; i < 12; i++) {
            monthlyTotals[i] = BigDecimal.ZERO;
        }
        for (Payroll p : yearPayrolls) {
            boolean isFinalizedOrPaid = p.getStatus() != null
                    && ("DA_CHOT".equalsIgnoreCase(p.getStatus()) || "DA_TRA".equalsIgnoreCase(p.getStatus()));
            if (isFinalizedOrPaid
                    && p.getMonth() != null && p.getMonth() >= 1 && p.getMonth() <= 12
                    && p.getNetSalary() != null) {
                monthlyTotals[p.getMonth() - 1] = monthlyTotals[p.getMonth() - 1].add(p.getNetSalary());
            }
        }
        List<BigDecimal> payrollChartData = new ArrayList<>(12);
        for (BigDecimal val : monthlyTotals) {
            payrollChartData.add(val);
        }

        // Hợp đồng sắp hết hạn trong 30 ngày (bao gồm cả hợp đồng đã quá endDate nhưng vẫn HIEU_LUC, loại bỏ DA_NGHI_VIEC)
        List<Contract> expiringContracts = contractRepository.findExpiringContracts(today.plusDays(30));
        Map<Long, Long> daysLeftMap = new HashMap<>();
        for (Contract c : expiringContracts) {
            if (c.getEndDate() != null) {
                daysLeftMap.put(c.getId(), ChronoUnit.DAYS.between(today, c.getEndDate()));
            }
        }

        model.addAttribute("totalEmployees", totalEmployees);
        model.addAttribute("newEmployeesThisMonth", newEmployeesThisMonth);
        model.addAttribute("onLeaveToday", onLeaveToday);
        model.addAttribute("pendingLeaveRequests", pendingLeaveRequests);
        model.addAttribute("selectedYear", selectedYear);
        model.addAttribute("payrollChartData", payrollChartData);
        model.addAttribute("expiringContracts", expiringContracts);
        model.addAttribute("daysLeftMap", daysLeftMap);

        return "admin/dashboard";
    }
}

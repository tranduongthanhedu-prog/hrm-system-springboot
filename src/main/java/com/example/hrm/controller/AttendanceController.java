package com.example.hrm.controller;

import com.example.hrm.entity.Attendance;
import com.example.hrm.entity.Employee;
import com.example.hrm.entity.Payroll;
import com.example.hrm.repository.AttendanceRepository;
import com.example.hrm.repository.ContractRepository;
import com.example.hrm.repository.DepartmentRepository;
import com.example.hrm.repository.EmployeeRepository;
import com.example.hrm.repository.PayrollRepository;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin/attendance")
public class AttendanceController {

    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final ContractRepository contractRepository;
    private final PayrollRepository payrollRepository;

    public AttendanceController(
            AttendanceRepository attendanceRepository,
            EmployeeRepository employeeRepository,
            DepartmentRepository departmentRepository,
            ContractRepository contractRepository,
            PayrollRepository payrollRepository
    ) {
        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.contractRepository = contractRepository;
        this.payrollRepository = payrollRepository;
    }

    @GetMapping
    public String index(
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "departmentId", required = false) Long departmentId,
            Model model
    ) {
        LocalDate today = LocalDate.now();
        int selectedMonth = (month != null && month >= 1 && month <= 12) ? month : today.getMonthValue();
        int selectedYear = (year != null && year >= MIN_YEAR && year <= MAX_YEAR) ? year : today.getYear();

        YearMonth ym = YearMonth.of(selectedYear, selectedMonth);
        LocalDate periodStart = ym.atDay(1);
        LocalDate periodEnd = ym.atEndOfMonth();

        int daysInMonth = ym.lengthOfMonth();
        List<Integer> days = new ArrayList<>(daysInMonth);
        Map<Integer, String> dayDateMap = new HashMap<>(daysInMonth);
        for (int d = 1; d <= daysInMonth; d++) {
            days.add(d);
            dayDateMap.put(d, ym.atDay(d).toString());
        }

        List<Attendance> attendances = attendanceRepository.findByWorkDateBetweenWithEmployee(periodStart, periodEnd);
        Set<Long> employeeIdsWithAttendance = attendances.stream()
                .filter(a -> a.getEmployee() != null)
                .map(a -> a.getEmployee().getId())
                .collect(Collectors.toSet());

        Set<Long> employeeIdsWithActiveContract = contractRepository
                .findActiveContractsOverlappingPeriod(periodStart, periodEnd)
                .stream()
                .filter(c -> c.getEmployee() != null)
                .map(c -> c.getEmployee().getId())
                .collect(Collectors.toSet());

        // Hiển thị nhân viên đang làm việc đã vào làm trước/trong kỳ VÀ nhân viên có chấm công hoặc hợp đồng hiệu lực trong kỳ
        List<Employee> employees = employeeRepository.searchEmployees(null, departmentId, null)
                .stream()
                .filter(e -> employeeIdsWithAttendance.contains(e.getId())
                        || employeeIdsWithActiveContract.contains(e.getId())
                        || ((e.getStatus() == null || !"DA_NGHI_VIEC".equalsIgnoreCase(e.getStatus()))
                            && (e.getHireDate() == null || !e.getHireDate().isAfter(periodEnd))))
                .sorted(Comparator.comparing(Employee::getEmployeeCode, Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();

        Map<Long, Map<Integer, Attendance>> attendanceMap = new HashMap<>();
        Map<Long, Map<Integer, String>> symbolMap = new HashMap<>();
        Map<Long, Map<Integer, Boolean>> missingCheckOutMap = new HashMap<>();
        Map<Long, Double> totalDaysMap = new HashMap<>();

        for (Employee emp : employees) {
            attendanceMap.put(emp.getId(), new HashMap<>());
            symbolMap.put(emp.getId(), new HashMap<>());
            missingCheckOutMap.put(emp.getId(), new HashMap<>());
            totalDaysMap.put(emp.getId(), 0.0);
        }

        for (Attendance att : attendances) {
            if (att.getEmployee() == null || att.getWorkDate() == null) {
                continue;
            }
            Long empId = att.getEmployee().getId();
            if (!attendanceMap.containsKey(empId)) {
                continue;
            }
            int day = att.getWorkDate().getDayOfMonth();
            attendanceMap.get(empId).put(day, att);

            String symbol = toSymbol(att.getStatus());
            symbolMap.get(empId).put(day, symbol);
            if (isMissingCheckOut(att)) {
                missingCheckOutMap.get(empId).put(day, Boolean.TRUE);
            }

            totalDaysMap.put(empId, totalDaysMap.get(empId) + calculateWorkDay(att));
        }

        model.addAttribute("selectedMonth", selectedMonth);
        model.addAttribute("selectedYear", selectedYear);
        model.addAttribute("departmentId", departmentId);
        model.addAttribute("days", days);
        model.addAttribute("dayDateMap", dayDateMap);
        model.addAttribute("employees", employees);
        model.addAttribute("departments", departmentRepository.findAll(Sort.by(Sort.Direction.ASC, "name")));
        model.addAttribute("attendanceMap", attendanceMap);
        model.addAttribute("symbolMap", symbolMap);
        model.addAttribute("missingCheckOutMap", missingCheckOutMap);
        model.addAttribute("totalDaysMap", totalDaysMap);

        return "admin/attendance";
    }

    @PostMapping("/save")
    public String saveAttendance(
            @RequestParam("employeeId") Long employeeId,
            @RequestParam("workDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate workDate,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "checkIn", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime checkIn,
            @RequestParam(value = "checkOut", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime checkOut,
            @RequestParam(value = "note", required = false) String note,
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "departmentId", required = false) Long departmentId,
            RedirectAttributes redirectAttributes
    ) {
        Optional<Employee> empOpt = employeeRepository.findById(employeeId);
        if (empOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy nhân viên.");
            return buildRedirect(month, year, departmentId, redirectAttributes);
        }

        // Chặn chỉnh sửa chấm công nếu tháng/năm đó nhân viên đã có bảng lương DA_CHOT hoặc DA_TRA
        Optional<Payroll> payrollOpt = payrollRepository.findByEmployeeIdAndMonthAndYear(
                employeeId, workDate.getMonthValue(), workDate.getYear()
        );
        if (payrollOpt.isPresent() && isLockedPayrollStatus(payrollOpt.get().getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không thể chỉnh sửa chấm công vì bảng lương tháng " + workDate.getMonthValue() + "/"
                            + workDate.getYear() + " của nhân viên này đã được chốt hoặc chi trả.");
            return buildRedirect(month, year, departmentId, redirectAttributes);
        }

        Optional<Attendance> existingOpt = attendanceRepository.findByEmployeeIdAndWorkDate(employeeId, workDate);
        String cleanStatus = (status != null) ? status.trim() : "";

        if (cleanStatus.isEmpty()) {
            existingOpt.ifPresent(attendanceRepository::delete);
            redirectAttributes.addFlashAttribute("successMessage", "Đã xóa dữ liệu chấm công ngày " + workDate + ".");
            return buildRedirect(month, year, departmentId, redirectAttributes);
        }

        if (checkIn != null && checkOut != null && checkOut.isBefore(checkIn)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Giờ ra (Check-out) không được nhỏ hơn giờ vào (Check-in).");
            return buildRedirect(month, year, departmentId, redirectAttributes);
        }

        Attendance attendance = existingOpt.orElseGet(Attendance::new);
        attendance.setEmployee(empOpt.get());
        attendance.setWorkDate(workDate);
        attendance.setStatus(cleanStatus);
        attendance.setCheckIn(checkIn);
        attendance.setCheckOut(checkOut);
        attendance.setNote((note != null && !note.trim().isEmpty()) ? note.trim() : null);

        attendanceRepository.save(attendance);
        redirectAttributes.addFlashAttribute("successMessage", "Cập nhật chấm công thành công.");
        return buildRedirect(month, year, departmentId, redirectAttributes);
    }

    private boolean isLockedPayrollStatus(String status) {
        return status != null && ("DA_CHOT".equalsIgnoreCase(status) || "DA_TRA".equalsIgnoreCase(status));
    }

    private String buildRedirect(Integer month, Integer year, Long departmentId, RedirectAttributes redirectAttributes) {
        if (month != null && month >= 1 && month <= 12) {
            redirectAttributes.addAttribute("month", month);
        }
        if (year != null && year >= MIN_YEAR && year <= MAX_YEAR) {
            redirectAttributes.addAttribute("year", year);
        }
        if (departmentId != null) {
            redirectAttributes.addAttribute("departmentId", departmentId);
        }
        return "redirect:/admin/attendance";
    }

    public static boolean isMissingCheckOut(Attendance att) {
        if (att == null) {
            return false;
        }
        String symbol = toSymbol(att.getStatus());
        return ("X".equals(symbol) || "M".equals(symbol))
                && att.getCheckIn() != null
                && att.getCheckOut() == null;
    }

    public static double calculateWorkDay(Attendance att) {
        if (att == null) {
            return 0.0;
        }
        String symbol = toSymbol(att.getStatus());
        if ("P".equals(symbol)) {
            return 1.0;
        }
        if ("X".equals(symbol) || "M".equals(symbol)) {
            // Có giờ vào nhưng chưa check-out: tạm tính 0.5 công; ngược lại tính 1.0 công
            return (att.getCheckIn() != null && att.getCheckOut() == null) ? 0.5 : 1.0;
        }
        return 0.0;
    }

    public static String toSymbol(String status) {
        if (status == null || status.isBlank()) {
            return "";
        }
        String s = status.trim().toUpperCase();
        return switch (s) {
            case "DU_CONG", "X", "PRESENT" -> "X";
            case "DI_MUON", "M", "LATE" -> "M";
            case "CO_PHEP", "NGHI_PHEP", "P", "LEAVE" -> "P";
            case "KHONG_PHEP", "NGHI_KHONG_PHEP", "VANG_MAT", "K", "ABSENT" -> "K";
            default -> s.substring(0, 1);
        };
    }
}

package com.example.hrm.controller;

import com.example.hrm.entity.Attendance;
import com.example.hrm.entity.Contract;
import com.example.hrm.entity.Employee;
import com.example.hrm.entity.Payroll;
import com.example.hrm.repository.AttendanceRepository;
import com.example.hrm.repository.ContractRepository;
import com.example.hrm.repository.EmployeeRepository;
import com.example.hrm.repository.PayrollRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin/payrolls")
public class PayrollController {

    private static final BigDecimal BHXH_RATE = new BigDecimal("0.105");
    private static final double MIN_DAYS_FOR_BHXH = 14.0;
    private static final int DEFAULT_STANDARD_DAYS = 26;
    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;

    private final PayrollRepository payrollRepository;
    private final EmployeeRepository employeeRepository;
    private final ContractRepository contractRepository;
    private final AttendanceRepository attendanceRepository;

    public PayrollController(
            PayrollRepository payrollRepository,
            EmployeeRepository employeeRepository,
            ContractRepository contractRepository,
            AttendanceRepository attendanceRepository
    ) {
        this.payrollRepository = payrollRepository;
        this.employeeRepository = employeeRepository;
        this.contractRepository = contractRepository;
        this.attendanceRepository = attendanceRepository;
    }

    @GetMapping
    public String index(
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "year", required = false) Integer year,
            Model model
    ) {
        LocalDate today = LocalDate.now();
        int selectedMonth = (month != null && month >= 1 && month <= 12) ? month : today.getMonthValue();
        int selectedYear = (year != null && year >= MIN_YEAR && year <= MAX_YEAR) ? year : today.getYear();

        List<Payroll> payrolls = payrollRepository.findByMonthAndYearWithEmployee(selectedMonth, selectedYear);

        BigDecimal totalNetSalary = payrolls.stream()
                .map(p -> p.getNetSalary() != null ? p.getNetSalary() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        boolean allFinalized = !payrolls.isEmpty() && payrolls.stream()
                .allMatch(p -> isLockedStatus(p.getStatus()));
        boolean allPaid = !payrolls.isEmpty() && payrolls.stream()
                .allMatch(p -> "DA_TRA".equalsIgnoreCase(p.getStatus()));
        boolean hasFinalizedToPay = payrolls.stream()
                .anyMatch(p -> "DA_CHOT".equalsIgnoreCase(p.getStatus()));

        Map<Long, BigDecimal> proratedSalaryMap = new HashMap<>();
        for (Payroll p : payrolls) {
            proratedSalaryMap.put(p.getId(), calculateProratedSalary(p));
        }

        model.addAttribute("selectedMonth", selectedMonth);
        model.addAttribute("selectedYear", selectedYear);
        model.addAttribute("payrolls", payrolls);
        model.addAttribute("proratedSalaryMap", proratedSalaryMap);
        model.addAttribute("totalNetSalary", totalNetSalary);
        model.addAttribute("allFinalized", allFinalized);
        model.addAttribute("allPaid", allPaid);
        model.addAttribute("hasFinalizedToPay", hasFinalizedToPay);

        return "admin/payrolls";
    }

    @PostMapping("/calculate")
    @Transactional
    public String calculatePayrolls(
            @RequestParam("month") int month,
            @RequestParam("year") int year,
            @RequestParam(value = "standardDays", required = false) Integer standardDaysParam,
            RedirectAttributes redirectAttributes
    ) {
        if (month < 1 || month > 12 || year < MIN_YEAR || year > MAX_YEAR) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Tháng hoặc năm tính lương không hợp lệ (tháng 1-12, năm " + MIN_YEAR + "-" + MAX_YEAR + ").");
            return "redirect:/admin/payrolls";
        }

        if (standardDaysParam != null && (standardDaysParam < 1 || standardDaysParam > 31)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Số ngày công chuẩn phải nằm trong khoảng từ 1 đến 31.");
            redirectAttributes.addAttribute("month", month);
            redirectAttributes.addAttribute("year", year);
            return "redirect:/admin/payrolls";
        }

        int standardDays = (standardDaysParam != null) ? standardDaysParam : DEFAULT_STANDARD_DAYS;

        YearMonth ym = YearMonth.of(year, month);
        LocalDate startDate = ym.atDay(1);
        LocalDate endDate = ym.atEndOfMonth();

        List<Attendance> monthAttendances = attendanceRepository.findByWorkDateBetweenWithEmployee(startDate, endDate);
        Set<Long> employeeIdsWithAttendance = monthAttendances.stream()
                .filter(a -> a.getEmployee() != null)
                .map(a -> a.getEmployee().getId())
                .collect(Collectors.toSet());

        Set<Long> employeeIdsWithActiveContract = contractRepository
                .findActiveContractsOverlappingPeriod(startDate, endDate)
                .stream()
                .filter(c -> c.getEmployee() != null)
                .map(c -> c.getEmployee().getId())
                .collect(Collectors.toSet());

        // Bao gồm nhân viên đang làm việc đã vào làm trước/trong kỳ VÀ nhân viên có chấm công hoặc hợp đồng hiệu lực trong kỳ
        List<Employee> targetEmployees = employeeRepository.searchEmployees(null, null, null)
                .stream()
                .filter(e -> employeeIdsWithAttendance.contains(e.getId())
                        || employeeIdsWithActiveContract.contains(e.getId())
                        || ((e.getStatus() == null || !"DA_NGHI_VIEC".equalsIgnoreCase(e.getStatus()))
                            && (e.getHireDate() == null || !e.getHireDate().isAfter(endDate))))
                .toList();

        int processedCount = 0;
        int skippedLockedCount = 0;
        List<String> missingContractWarnings = new ArrayList<>();
        List<String> missingCheckOutWarnings = new ArrayList<>();

        for (Employee emp : targetEmployees) {
            Optional<Payroll> existingOpt = payrollRepository.findByEmployeeIdAndMonthAndYear(emp.getId(), month, year);
            if (existingOpt.isPresent() && isLockedStatus(existingOpt.get().getStatus())) {
                skippedLockedCount++;
                continue;
            }

            // Lương cơ bản từ hợp đồng có thời hạn giao với kỳ lương
            Optional<BigDecimal> baseSalaryOpt = findBaseSalaryForPeriod(emp, startDate, endDate);
            BigDecimal baseSalary = baseSalaryOpt.orElse(BigDecimal.ZERO);
            if (baseSalaryOpt.isEmpty()) {
                missingContractWarnings.add(emp.getEmployeeCode() + " - " + emp.getFullName());
            }

            // Phụ cấp chức vụ
            BigDecimal positionAllowance = (emp.getPosition() != null && emp.getPosition().getAllowance() != null)
                    ? emp.getPosition().getAllowance()
                    : BigDecimal.ZERO;

            // Tính số ngày công thực tế từ bảng chấm công (ngày chưa check-out tạm tính 0.5 công)
            List<Attendance> empAttendances = attendanceRepository
                    .findByEmployeeIdAndWorkDateBetweenOrderByWorkDateDesc(emp.getId(), startDate, endDate);

            double actualDays = 0.0;
            int missingCheckOutDays = 0;
            for (Attendance att : empAttendances) {
                if (AttendanceController.isMissingCheckOut(att)) {
                    missingCheckOutDays++;
                }
                actualDays += AttendanceController.calculateWorkDay(att);
            }
            if (missingCheckOutDays > 0) {
                missingCheckOutWarnings.add(emp.getEmployeeCode() + " (" + missingCheckOutDays + " ngày)");
            }

            // Lương theo ngày công thực tế
            BigDecimal proratedSalary = (actualDays > 0)
                    ? baseSalary.multiply(BigDecimal.valueOf(actualDays))
                            .divide(BigDecimal.valueOf(standardDays), 0, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            // Phụ cấp chỉ tính khi có ngày công thực tế > 0 để phiếu lương khớp 100%
            BigDecimal effectiveAllowance = (actualDays > 0) ? positionAllowance : BigDecimal.ZERO;

            // Không trừ BHXH 10.5% nếu số ngày công thực tế < 14 ngày
            BigDecimal deduction = (actualDays >= MIN_DAYS_FOR_BHXH)
                    ? baseSalary.multiply(BHXH_RATE).setScale(0, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            BigDecimal netSalary = (actualDays > 0)
                    ? proratedSalary.add(effectiveAllowance).subtract(deduction)
                    : BigDecimal.ZERO;

            if (netSalary.compareTo(BigDecimal.ZERO) < 0) {
                netSalary = BigDecimal.ZERO;
            }

            Payroll payroll = existingOpt.orElseGet(Payroll::new);
            payroll.setEmployee(emp);
            payroll.setMonth(month);
            payroll.setYear(year);
            payroll.setStandardDays(standardDays);
            payroll.setActualDays(actualDays);
            payroll.setBaseSalary(baseSalary);
            payroll.setAllowance(effectiveAllowance);
            payroll.setDeduction(deduction);
            payroll.setNetSalary(netSalary);
            payroll.setStatus("CHUA_CHOT");

            payrollRepository.save(payroll);
            processedCount++;
        }

        StringBuilder msg = new StringBuilder();
        if (processedCount > 0) {
            msg.append("Đã tính lương tự động tháng ").append(month).append("/").append(year)
                    .append(" cho ").append(processedCount).append(" nhân viên.");
            if (skippedLockedCount > 0) {
                msg.append(" (Bỏ qua ").append(skippedLockedCount).append(" bản ghi đã chốt/đã trả.)");
            }
            redirectAttributes.addFlashAttribute("successMessage", msg.toString());
        } else if (skippedLockedCount > 0) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Bảng lương tháng " + month + "/" + year
                            + " đã được chốt hoặc chi trả nên không thể tính lại/ghi đè.");
        } else {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không có nhân viên nào đủ điều kiện tính lương trong tháng " + month + "/" + year + ".");
        }

        List<String> warnings = new ArrayList<>();
        if (!missingContractWarnings.isEmpty()) {
            warnings.add("Chưa có hợp đồng hợp lệ trong kỳ (lương cơ bản tạm tính 0 đ): "
                    + String.join(", ", missingContractWarnings));
        }
        if (!missingCheckOutWarnings.isEmpty()) {
            warnings.add("Có ngày chấm công chưa check-out (tạm tính 0.5 công/ngày): "
                    + String.join(", ", missingCheckOutWarnings));
        }
        if (!warnings.isEmpty()) {
            redirectAttributes.addFlashAttribute("warningMessage", String.join(" | ", warnings));
        }

        redirectAttributes.addAttribute("month", month);
        redirectAttributes.addAttribute("year", year);
        return "redirect:/admin/payrolls";
    }

    @PostMapping("/finalize")
    @Transactional
    public String finalizePayrolls(
            @RequestParam("month") int month,
            @RequestParam("year") int year,
            RedirectAttributes redirectAttributes
    ) {
        if (month < 1 || month > 12 || year < MIN_YEAR || year > MAX_YEAR) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Tháng hoặc năm chốt lương không hợp lệ (tháng 1-12, năm " + MIN_YEAR + "-" + MAX_YEAR + ").");
            return "redirect:/admin/payrolls";
        }

        List<Payroll> payrolls = payrollRepository.findByMonthAndYear(month, year);
        if (payrolls.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Chưa có dữ liệu bảng lương tháng " + month + "/" + year + " để chốt.");
            redirectAttributes.addAttribute("month", month);
            redirectAttributes.addAttribute("year", year);
            return "redirect:/admin/payrolls";
        }

        List<Payroll> drafts = payrolls.stream()
                .filter(p -> !isLockedStatus(p.getStatus()))
                .toList();
        if (drafts.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Tất cả bản ghi bảng lương tháng " + month + "/" + year + " đã được chốt hoặc chi trả.");
            redirectAttributes.addAttribute("month", month);
            redirectAttributes.addAttribute("year", year);
            return "redirect:/admin/payrolls";
        }

        for (Payroll p : drafts) {
            p.setStatus("DA_CHOT");
        }
        payrollRepository.saveAll(drafts);

        redirectAttributes.addFlashAttribute("successMessage",
                "Đã chốt bảng lương tháng " + month + "/" + year + " thành công.");
        redirectAttributes.addAttribute("month", month);
        redirectAttributes.addAttribute("year", year);
        return "redirect:/admin/payrolls";
    }

    @PostMapping("/unfinalize")
    @Transactional
    public String unfinalizePayrolls(
            @RequestParam("month") int month,
            @RequestParam("year") int year,
            HttpSession session,
            RedirectAttributes redirectAttributes
    ) {
        if (month < 1 || month > 12 || year < MIN_YEAR || year > MAX_YEAR) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Tháng hoặc năm mở chốt không hợp lệ (tháng 1-12, năm " + MIN_YEAR + "-" + MAX_YEAR + ").");
            return "redirect:/admin/payrolls";
        }

        Object roleObj = session.getAttribute("role");
        if (roleObj == null || !"ADMIN".equalsIgnoreCase(String.valueOf(roleObj))) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Chỉ tài khoản ADMIN mới có quyền mở chốt bảng lương.");
            redirectAttributes.addAttribute("month", month);
            redirectAttributes.addAttribute("year", year);
            return "redirect:/admin/payrolls";
        }

        List<Payroll> allInPeriod = payrollRepository.findByMonthAndYear(month, year);
        List<Payroll> finalized = allInPeriod.stream()
                .filter(p -> "DA_CHOT".equalsIgnoreCase(p.getStatus()))
                .toList();

        if (finalized.isEmpty()) {
            boolean hasPaid = allInPeriod.stream().anyMatch(p -> "DA_TRA".equalsIgnoreCase(p.getStatus()));
            redirectAttributes.addFlashAttribute("errorMessage",
                    hasPaid
                            ? "Không thể mở chốt vì bảng lương tháng " + month + "/" + year + " đã được chi trả."
                            : "Không có bảng lương ở trạng thái Đã chốt trong tháng " + month + "/" + year + " để mở chốt.");
            redirectAttributes.addAttribute("month", month);
            redirectAttributes.addAttribute("year", year);
            return "redirect:/admin/payrolls";
        }

        for (Payroll p : finalized) {
            p.setStatus("CHUA_CHOT");
        }
        payrollRepository.saveAll(finalized);

        redirectAttributes.addFlashAttribute("successMessage",
                "Đã mở chốt bảng lương tháng " + month + "/" + year + " (" + finalized.size()
                        + " nhân viên) về Bản nháp. Bạn có thể sửa chấm công và tính lương lại.");
        redirectAttributes.addAttribute("month", month);
        redirectAttributes.addAttribute("year", year);
        return "redirect:/admin/payrolls";
    }

    @PostMapping("/mark-paid")
    @Transactional
    public String markPaid(
            @RequestParam("month") int month,
            @RequestParam("year") int year,
            RedirectAttributes redirectAttributes
    ) {
        if (month < 1 || month > 12 || year < MIN_YEAR || year > MAX_YEAR) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Tháng hoặc năm chi trả không hợp lệ (tháng 1-12, năm " + MIN_YEAR + "-" + MAX_YEAR + ").");
            return "redirect:/admin/payrolls";
        }

        List<Payroll> finalized = payrollRepository.findByMonthAndYear(month, year)
                .stream()
                .filter(p -> "DA_CHOT".equalsIgnoreCase(p.getStatus()))
                .toList();
        if (finalized.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không có bảng lương ở trạng thái Đã chốt trong tháng " + month + "/" + year + " để đánh dấu đã trả.");
            redirectAttributes.addAttribute("month", month);
            redirectAttributes.addAttribute("year", year);
            return "redirect:/admin/payrolls";
        }

        for (Payroll p : finalized) {
            p.setStatus("DA_TRA");
        }
        payrollRepository.saveAll(finalized);

        redirectAttributes.addFlashAttribute("successMessage",
                "Đã đánh dấu chi trả bảng lương tháng " + month + "/" + year + " cho " + finalized.size() + " nhân viên.");
        redirectAttributes.addAttribute("month", month);
        redirectAttributes.addAttribute("year", year);
        return "redirect:/admin/payrolls";
    }

    private Optional<BigDecimal> findBaseSalaryForPeriod(Employee emp, LocalDate periodStart, LocalDate periodEnd) {
        List<Contract> contracts = contractRepository.findByEmployeeIdOrderByStartDateDesc(emp.getId());

        // Ưu tiên hợp đồng đang hiệu lực có thời hạn giao với kỳ lương
        Optional<BigDecimal> activeMatch = contracts.stream()
                .filter(c -> isActiveContractStatus(c.getStatus()))
                .filter(c -> isContractOverlappingPeriod(c, periodStart, periodEnd))
                .map(Contract::getBaseSalary)
                .filter(s -> s != null)
                .findFirst();
        if (activeMatch.isPresent()) {
            return activeMatch;
        }

        // Với nhân viên nghỉ việc trong tháng (hợp đồng đã chuyển CHAM_DUT), lấy hợp đồng giao với kỳ lương
        if ("DA_NGHI_VIEC".equalsIgnoreCase(emp.getStatus())) {
            return contracts.stream()
                    .filter(c -> isContractOverlappingPeriod(c, periodStart, periodEnd))
                    .map(Contract::getBaseSalary)
                    .filter(s -> s != null)
                    .findFirst();
        }

        return Optional.empty();
    }

    private boolean isContractOverlappingPeriod(Contract c, LocalDate periodStart, LocalDate periodEnd) {
        if (c.getStartDate() == null) {
            return false;
        }
        boolean startsBeforeOrOnEnd = !c.getStartDate().isAfter(periodEnd);
        boolean endsAfterOrOnStart = (c.getEndDate() == null) || !c.getEndDate().isBefore(periodStart);
        return startsBeforeOrOnEnd && endsAfterOrOnStart;
    }

    private boolean isActiveContractStatus(String status) {
        return status != null && ("HIEU_LUC".equalsIgnoreCase(status) || "ACTIVE".equalsIgnoreCase(status));
    }

    private boolean isLockedStatus(String status) {
        return status != null && ("DA_CHOT".equalsIgnoreCase(status) || "DA_TRA".equalsIgnoreCase(status));
    }

    private BigDecimal calculateProratedSalary(Payroll payroll) {
        BigDecimal base = payroll.getBaseSalary() != null ? payroll.getBaseSalary() : BigDecimal.ZERO;
        double actual = payroll.getActualDays() != null ? payroll.getActualDays() : 0.0;
        int standard = (payroll.getStandardDays() != null && payroll.getStandardDays() > 0)
                ? payroll.getStandardDays()
                : DEFAULT_STANDARD_DAYS;
        if (actual <= 0) {
            return BigDecimal.ZERO;
        }
        return base.multiply(BigDecimal.valueOf(actual))
                .divide(BigDecimal.valueOf(standard), 0, RoundingMode.HALF_UP);
    }
}

package com.example.hrm.controller;

import com.example.hrm.entity.Contract;
import com.example.hrm.entity.Department;
import com.example.hrm.entity.Employee;
import com.example.hrm.entity.Position;
import com.example.hrm.repository.ContractRepository;
import com.example.hrm.repository.DepartmentRepository;
import com.example.hrm.repository.EmployeeRepository;
import com.example.hrm.repository.PositionRepository;
import com.example.hrm.repository.UserRepository;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Controller
@RequestMapping("/admin/employees")
public class EmployeeController {

    private static final Set<String> VALID_EMPLOYEE_STATUSES = Set.of("DANG_LAM_VIEC", "THU_VIEC", "DA_NGHI_VIEC");

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final PositionRepository positionRepository;
    private final UserRepository userRepository;
    private final ContractRepository contractRepository;

    public EmployeeController(
            EmployeeRepository employeeRepository,
            DepartmentRepository departmentRepository,
            PositionRepository positionRepository,
            UserRepository userRepository,
            ContractRepository contractRepository
    ) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.positionRepository = positionRepository;
        this.userRepository = userRepository;
        this.contractRepository = contractRepository;
    }

    @GetMapping
    public String index(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "departmentId", required = false) Long departmentId,
            @RequestParam(value = "status", required = false) String status,
            Model model
    ) {
        String cleanKeyword = (keyword != null && !keyword.trim().isEmpty()) ? keyword.trim() : null;
        String cleanStatus = (status != null && !status.trim().isEmpty()) ? status.trim() : null;

        model.addAttribute("employees", employeeRepository.searchEmployees(cleanKeyword, departmentId, cleanStatus));
        model.addAttribute("departments", departmentRepository.findAll(Sort.by(Sort.Direction.ASC, "name")));
        model.addAttribute("positions", positionRepository.findAll(Sort.by(Sort.Direction.ASC, "name")));
        model.addAttribute("keyword", keyword != null ? keyword : "");
        model.addAttribute("departmentId", departmentId);
        model.addAttribute("status", status != null ? status : "");

        return "admin/employees";
    }

    @PostMapping("/save")
    @Transactional
    public String saveEmployee(
            @RequestParam(value = "id", required = false) Long id,
            @RequestParam("employeeCode") String employeeCode,
            @RequestParam("fullName") String fullName,
            @RequestParam(value = "dob", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dob,
            @RequestParam(value = "gender", required = false) String gender,
            @RequestParam(value = "cccd", required = false) String cccd,
            @RequestParam(value = "phone", required = false) String phone,
            @RequestParam(value = "email", required = false) String email,
            @RequestParam(value = "address", required = false) String address,
            @RequestParam(value = "bankName", required = false) String bankName,
            @RequestParam(value = "bankAccount", required = false) String bankAccount,
            @RequestParam(value = "hireDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hireDate,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "annualLeaveBalance", required = false) Integer annualLeaveBalance,
            @RequestParam(value = "departmentId", required = false) Long departmentId,
            @RequestParam(value = "positionId", required = false) Long positionId,
            RedirectAttributes redirectAttributes
    ) {
        String cleanCode = employeeCode != null ? employeeCode.trim().toUpperCase() : "";
        String cleanName = fullName != null ? fullName.trim() : "";

        if (cleanCode.isEmpty() || cleanName.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mã nhân viên và họ tên không được để trống.");
            return "redirect:/admin/employees";
        }

        if (annualLeaveBalance != null && annualLeaveBalance < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "Số ngày phép năm không được là số âm.");
            return "redirect:/admin/employees";
        }

        String resolvedStatus = (status != null && !status.trim().isEmpty())
                ? status.trim().toUpperCase()
                : "DANG_LAM_VIEC";
        if (!VALID_EMPLOYEE_STATUSES.contains(resolvedStatus)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Trạng thái nhân viên không hợp lệ. Chỉ chấp nhận DANG_LAM_VIEC, THU_VIEC hoặc DA_NGHI_VIEC.");
            return "redirect:/admin/employees";
        }

        Optional<Employee> existingByCode = employeeRepository.findByEmployeeCode(cleanCode);
        if (existingByCode.isPresent() && (id == null || !existingByCode.get().getId().equals(id))) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mã nhân viên '" + cleanCode + "' đã tồn tại.");
            return "redirect:/admin/employees";
        }

        Employee employee;
        if (id != null) {
            Optional<Employee> existingOpt = employeeRepository.findById(id);
            if (existingOpt.isEmpty()) {
                redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy nhân viên cần cập nhật.");
                return "redirect:/admin/employees";
            }
            employee = existingOpt.get();
        } else {
            employee = new Employee();
        }

        employee.setEmployeeCode(cleanCode);
        employee.setFullName(cleanName);
        employee.setDob(dob);
        employee.setGender(emptyToNull(gender));
        employee.setCccd(emptyToNull(cccd));
        employee.setPhone(emptyToNull(phone));
        employee.setEmail(emptyToNull(email));
        employee.setAddress(emptyToNull(address));
        employee.setBankName(emptyToNull(bankName));
        employee.setBankAccount(emptyToNull(bankAccount));
        if (hireDate != null) {
            employee.setHireDate(hireDate);
        } else if (id == null) {
            employee.setHireDate(LocalDate.now());
        }
        employee.setStatus(resolvedStatus);
        if (annualLeaveBalance != null) {
            employee.setAnnualLeaveBalance(annualLeaveBalance);
        } else if (id == null) {
            employee.setAnnualLeaveBalance(12);
        }

        Department dept = (departmentId != null) ? departmentRepository.findById(departmentId).orElse(null) : null;
        Position pos = (positionId != null) ? positionRepository.findById(positionId).orElse(null) : null;
        employee.setDepartment(dept);
        employee.setPosition(pos);

        Employee saved = employeeRepository.save(employee);
        if ("DA_NGHI_VIEC".equalsIgnoreCase(resolvedStatus)) {
            syncEmployeeResignation(saved.getId());
        }

        redirectAttributes.addFlashAttribute("successMessage",
                id == null ? "Thêm nhân viên thành công." : "Cập nhật hồ sơ nhân viên thành công.");
        return "redirect:/admin/employees";
    }

    @PostMapping("/resign/{id}")
    @Transactional
    public String resignEmployee(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        Optional<Employee> empOpt = employeeRepository.findById(id);
        if (empOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy nhân viên.");
            return "redirect:/admin/employees";
        }

        Employee employee = empOpt.get();
        employee.setStatus("DA_NGHI_VIEC");
        employeeRepository.save(employee);

        syncEmployeeResignation(employee.getId());

        redirectAttributes.addFlashAttribute("successMessage",
                "Đã chuyển nhân viên " + employee.getFullName()
                        + " sang Đã nghỉ việc, khóa tài khoản liên kết và chấm dứt hợp đồng hiệu lực.");
        return "redirect:/admin/employees";
    }

    private void syncEmployeeResignation(Long employeeId) {
        userRepository.findByEmployeeId(employeeId).ifPresent(user -> {
            if (!"LOCKED".equalsIgnoreCase(user.getStatus())) {
                user.setStatus("LOCKED");
                userRepository.save(user);
            }
        });

        List<Contract> contracts = contractRepository.findByEmployeeIdOrderByStartDateDesc(employeeId);
        for (Contract c : contracts) {
            if (c.getStatus() != null &&
                    ("HIEU_LUC".equalsIgnoreCase(c.getStatus()) || "ACTIVE".equalsIgnoreCase(c.getStatus()))) {
                c.setStatus("CHAM_DUT");
                contractRepository.save(c);
            }
        }
    }

    private String emptyToNull(String value) {
        return (value != null && !value.trim().isEmpty()) ? value.trim() : null;
    }
}

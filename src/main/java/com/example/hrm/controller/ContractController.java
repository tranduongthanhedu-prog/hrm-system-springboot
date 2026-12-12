package com.example.hrm.controller;

import com.example.hrm.entity.Contract;
import com.example.hrm.entity.Employee;
import com.example.hrm.repository.ContractRepository;
import com.example.hrm.repository.EmployeeRepository;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Controller
@RequestMapping("/admin/contracts")
public class ContractController {

    private static final Set<String> VALID_CONTRACT_STATUSES = Set.of("HIEU_LUC", "HET_HAN", "CHAM_DUT");

    private final ContractRepository contractRepository;
    private final EmployeeRepository employeeRepository;

    public ContractController(ContractRepository contractRepository, EmployeeRepository employeeRepository) {
        this.contractRepository = contractRepository;
        this.employeeRepository = employeeRepository;
    }

    @GetMapping
    public String index(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "contractType", required = false) String contractType,
            @RequestParam(value = "status", required = false) String status,
            Model model
    ) {
        String cleanKeyword = (keyword != null && !keyword.trim().isEmpty()) ? keyword.trim() : null;
        String cleanType = (contractType != null && !contractType.trim().isEmpty()) ? contractType.trim() : null;
        String cleanStatus = (status != null && !status.trim().isEmpty()) ? status.trim() : null;

        List<Employee> activeEmployees = employeeRepository.findAll(Sort.by(Sort.Direction.ASC, "fullName"))
                .stream()
                .filter(e -> e.getStatus() == null || !"DA_NGHI_VIEC".equalsIgnoreCase(e.getStatus()))
                .toList();

        model.addAttribute("contracts", contractRepository.searchContracts(cleanKeyword, cleanType, cleanStatus));
        model.addAttribute("employees", activeEmployees);
        model.addAttribute("keyword", keyword != null ? keyword : "");
        model.addAttribute("contractType", contractType != null ? contractType : "");
        model.addAttribute("status", status != null ? status : "");

        return "admin/contracts";
    }

    @PostMapping("/save")
    public String saveContract(
            @RequestParam("contractNumber") String contractNumber,
            @RequestParam("employeeId") Long employeeId,
            @RequestParam("contractType") String contractType,
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam("baseSalary") BigDecimal baseSalary,
            @RequestParam(value = "status", required = false) String status,
            RedirectAttributes redirectAttributes
    ) {
        String cleanNumber = contractNumber != null ? contractNumber.trim().toUpperCase() : "";
        if (cleanNumber.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Số hợp đồng không được để trống.");
            return "redirect:/admin/contracts";
        }

        if (contractRepository.existsByContractNumber(cleanNumber)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Số hợp đồng '" + cleanNumber + "' đã tồn tại.");
            return "redirect:/admin/contracts";
        }

        String cleanType = contractType != null ? contractType.trim().toUpperCase() : "";
        if (cleanType.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Loại hợp đồng không được để trống.");
            return "redirect:/admin/contracts";
        }

        LocalDate resolvedEndDate;
        if (isIndefiniteType(cleanType)) {
            resolvedEndDate = null;
        } else {
            if (endDate == null) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Vui lòng nhập ngày kết thúc cho hợp đồng thử việc hoặc xác định thời hạn.");
                return "redirect:/admin/contracts";
            }
            if (endDate.isBefore(startDate)) {
                redirectAttributes.addFlashAttribute("errorMessage", "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu.");
                return "redirect:/admin/contracts";
            }
            resolvedEndDate = endDate;
        }

        if (baseSalary == null || baseSalary.compareTo(BigDecimal.ZERO) < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "Lương cơ bản không được là số âm.");
            return "redirect:/admin/contracts";
        }

        Optional<Employee> empOpt = employeeRepository.findById(employeeId);
        if (empOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Nhân viên được chọn không tồn tại.");
            return "redirect:/admin/contracts";
        }

        Employee emp = empOpt.get();
        if ("DA_NGHI_VIEC".equalsIgnoreCase(emp.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không thể tạo hợp đồng mới cho nhân viên đã nghỉ việc (" + emp.getFullName() + ").");
            return "redirect:/admin/contracts";
        }

        boolean hasActiveContract = contractRepository.findByEmployeeIdOrderByStartDateDesc(emp.getId())
                .stream()
                .anyMatch(c -> isActiveStatus(c.getStatus()));
        if (hasActiveContract) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Nhân viên " + emp.getFullName()
                            + " hiện đang có hợp đồng còn hiệu lực. Vui lòng chấm dứt hoặc gia hạn hợp đồng hiện tại.");
            return "redirect:/admin/contracts";
        }

        String resolvedStatus = (status != null && !status.trim().isEmpty())
                ? status.trim().toUpperCase()
                : "HIEU_LUC";
        if (!VALID_CONTRACT_STATUSES.contains(resolvedStatus)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Trạng thái hợp đồng không hợp lệ. Chỉ chấp nhận HIEU_LUC, HET_HAN hoặc CHAM_DUT.");
            return "redirect:/admin/contracts";
        }

        Contract contract = new Contract();
        contract.setContractNumber(cleanNumber);
        contract.setEmployee(emp);
        contract.setContractType(cleanType);
        contract.setStartDate(startDate);
        contract.setEndDate(resolvedEndDate);
        contract.setBaseSalary(baseSalary);
        contract.setStatus(resolvedStatus);

        contractRepository.save(contract);
        redirectAttributes.addFlashAttribute("successMessage", "Tạo hợp đồng lao động thành công.");
        return "redirect:/admin/contracts";
    }

    @PostMapping("/renew/{id}")
    public String renewContract(
            @PathVariable("id") Long id,
            @RequestParam("contractType") String contractType,
            @RequestParam(value = "newEndDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate newEndDate,
            @RequestParam("baseSalary") BigDecimal baseSalary,
            RedirectAttributes redirectAttributes
    ) {
        Optional<Contract> contractOpt = contractRepository.findById(id);
        if (contractOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy hợp đồng cần gia hạn.");
            return "redirect:/admin/contracts";
        }

        Contract contract = contractOpt.get();
        if (!isActiveStatus(contract.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Chỉ có thể gia hạn hợp đồng đang còn hiệu lực.");
            return "redirect:/admin/contracts";
        }

        if (contract.getEmployee() != null && "DA_NGHI_VIEC".equalsIgnoreCase(contract.getEmployee().getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không thể gia hạn hợp đồng cho nhân viên đã nghỉ việc.");
            return "redirect:/admin/contracts";
        }

        String cleanType = contractType != null ? contractType.trim().toUpperCase() : "";
        if (cleanType.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Loại hợp đồng không được để trống.");
            return "redirect:/admin/contracts";
        }

        LocalDate resolvedEndDate;
        if (isIndefiniteType(cleanType)) {
            resolvedEndDate = null;
        } else {
            if (newEndDate == null) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Vui lòng nhập ngày kết thúc mới cho hợp đồng có thời hạn/thử việc.");
                return "redirect:/admin/contracts";
            }
            if (contract.getEndDate() != null && !newEndDate.isAfter(contract.getEndDate())) {
                redirectAttributes.addFlashAttribute("errorMessage",
                        "Ngày kết thúc mới phải lớn hơn ngày kết thúc cũ (" + contract.getEndDate() + ").");
                return "redirect:/admin/contracts";
            }
            if (contract.getStartDate() != null && newEndDate.isBefore(contract.getStartDate())) {
                redirectAttributes.addFlashAttribute("errorMessage", "Ngày hết hạn mới không hợp lệ.");
                return "redirect:/admin/contracts";
            }
            resolvedEndDate = newEndDate;
        }

        if (baseSalary != null && baseSalary.compareTo(BigDecimal.ZERO) < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mức lương cơ bản mới không được là số âm.");
            return "redirect:/admin/contracts";
        }

        contract.setContractType(cleanType);
        contract.setEndDate(resolvedEndDate);
        contract.setBaseSalary(baseSalary != null ? baseSalary : contract.getBaseSalary());
        contract.setStatus("HIEU_LUC");

        contractRepository.save(contract);
        redirectAttributes.addFlashAttribute("successMessage",
                "Gia hạn hợp đồng " + contract.getContractNumber() + " thành công.");
        return "redirect:/admin/contracts";
    }

    @PostMapping("/terminate/{id}")
    public String terminateContract(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        Optional<Contract> contractOpt = contractRepository.findById(id);
        if (contractOpt.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy hợp đồng cần chấm dứt.");
            return "redirect:/admin/contracts";
        }

        Contract contract = contractOpt.get();
        if ("CHAM_DUT".equalsIgnoreCase(contract.getStatus())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Hợp đồng này đã được chấm dứt trước đó.");
            return "redirect:/admin/contracts";
        }

        contract.setStatus("CHAM_DUT");
        contractRepository.save(contract);

        redirectAttributes.addFlashAttribute("successMessage",
                "Đã chấm dứt hợp đồng " + contract.getContractNumber() + ".");
        return "redirect:/admin/contracts";
    }

    private boolean isActiveStatus(String status) {
        return status != null && ("HIEU_LUC".equalsIgnoreCase(status) || "ACTIVE".equalsIgnoreCase(status));
    }

    private boolean isIndefiniteType(String contractType) {
        return "KHONG_XAC_DINH_THOI_HAN".equalsIgnoreCase(contractType)
                || "KHONG_THOI_HAN".equalsIgnoreCase(contractType);
    }
}

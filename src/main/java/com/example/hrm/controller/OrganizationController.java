package com.example.hrm.controller;

import com.example.hrm.entity.Department;
import com.example.hrm.entity.Position;
import com.example.hrm.repository.DepartmentRepository;
import com.example.hrm.repository.PositionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.Optional;

@Controller
@RequestMapping("/admin/organization")
public class OrganizationController {

    private final DepartmentRepository departmentRepository;
    private final PositionRepository positionRepository;

    public OrganizationController(DepartmentRepository departmentRepository, PositionRepository positionRepository) {
        this.departmentRepository = departmentRepository;
        this.positionRepository = positionRepository;
    }

    @GetMapping
    public String index(Model model) {
        model.addAttribute("departments", departmentRepository.findAll(Sort.by(Sort.Direction.ASC, "code")));
        model.addAttribute("positions", positionRepository.findAll(Sort.by(Sort.Direction.ASC, "code")));
        return "admin/organization";
    }

    @PostMapping("/departments/save")
    public String saveDepartment(
            @RequestParam(value = "id", required = false) Long id,
            @RequestParam("code") String code,
            @RequestParam("name") String name,
            @RequestParam(value = "description", required = false) String description,
            RedirectAttributes redirectAttributes
    ) {
        String cleanCode = code != null ? code.trim().toUpperCase() : "";
        String cleanName = name != null ? name.trim() : "";

        if (cleanCode.isEmpty() || cleanName.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mã và tên phòng ban không được để trống.");
            return "redirect:/admin/organization";
        }

        Optional<Department> existingByCode = departmentRepository.findByCode(cleanCode);
        if (existingByCode.isPresent() && (id == null || !existingByCode.get().getId().equals(id))) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mã phòng ban '" + cleanCode + "' đã tồn tại.");
            return "redirect:/admin/organization";
        }

        Department department;
        if (id != null) {
            Optional<Department> existingOpt = departmentRepository.findById(id);
            if (existingOpt.isEmpty()) {
                redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy phòng ban cần cập nhật.");
                return "redirect:/admin/organization";
            }
            department = existingOpt.get();
        } else {
            department = new Department();
        }

        department.setCode(cleanCode);
        department.setName(cleanName);
        department.setDescription(description != null ? description.trim() : null);

        departmentRepository.save(department);
        redirectAttributes.addFlashAttribute("successMessage",
                id == null ? "Thêm phòng ban thành công." : "Cập nhật phòng ban thành công.");
        return "redirect:/admin/organization";
    }

    @PostMapping("/departments/delete/{id}")
    public String deleteDepartment(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        try {
            departmentRepository.deleteById(id);
            redirectAttributes.addFlashAttribute("successMessage", "Xóa phòng ban thành công.");
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không thể xóa phòng ban vì đang có nhân viên thuộc phòng ban này.");
        }
        return "redirect:/admin/organization";
    }

    @PostMapping("/positions/save")
    public String savePosition(
            @RequestParam(value = "id", required = false) Long id,
            @RequestParam("code") String code,
            @RequestParam("name") String name,
            @RequestParam(value = "allowance", required = false) BigDecimal allowance,
            RedirectAttributes redirectAttributes
    ) {
        String cleanCode = code != null ? code.trim().toUpperCase() : "";
        String cleanName = name != null ? name.trim() : "";

        if (cleanCode.isEmpty() || cleanName.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mã và tên chức vụ không được để trống.");
            return "redirect:/admin/organization";
        }

        if (allowance != null && allowance.compareTo(BigDecimal.ZERO) < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "Phụ cấp chức vụ không được là số âm.");
            return "redirect:/admin/organization";
        }

        Optional<Position> existingByCode = positionRepository.findByCode(cleanCode);
        if (existingByCode.isPresent() && (id == null || !existingByCode.get().getId().equals(id))) {
            redirectAttributes.addFlashAttribute("errorMessage", "Mã chức vụ '" + cleanCode + "' đã tồn tại.");
            return "redirect:/admin/organization";
        }

        Position position;
        if (id != null) {
            Optional<Position> existingOpt = positionRepository.findById(id);
            if (existingOpt.isEmpty()) {
                redirectAttributes.addFlashAttribute("errorMessage", "Không tìm thấy chức vụ cần cập nhật.");
                return "redirect:/admin/organization";
            }
            position = existingOpt.get();
        } else {
            position = new Position();
        }

        position.setCode(cleanCode);
        position.setName(cleanName);
        position.setAllowance(allowance != null ? allowance : BigDecimal.ZERO);

        positionRepository.save(position);
        redirectAttributes.addFlashAttribute("successMessage",
                id == null ? "Thêm chức vụ thành công." : "Cập nhật chức vụ thành công.");
        return "redirect:/admin/organization";
    }

    @PostMapping("/positions/delete/{id}")
    public String deletePosition(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        try {
            positionRepository.deleteById(id);
            redirectAttributes.addFlashAttribute("successMessage", "Xóa chức vụ thành công.");
        } catch (DataIntegrityViolationException ex) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Không thể xóa chức vụ vì đang có nhân viên giữ chức vụ này.");
        }
        return "redirect:/admin/organization";
    }
}

package com.example.hrm.repository;

import com.example.hrm.entity.Payroll;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PayrollRepository extends JpaRepository<Payroll, Long> {
    List<Payroll> findByMonthAndYear(Integer month, Integer year);
    List<Payroll> findByYear(Integer year);
    Optional<Payroll> findByEmployeeIdAndMonthAndYear(Long employeeId, Integer month, Integer year);
    List<Payroll> findByEmployeeIdOrderByYearDescMonthDesc(Long employeeId);

    @Query("""
            SELECT p FROM Payroll p
            JOIN FETCH p.employee e
            LEFT JOIN FETCH e.department
            LEFT JOIN FETCH e.position
            WHERE p.month = :month AND p.year = :year
            ORDER BY e.employeeCode ASC
            """)
    List<Payroll> findByMonthAndYearWithEmployee(@Param("month") Integer month, @Param("year") Integer year);
}

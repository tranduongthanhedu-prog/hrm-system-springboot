package com.example.hrm.repository;

import com.example.hrm.entity.Employee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    Optional<Employee> findByEmployeeCode(String employeeCode);
    boolean existsByEmployeeCode(String employeeCode);
    long countByStatus(String status);
    long countByHireDateBetween(LocalDate startDate, LocalDate endDate);

    @Query("""
            SELECT e FROM Employee e
            LEFT JOIN FETCH e.department
            LEFT JOIN FETCH e.position
            WHERE e.id = :id
            """)
    Optional<Employee> findByIdWithDetails(@Param("id") Long id);

    @Query("""
            SELECT e FROM Employee e
            LEFT JOIN FETCH e.department d
            LEFT JOIN FETCH e.position p
            WHERE (:keyword IS NULL OR :keyword = '' OR
                   LOWER(e.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
                   LOWER(e.employeeCode) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
                   LOWER(e.email) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
                   e.phone LIKE CONCAT('%', :keyword, '%'))
              AND (:departmentId IS NULL OR d.id = :departmentId)
              AND (:status IS NULL OR :status = '' OR e.status = :status)
            ORDER BY e.id DESC
            """)
    List<Employee> searchEmployees(
            @Param("keyword") String keyword,
            @Param("departmentId") Long departmentId,
            @Param("status") String status
    );
}

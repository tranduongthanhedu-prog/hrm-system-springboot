package com.example.hrm.repository;

import com.example.hrm.entity.LeaveRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    List<LeaveRequest> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId);
    List<LeaveRequest> findByStatusOrderByCreatedAtDesc(String status);
    long countByStatus(String status);
    long countByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            String status, LocalDate date1, LocalDate date2
    );

    @Query("""
            SELECT lr FROM LeaveRequest lr
            JOIN FETCH lr.employee e
            LEFT JOIN FETCH e.department
            WHERE (:status IS NULL OR :status = ''
                   OR UPPER(lr.status) = UPPER(:status)
                   OR (:status = 'CHO_DUYET' AND UPPER(lr.status) = 'PENDING')
                   OR (:status = 'DA_DUYET' AND UPPER(lr.status) = 'APPROVED')
                   OR (:status = 'TU_CHOI' AND UPPER(lr.status) = 'REJECTED')
                   OR (:status = 'DA_HUY' AND UPPER(lr.status) = 'CANCELLED'))
            ORDER BY lr.createdAt DESC, lr.id DESC
            """)
    List<LeaveRequest> findAllWithEmployeeByStatus(@Param("status") String status);
}

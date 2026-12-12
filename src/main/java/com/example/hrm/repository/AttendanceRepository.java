package com.example.hrm.repository;

import com.example.hrm.entity.Attendance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {
    Optional<Attendance> findByEmployeeIdAndWorkDate(Long employeeId, LocalDate workDate);
    List<Attendance> findByWorkDate(LocalDate workDate);
    List<Attendance> findByEmployeeIdAndWorkDateBetweenOrderByWorkDateDesc(Long employeeId, LocalDate start, LocalDate end);
    long countByWorkDateAndStatus(LocalDate workDate, String status);

    @Query("""
            SELECT a FROM Attendance a
            JOIN FETCH a.employee e
            WHERE a.workDate = :workDate
            """)
    List<Attendance> findByWorkDateWithEmployee(@Param("workDate") LocalDate workDate);

    @Query("""
            SELECT a FROM Attendance a
            JOIN FETCH a.employee e
            WHERE a.workDate BETWEEN :start AND :end
            ORDER BY a.workDate ASC
            """)
    List<Attendance> findByWorkDateBetweenWithEmployee(@Param("start") LocalDate start, @Param("end") LocalDate end);
}

package com.example.hrm.repository;

import com.example.hrm.entity.Contract;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ContractRepository extends JpaRepository<Contract, Long> {
    Optional<Contract> findByContractNumber(String contractNumber);
    boolean existsByContractNumber(String contractNumber);
    List<Contract> findByEmployeeIdOrderByStartDateDesc(Long employeeId);
    List<Contract> findByStatusAndEndDateBetweenOrderByEndDateAsc(String status, LocalDate start, LocalDate end);

    @Query("""
            SELECT c FROM Contract c
            JOIN FETCH c.employee e
            LEFT JOIN FETCH e.department
            WHERE c.endDate IS NOT NULL
              AND c.endDate <= :maxEndDate
              AND UPPER(c.status) IN ('HIEU_LUC', 'ACTIVE')
              AND (e.status IS NULL OR UPPER(e.status) <> 'DA_NGHI_VIEC')
            ORDER BY c.endDate ASC
            """)
    List<Contract> findExpiringContracts(@Param("maxEndDate") LocalDate maxEndDate);

    @Query("""
            SELECT c FROM Contract c
            JOIN FETCH c.employee e
            WHERE UPPER(c.status) IN ('HIEU_LUC', 'ACTIVE')
              AND c.startDate <= :periodEnd
              AND (c.endDate IS NULL OR c.endDate >= :periodStart)
            """)
    List<Contract> findActiveContractsOverlappingPeriod(
            @Param("periodStart") LocalDate periodStart,
            @Param("periodEnd") LocalDate periodEnd
    );

    @Query("""
            SELECT c FROM Contract c
            JOIN FETCH c.employee e
            WHERE (:keyword IS NULL OR :keyword = '' OR
                   LOWER(c.contractNumber) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
                   LOWER(e.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
                   LOWER(e.employeeCode) LIKE LOWER(CONCAT('%', :keyword, '%')))
              AND (:contractType IS NULL OR :contractType = ''
                   OR UPPER(c.contractType) = UPPER(:contractType)
                   OR (:contractType = 'KHONG_XAC_DINH_THOI_HAN' AND UPPER(c.contractType) = 'KHONG_THOI_HAN'))
              AND (:status IS NULL OR :status = ''
                   OR UPPER(c.status) = UPPER(:status)
                   OR (:status = 'HIEU_LUC' AND UPPER(c.status) = 'ACTIVE')
                   OR (:status = 'HET_HAN' AND UPPER(c.status) = 'EXPIRED')
                   OR (:status = 'CHAM_DUT' AND UPPER(c.status) = 'TERMINATED'))
            ORDER BY c.id DESC
            """)
    List<Contract> searchContracts(
            @Param("keyword") String keyword,
            @Param("contractType") String contractType,
            @Param("status") String status
    );
}

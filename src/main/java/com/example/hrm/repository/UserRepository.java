package com.example.hrm.repository;

import com.example.hrm.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);

    @Query("SELECT u FROM User u LEFT JOIN FETCH u.employee WHERE u.username = :username")
    Optional<User> findByUsernameWithEmployee(@Param("username") String username);

    @Query("SELECT u FROM User u LEFT JOIN FETCH u.employee WHERE u.id = :id")
    Optional<User> findByIdWithEmployee(@Param("id") Long id);

    @Query("""
            SELECT u FROM User u
            LEFT JOIN FETCH u.employee e
            LEFT JOIN FETCH e.department
            ORDER BY u.id ASC
            """)
    java.util.List<User> findAllWithEmployee();

    boolean existsByUsername(String username);
    Optional<User> findByEmployeeId(Long employeeId);
}

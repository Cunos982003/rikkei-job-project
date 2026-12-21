package com.example.authservice.repository;

import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByLmsUserId(String lmsUserId);
    Optional<User> findByEmail(String email);
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmail(String email);

    long countByRole(UserRole role);

    long countByRoleAndStatus(UserRole role, UserStatus status);

    @Query("SELECT u.role, COUNT(u) FROM User u GROUP BY u.role")
    List<Object[]> countUsersGroupByRole();

    @Query("SELECT u.status, COUNT(u) FROM User u GROUP BY u.status")
    List<Object[]> countUsersGroupByStatus();

    @Query("SELECT u FROM User u WHERE u.status = com.example.authservice.entity.UserStatus.LOCKED ORDER BY COALESCE(u.lockedAt, u.updatedAt) DESC")
    List<User> findRecentLockedUsers(Pageable pageable);

    @Query("""
            SELECT u FROM User u
            WHERE (:role IS NULL OR u.role = :role)
              AND (:status IS NULL OR u.status = :status)
              AND (:query IS NULL OR :query = ''
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<User> searchUsers(
            @Param("role") UserRole role,
            @Param("status") UserStatus status,
            @Param("query") String query,
            Pageable pageable);

    @Query("SELECT u FROM User u WHERE u.companyId = :companyId AND u.role = com.example.authservice.entity.UserRole.HR ORDER BY u.createdAt DESC")
    List<User> findHrAccountsByCompanyId(@Param("companyId") UUID companyId);

    @Query("SELECT u.companyId, COUNT(u) FROM User u WHERE u.companyId IN :companyIds AND u.role = com.example.authservice.entity.UserRole.HR GROUP BY u.companyId")
    List<Object[]> countHrAccountsByCompanyIds(@Param("companyIds") Collection<UUID> companyIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.email = :email")
    Optional<User> findByEmailForUpdate(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.role = :role AND u.status = :status ORDER BY u.id")
    List<User> findActiveUsersByRoleForUpdate(@Param("role") UserRole role, @Param("status") UserStatus status);

    @Query("SELECT u.id FROM User u WHERE u.role IN :roles AND u.status = com.example.authservice.entity.UserStatus.ACTIVE")
    List<UUID> findUserIdsByRoles(@Param("roles") java.util.Set<UserRole> roles);

    @Query("SELECT u.role, COUNT(u) FROM User u WHERE u.status = com.example.authservice.entity.UserStatus.ACTIVE GROUP BY u.role")
    List<Object[]> countActiveUsersGroupByRole();

    @Query("SELECT u.id, u.role FROM User u WHERE u.role IN :roles AND u.status = com.example.authservice.entity.UserStatus.ACTIVE")
    List<Object[]> findActiveUserIdAndRoleByRoles(@Param("roles") java.util.Set<UserRole> roles);

    @Query("SELECT u.id, u.role FROM User u WHERE u.role IN :roles AND u.status = com.example.authservice.entity.UserStatus.ACTIVE ORDER BY u.id ASC")
    Page<Object[]> findActiveUserIdAndRoleByRoles(@Param("roles") java.util.Set<UserRole> roles, Pageable pageable);
}

package com.example.authservice.repository;

import com.example.authservice.entity.User;
import com.example.authservice.entity.UserRole;
import com.example.authservice.entity.UserStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {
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

    // Dùng Specification động để tránh truyền null enum/string vào JPQL (:param IS NULL) gây lỗi trên PostgreSQL
    default Page<User> searchUsers(
            UserRole role,
            UserStatus status,
            String query,
            Pageable pageable) {
        String cleanQuery = query != null && !query.isBlank() ? query.trim().toLowerCase(Locale.ROOT) : null;
        Specification<User> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (cleanQuery != null) {
                String pattern = "%" + cleanQuery.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("email")), pattern, '\\'),
                        cb.like(cb.lower(root.get("fullName")), pattern, '\\')
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return findAll(spec, pageable);
    }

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

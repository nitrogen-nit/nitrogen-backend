package vn.nitrogen.identity.repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.nitrogen.identity.domain.User;
import vn.nitrogen.identity.domain.UserStatus;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    /** @param pattern mẫu {@code LIKE} viết thường, ký tự đặc biệt đã thoát bằng {@code \\} */
    @Query("""
            select u from User u
            where (lower(u.email) like :pattern escape '\\' or lower(u.displayName) like :pattern escape '\\')
              and u.status in :statuses
            """)
    Page<User> search(
            @Param("pattern") String pattern, @Param("statuses") Collection<UserStatus> statuses, Pageable page);
}

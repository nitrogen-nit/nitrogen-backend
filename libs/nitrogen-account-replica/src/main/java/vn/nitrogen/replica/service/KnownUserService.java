package vn.nitrogen.replica.service;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.nitrogen.replica.domain.KnownUser;
import vn.nitrogen.replica.repository.KnownUserRepository;

/** Đọc và ghi bản sao. Mọi nguồn ghi đều đi qua cùng quy tắc version của repository. */
@Service
@Transactional
public class KnownUserService {

    private final KnownUserRepository users;

    public KnownUserService(KnownUserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Optional<KnownUser> find(String issuer, String subject) {
        return users.find(issuer, subject);
    }

    public boolean apply(KnownUser user) {
        return users.upsertIfNewer(user);
    }

    /** Ghi rồi đọc lại: event mới hơn có thể đã tới trong lúc chờ learner trả lời. */
    public KnownUser applyAndGet(KnownUser user) {
        users.upsertIfNewer(user);
        return users.find(user.issuer(), user.subject()).orElseThrow();
    }

    /** @return số dòng thực sự thay đổi */
    public int applyAll(List<KnownUser> page) {
        return (int) page.stream().filter(users::upsertIfNewer).count();
    }
}

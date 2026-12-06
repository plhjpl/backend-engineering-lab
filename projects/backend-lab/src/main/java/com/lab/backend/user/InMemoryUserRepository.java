package com.lab.backend.user;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Repository;

/**
 * 메모리 저장소. 앱을 재시작하면 데이터가 사라진다.
 * 웹 요청은 여러 스레드에서 동시에 들어오므로 ConcurrentHashMap과 AtomicLong을 쓴다.
 */
@Repository
public class InMemoryUserRepository implements UserRepository {

    private final Map<Long, User> store = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    @Override
    public User save(String name, String email) {
        long id = sequence.incrementAndGet();
        User user = new User(id, name, email, Instant.now());
        store.put(id, user);
        return user;
    }

    @Override
    public Optional<User> findById(Long id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<User> findAll() {
        return store.values().stream()
                .sorted(Comparator.comparing(User::getId))
                .toList();
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return store.values().stream()
                .filter(user -> user.getEmail().equalsIgnoreCase(email))
                .findFirst();
    }

    @Override
    public boolean deleteById(Long id) {
        return store.remove(id) != null;
    }
}

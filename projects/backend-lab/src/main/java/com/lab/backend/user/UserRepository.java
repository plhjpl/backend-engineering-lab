package com.lab.backend.user;

import java.util.List;
import java.util.Optional;

/**
 * 저장소 계약(interface). Service는 이 인터페이스에만 의존하므로
 * 구현을 메모리 → DB(JPA)로 바꿔도 Service 코드는 그대로다.
 */
public interface UserRepository {

    User save(String name, String email);

    Optional<User> findById(Long id);

    List<User> findAll();

    /** 이메일로 찾는다(대소문자 무시). 중복 검사에 쓴다. */
    Optional<User> findByEmail(String email);

    boolean deleteById(Long id);
}

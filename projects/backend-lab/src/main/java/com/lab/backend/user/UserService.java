package com.lab.backend.user;

import java.util.List;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lab.backend.common.config.CacheConfig;
import com.lab.backend.user.dto.UserCreateRequest;
import com.lab.backend.user.dto.UserResponse;
import com.lab.backend.user.dto.UserUpdateRequest;

/**
 * 비즈니스 규칙을 담는 계층. 트랜잭션 경계도 여기서 정한다.
 * 클래스 기본은 읽기 전용, 데이터를 바꾸는 메서드만 @Transactional로 쓰기 트랜잭션을 연다.
 */
@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional
    public UserResponse create(UserCreateRequest request) {
        validateEmailNotTaken(request.email(), null);
        User user = userRepository.save(new User(request.name(), request.email()));
        return UserResponse.from(user);
    }

    /** 단건 조회는 Redis에 캐시한다. 두 번째 요청부터 DB를 거치지 않는다(키: id). */
    @Cacheable(cacheNames = CacheConfig.USERS, key = "#id")
    public UserResponse get(Long id) {
        return UserResponse.from(findUser(id));
    }

    public List<UserResponse> list() {
        return userRepository.findAll(Sort.by("id")).stream()
                .map(UserResponse::from)
                .toList();
    }

    /** save()를 부르지 않는다. 조회한 Entity를 바꾸면 커밋 시점에 UPDATE가 나간다. */
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.USERS, key = "#id")   // 바뀐 사용자는 캐시에서 지운다
    public UserResponse update(Long id, UserUpdateRequest request) {
        User user = findUser(id);
        validateEmailNotTaken(request.email(), id);
        user.update(request.name(), request.email());
        return UserResponse.from(user);
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.USERS, key = "#id")
    public void delete(Long id) {
        if (!userRepository.existsById(id)) {
            throw new UserNotFoundException(id);
        }
        userRepository.deleteById(id);
    }

    /**
     * 이메일 중복 검사(친절한 409 메시지용). 수정할 때 자기 이메일은 허용한다.
     * 동시 요청이 함께 통과하는 경우는 DB 유니크 인덱스가 막고,
     * 그때 나는 DataIntegrityViolationException도 GlobalExceptionHandler가 409로 바꾼다.
     */
    private void validateEmailNotTaken(String email, Long selfId) {
        userRepository.findByEmailLower(email)
                .filter(existing -> !existing.getId().equals(selfId))
                .ifPresent(existing -> {
                    throw new DuplicateEmailException(email);
                });
    }

    private User findUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));
    }
}

package com.lab.backend.user;

import java.util.List;

import org.springframework.stereotype.Service;

import com.lab.backend.user.dto.UserCreateRequest;
import com.lab.backend.user.dto.UserResponse;
import com.lab.backend.user.dto.UserUpdateRequest;

/**
 * 비즈니스 규칙을 담는 계층. Controller는 HTTP만, Repository는 저장만 신경 쓰고
 * "없으면 404", "무엇을 수정할 수 있는가" 같은 규칙은 여기에 둔다.
 */
@Service
public class UserService {

    private final UserRepository userRepository;

    // 생성자 주입: Spring이 UserRepository 구현체(InMemoryUserRepository)를 넣어 준다.
    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserResponse create(UserCreateRequest request) {
        User user = userRepository.save(request.name(), request.email());
        return UserResponse.from(user);
    }

    public UserResponse get(Long id) {
        return UserResponse.from(findUser(id));
    }

    public List<UserResponse> list() {
        return userRepository.findAll().stream()
                .map(UserResponse::from)
                .toList();
    }

    public UserResponse update(Long id, UserUpdateRequest request) {
        User user = findUser(id);
        user.update(request.name(), request.email());
        return UserResponse.from(user);
    }

    public void delete(Long id) {
        if (!userRepository.deleteById(id)) {
            throw new UserNotFoundException(id);
        }
    }

    private User findUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));
    }
}

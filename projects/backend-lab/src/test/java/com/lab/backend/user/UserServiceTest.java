package com.lab.backend.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.lab.backend.user.dto.UserCreateRequest;
import com.lab.backend.user.dto.UserUpdateRequest;

/**
 * Service 단위 테스트. Spring도 DB도 띄우지 않고, Repository를 Mockito 가짜 객체로 바꿔
 * "규칙"만 검증한다 → 수 밀리초 안에 끝난다.
 * 통합 테스트(UserApiTest)가 "전체가 맞물려 돌아가는가"라면, 이것은 "규칙이 맞는가"다.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    UserRepository userRepository;

    @InjectMocks   // 생성자 주입으로 위 Mock을 넣어 UserService를 만든다.
    UserService userService;

    private static User userWithId(long id, String name, String email) {
        User user = new User(name, email);
        ReflectionTestUtils.setField(user, "id", id);   // id는 DB가 매기므로 테스트에서만 직접 넣는다.
        return user;
    }

    @Test
    void 이메일이_이미_있으면_저장하지_않고_중복_예외() {
        given(userRepository.findByEmailLower("a@example.com"))
                .willReturn(Optional.of(userWithId(1L, "기존", "A@example.com")));

        assertThatThrownBy(() -> userService.create(new UserCreateRequest("새", "a@example.com")))
                .isInstanceOf(DuplicateEmailException.class);
        verify(userRepository, never()).save(any());   // 저장이 호출되지 않았는지까지 확인
    }

    @Test
    void 수정할_때_자기_이메일은_중복이_아니다() {
        User me = userWithId(7L, "나", "me@example.com");
        given(userRepository.findById(7L)).willReturn(Optional.of(me));
        given(userRepository.findByEmailLower("me@example.com")).willReturn(Optional.of(me));

        var result = userService.update(7L, new UserUpdateRequest("새이름", "me@example.com"));

        assertThat(result.name()).isEqualTo("새이름");
    }

    @Test
    void 다른_사람의_이메일로_수정하면_중복_예외() {
        given(userRepository.findById(7L)).willReturn(Optional.of(userWithId(7L, "나", "me@example.com")));
        given(userRepository.findByEmailLower("you@example.com"))
                .willReturn(Optional.of(userWithId(8L, "너", "you@example.com")));

        assertThatThrownBy(() -> userService.update(7L, new UserUpdateRequest("나", "you@example.com")))
                .isInstanceOf(DuplicateEmailException.class);
    }

    @Test
    void 없는_사용자를_삭제하면_404_예외_그리고_deleteById는_호출되지_않는다() {
        given(userRepository.existsById(99L)).willReturn(false);

        assertThatThrownBy(() -> userService.delete(99L))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining("id=99");
        verify(userRepository, never()).deleteById(any());
    }
}

package com.lab.backend.user;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.lab.backend.TestcontainersConfiguration;
/**
 * 사용자 API를 HTTP 수준에서 검증한다. MockMvc는 실제 포트를 열지 않고
 * DispatcherServlet에 요청을 넣어 Controller → Service → Repository 전체를 실행한다.
 *
 * DB는 Testcontainers의 PostgreSQL 17(테스트마다 새 컨테이너, lab-postgres와 무관).
 * @Transactional로 테스트마다 롤백한다(MockMvc는 같은 스레드에서 실행되므로 롤백이 적용된다).
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Transactional
class UserApiTest {

    private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

    @Autowired
    MockMvc mvc;

    private ResultActions createUser(String name, String email) throws Exception {
        return mvc.perform(post("/api/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"email\":\"%s\"}".formatted(name, email)));
    }

    @Test
    void 생성하면_201과_Location을_돌려준다() throws Exception {
        createUser("홍길동", "create@example.com")
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("create@example.com"));
    }

    @Test
    void 빈_이름과_잘못된_이메일은_400과_필드별_오류를_돌려준다() throws Exception {
        createUser("", "not-an-email")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors", hasSize(2)))
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[1].field").value("name"))
                .andExpect(jsonPath("$.instance").value("/api/users"));
    }

    @Test
    void 이메일이_중복되면_409() throws Exception {
        createUser("A", "dup@example.com").andExpect(status().isCreated());
        createUser("B", "DUP@example.com")          // 대소문자만 달라도 중복
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Duplicate email"));
    }

    @Test
    void 수정할_때_자기_이메일은_그대로_써도_된다() throws Exception {
        String location = createUser("C", "self@example.com")
                .andReturn().getResponse().getHeader("Location");
        mvc.perform(put(location)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"C2\",\"email\":\"self@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("C2"));
    }

    @Test
    void 없는_사용자는_404_ProblemDetail() throws Exception {
        mvc.perform(get("/api/users/999999"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("사용자를 찾을 수 없습니다: id=999999"));
        mvc.perform(delete("/api/users/999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void 깨진_JSON과_숫자가_아닌_id도_같은_형식의_400() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
        mvc.perform(get("/api/users/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    @Test
    void 없는_URL과_허용되지_않은_메서드도_ProblemDetail과_instance를_가진다() throws Exception {
        mvc.perform(get("/api/nothing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.instance").value("/api/nothing"));
        mvc.perform(patch("/api/users/1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.instance").value("/api/users/1"));
    }
}

package com.lab.backend.task;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.lab.backend.TestcontainersConfiguration;
import com.lab.backend.user.User;
import com.lab.backend.user.UserRepository;

/** 업무 API: 1:N 생성, 페이지네이션, 정렬 검증, 상태 변경. 테스트마다 롤백. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Transactional
class TaskApiTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository userRepository;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(new User("업무주인", "task-owner@example.com")).getId();
    }

    private void createTask(String title) throws Exception {
        mvc.perform(post("/api/users/{id}/tasks", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"%s\"}".formatted(title)))
                .andExpect(status().isCreated());
    }

    @Test
    void 업무를_만들면_201과_TODO_상태() throws Exception {
        mvc.perform(post("/api/users/{id}/tasks", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"보고서\",\"dueDate\":\"2026-12-31\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.userName").value("업무주인"))
                .andExpect(jsonPath("$.dueDate").value("2026-12-31"));
    }

    @Test
    void 없는_사용자에게_만들거나_조회하면_404() throws Exception {
        mvc.perform(post("/api/users/999999/tasks")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/users/999999/tasks"))
                .andExpect(status().isNotFound());
    }

    @Test
    void 제목이_비면_400() throws Exception {
        mvc.perform(post("/api/users/{id}/tasks", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("title"));
    }

    @Test
    void 페이지네이션_기본은_최신순() throws Exception {
        createTask("첫째");
        createTask("둘째");
        createTask("셋째");

        mvc.perform(get("/api/users/{id}/tasks?page=0&size=2", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].title").value("셋째"))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));

        mvc.perform(get("/api/users/{id}/tasks?page=1&size=2", userId))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].title").value("첫째"))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 정렬을_바꿀_수_있고_허용되지_않은_필드는_400() throws Exception {
        createTask("b");
        createTask("a");
        mvc.perform(get("/api/users/{id}/tasks?sort=title,asc", userId))
                .andExpect(jsonPath("$.content[0].title").value("a"));
        mvc.perform(get("/api/users/{id}/tasks?sort=user.email", userId))
                .andExpect(status().isBadRequest());
    }

    @Test
    void size_상한은_100() throws Exception {
        mvc.perform(get("/api/users/{id}/tasks?size=100000", userId))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void 상태_변경과_삭제() throws Exception {
        String location = mvc.perform(post("/api/users/{id}/tasks", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"t\"}"))
                .andReturn().getResponse().getHeader("Location");

        mvc.perform(patch(location + "/status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
        mvc.perform(patch(location + "/status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DOING\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(delete(location)).andExpect(status().isNoContent());
        mvc.perform(get(location)).andExpect(status().isNotFound());
    }
}

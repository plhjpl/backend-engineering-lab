-- 업무 테이블. 사용자 1명 : 업무 N개.
CREATE TABLE tasks (
    id          BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- 사용자가 삭제되면 그 사용자의 업무도 DB가 함께 지운다.
    user_id     BIGINT        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title       VARCHAR(100)  NOT NULL,
    description VARCHAR(1000),
    status      VARCHAR(20)   NOT NULL DEFAULT 'TODO'
                CHECK (status IN ('TODO', 'IN_PROGRESS', 'DONE')),
    due_date    DATE,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);

-- "사용자별 업무 목록, 최신순 페이지" 조회용. PostgreSQL은 FK 컬럼에 인덱스를 자동으로 만들지 않는다.
CREATE INDEX ix_tasks_user_created ON tasks (user_id, created_at DESC, id DESC);

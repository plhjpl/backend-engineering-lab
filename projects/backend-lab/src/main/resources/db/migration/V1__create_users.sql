-- 사용자 테이블. 스키마 변경은 이 폴더의 마이그레이션 파일로만 한다(이미 적용된 파일은 고치지 않는다).
CREATE TABLE users (
    id         BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(50)  NOT NULL,
    email      VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 이메일은 대소문자를 무시하고 유일해야 한다(애플리케이션의 중복 검사와 같은 규칙).
-- 동시 요청이 애플리케이션 검사를 함께 통과해도 DB가 최종으로 막는다.
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));

# Backend Lab — 작업 규칙 (Claude용)

6개월 학습 로드맵 실습 저장소. 사용자는 "코드 작성하고 설명해줘" 방식으로 진행한다: Claude가 작성 → 테스트·검증 → 학습 기록 → 커밋·push → 한국어로 설명 → 다음 단계 여부를 묻는다.

## 변경할 때마다 (필수)
1. **작은 단위로 커밋한다.** 한 커밋 = 설명 가능한 변경 하나. 커밋 메시지는 `.gitmessage` 형식:
   제목 `<주차>: 무엇을`, 본문에 `무엇을:` `왜:` `확인:` 세 절. `확인:`에는 사용자가 그대로 복사해 칠 수 있는 명령(코드 블록)을 쓴다.
2. 커밋하면 `post-commit` 훅(`scripts/git-hooks`, `core.hooksPath`)이 Obsidian에 변경 노트를 만든다:
   `/mnt/d/My_2nd_Brain/wiki/backend-lab/변경노트/<날짜>-<해시7>-<제목>.md`. 수동: `scripts/change-note.py <해시>`.
3. 노트의 `## 핵심 포인트`, `## 퀴즈 후보`(질문만, 답 없이)를 Claude가 채운다. `(보완 필요)`가 남지 않게 한다. 채운 뒤 `scripts/change-note.py --hub`.
4. 사용자에게 설명할 때 바뀐 줄을 직접 보는 명령을 함께 준다: `git show --stat <해시>`, `git show <해시> -- <파일>`.
5. 세션 시작 시 허브의 `⚠️보완 필요` 노트가 있으면 먼저 채운다.

## 주간 퀴즈
- 출제: 매주 토 09:00 Windows 작업 `BackendLabWeeklyQuiz` → WSL `~/lab-quiz/quiz.sh`(headless Claude, 프롬프트 `~/lab-quiz/prompt.md`).
  퀴즈 `wiki/backend-lab/퀴즈/<YYYY-Www>-퀴즈.md`, 정답지는 볼트 밖 `~/lab-quiz/answers/<YYYY-Www>.md`(사용자가 미리 보지 않게). 로그 `.wikitool/state/lab-quiz.log`.
- **"퀴즈 채점해줘"** 를 받으면:
  1. 퀴즈 파일의 `답:`을 읽고(대화로 답했으면 그것을) 정답지와 비교한다. 문제마다 ⭕ / 🔺(부분) / ❌.
  2. 퀴즈 파일 각 문제 아래에 `> 채점:` 블록으로 판정, 빠진 키워드, 짧은 보완 설명, 근거 노트 링크, 직접 확인할 명령을 붙인다. 맨 위에 점수 요약, frontmatter `status: 채점완료`.
  3. 🔺·❌ 개념을 허브 `<!-- weak:begin -->` 목록에 `- 개념 — 헷갈린 점 ([[근거 노트]], <주차>)` 형식으로 추가한다. 이번에 맞힌 기존 항목은 지운다. 허브 퀴즈 목록 줄을 `채점 완료 n/N`으로 바꾼다.
  4. 많이 틀린 주제는 대화에서 예제·명령으로 다시 설명하고, 필요하면 해당 변경 노트의 `## 핵심 포인트`를 보강한다.
  5. `wiki/log.md`에 `## [날짜] query | Backend Lab 퀴즈 <주> 채점` 기록, `~/bookmark-ingest/wt lint`로 ERROR가 늘지 않았는지 확인.
- 사용자가 답을 쓰지 않았는데 세션을 시작하면 미채점 퀴즈가 있다고 한 줄로 알린다.

## 환경 메모
- 앱 8081(8080은 ubuntu-nginx-web). 실행 중인 앱은 `ss -ltnp`로 pid를 찾아 kill(pkill 금지).
- `infra/.env` 비밀번호는 출력·커밋하지 않는다.

#!/usr/bin/env python3
"""커밋 하나를 Obsidian 변경 노트(무엇을·왜·확인 방법)로 만든다.

post-commit 훅이 자동으로 부르고, 손으로도 실행할 수 있다.
  scripts/change-note.py              # HEAD 커밋
  scripts/change-note.py 9aba280      # 특정 커밋
  scripts/change-note.py --force X    # 이미 있어도 다시 생성(보완 내용이 지워지니 주의)
  scripts/change-note.py --rewrite OLD NEW   # amend/rebase 후 노트의 커밋 해시 교체(post-rewrite 훅)
  scripts/change-note.py --hub        # 허브 목록만 다시 만들기

노트 본문은 커밋 메시지의 '무엇을:' '왜:' '확인:' 절에서 가져온다(.gitmessage 템플릿).
볼트 경로는 환경 변수 LAB_NOTES_VAULT(기본 /mnt/d/My_2nd_Brain). 볼트가 없으면 아무것도 하지 않는다.
"""
import datetime
import os
import re
import subprocess
import sys
from pathlib import Path

VAULT = Path(os.environ.get("LAB_NOTES_VAULT", "/mnt/d/My_2nd_Brain"))
AREA = VAULT / "wiki" / "backend-lab"
NOTES = AREA / "변경노트"
HUB = AREA / "00_backend-lab-허브.md"
ROADMAP = "[[백엔드-클라우드네이티브-6개월-학습-로드맵]]"
TODO = "(보완 필요)"
SECTIONS = {"무엇을": "what", "왜": "why", "확인": "verify"}


def git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout


def repo_web_url():
    url = git("remote", "get-url", "origin").strip()
    m = re.match(r"(?:git@github\.com:|https://github\.com/)(.+?)(?:\.git)?$", url)
    return f"https://github.com/{m.group(1)}" if m else None


def parse_body(body):
    """커밋 본문에서 '무엇을:' '왜:' '확인:' 절을 뽑는다. 절이 없으면 본문 전체를 '무엇을'로 본다."""
    out, cur = {"what": [], "why": [], "verify": []}, None
    for line in body.splitlines():
        m = re.match(r"^(무엇을|왜|확인)\s*:\s*(.*)$", line.strip())
        if m:
            cur = SECTIONS[m.group(1)]
            if m.group(2):
                out[cur].append(m.group(2))
        elif cur:
            out[cur].append(line)
        elif line.strip() and not line.startswith("Co-Authored-By"):
            out["what"].append(line)
    return {k: "\n".join(v).strip() for k, v in out.items()}


def slug(text, limit=40):
    text = re.sub(r'[\\/:*?"<>|#^\[\]`(){},+]', " ", text)
    text = re.sub(r"\s+", "-", text.strip())
    if len(text) > limit:  # 단어 중간에서 자르지 않는다
        cut = text[:limit]
        text = cut[: cut.rfind("-")] if "-" in cut else cut
    return text.strip("-·.")


def find_note(short):
    if not NOTES.is_dir():
        return None
    for p in NOTES.glob("*.md"):
        if f"-{short}-" in p.name or p.name.endswith(f"-{short}.md"):
            return p
    return None


def build(rev):
    full = git("rev-parse", rev).strip()
    short = full[:7]
    date, subject = git("show", "-s", "--format=%cs%x00%s", full).split("\x00")
    subject = subject.strip()
    body = git("show", "-s", "--format=%b", full)
    sec = parse_body(body)
    week = re.match(r"^(\d+주차|\d+개월차|docs|scripts|infra)", subject)
    week = week.group(1) if week else "기타"
    rows, plus, minus, main_file, most = [], 0, 0, "", -1
    for line in git("show", "--numstat", "--format=", full).splitlines():
        a, d, path = line.split("\t", 2)
        n = int(a) + int(d) if a.isdigit() and d.isdigit() else 0
        if n > most and not re.search(r"(^|/)(mvnw(\.cmd)?|\.gitignore)$|\.(md|http)$", path):
            main_file, most = path, n
        rows.append(f"| `{path}` | +{a} / -{d} |")
        plus += int(a) if a.isdigit() else 0
        minus += int(d) if d.isdigit() else 0
    first_file = main_file or git("show", "--name-only", "--format=", full).split("\n")[0]
    web = repo_web_url()
    today = datetime.date.today().isoformat()
    verify = sec["verify"] or TODO
    link = f" · [GitHub에서 보기]({web}/commit/{full})" if web else ""
    text = f"""---
type: analysis
tags: [backend-lab, 변경노트, {week}]
created: {today}
updated: {today}
sources: ["{ROADMAP}"]
commit: {short}
quiz: pending
---

# {subject}

- 커밋 `{short}` ({date}){link}
- 바뀐 파일 {len(rows)}개, +{plus} / -{minus}줄 · 허브 [[00_backend-lab-허브]]

## 무엇을
{sec["what"] or TODO}

## 왜
{sec["why"] or TODO}

## 확인 방법
바뀐 줄 직접 보기:
```bash
cd ~/lab
git show --stat {short}          # 어떤 파일이 몇 줄 바뀌었나
git show {short}                 # 바뀐 줄 전체 (+ 추가, - 삭제)
git show {short} -- {first_file}   # 파일 하나만
```
동작 확인:
{verify}

## 바뀐 파일
| 파일 | 줄 |
|---|---|
{chr(10).join(rows)}

## 핵심 포인트
{TODO}

## 퀴즈 후보
{TODO}
"""
    return short, date, subject, text


def write_note(rev, force=False):
    short, date, subject, text = build(rev)
    existing = find_note(short)
    if existing and not force:
        print(f"이미 있음: {existing.name}")
        return existing
    NOTES.mkdir(parents=True, exist_ok=True)
    path = existing or NOTES / f"{date}-{short}-{slug(subject)}.md"
    path.write_text(text, encoding="utf-8")
    print(f"작성: {path}")
    return path


def rewrite(old, new):
    """amend·rebase로 해시가 바뀌면 옛 노트(보완 내용 포함)를 새 해시로 옮긴다."""
    old_s, new_s = old[:7], git("rev-parse", new).strip()[:7]
    old_note = find_note(old_s)
    if not old_note:
        return
    new_note = find_note(new_s)
    if new_note and new_note != old_note:
        new_note.unlink()  # post-commit이 방금 만든 빈 노트
    text = old_note.read_text(encoding="utf-8").replace(old_s, new_s)
    full_old = git("rev-parse", "--verify", "-q", old).strip() if len(old) < 40 else old
    text = text.replace(full_old, git("rev-parse", new).strip())
    old_note.unlink()
    (NOTES / old_note.name.replace(old_s, new_s)).write_text(text, encoding="utf-8")
    print(f"해시 교체: {old_s} → {new_s}")


def update_hub():
    if not HUB.exists() or not NOTES.is_dir():
        return
    try:  # 최신 커밋이 위로 (같은 날짜도 커밋 순서대로)
        order = {h[:7]: i for i, h in enumerate(git("rev-list", "--all").split())}
    except subprocess.CalledProcessError:
        order = {}
    def rank(p):
        m = re.match(r"\d{4}-\d{2}-\d{2}-([0-9a-f]{7})", p.name)
        return order.get(m.group(1), -1) if m else -1
    lines = []
    for p in sorted(NOTES.glob("*.md"), key=rank):
        t = p.read_text(encoding="utf-8")
        title = re.search(r"^# (.+)$", t, re.M)
        quiz = re.search(r"^quiz: (.+)$", t, re.M)
        todo = " ⚠️보완 필요" if TODO in t else ""
        q = quiz.group(1).strip() if quiz else "pending"
        lines.append(f"- [[{p.stem}]] — {title.group(1) if title else p.stem} (퀴즈: {q}){todo}")
    update_index()
    hub = HUB.read_text(encoding="utf-8")
    new = re.sub(r"(<!-- changes:begin -->\n).*?(<!-- changes:end -->)",
                 lambda m: m.group(1) + "\n".join(lines) + "\n" + m.group(2), hub, flags=re.S)
    if new != hub:
        HUB.write_text(new, encoding="utf-8")


def update_index():
    """위키 lint는 모든 페이지가 index.md에 있어야 한다 → Backend Lab 블록을 다시 쓴다."""
    index = VAULT / "wiki" / "index.md"
    if not index.exists():
        return
    notes = sorted(p.stem for p in NOTES.glob("*.md"))
    quizzes = sorted((p.stem for p in (AREA / "퀴즈").glob("*.md")), reverse=True) if (AREA / "퀴즈").is_dir() else []
    block = [
        "## Backend Lab (학습 실습)",
        "`~/lab` 실습 저장소의 커밋별 변경 노트와 주간 퀴즈(`wiki/backend-lab/`). 스크립트가 갱신하는 블록.",
        f"- [[00_backend-lab-허브]] — 운영 방식·Git 명령·보완할 개념·퀴즈·변경 노트 목록 (변경 노트 {len(notes)}건)",
        "- 변경 노트: " + " · ".join(f"[[{n}]]" for n in notes),
    ]
    if quizzes:
        block.append("- 퀴즈: " + " · ".join(f"[[{q}]]" for q in quizzes))
    body = "<!-- backend-lab:begin -->\n" + "\n".join(block) + "\n<!-- backend-lab:end -->"
    t = index.read_text(encoding="utf-8")
    if "<!-- backend-lab:begin -->" in t:
        new = re.sub(r"<!-- backend-lab:begin -->.*?<!-- backend-lab:end -->", lambda m: body, t, flags=re.S)
    else:
        new = re.sub(r"(\n## Climbing)", lambda m: "\n" + body + "\n" + m.group(1), t, count=1)
    if new != t:
        index.write_text(new, encoding="utf-8")


def main(argv):
    if not (VAULT / "wiki").is_dir():
        print(f"볼트 없음({VAULT}) — 건너뜀")
        return 0
    os.chdir(git("rev-parse", "--show-toplevel").strip())
    if argv[:1] == ["--rewrite"]:
        pairs = [argv[1:3]] if len(argv) >= 3 else [l.split()[:2] for l in sys.stdin if l.strip()]
        for old, new in pairs:
            rewrite(old, new)
    elif argv[:1] != ["--hub"]:
        force = "--force" in argv
        revs = [a for a in argv if not a.startswith("--")] or ["HEAD"]
        for rev in revs:
            write_note(rev, force)
    update_hub()
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

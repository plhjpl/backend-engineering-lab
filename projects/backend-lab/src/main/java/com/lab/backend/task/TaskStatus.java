package com.lab.backend.task;

/** 업무 상태. DB에는 이름 문자열로 저장한다(V2의 CHECK 제약과 같은 값). */
public enum TaskStatus {
    TODO, IN_PROGRESS, DONE
}

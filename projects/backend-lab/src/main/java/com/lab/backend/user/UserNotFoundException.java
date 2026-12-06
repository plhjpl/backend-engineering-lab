package com.lab.backend.user;

import com.lab.backend.common.error.NotFoundException;

/** 사용자가 없을 때 던진다 → 404 */
public class UserNotFoundException extends NotFoundException {

    public UserNotFoundException(Long id) {
        super("User not found", "사용자를 찾을 수 없습니다: id=" + id);
    }
}

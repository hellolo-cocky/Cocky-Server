package com.cocky.cockyserver.domain.post.exception;

/** NOTICE를 ADMIN이 아닌 사용자가 작성하거나, 작성자도 ADMIN도 아닌 사용자가 삭제한 경우(403)를 나타낸다. */
public class PostForbiddenException extends RuntimeException {

    public PostForbiddenException(String message) {
        super(message);
    }
}

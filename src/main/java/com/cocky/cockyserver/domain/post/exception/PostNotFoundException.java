package com.cocky.cockyserver.domain.post.exception;

/** 존재하지 않는 postId로 조회/삭제한 경우(404)를 나타낸다. */
public class PostNotFoundException extends RuntimeException {

    public PostNotFoundException(String message) {
        super(message);
    }
}

package com.cocky.cockyserver.domain.post.controller;

import com.cocky.cockyserver.domain.post.dto.PostCreateRequest;
import com.cocky.cockyserver.domain.post.dto.PostDetailResponse;
import com.cocky.cockyserver.domain.post.dto.PostListItemResponse;
import com.cocky.cockyserver.domain.post.dto.PostUpdateRequest;
import com.cocky.cockyserver.global.dto.PageResponse;
import com.cocky.cockyserver.domain.post.entity.PostCategory;
import com.cocky.cockyserver.domain.post.service.PostService;
import com.cocky.cockyserver.global.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;

    @GetMapping
    public ResponseEntity<PageResponse<PostListItemResponse>> getPosts(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) PostCategory category,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(postService.getPosts(principal.userId(), category, keyword, page, size));
    }

    @GetMapping("/{postId}")
    public ResponseEntity<PostDetailResponse> getPost(@AuthenticationPrincipal UserPrincipal principal,
                                                       @PathVariable Long postId) {
        return ResponseEntity.ok(postService.getPost(principal.userId(), postId));
    }

    @PostMapping
    public ResponseEntity<PostDetailResponse> create(@AuthenticationPrincipal UserPrincipal principal,
                                                      @Valid @RequestBody PostCreateRequest request) {
        return ResponseEntity.ok(postService.create(principal.userId(), request));
    }

    @PatchMapping("/{postId}")
    public ResponseEntity<PostDetailResponse> update(@AuthenticationPrincipal UserPrincipal principal,
                                                      @PathVariable Long postId,
                                                      @Valid @RequestBody PostUpdateRequest request) {
        return ResponseEntity.ok(postService.update(principal.userId(), principal.role(), postId, request));
    }

    @DeleteMapping("/{postId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal,
                                        @PathVariable Long postId) {
        postService.delete(principal.userId(), principal.role(), postId);
        return ResponseEntity.noContent().build();
    }
}

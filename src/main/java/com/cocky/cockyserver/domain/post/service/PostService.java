package com.cocky.cockyserver.domain.post.service;

import com.cocky.cockyserver.domain.post.dto.PostCreateRequest;
import com.cocky.cockyserver.domain.post.dto.PostDetailResponse;
import com.cocky.cockyserver.domain.post.dto.PostListItemResponse;
import com.cocky.cockyserver.domain.post.dto.PostUpdateRequest;
import com.cocky.cockyserver.global.dto.PageResponse;
import com.cocky.cockyserver.domain.post.entity.Post;
import com.cocky.cockyserver.domain.post.entity.PostCategory;
import com.cocky.cockyserver.domain.post.exception.PostForbiddenException;
import com.cocky.cockyserver.domain.post.exception.PostNotFoundException;
import com.cocky.cockyserver.domain.post.repository.PostRepository;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.domain.user.exception.UserNotFoundException;
import com.cocky.cockyserver.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PostService {

    private static final int MAX_PAGE_SIZE = 50;

    private final PostRepository postRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public PageResponse<PostListItemResponse> getPosts(Long viewerId, PostCategory category, String keyword, int page, int size) {
        String normalizedKeyword = (keyword == null || keyword.isBlank()) ? null : keyword.strip();
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        Page<Post> posts = postRepository.search(category, normalizedKeyword, pageable);
        return PageResponse.from(posts.map(post -> PostListItemResponse.of(post, viewerId)));
    }

    @Transactional(readOnly = true)
    public PostDetailResponse getPost(Long viewerId, Long postId) {
        return PostDetailResponse.of(findPost(postId), viewerId);
    }

    @Transactional
    public PostDetailResponse create(Long userId, PostCreateRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("존재하지 않는 사용자입니다. userId=" + userId));
        if (request.category() == PostCategory.NOTICE && user.getRole() != Role.ADMIN) {
            throw new PostForbiddenException("공지는 관리자만 작성할 수 있습니다.");
        }
        Post post = postRepository.save(new Post(user, request.category(), request.title(), request.content()));
        return PostDetailResponse.of(post, userId);
    }

    /** 작성자 본인만 수정할 수 있다. 카테고리를 공지(NOTICE)로 바꾸는 것은 작성과 같이 ADMIN만 가능하다. */
    @Transactional
    public PostDetailResponse update(Long userId, Role role, Long postId, PostUpdateRequest request) {
        Post post = findPost(postId);
        if (!post.getUser().getId().equals(userId)) {
            throw new PostForbiddenException("본인이 작성한 글만 수정할 수 있습니다.");
        }
        if (request.category() == PostCategory.NOTICE && post.getCategory() != PostCategory.NOTICE
                && role != Role.ADMIN) {
            throw new PostForbiddenException("공지는 관리자만 작성할 수 있습니다.");
        }
        post.update(request.title(), request.content(), request.category());
        return PostDetailResponse.of(post, userId);
    }

    /** 작성자 본인 또는 ADMIN만 삭제할 수 있다. 실제 삭제(soft delete 아님). */
    @Transactional
    public void delete(Long userId, Role role, Long postId) {
        Post post = findPost(postId);
        boolean isAuthor = post.getUser().getId().equals(userId);
        if (!isAuthor && role != Role.ADMIN) {
            throw new PostForbiddenException("본인이 작성한 글만 삭제할 수 있습니다.");
        }
        postRepository.delete(post);
    }

    private Post findPost(Long postId) {
        return postRepository.findById(postId)
                .orElseThrow(() -> new PostNotFoundException("존재하지 않는 게시글입니다. postId=" + postId));
    }
}

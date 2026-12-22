package com.cocky.cockyserver.domain.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.cocky.cockyserver.domain.user.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PostServiceTest {

    private static final Long AUTHOR_ID = 1L;
    private static final Long OTHER_ID = 2L;
    private static final Long ADMIN_ID = 3L;

    @Mock
    private PostRepository postRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private PostService postService;

    private User user(Long id, String name, Role role) {
        User user = new User(id + 1000, name + "@gsm.hs.kr", name, 1, 1, id.intValue(), "SW개발", role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private Post post(Long id, User author, PostCategory category, String title) {
        Post post = new Post(author, category, title, "내용");
        ReflectionTestUtils.setField(post, "id", id);
        return post;
    }

    // --- 삭제 권한 ---

    @Test
    void deleteByAuthorSucceeds() {
        Post post = post(10L, user(AUTHOR_ID, "작성자", Role.STUDENT), PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        postService.delete(AUTHOR_ID, Role.STUDENT, 10L);

        verify(postRepository).delete(post);
    }

    @Test
    void deleteByAdminSucceeds() {
        Post post = post(10L, user(AUTHOR_ID, "작성자", Role.STUDENT), PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        postService.delete(ADMIN_ID, Role.ADMIN, 10L);

        verify(postRepository).delete(post);
    }

    @Test
    void deleteByOtherStudentIsForbidden() {
        Post post = post(10L, user(AUTHOR_ID, "작성자", Role.STUDENT), PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postService.delete(OTHER_ID, Role.STUDENT, 10L))
                .isInstanceOf(PostForbiddenException.class);
        verify(postRepository, never()).delete(any(Post.class));
    }

    @Test
    void deleteMissingPostThrowsNotFound() {
        when(postRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.delete(AUTHOR_ID, Role.STUDENT, 99L))
                .isInstanceOf(PostNotFoundException.class);
    }

    // --- 상세 404 / isMine / 익명 ---

    @Test
    void getMissingPostThrowsNotFound() {
        when(postRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.getPost(AUTHOR_ID, 99L))
                .isInstanceOf(PostNotFoundException.class);
    }

    @Test
    void detailShowsRealNameAndIsMineForAuthor() {
        Post post = post(10L, user(AUTHOR_ID, "홍길동", Role.STUDENT), PostCategory.INFO, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        PostDetailResponse mine = postService.getPost(AUTHOR_ID, 10L);
        PostDetailResponse others = postService.getPost(OTHER_ID, 10L);

        assertThat(mine.authorName()).isEqualTo("홍길동");
        assertThat(mine.isMine()).isTrue();
        assertThat(mine.content()).isEqualTo("내용");
        assertThat(others.isMine()).isFalse();
    }

    @Test
    void 익명으로_쓴_글은_익명_모드를_꺼도_계속_익명_닉네임이다() {
        User author = user(AUTHOR_ID, "홍길동", Role.STUDENT);
        author.updateAnonymousNickname("용감한고양이");
        author.updateAnonymousDefault(true);
        Post post = post(10L, author, PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        author.updateAnonymousDefault(false);

        assertThat(postService.getPost(OTHER_ID, 10L).authorName()).isEqualTo("용감한고양이");
    }

    @Test
    void 실명으로_쓴_글은_이후_익명_모드를_켜도_실명이다() {
        User author = user(AUTHOR_ID, "홍길동", Role.STUDENT);
        author.updateAnonymousNickname("용감한고양이");
        Post post = post(10L, author, PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        author.updateAnonymousDefault(true);

        assertThat(postService.getPost(OTHER_ID, 10L).authorName()).isEqualTo("홍길동");
    }

    @Test
    void anonymousAuthorShowsNickname() {
        User author = user(AUTHOR_ID, "홍길동", Role.STUDENT);
        author.updateAnonymousNickname("용감한고양이");
        author.updateAnonymousDefault(true);
        Post post = post(10L, author, PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        assertThat(postService.getPost(OTHER_ID, 10L).authorName()).isEqualTo("용감한고양이");
    }

    // --- 수정 ---

    @Test
    void 작성자는_제목_내용_카테고리를_수정할_수_있고_보내지_않은_값은_유지된다() {
        Post post = post(10L, user(AUTHOR_ID, "작성자", Role.STUDENT), PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        PostDetailResponse response = postService.update(AUTHOR_ID, Role.STUDENT, 10L,
                new PostUpdateRequest("새 제목", null, PostCategory.INFO));

        assertThat(response.title()).isEqualTo("새 제목");
        assertThat(response.content()).isEqualTo("내용");
        assertThat(response.category()).isEqualTo(PostCategory.INFO);
    }

    @Test
    void 남의_글을_수정하면_POST_FORBIDDEN이다_관리자도_마찬가지다() {
        Post post = post(10L, user(AUTHOR_ID, "작성자", Role.STUDENT), PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postService.update(OTHER_ID, Role.STUDENT, 10L,
                new PostUpdateRequest("해킹", null, null))).isInstanceOf(PostForbiddenException.class);
        assertThatThrownBy(() -> postService.update(ADMIN_ID, Role.ADMIN, 10L,
                new PostUpdateRequest("해킹", null, null))).isInstanceOf(PostForbiddenException.class);
        assertThat(post.getTitle()).isEqualTo("제목");
    }

    @Test
    void 학생은_카테고리를_공지로_바꿀_수_없다() {
        Post post = post(10L, user(AUTHOR_ID, "작성자", Role.STUDENT), PostCategory.QUESTION, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postService.update(AUTHOR_ID, Role.STUDENT, 10L,
                new PostUpdateRequest(null, null, PostCategory.NOTICE))).isInstanceOf(PostForbiddenException.class);
        assertThat(post.getCategory()).isEqualTo(PostCategory.QUESTION);
    }

    @Test
    void 관리자_작성자는_공지로_바꿀_수_있다() {
        Post post = post(10L, user(ADMIN_ID, "관리자", Role.ADMIN), PostCategory.INFO, "제목");
        when(postRepository.findById(10L)).thenReturn(Optional.of(post));

        PostDetailResponse response = postService.update(ADMIN_ID, Role.ADMIN, 10L,
                new PostUpdateRequest(null, null, PostCategory.NOTICE));

        assertThat(response.category()).isEqualTo(PostCategory.NOTICE);
    }

    @Test
    void 공백뿐인_제목이나_내용은_검증에서_거부된다() {
        assertThat(new PostUpdateRequest(" ", null, null).isTitleValid()).isFalse();
        assertThat(new PostUpdateRequest(null, "  ", null).isContentValid()).isFalse();
        assertThat(new PostUpdateRequest(null, null, null).isTitleValid()).isTrue();
    }

    // --- 작성 권한 ---

    @Test
    void studentCannotCreateNotice() {
        when(userRepository.findById(AUTHOR_ID)).thenReturn(Optional.of(user(AUTHOR_ID, "학생", Role.STUDENT)));

        assertThatThrownBy(() -> postService.create(AUTHOR_ID,
                new PostCreateRequest("공지", "내용", PostCategory.NOTICE)))
                .isInstanceOf(PostForbiddenException.class);
        verify(postRepository, never()).save(any(Post.class));
    }

    @Test
    void adminCanCreateNotice() {
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(user(ADMIN_ID, "관리자", Role.ADMIN)));
        when(postRepository.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));

        PostDetailResponse response = postService.create(ADMIN_ID,
                new PostCreateRequest("공지", "내용", PostCategory.NOTICE));

        assertThat(response.category()).isEqualTo(PostCategory.NOTICE);
        assertThat(response.isMine()).isTrue();
    }

    @Test
    void studentCanCreateQuestion() {
        when(userRepository.findById(AUTHOR_ID)).thenReturn(Optional.of(user(AUTHOR_ID, "학생", Role.STUDENT)));
        when(postRepository.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));

        PostDetailResponse response = postService.create(AUTHOR_ID,
                new PostCreateRequest("질문", "내용", PostCategory.QUESTION));

        assertThat(response.title()).isEqualTo("질문");
        assertThat(response.authorName()).isEqualTo("학생");
    }

    // --- 목록/검색 ---

    @Test
    void searchPassesTrimmedKeywordAndCategory() {
        when(postRepository.search(eq(PostCategory.QUESTION), eq("재귀"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(
                        post(1L, user(AUTHOR_ID, "학생", Role.STUDENT), PostCategory.QUESTION, "재귀 질문"))));

        PageResponse<PostListItemResponse> response = postService.getPosts(AUTHOR_ID, PostCategory.QUESTION, "  재귀 ", 0, 20);

        assertThat(response.content()).hasSize(1);
        assertThat(response.content().get(0).title()).isEqualTo("재귀 질문");
        assertThat(response.content().get(0).isMine()).isTrue();
    }

    @Test
    void blankKeywordAndNullCategoryMeanNoFilter() {
        when(postRepository.search(eq(null), eq(null), any(Pageable.class))).thenReturn(Page.empty());

        postService.getPosts(AUTHOR_ID, null, "   ", 0, 20);

        verify(postRepository).search(eq(null), eq(null), any(Pageable.class));
    }

    @Test
    void pageSizeIsClamped() {
        when(postRepository.search(eq(null), eq(null), any(Pageable.class))).thenReturn(Page.empty());

        postService.getPosts(AUTHOR_ID, null, null, -1, 1000);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(postRepository).search(eq(null), eq(null), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(50);
    }
}

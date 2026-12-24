package com.cocky.cockyserver.domain.post.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.cocky.cockyserver.domain.post.entity.Post;
import com.cocky.cockyserver.domain.post.entity.PostCategory;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.global.config.ClockConfig;
import com.cocky.cockyserver.global.config.JpaAuditingConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

/**
 * 검색 쿼리(제목·내용 LIKE, category 필터, 최신순)를 실제 JPQL로 검증한다. User의 created_at은 JPA Auditing이
 * 채우므로 JpaAuditingConfig를 가져온다(없으면 다른 테스트의 실행 순서에 따라 NOT NULL로 실패한다).
 */
@DataJpaTest
@Import({JpaAuditingConfig.class, ClockConfig.class})
class PostRepositoryTest {

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private EntityManager entityManager;

    private User author;

    @BeforeEach
    void setUp() {
        author = new User(1L, "a@gsm.hs.kr", "홍길동", 1, 1, 1, "SW개발", Role.STUDENT);
        entityManager.persist(author);
    }

    private void persistPost(PostCategory category, String title, String content) {
        entityManager.persist(new Post(author, category, title, content));
    }

    @Test
    void keywordMatchesTitleOrContentAndOrdersNewestFirst() {
        persistPost(PostCategory.QUESTION, "재귀가 어려워요", "도와주세요");
        persistPost(PostCategory.INFO, "공부 팁", "재귀는 그림으로 그려보세요");
        persistPost(PostCategory.INFO, "관련 없는 글", "내용");
        entityManager.flush();

        var result = postRepository.search(null, "재귀", PageRequest.of(0, 20));

        assertThat(result.getContent()).extracting(Post::getTitle)
                .containsExactly("공부 팁", "재귀가 어려워요");
    }

    @Test
    void 검색어의_퍼센트와_밑줄은_와일드카드가_아니라_문자_그대로_검색한다() {
        persistPost(PostCategory.INFO, "a_b 팁", "내용");
        persistPost(PostCategory.INFO, "100% 확률", "내용");
        persistPost(PostCategory.INFO, "100점 만점", "내용");
        persistPost(PostCategory.INFO, "axb 글", "내용");
        entityManager.flush();

        assertThat(postRepository.search(null, "_", PageRequest.of(0, 20)).getContent())
                .extracting(Post::getTitle).containsExactly("a_b 팁");
        assertThat(postRepository.search(null, "100%", PageRequest.of(0, 20)).getContent())
                .extracting(Post::getTitle).containsExactly("100% 확률");
        assertThat(postRepository.search(null, "a_b", PageRequest.of(0, 20)).getContent())
                .extracting(Post::getTitle).containsExactly("a_b 팁");
    }

    @Test
    void 검색어의_느낌표도_문자_그대로_검색한다() {
        persistPost(PostCategory.INFO, "대박!", "내용");
        persistPost(PostCategory.INFO, "대박", "내용");
        entityManager.flush();

        assertThat(postRepository.search(null, "대박!", PageRequest.of(0, 20)).getContent())
                .extracting(Post::getTitle).containsExactly("대박!");
    }

    @Test
    void categoryFilterAndNullMeansAll() {
        persistPost(PostCategory.QUESTION, "질문", "내용");
        persistPost(PostCategory.NOTICE, "공지", "내용");
        entityManager.flush();

        assertThat(postRepository.search(PostCategory.NOTICE, null, PageRequest.of(0, 20)).getContent())
                .extracting(Post::getTitle).containsExactly("공지");
        assertThat(postRepository.search(null, null, PageRequest.of(0, 20)).getTotalElements()).isEqualTo(2);
    }
}

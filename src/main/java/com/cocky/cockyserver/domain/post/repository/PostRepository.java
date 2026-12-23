package com.cocky.cockyserver.domain.post.repository;

import com.cocky.cockyserver.domain.post.entity.Post;
import com.cocky.cockyserver.domain.post.entity.PostCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostRepository extends JpaRepository<Post, Long> {

    /**
     * 최신순(id 내림차순) 목록. category가 null이면 전체, keyword가 null이면 검색 없음.
     * keyword는 제목·내용 LIKE. 작성자 표시에 user가 필요하므로 N+1을 피하려고 fetch join 한다
     * (countQuery는 join 없이 따로 지정).
     */
    @Query(value = "select p from Post p join fetch p.user where "
            + "(:category is null or p.category = :category) "
            + "and (:keyword is null or p.title like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!' "
            + "or p.content like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!') "
            + "order by p.id desc",
            countQuery = "select count(p) from Post p where "
                    + "(:category is null or p.category = :category) "
                    + "and (:keyword is null or p.title like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!' "
                    + "or p.content like concat('%', replace(replace(replace(:keyword, '!', '!!'), '%', '!%'), '_', '!_'), '%') escape '!')")
    Page<Post> search(@Param("category") PostCategory category, @Param("keyword") String keyword,
            Pageable pageable);
}

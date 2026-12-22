package com.cocky.cockyserver.domain.auth.repository;

import com.cocky.cockyserver.domain.auth.entity.RefreshToken;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /** 오래된 것부터(생성 순) — 사용자당 개수 제한을 넘으면 앞에서부터 지운다. */
    List<RefreshToken> findByUserIdOrderByIdAsc(Long userId);

    long deleteByUserId(Long userId);

    long deleteByIdAndUserId(Long id, Long userId);

    @Modifying
    @Query("delete from RefreshToken t where t.expiresAt < :now")
    int deleteExpired(@Param("now") LocalDateTime now);
}

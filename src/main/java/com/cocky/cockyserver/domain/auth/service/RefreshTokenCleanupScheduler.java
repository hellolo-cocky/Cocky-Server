package com.cocky.cockyserver.domain.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 만료된 refresh token을 하루에 한 번(새벽 3시 30분) 지운다. */
@Component
public class RefreshTokenCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanupScheduler.class);

    private final AuthService authService;

    public RefreshTokenCleanupScheduler(AuthService authService) {
        this.authService = authService;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
    public void cleanup() {
        int deleted = authService.deleteExpiredRefreshTokens();
        log.info("만료된 refresh token {}건 삭제", deleted);
    }
}

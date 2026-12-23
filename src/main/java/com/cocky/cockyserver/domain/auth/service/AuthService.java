package com.cocky.cockyserver.domain.auth.service;

import com.cocky.cockyserver.domain.auth.client.DataGsmOauthClient;
import com.cocky.cockyserver.domain.auth.client.dto.DataGsmStudentInfo;
import com.cocky.cockyserver.domain.auth.client.dto.DataGsmUserInfoResponse;
import com.cocky.cockyserver.domain.auth.dto.ReissueResponse;
import com.cocky.cockyserver.domain.auth.dto.SigninResponse;
import com.cocky.cockyserver.domain.auth.exception.RefreshTokenExpiredException;
import com.cocky.cockyserver.domain.auth.exception.RefreshTokenInvalidException;
import com.cocky.cockyserver.domain.auth.exception.SignupNotAllowedException;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.domain.user.repository.UserRepository;
import com.cocky.cockyserver.global.security.jwt.JwtProvider;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * DataGSM OAuth 인가 코드로 로그인/자동 가입을 처리하고 우리 JWT를 발급한다.
 * DataGSM 토큰은 여기서만 쓰고 버리며 저장하지 않는다.
 */
@Service
public class AuthService {

    private static final Set<String> INELIGIBLE_STUDENT_ROLES = Set.of("GRADUATE", "WITHDRAWN");

    private final DataGsmOauthClient dataGsmOauthClient;
    private final UserRepository userRepository;
    private final JwtProvider jwtProvider;
    private final Set<String> adminEmails;
    private final TransactionTemplate writeTransaction;

    public AuthService(DataGsmOauthClient dataGsmOauthClient,
                        UserRepository userRepository,
                        JwtProvider jwtProvider,
                        @Value("${auth.admin-emails:}") String adminEmails,
                        PlatformTransactionManager transactionManager) {
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.dataGsmOauthClient = dataGsmOauthClient;
        this.userRepository = userRepository;
        this.jwtProvider = jwtProvider;
        this.adminEmails = Arrays.stream(adminEmails.split(","))
                .map(email -> email.trim().toLowerCase(Locale.ROOT))
                .filter(email -> !email.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * DataGSM 호출(외부 네트워크)은 트랜잭션 밖에서 하고, 사용자 저장만 짧은 트랜잭션으로 처리한다.
     * 느린 외부 서버가 DB 연결을 붙잡지 않게 하기 위함이다.
     */
    public SigninResponse signin(String code) {
        String dataGsmAccessToken = dataGsmOauthClient.exchangeToken(code);
        DataGsmUserInfoResponse userInfo = dataGsmOauthClient.fetchUserInfo(dataGsmAccessToken);

        validateSignupEligibility(userInfo);

        return writeTransaction.execute(status -> saveUserAndIssueTokens(userInfo));
    }

    private SigninResponse saveUserAndIssueTokens(DataGsmUserInfoResponse userInfo) {
        User user = userRepository.findByDatagsmId(userInfo.id())
                .map(existing -> syncProfile(existing, userInfo))
                .orElseGet(() -> registerUser(userInfo));

        String accessToken = jwtProvider.generateAccessToken(user.getId(), user.getRole());
        String refreshToken = jwtProvider.generateRefreshToken(user.getId());
        user.updateRefreshToken(refreshToken);

        return new SigninResponse(accessToken, refreshToken);
    }

    @Transactional
    public ReissueResponse reissue(String refreshToken) {
        Claims claims = parseRefreshClaims(refreshToken);
        Long userId = jwtProvider.getUserId(claims);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RefreshTokenInvalidException("유효하지 않은 토큰입니다."));
        if (!refreshToken.equals(user.getRefreshToken())) {
            throw new RefreshTokenInvalidException("유효하지 않은 토큰입니다.");
        }

        String newAccessToken = jwtProvider.generateAccessToken(user.getId(), user.getRole());
        String newRefreshToken = jwtProvider.generateRefreshToken(user.getId());
        user.updateRefreshToken(newRefreshToken);

        return new ReissueResponse(newAccessToken, newRefreshToken);
    }

    @Transactional
    public void signout(Long userId) {
        userRepository.findById(userId).ifPresent(user -> user.updateRefreshToken(null));
    }

    private Claims parseRefreshClaims(String refreshToken) {
        Claims claims;
        try {
            claims = jwtProvider.parseClaims(refreshToken);
        } catch (ExpiredJwtException e) {
            throw new RefreshTokenExpiredException("토큰이 만료되었습니다.");
        } catch (JwtException | IllegalArgumentException e) {
            throw new RefreshTokenInvalidException("유효하지 않은 토큰입니다.");
        }
        if (!jwtProvider.isRefreshToken(claims)) {
            throw new RefreshTokenInvalidException("유효하지 않은 토큰입니다.");
        }
        return claims;
    }

    private void validateSignupEligibility(DataGsmUserInfoResponse userInfo) {
        DataGsmStudentInfo student = userInfo.student();
        boolean eligible = Boolean.TRUE.equals(userInfo.isStudent())
                && student != null
                && !Boolean.TRUE.equals(student.isLeaveSchool())
                && !INELIGIBLE_STUDENT_ROLES.contains(student.role());
        if (!eligible) {
            throw new SignupNotAllowedException("가입 대상이 아닙니다.");
        }
    }

    private User syncProfile(User user, DataGsmUserInfoResponse userInfo) {
        DataGsmStudentInfo student = userInfo.student();
        user.updateProfile(student.name(), student.grade(), student.classNum(), student.number(), student.major());
        // ADMIN_EMAILS를 바꾸면 이미 가입한 사용자도 다음 로그인에 반영한다.
        // 목록이 비어 있으면(미설정) DB에서 직접 정한 관리자를 의도치 않게 강등하지 않도록 건드리지 않는다.
        if (!adminEmails.isEmpty()) {
            user.updateRole(resolveRole(userInfo.email()));
        }
        return user;
    }

    /** 이메일은 대소문자를 구분하지 않고 비교한다. */
    private Role resolveRole(String email) {
        boolean admin = email != null && adminEmails.contains(email.trim().toLowerCase(Locale.ROOT));
        return admin ? Role.ADMIN : Role.STUDENT;
    }

    private User registerUser(DataGsmUserInfoResponse userInfo) {
        DataGsmStudentInfo student = userInfo.student();
        Role role = resolveRole(userInfo.email());
        User user = new User(
                userInfo.id(),
                userInfo.email(),
                student.name(),
                student.grade(),
                student.classNum(),
                student.number(),
                student.major(),
                role
        );
        return userRepository.save(user);
    }
}

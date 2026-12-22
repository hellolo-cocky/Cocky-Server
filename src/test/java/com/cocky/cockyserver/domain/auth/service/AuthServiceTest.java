package com.cocky.cockyserver.domain.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cocky.cockyserver.domain.auth.client.DataGsmOauthClient;
import com.cocky.cockyserver.domain.auth.client.dto.DataGsmStudentInfo;
import com.cocky.cockyserver.domain.auth.client.dto.DataGsmUserInfoResponse;
import com.cocky.cockyserver.domain.auth.dto.ReissueResponse;
import com.cocky.cockyserver.domain.auth.dto.SigninResponse;
import com.cocky.cockyserver.domain.auth.exception.OAuthCodeInvalidException;
import com.cocky.cockyserver.domain.auth.exception.OAuthServerException;
import com.cocky.cockyserver.domain.auth.exception.RefreshTokenExpiredException;
import com.cocky.cockyserver.domain.auth.exception.RefreshTokenInvalidException;
import com.cocky.cockyserver.domain.auth.exception.SignupNotAllowedException;
import com.cocky.cockyserver.domain.auth.entity.RefreshToken;
import com.cocky.cockyserver.domain.auth.repository.RefreshTokenRepository;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.domain.user.repository.UserRepository;
import com.cocky.cockyserver.global.security.jwt.JwtProvider;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String CODE = "auth-code";
    private static final String DATAGSM_ACCESS_TOKEN = "dgsm-access-token";
    private static final String REFRESH_TOKEN = "refresh-token-abc";
    private static final java.time.Clock CLOCK = java.time.Clock.fixed(
            java.time.Instant.parse("2026-12-22T00:00:00Z"), java.time.ZoneId.of("Asia/Seoul"));

    @Mock
    private DataGsmOauthClient dataGsmOauthClient;

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtProvider jwtProvider;

    @Mock
    private Claims claims;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(dataGsmOauthClient, userRepository, jwtProvider, "admin@gsm.hs.kr",
                org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class),
                refreshTokenRepository, CLOCK);
        org.mockito.Mockito.lenient().when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        org.mockito.Mockito.lenient().when(refreshTokenRepository.findByUserIdOrderByIdAsc(any()))
                .thenReturn(List.of());
    }

    private DataGsmUserInfoResponse eligibleStudent(Long id, String email) {
        DataGsmStudentInfo student = new DataGsmStudentInfo(
                "홍길동", 2, 3, 15, "20250315", "SW과", false, "GENERAL_STUDENT");
        return new DataGsmUserInfoResponse(id, email, "STUDENT", true, student);
    }

    @Test
    void newUserSignsUpAsStudent() {
        DataGsmUserInfoResponse userInfo = eligibleStudent(100L, "student@gsm.hs.kr");
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(100L)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtProvider.generateAccessToken(any(), any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");

        SigninResponse response = authService.signin(CODE);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertEquals("student@gsm.hs.kr", saved.getEmail());
        assertEquals("홍길동", saved.getName());
        assertEquals(2, saved.getGrade());
        assertEquals(3, saved.getClassNo());
        assertEquals(15, saved.getNumber());
        assertEquals("SW과", saved.getDepartment());
        assertEquals(Role.STUDENT, saved.getRole());
        assertEquals("access-token", response.accessToken());
        assertEquals("refresh-token", response.refreshToken());
        assertNull(saved.getRefreshToken()); // 원문은 user에 저장하지 않는다
    }

    @Test
    void existingUserSignsInWithoutRegistering() {
        User existingUser = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        DataGsmUserInfoResponse userInfo = eligibleStudent(200L, "existing@gsm.hs.kr");
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(200L)).thenReturn(Optional.of(existingUser));
        when(jwtProvider.generateAccessToken(any(), any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");

        SigninResponse response = authService.signin(CODE);

        verify(userRepository, never()).save(any());
        assertEquals("access-token", response.accessToken());
        assertNull(existingUser.getRefreshToken());
    }

    @Test
    void adminEmailIsRegisteredAsAdmin() {
        DataGsmUserInfoResponse userInfo = eligibleStudent(300L, "admin@gsm.hs.kr");
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(300L)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtProvider.generateAccessToken(any(), any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");

        authService.signin(CODE);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals(Role.ADMIN, captor.getValue().getRole());
    }

    private User signinExisting(String adminEmailsConfig, Role currentRole, String email) {
        AuthService service = new AuthService(dataGsmOauthClient, userRepository, jwtProvider, adminEmailsConfig,
                org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class),
                refreshTokenRepository, CLOCK);
        User existing = new User(500L, email, "김철수", 1, 2, 3, "SW과", currentRole);
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(eligibleStudent(500L, email));
        when(userRepository.findByDatagsmId(500L)).thenReturn(Optional.of(existing));
        when(jwtProvider.generateAccessToken(any(), any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");
        service.signin(CODE);
        return existing;
    }

    @Test
    void ADMIN_EMAILS에_추가된_기존_사용자는_다음_로그인에_ADMIN이_된다() {
        assertEquals(Role.ADMIN, signinExisting("new-admin@gsm.hs.kr", Role.STUDENT, "new-admin@gsm.hs.kr").getRole());
    }

    @Test
    void 이메일_대소문자가_달라도_ADMIN으로_본다() {
        assertEquals(Role.ADMIN, signinExisting("Foo@GSM.hs.kr", Role.STUDENT, "foo@gsm.hs.kr").getRole());
    }

    @Test
    void ADMIN_EMAILS에서_빠진_기존_ADMIN은_다음_로그인에_STUDENT가_된다() {
        assertEquals(Role.STUDENT, signinExisting("other@gsm.hs.kr", Role.ADMIN, "old-admin@gsm.hs.kr").getRole());
    }

    @Test
    void ADMIN_EMAILS가_비어_있으면_기존_권한을_건드리지_않는다() {
        assertEquals(Role.ADMIN, signinExisting("", Role.ADMIN, "old-admin@gsm.hs.kr").getRole());
    }

    @Test
    void nonStudentSignupIsRejected() {
        DataGsmStudentInfo student = new DataGsmStudentInfo(
                "홍길동", 2, 3, 15, "20250315", "SW과", true, "GENERAL_STUDENT");
        DataGsmUserInfoResponse userInfo = new DataGsmUserInfoResponse(400L, "left@gsm.hs.kr", "STUDENT", true, student);
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);

        assertThrows(SignupNotAllowedException.class, () -> authService.signin(CODE));
        verify(userRepository, never()).findByDatagsmId(anyLong());
        verify(userRepository, never()).save(any());
    }

    @Test
    void dataGsmTokenExchangeFailurePropagates() {
        when(dataGsmOauthClient.exchangeToken(CODE))
                .thenThrow(new OAuthCodeInvalidException("유효하지 않거나 만료된 인가 코드입니다."));

        assertThrows(OAuthCodeInvalidException.class, () -> authService.signin(CODE));
        verify(userRepository, never()).findByDatagsmId(anyLong());
    }

    @Test
    void dataGsmServerErrorPropagatesAsOAuthServerException() {
        when(dataGsmOauthClient.exchangeToken(CODE))
                .thenThrow(new OAuthServerException("DataGSM 인증 서버 오류입니다."));

        assertThrows(OAuthServerException.class, () -> authService.signin(CODE));
        verify(userRepository, never()).findByDatagsmId(anyLong());
    }

    @Test
    void existingUserProfileIsSyncedOnSignin() {
        User existingUser = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        DataGsmStudentInfo updatedStudent = new DataGsmStudentInfo(
                "김철수", 2, 5, 10, "20250315", "SW과", false, "GENERAL_STUDENT");
        DataGsmUserInfoResponse userInfo =
                new DataGsmUserInfoResponse(200L, "existing@gsm.hs.kr", "STUDENT", true, updatedStudent);
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(200L)).thenReturn(Optional.of(existingUser));
        when(jwtProvider.generateAccessToken(any(), any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");

        authService.signin(CODE);

        verify(userRepository, never()).save(any());
        assertEquals(2, existingUser.getGrade());
        assertEquals(5, existingUser.getClassNo());
        assertEquals(10, existingUser.getNumber());
        assertEquals("김철수", existingUser.getName());
    }

    private RefreshToken savedSession(Long userId, String rawToken) {
        return new RefreshToken(userId, RefreshTokenHasher.hash(rawToken), java.time.LocalDateTime.of(2027, 1, 1, 0, 0));
    }

    private void givenValidRefreshJwt(String token, Long userId, User user) {
        when(jwtProvider.parseClaims(token)).thenReturn(claims);
        when(jwtProvider.isRefreshToken(claims)).thenReturn(true);
        when(jwtProvider.getUserId(claims)).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }

    @Test
    void signin은_refresh_token_원문이_아니라_해시를_저장한다() {
        DataGsmUserInfoResponse userInfo = eligibleStudent(300L, "new@gsm.hs.kr");
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(300L)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtProvider.generateAccessToken(any(), any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("raw-refresh-token");

        authService.signin(CODE);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        assertEquals(RefreshTokenHasher.hash("raw-refresh-token"), captor.getValue().getTokenHash());
        assertEquals(64, captor.getValue().getTokenHash().length());
    }

    @Test
    void 기기가_5개를_넘으면_오래된_것부터_삭제한다() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        List<RefreshToken> sessions = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            sessions.add(savedSession(null, "t" + i));
        }
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(eligibleStudent(200L, "existing@gsm.hs.kr"));
        when(userRepository.findByDatagsmId(200L)).thenReturn(Optional.of(user));
        when(refreshTokenRepository.findByUserIdOrderByIdAsc(any())).thenReturn(sessions);
        when(jwtProvider.generateRefreshToken(any())).thenReturn("new");

        authService.signin(CODE);

        verify(refreshTokenRepository).delete(sessions.get(0));
        verify(refreshTokenRepository, org.mockito.Mockito.times(1)).delete(any(RefreshToken.class));
    }

    @Test
    void reissue는_저장된_해시와_일치하면_같은_기기의_토큰을_회전한다() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        RefreshToken session = savedSession(200L, REFRESH_TOKEN);
        givenValidRefreshJwt(REFRESH_TOKEN, 200L, user);
        when(refreshTokenRepository.findByUserIdOrderByIdAsc(200L)).thenReturn(List.of(session));
        when(jwtProvider.generateAccessToken(any(), any(), any())).thenReturn("new-access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("new-refresh-token");

        ReissueResponse response = authService.reissue(REFRESH_TOKEN);

        assertEquals("new-access-token", response.accessToken());
        assertEquals("new-refresh-token", response.refreshToken());
        assertEquals(RefreshTokenHasher.hash("new-refresh-token"), session.getTokenHash());
    }

    @Test
    void 다른_기기의_토큰이_있어도_이_기기_토큰으로_재발급된다() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        RefreshToken laptop = savedSession(200L, "laptop-token");
        RefreshToken phone = savedSession(200L, REFRESH_TOKEN);
        givenValidRefreshJwt(REFRESH_TOKEN, 200L, user);
        when(refreshTokenRepository.findByUserIdOrderByIdAsc(200L)).thenReturn(List.of(laptop, phone));
        when(jwtProvider.generateRefreshToken(any())).thenReturn("new-refresh-token");

        authService.reissue(REFRESH_TOKEN);

        assertEquals(RefreshTokenHasher.hash("laptop-token"), laptop.getTokenHash());
        assertEquals(RefreshTokenHasher.hash("new-refresh-token"), phone.getTokenHash());
    }

    @Test
    void reissue는_DB의_해시값_자체로는_통과하지_못한다() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        String hash = RefreshTokenHasher.hash(REFRESH_TOKEN);
        RefreshToken session = savedSession(200L, REFRESH_TOKEN);
        givenValidRefreshJwt(hash, 200L, user);
        when(refreshTokenRepository.findByUserIdOrderByIdAsc(200L)).thenReturn(List.of(session));

        assertThrows(RefreshTokenInvalidException.class, () -> authService.reissue(hash));
    }

    @Test
    void reissueFailsWhenRefreshTokenWasAlreadyRotatedOrLoggedOut() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        givenValidRefreshJwt(REFRESH_TOKEN, 200L, user);
        when(refreshTokenRepository.findByUserIdOrderByIdAsc(200L))
                .thenReturn(List.of(savedSession(200L, "some-other-token")));

        assertThrows(RefreshTokenInvalidException.class, () -> authService.reissue(REFRESH_TOKEN));
    }

    @Test
    void reissueFailsWhenTokenIsAccessTokenNotRefresh() {
        when(jwtProvider.parseClaims(REFRESH_TOKEN)).thenReturn(claims);
        when(jwtProvider.isRefreshToken(claims)).thenReturn(false);

        assertThrows(RefreshTokenInvalidException.class, () -> authService.reissue(REFRESH_TOKEN));
        verify(userRepository, never()).findById(any());
    }

    @Test
    void reissueFailsWhenRefreshTokenExpired() {
        when(jwtProvider.parseClaims(REFRESH_TOKEN))
                .thenThrow(new ExpiredJwtException(null, claims, "만료된 토큰"));

        assertThrows(RefreshTokenExpiredException.class, () -> authService.reissue(REFRESH_TOKEN));
        verify(userRepository, never()).findById(any());
    }

    @Test
    void 세션_id가_있으면_그_기기만_로그아웃한다() {
        authService.signout(200L, 7L);

        verify(refreshTokenRepository).deleteByIdAndUserId(7L, 200L);
        verify(refreshTokenRepository, never()).deleteByUserId(any());
    }

    @Test
    void 세션_id가_없는_예전_토큰이면_모든_기기를_로그아웃한다() {
        authService.signout(200L, null);

        verify(refreshTokenRepository).deleteByUserId(200L);
    }
}

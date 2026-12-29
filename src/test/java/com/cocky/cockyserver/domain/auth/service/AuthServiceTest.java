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
import com.cocky.cockyserver.domain.auth.client.dto.DataGsmTeacherInfo;
import com.cocky.cockyserver.domain.auth.client.dto.DataGsmUserInfoResponse;
import com.cocky.cockyserver.domain.auth.dto.ReissueResponse;
import com.cocky.cockyserver.domain.auth.dto.SigninResponse;
import com.cocky.cockyserver.domain.auth.exception.OAuthCodeInvalidException;
import com.cocky.cockyserver.domain.auth.exception.OAuthServerException;
import com.cocky.cockyserver.domain.auth.exception.RefreshTokenExpiredException;
import com.cocky.cockyserver.domain.auth.exception.RefreshTokenInvalidException;
import com.cocky.cockyserver.domain.auth.exception.SignupNotAllowedException;
import com.cocky.cockyserver.domain.user.entity.Role;
import com.cocky.cockyserver.domain.user.entity.User;
import com.cocky.cockyserver.domain.user.repository.UserRepository;
import com.cocky.cockyserver.global.security.jwt.JwtProvider;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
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

    @Mock
    private DataGsmOauthClient dataGsmOauthClient;

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtProvider jwtProvider;

    @Mock
    private Claims claims;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(dataGsmOauthClient, userRepository, jwtProvider, "admin@gsm.hs.kr",
                org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class));
    }

    private DataGsmUserInfoResponse eligibleStudent(Long id, String email) {
        DataGsmStudentInfo student = new DataGsmStudentInfo(
                "홍길동", 2, 3, 15, "20250315", "SW과", false, "GENERAL_STUDENT");
        return new DataGsmUserInfoResponse(id, email, "USER", "ACTIVE", "STUDENT", true, student, null);
    }

    @Test
    void newUserSignsUpAsStudent() {
        DataGsmUserInfoResponse userInfo = eligibleStudent(100L, "student@gsm.hs.kr");
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(100L)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtProvider.generateAccessToken(any(), any())).thenReturn("access-token");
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
        assertEquals("refresh-token", saved.getRefreshToken());
    }

    @Test
    void existingUserSignsInWithoutRegistering() {
        User existingUser = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        DataGsmUserInfoResponse userInfo = eligibleStudent(200L, "existing@gsm.hs.kr");
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(200L)).thenReturn(Optional.of(existingUser));
        when(jwtProvider.generateAccessToken(any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");

        SigninResponse response = authService.signin(CODE);

        verify(userRepository, never()).save(any());
        assertEquals("access-token", response.accessToken());
        assertEquals("refresh-token", existingUser.getRefreshToken());
    }

    @Test
    void adminEmailIsRegisteredAsAdmin() {
        DataGsmUserInfoResponse userInfo = eligibleStudent(300L, "admin@gsm.hs.kr");
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(300L)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtProvider.generateAccessToken(any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");

        authService.signin(CODE);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertEquals(Role.ADMIN, captor.getValue().getRole());
    }

    private User signinExisting(String adminEmailsConfig, Role currentRole, String email) {
        AuthService service = new AuthService(dataGsmOauthClient, userRepository, jwtProvider, adminEmailsConfig,
                org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class));
        User existing = new User(500L, email, "김철수", 1, 2, 3, "SW과", currentRole);
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(eligibleStudent(500L, email));
        when(userRepository.findByDatagsmId(500L)).thenReturn(Optional.of(existing));
        when(jwtProvider.generateAccessToken(any(), any())).thenReturn("access-token");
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
        DataGsmUserInfoResponse userInfo = new DataGsmUserInfoResponse(400L, "left@gsm.hs.kr", "USER", "ACTIVE", "STUDENT", true, student, null);
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);

        assertThrows(SignupNotAllowedException.class, () -> authService.signin(CODE));
        verify(userRepository, never()).findByDatagsmId(anyLong());
        verify(userRepository, never()).save(any());
    }

    private DataGsmUserInfoResponse teacher(String email, String status) {
        return new DataGsmUserInfoResponse(600L, email, "USER", status, "TEACHER", false, null,
                new DataGsmTeacherInfo("김선생", "PROFESSIONAL_EDUCATION"));
    }

    private User signinNewTeacher(String email) {
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(teacher(email, "ACTIVE"));
        when(userRepository.findByDatagsmId(600L)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtProvider.generateAccessToken(any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");
        authService.signin(CODE);
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void 선생님은_학년_반_번호_없이_TEACHER로_가입된다() {
        User saved = signinNewTeacher("teacher@gsm.hs.kr");

        assertEquals(Role.TEACHER, saved.getRole());
        assertEquals("김선생", saved.getName());
        assertEquals("PROFESSIONAL_EDUCATION", saved.getDepartment());
        assertNull(saved.getGrade());
        assertNull(saved.getClassNo());
        assertNull(saved.getNumber());
    }

    @Test
    void ADMIN_EMAILS에_있는_선생님은_ADMIN이_된다() {
        assertEquals(Role.ADMIN, signinNewTeacher("admin@gsm.hs.kr").getRole());
    }

    @Test
    void 이미_가입한_선생님은_다시_로그인해도_TEACHER로_남는다() {
        User existing = new User(600L, "teacher@gsm.hs.kr", "옛이름", null, null, null, "GRADE", Role.TEACHER);
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(teacher("teacher@gsm.hs.kr", "ACTIVE"));
        when(userRepository.findByDatagsmId(600L)).thenReturn(Optional.of(existing));
        when(jwtProvider.generateAccessToken(any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");

        authService.signin(CODE);

        assertEquals(Role.TEACHER, existing.getRole());
        assertEquals("김선생", existing.getName());
        verify(userRepository, never()).save(any());
    }

    @Test
    void 승인_전_선생님은_거절된다() {
        assertSigninRejected(teacher("teacher@gsm.hs.kr", "PENDING"));
    }

    @Test
    void 선생님_정보가_없으면_거절된다() {
        assertSigninRejected(new DataGsmUserInfoResponse(
                600L, "teacher@gsm.hs.kr", "USER", "ACTIVE", "TEACHER", false, null, null));
    }

    private void assertSigninRejected(DataGsmUserInfoResponse userInfo) {
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);

        assertThrows(SignupNotAllowedException.class, () -> authService.signin(CODE));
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
                new DataGsmUserInfoResponse(200L, "existing@gsm.hs.kr", "USER", "ACTIVE", "STUDENT", true, updatedStudent, null);
        when(dataGsmOauthClient.exchangeToken(CODE)).thenReturn(DATAGSM_ACCESS_TOKEN);
        when(dataGsmOauthClient.fetchUserInfo(DATAGSM_ACCESS_TOKEN)).thenReturn(userInfo);
        when(userRepository.findByDatagsmId(200L)).thenReturn(Optional.of(existingUser));
        when(jwtProvider.generateAccessToken(any(), any())).thenReturn("access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("refresh-token");

        authService.signin(CODE);

        verify(userRepository, never()).save(any());
        assertEquals(2, existingUser.getGrade());
        assertEquals(5, existingUser.getClassNo());
        assertEquals(10, existingUser.getNumber());
        assertEquals("김철수", existingUser.getName());
    }

    @Test
    void reissueRotatesTokensWhenRefreshTokenMatchesDb() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        user.updateRefreshToken(REFRESH_TOKEN);
        when(jwtProvider.parseClaims(REFRESH_TOKEN)).thenReturn(claims);
        when(jwtProvider.isRefreshToken(claims)).thenReturn(true);
        when(jwtProvider.getUserId(claims)).thenReturn(200L);
        when(userRepository.findById(200L)).thenReturn(Optional.of(user));
        when(jwtProvider.generateAccessToken(any(), any())).thenReturn("new-access-token");
        when(jwtProvider.generateRefreshToken(any())).thenReturn("new-refresh-token");

        ReissueResponse response = authService.reissue(REFRESH_TOKEN);

        assertEquals("new-access-token", response.accessToken());
        assertEquals("new-refresh-token", response.refreshToken());
        assertEquals("new-refresh-token", user.getRefreshToken());
    }

    @Test
    void reissueFailsWhenDbRefreshTokenDoesNotMatch() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        user.updateRefreshToken("already-rotated-or-logged-out-token");
        when(jwtProvider.parseClaims(REFRESH_TOKEN)).thenReturn(claims);
        when(jwtProvider.isRefreshToken(claims)).thenReturn(true);
        when(jwtProvider.getUserId(claims)).thenReturn(200L);
        when(userRepository.findById(200L)).thenReturn(Optional.of(user));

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
    void signoutClearsRefreshToken() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        user.updateRefreshToken(REFRESH_TOKEN);
        when(userRepository.findById(200L)).thenReturn(Optional.of(user));

        authService.signout(200L);

        assertNull(user.getRefreshToken());
    }

    @Test
    void reissueAfterSignoutIsRejected() {
        User user = new User(200L, "existing@gsm.hs.kr", "김철수", 1, 2, 3, "SW과", Role.STUDENT);
        user.updateRefreshToken(REFRESH_TOKEN);
        when(userRepository.findById(200L)).thenReturn(Optional.of(user));

        authService.signout(200L);

        when(jwtProvider.parseClaims(REFRESH_TOKEN)).thenReturn(claims);
        when(jwtProvider.isRefreshToken(claims)).thenReturn(true);
        when(jwtProvider.getUserId(claims)).thenReturn(200L);

        assertThrows(RefreshTokenInvalidException.class, () -> authService.reissue(REFRESH_TOKEN));
    }
}
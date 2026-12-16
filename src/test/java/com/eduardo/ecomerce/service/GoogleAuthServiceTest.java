package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.domain.user.UserRole;
import com.eduardo.ecomerce.dto.output.auth.AuthOutput;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.GoogleLoginUnavailableException;
import com.eduardo.ecomerce.infra.google.GoogleIdentity;
import com.eduardo.ecomerce.infra.google.GoogleTokenVerifier;
import com.eduardo.ecomerce.infra.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GoogleAuthServiceTest {

    private static final String CREDENTIAL = "id-token";
    private static final String SUB = "google-sub-123";
    private static final String EMAIL = "cliente@gmail.com";

    @Mock
    private GoogleTokenVerifier googleTokenVerifier;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private GoogleAuthService googleAuthService;

    private User existing;

    @BeforeEach
    void setUp() {
        existing = new User();
        existing.setId(UUID.randomUUID());
        existing.setName("Cliente");
        existing.setEmail(EMAIL);
        existing.setPassword("hash-original");
        existing.setRole(UserRole.CLIENT);
        existing.setEmailVerified(true);
    }

    private void verifierReturns(boolean emailVerified) {
        when(googleTokenVerifier.verify(CREDENTIAL))
                .thenReturn(new GoogleIdentity(SUB, EMAIL, emailVerified, "Maria Souza"));
    }

    private void jwtReturnsTokens() {
        when(jwtService.generateToken(any())).thenReturn("access");
        when(jwtService.generateRefreshToken(any())).thenReturn("refresh");
    }

    @Test
    @DisplayName("Conta já vinculada ao Google entra sem salvar nada")
    void linkedAccount_logsInWithoutSaving() {
        existing.setGoogleSub(SUB);
        verifierReturns(true);
        jwtReturnsTokens();
        when(userRepository.findByGoogleSub(SUB)).thenReturn(Optional.of(existing));

        AuthOutput output = googleAuthService.authenticate(CREDENTIAL);

        assertThat(output.accessToken()).isEqualTo("access");
        assertThat(output.refreshToken()).isEqualTo("refresh");
        verify(jwtService).generateToken(existing);
        verify(userRepository, never()).save(any());
        verify(userRepository, never()).findByEmail(anyString());
    }

    @Test
    @DisplayName("E-mail já cadastrado e verificado é vinculado sem trocar senha nem derrubar sessões")
    void verifiedExistingAccount_isLinked() {
        verifierReturns(true);
        jwtReturnsTokens();
        when(userRepository.findByGoogleSub(SUB)).thenReturn(Optional.empty());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));
        when(userRepository.save(existing)).thenReturn(existing);

        googleAuthService.authenticate(CREDENTIAL);

        assertThat(existing.getGoogleSub()).isEqualTo(SUB);
        assertThat(existing.getPassword()).isEqualTo("hash-original");
        assertThat(existing.currentTokenVersion()).isZero();
        verify(passwordEncoder, never()).encode(anyString());
        verify(jwtService).generateToken(existing);
    }

    @Test
    @DisplayName("E-mail cadastrado e não verificado: vincula, verifica, troca a senha e derruba as sessões antigas")
    void unverifiedExistingAccount_preHijackProtection() {
        existing.setEmailVerified(false);
        verifierReturns(true);
        jwtReturnsTokens();
        when(userRepository.findByGoogleSub(SUB)).thenReturn(Optional.empty());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));
        when(passwordEncoder.encode(anyString())).thenReturn("hash-aleatorio");
        when(userRepository.save(existing)).thenReturn(existing);

        googleAuthService.authenticate(CREDENTIAL);

        assertThat(existing.getGoogleSub()).isEqualTo(SUB);
        assertThat(existing.getEmailVerified()).isTrue();
        assertThat(existing.getPassword()).isEqualTo("hash-aleatorio");
        assertThat(existing.currentTokenVersion()).isEqualTo(1);
    }

    @Test
    @DisplayName("E-mail novo cria conta CLIENT verificada, vinculada e com senha aleatória codificada")
    void newEmail_createsAccount() {
        verifierReturns(true);
        jwtReturnsTokens();
        when(userRepository.findByGoogleSub(SUB)).thenReturn(Optional.empty());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("hash-aleatorio");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        googleAuthService.authenticate(CREDENTIAL);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User created = captor.getValue();
        assertThat(created.getName()).isEqualTo("Maria Souza");
        assertThat(created.getEmail()).isEqualTo(EMAIL);
        assertThat(created.getRole()).isEqualTo(UserRole.CLIENT);
        assertThat(created.getEmailVerified()).isTrue();
        assertThat(created.getGoogleSub()).isEqualTo(SUB);
        assertThat(created.getPassword()).isEqualTo("hash-aleatorio");
        verify(jwtService).generateToken(created);
    }

    @Test
    @DisplayName("Senhas aleatórias de contas diferentes não se repetem")
    void randomPassword_isDifferentEachTime() {
        ArgumentCaptor<String> raw = ArgumentCaptor.forClass(String.class);
        verifierReturns(true);
        jwtReturnsTokens();
        when(userRepository.findByGoogleSub(SUB)).thenReturn(Optional.empty());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        googleAuthService.authenticate(CREDENTIAL);
        googleAuthService.authenticate(CREDENTIAL);

        verify(passwordEncoder, times(2)).encode(raw.capture());
        assertThat(raw.getAllValues().get(0)).hasSizeGreaterThanOrEqualTo(40);
        assertThat(raw.getAllValues().get(0)).isNotEqualTo(raw.getAllValues().get(1));
    }

    @Test
    @DisplayName("E-mail não verificado pelo Google é recusado sem criar nem vincular conta")
    void googleEmailNotVerified_isRejected() {
        verifierReturns(false);

        assertThatThrownBy(() -> googleAuthService.authenticate(CREDENTIAL))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Credenciais inválidas");
        verifyNoInteractions(userRepository, jwtService);
    }

    @Test
    @DisplayName("Conta já vinculada a outro Google é recusada")
    void accountLinkedToAnotherGoogle_isRejected() {
        existing.setGoogleSub("outro-sub");
        verifierReturns(true);
        when(userRepository.findByGoogleSub(SUB)).thenReturn(Optional.empty());
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> googleAuthService.authenticate(CREDENTIAL))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Credenciais inválidas");
        assertThat(existing.getGoogleSub()).isEqualTo("outro-sub");
        verify(userRepository, never()).save(any());
        verifyNoInteractions(jwtService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Credential vazia é recusada sem chamar o Google")
    void blankCredential_isRejected(String credential) {
        assertThatThrownBy(() -> googleAuthService.authenticate(credential))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(googleTokenVerifier, userRepository, jwtService);
    }

    @Test
    @DisplayName("Token inválido propaga o erro do verificador sem tocar no banco")
    void invalidToken_propagates() {
        when(googleTokenVerifier.verify(CREDENTIAL)).thenThrow(new BusinessException("Credenciais inválidas"));

        assertThatThrownBy(() -> googleAuthService.authenticate(CREDENTIAL))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(userRepository, jwtService);
    }

    @Test
    @DisplayName("Google indisponível propaga a exceção de indisponibilidade")
    void googleUnavailable_propagates() {
        when(googleTokenVerifier.verify(CREDENTIAL)).thenThrow(new GoogleLoginUnavailableException("fora do ar"));

        assertThatThrownBy(() -> googleAuthService.authenticate(CREDENTIAL))
                .isInstanceOf(GoogleLoginUnavailableException.class);
        verifyNoInteractions(userRepository, jwtService);
    }
}

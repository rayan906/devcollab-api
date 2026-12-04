package com.devcollab.devcollab.service.impl;

import com.devcollab.devcollab.dto.request.LoginRequest;
import com.devcollab.devcollab.dto.request.RefreshTokenRequest;
import com.devcollab.devcollab.dto.request.RegisterRequest;
import com.devcollab.devcollab.dto.response.AuthResponse;
import com.devcollab.devcollab.entity.RefreshToken;
import com.devcollab.devcollab.entity.User;
import com.devcollab.devcollab.exception.ConflictException;
import com.devcollab.devcollab.exception.UnauthorizedException;
import com.devcollab.devcollab.repository.RefreshTokenRepository;
import com.devcollab.devcollab.repository.UserRepository;
import com.devcollab.devcollab.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthServiceImpl authService;

    private User user;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(authService, "refreshExpirationMs", 604800000L);
        user = User.builder()
                .id("user-1")
                .name("Rayan")
                .email("rayan@example.com")
                .password("encoded")
                .isVerified(false)
                .build();
    }

    @Test
    void registerNormalizesEmailAndReturnsTokens() {
        RegisterRequest request = new RegisterRequest();
        request.setName(" Rayan ");
        request.setEmail(" Rayan@Example.com ");
        request.setPassword("password123");

        when(userRepository.existsByEmail("rayan@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenReturn(user);
        when(jwtService.generateAccessToken("user-1", "rayan@example.com")).thenReturn("access-jwt");

        AuthResponse response = authService.register(request);

        assertEquals("access-jwt", response.getAccessToken());
        assertNotNull(response.getRefreshToken());
        assertEquals("Bearer", response.getTokenType());
        verify(refreshTokenRepository).revokeAllUserTokens(user);
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void registerThrowsConflictWhenEmailAlreadyExists() {
        RegisterRequest request = new RegisterRequest();
        request.setName("Rayan");
        request.setEmail("rayan@example.com");
        request.setPassword("password123");

        when(userRepository.existsByEmail("rayan@example.com")).thenReturn(true);

        assertThrows(ConflictException.class, () -> authService.register(request));
    }

    @Test
    void loginThrowsUnauthorizedOnWrongPassword() {
        LoginRequest request = new LoginRequest();
        request.setEmail("rayan@example.com");
        request.setPassword("wrong");

        when(userRepository.findByEmail("rayan@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encoded")).thenReturn(false);

        assertThrows(UnauthorizedException.class, () -> authService.login(request));
    }

    @Test
    void refreshTokenRotatesValidToken() {
        RefreshTokenRequest request = new RefreshTokenRequest();
        request.setRefreshToken("valid-refresh");

        RefreshToken stored = RefreshToken.builder()
                .id("rt-1")
                .token("valid-refresh")
                .user(user)
                .expiresAt(LocalDateTime.now().plusDays(1))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByToken("valid-refresh")).thenReturn(Optional.of(stored));
        when(jwtService.generateAccessToken("user-1", "rayan@example.com")).thenReturn("new-access-jwt");

        AuthResponse response = authService.refreshToken(request);

        assertEquals("new-access-jwt", response.getAccessToken());
        assertNotEquals("valid-refresh", response.getRefreshToken());
        verify(refreshTokenRepository).revokeAllUserTokens(user);
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void refreshTokenRevokesAllTokensOnReplayDetection() {
        RefreshTokenRequest request = new RefreshTokenRequest();
        request.setRefreshToken("reused-refresh");

        RefreshToken stored = RefreshToken.builder()
                .id("rt-1")
                .token("reused-refresh")
                .user(user)
                .expiresAt(LocalDateTime.now().plusDays(1))
                .revoked(true)
                .build();

        when(refreshTokenRepository.findByToken("reused-refresh")).thenReturn(Optional.of(stored));

        assertThrows(UnauthorizedException.class, () -> authService.refreshToken(request));
        verify(refreshTokenRepository).revokeAllUserTokens(user);
    }

    @Test
    void refreshTokenRejectsExpiredToken() {
        RefreshTokenRequest request = new RefreshTokenRequest();
        request.setRefreshToken("expired-refresh");

        RefreshToken stored = RefreshToken.builder()
                .id("rt-1")
                .token("expired-refresh")
                .user(user)
                .expiresAt(LocalDateTime.now().minusMinutes(5))
                .revoked(false)
                .build();

        when(refreshTokenRepository.findByToken("expired-refresh")).thenReturn(Optional.of(stored));

        assertThrows(UnauthorizedException.class, () -> authService.refreshToken(request));
        assertTrue(stored.getRevoked());
        verify(refreshTokenRepository).save(stored);
    }
}

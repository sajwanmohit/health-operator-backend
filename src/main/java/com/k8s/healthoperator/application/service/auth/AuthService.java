package com.k8s.healthoperator.application.service.auth;

import com.k8s.healthoperator.adapter.in.web.auth.dto.AuthResponse;
import com.k8s.healthoperator.adapter.in.web.auth.dto.LoginRequest;
import com.k8s.healthoperator.adapter.in.web.auth.dto.SignupRequest;
import com.k8s.healthoperator.adapter.in.web.auth.dto.UserResponse;
import com.k8s.healthoperator.adapter.out.persistence.RefreshTokenRepository;
import com.k8s.healthoperator.adapter.out.persistence.RoleRepository;
import com.k8s.healthoperator.adapter.out.persistence.UserRepository;
import com.k8s.healthoperator.domain.model.RefreshToken;
import com.k8s.healthoperator.domain.model.Role;
import com.k8s.healthoperator.domain.model.User;
import com.k8s.healthoperator.infrastructure.security.JwtTokenProvider;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public AuthResponse signup(SignupRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new IllegalArgumentException("Email already registered");
        }
        if (userRepository.existsByUsername(request.getEmail())) {
            throw new IllegalArgumentException("Username already taken");
        }

        Role userRole = roleRepository.findByName("USER")
            .orElseThrow(() -> new RuntimeException("Default role not found"));

        User user = User.builder()
            .username(request.getEmail())
            .email(request.getEmail())
            .password(passwordEncoder.encode(request.getPassword()))
            .firstName(request.getFirstName())
            .lastName(request.getLastName())
            .fullName(request.getFirstName() + " " + request.getLastName())
            .enabled(true)
            .build();
        user.getRoles().add(userRole);
        user = userRepository.save(user);

        String accessToken = jwtTokenProvider.generateAccessToken(user);
        String refreshTokenStr = jwtTokenProvider.generateRefreshToken();
        saveRefreshToken(user, refreshTokenStr);

        return AuthResponse.builder()
            .accessToken(accessToken)
            .refreshToken(refreshTokenStr)
            .tokenType("Bearer")
            .expiresIn((int) jwtTokenProvider.getRefreshTokenExpiration())
            .user(UserResponse.fromUser(user))
            .build();
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
            .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

        if (!user.getEnabled()) {
            throw new BadCredentialsException("Account is disabled");
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new BadCredentialsException("Invalid email or password");
        }

        user.setLastLoginAt(OffsetDateTime.now());
        userRepository.save(user);

        String accessToken = jwtTokenProvider.generateAccessToken(user);
        String refreshTokenStr = jwtTokenProvider.generateRefreshToken();
        saveRefreshToken(user, refreshTokenStr);

        return AuthResponse.builder()
            .accessToken(accessToken)
            .refreshToken(refreshTokenStr)
            .tokenType("Bearer")
            .expiresIn((int) jwtTokenProvider.getRefreshTokenExpiration())
            .user(UserResponse.fromUser(user))
            .build();
    }

    @Transactional
    public AuthResponse refreshToken(String refreshTokenValue) {
        RefreshToken storedToken = refreshTokenRepository.findByToken(refreshTokenValue)
            .orElseThrow(() -> new IllegalArgumentException("Invalid refresh token"));

        if (storedToken.getRevoked()) {
            throw new IllegalArgumentException("Refresh token has been revoked");
        }

        if (storedToken.getExpiresAt().isBefore(OffsetDateTime.now())) {
            throw new IllegalArgumentException("Refresh token has expired");
        }

        storedToken.setRevoked(true);
        refreshTokenRepository.save(storedToken);

        User user = storedToken.getUser();
        String newAccessToken = jwtTokenProvider.generateAccessToken(user);
        String newRefreshToken = jwtTokenProvider.generateRefreshToken();
        saveRefreshToken(user, newRefreshToken);

        return AuthResponse.builder()
            .accessToken(newAccessToken)
            .refreshToken(newRefreshToken)
            .tokenType("Bearer")
            .expiresIn((int) jwtTokenProvider.getRefreshTokenExpiration())
            .user(UserResponse.fromUser(user))
            .build();
    }

    @Transactional
    public void logout(String refreshTokenValue) {
        refreshTokenRepository.findByToken(refreshTokenValue)
            .ifPresent(token -> {
                token.setRevoked(true);
                refreshTokenRepository.save(token);
            });
    }

    public UserResponse getCurrentUser(String userId) {
        User user = userRepository.findById(java.util.UUID.fromString(userId))
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
        return UserResponse.fromUser(user);
    }

    private void saveRefreshToken(User user, String token) {
        RefreshToken refreshToken = RefreshToken.builder()
            .user(user)
            .token(token)
            .expiresAt(OffsetDateTime.now().plus(jwtTokenProvider.getRefreshTokenExpiration(), ChronoUnit.SECONDS))
            .revoked(false)
            .build();
        refreshTokenRepository.save(refreshToken);
    }
}

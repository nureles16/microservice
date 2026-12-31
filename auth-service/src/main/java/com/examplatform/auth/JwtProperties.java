package com.examplatform.auth;

import java.security.interfaces.RSAPrivateKey;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Spring Security converts the PEM file location into an RSAPrivateKey. */
@ConfigurationProperties("app.jwt")
public record JwtProperties(RSAPrivateKey privateKey, String issuer, String audience, Duration ttl) {
}

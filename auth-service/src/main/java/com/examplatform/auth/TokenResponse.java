package com.examplatform.auth;

public record TokenResponse(String accessToken, String tokenType, long expiresInSeconds) {
}

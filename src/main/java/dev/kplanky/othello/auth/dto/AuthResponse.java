package dev.kplanky.othello.auth.dto;

public record AuthResponse(String token, UserResponse user) {}

package dev.kplanky.othello.web;

/** Error response with a message the client can display directly. */
public record ApiError(int status, String message) {}

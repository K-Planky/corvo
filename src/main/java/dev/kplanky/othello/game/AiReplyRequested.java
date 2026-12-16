package dev.kplanky.othello.game;

import java.util.UUID;

/** Requests a bot reply after the transaction containing the human move commits. */
public record AiReplyRequested(UUID gameId, UUID humanId) {}

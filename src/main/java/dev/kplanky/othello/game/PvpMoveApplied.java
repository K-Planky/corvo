package dev.kplanky.othello.game;

import java.util.UUID;

/** Signals a PvP move to {@link PvpMoveNotifier} after the move transaction commits. */
public record PvpMoveApplied(UUID gameId, UUID moverId) {}

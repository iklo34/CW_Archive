package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;
import java.util.UUID;

public record Peer(UUID peerId, String name, String ipAddress, int port, LocalDateTime lastSeen, boolean online) {
}

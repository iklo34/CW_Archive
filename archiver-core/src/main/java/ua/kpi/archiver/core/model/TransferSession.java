package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;
import java.util.UUID;

public record TransferSession(Long id, long archiveId, UUID peerId, Direction direction, LocalDateTime startedAt,
                              long bytesTransferred, OperationStatus status) {

    public TransferSession withProgress(long bytes, OperationStatus newStatus) {
        return new TransferSession(id, archiveId, peerId, direction, startedAt, bytes, newStatus);
    }
}

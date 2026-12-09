package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.Peer;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PeerRepository {

    void save(Peer peer);

    Optional<Peer> findById(UUID peerId);

    List<Peer> findAll();

    int markOfflineSeenBefore(LocalDateTime threshold);
}

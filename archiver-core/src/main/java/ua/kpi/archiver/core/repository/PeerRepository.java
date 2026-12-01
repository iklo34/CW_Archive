package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.Peer;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Відомі вузли P2P-мережі. */
public interface PeerRepository {

    /** Додає вузол або оновлює його ім'я, адресу, порт і час останнього оголошення. */
    void save(Peer peer);

    Optional<Peer> findById(UUID peerId);

    List<Peer> findAll();

    /** Позначає offline вузли, від яких не було оголошень після {@code threshold}. */
    int markOfflineSeenBefore(LocalDateTime threshold);
}

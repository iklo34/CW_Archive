package ua.kpi.archiver.core.content;

import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Тестує архів на пошкодження: обходить усі файли, перевіряє кожен через {@link EntryVerifier}
 * і складає звіт з кількістю перевірених і переліком пошкоджених записів.
 */
public class TestVisitor implements ArchiveVisitor {

    /** Пошкоджений запис і причина. */
    public record DamagedEntry(String path, String reason) {
    }

    private final EntryVerifier verifier;
    private final ProgressListener listener;
    private final CancellationToken token;
    private final long totalSize;
    private final List<DamagedEntry> damaged = new ArrayList<>();
    private int tested;
    private long processed;

    /** @param totalSize сумарний розмір файлів для індикатора прогресу */
    public TestVisitor(EntryVerifier verifier, long totalSize, ProgressListener listener, CancellationToken token) {
        this.verifier = verifier;
        this.totalSize = totalSize;
        this.listener = listener;
        this.token = token;
    }

    @Override
    public void visitFile(FileEntry file) {
        token.throwIfCancelled();
        String problem;
        try {
            problem = verifier.verify(file);
        } catch (IOException e) {
            problem = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        tested++;
        if (problem != null) {
            damaged.add(new DamagedEntry(file.getRelativePath(), problem));
        }
        processed += file.getSize();
        listener.onProgress(processed, totalSize);
    }

    @Override
    public void visitFolder(FolderEntry folder) {
        // Папки не містять даних — перевіряти нічого.
    }

    public int getTestedCount() {
        return tested;
    }

    public List<DamagedEntry> getDamaged() {
        return List.copyOf(damaged);
    }

    /** Підсумок тестування для збереження в журнал і показу користувачу. */
    public TestResult toResult(long archiveId) {
        String archiveError = verifier.archiveError();
        TestStatus status = damaged.isEmpty() && archiveError == null ? TestStatus.OK : TestStatus.DAMAGED;
        StringBuilder message = new StringBuilder("Перевірено записів: " + tested + ", пошкоджено: " + damaged.size());
        if (archiveError != null) {
            message.append("\nПомилка архіву: ").append(archiveError);
        }
        for (DamagedEntry entry : damaged) {
            message.append("\n").append(entry.path()).append(" — ").append(entry.reason());
        }
        return new TestResult(null, archiveId, LocalDateTime.now(), status, damaged.size(), message.toString());
    }
}

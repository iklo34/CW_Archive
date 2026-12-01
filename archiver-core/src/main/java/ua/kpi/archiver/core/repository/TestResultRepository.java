package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.TestResult;

import java.util.List;

/** Результати тестування архівів. */
public interface TestResultRepository {

    TestResult save(TestResult result);

    /** Результати архіву, найновіші першими. */
    List<TestResult> findByArchive(long archiveId);
}

package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.TestResult;

import java.util.List;

public interface TestResultRepository {

    TestResult save(TestResult result);

    List<TestResult> findByArchive(long archiveId);
}

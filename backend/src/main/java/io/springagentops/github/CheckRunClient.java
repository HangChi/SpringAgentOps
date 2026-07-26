package io.springagentops.github;

public interface CheckRunClient {
    long create(Create command);
    void update(Update command);

    enum Status { QUEUED, IN_PROGRESS, COMPLETED }
    enum Conclusion { SUCCESS, FAILURE, NEUTRAL, CANCELLED, TIMED_OUT }

    record Output(String title, String summary, String detailsUrl) { }
    record Create(String projectId, String repositoryNodeId, String repositoryFullName,
                  String name, String headSha, String externalId, Status status, Output output) { }
    record Update(String projectId, String repositoryNodeId, String repositoryFullName,
                  long checkRunId, Status status, Conclusion conclusion, Output output) { }
}

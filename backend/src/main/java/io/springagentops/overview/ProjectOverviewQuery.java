package io.springagentops.overview;

import java.time.Duration;
import java.time.Instant;

@FunctionalInterface
public interface ProjectOverviewQuery {
    ProjectOverview load(String projectSlug, Duration window, Instant asOf);
}

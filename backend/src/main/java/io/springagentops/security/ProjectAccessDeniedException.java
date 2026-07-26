package io.springagentops.security;

/** Deliberately carries no resource-existence detail. */
public final class ProjectAccessDeniedException extends RuntimeException {

    public ProjectAccessDeniedException() {
        super("Project access denied");
    }
}

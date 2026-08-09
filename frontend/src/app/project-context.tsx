import { createContext, type ReactNode, useContext, useMemo } from "react";
import { useParams } from "react-router-dom";

type ProjectContextValue = {
  projectSlug: string;
};

const ProjectContext = createContext<ProjectContextValue | null>(null);

export function ProjectProvider({ children }: { children: ReactNode }) {
  const { projectId } = useParams();
  if (!projectId) throw new Error("Project route is missing its public slug");
  const value = useMemo(() => ({ projectSlug: projectId }), [projectId]);
  return <ProjectContext.Provider value={value}>{children}</ProjectContext.Provider>;
}

export function useProject(): ProjectContextValue {
  const value = useContext(ProjectContext);
  if (!value) throw new Error("useProject must be used within ProjectProvider");
  return value;
}

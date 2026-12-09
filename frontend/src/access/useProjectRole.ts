import { useEffect, useState } from "react";
import { api } from "../services/estimationService";
import type { ProjectRole } from "../services/sessionService";
import { useAccount } from "./SessionGate";

export function useProjectRole(projectId: number | null) {
  const { session } = useAccount();
  const [access, setAccess] = useState<{ id: number; role: ProjectRole }>();
  useEffect(() => {
    if (!session.enabled || session.owner || !projectId) return;
    let active = true;
    void api<{ role: ProjectRole }>(`/projects/${projectId}/my-access`)
      .then(result => { if (active) setAccess({ id: projectId, role: result.role }); })
      .catch(() => { if (active) setAccess(undefined); });
    return () => { active = false; };
  }, [projectId, session.enabled, session.owner, session.username]);
  if (!session.enabled || session.owner) return "OWNER";
  return access?.id === projectId ? access.role : undefined;
}

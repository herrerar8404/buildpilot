import { useEffect, useState } from "react";
import { api, type MaterialLine } from "../services/estimationService";

export function WallMaterialsSummary({ roomId, wallId, refreshKey }: {
  roomId: number;
  wallId: number;
  refreshKey: number;
}) {
  const [summary, setSummary] = useState<string[] | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let active = true;
    setSummary(null);
    setFailed(false);
    async function load() {
      const walls = await api<{ wall: { id: number }; components: { id: number }[] }[]>(`/rooms/${roomId}/walls`);
      const wall = walls.find(candidate => candidate.wall.id === wallId);
      if (!wall) throw new Error("Muro no disponible");
      const groups = await Promise.all(wall.components.map(component =>
        api<MaterialLine[]>(`/construction-elements/${component.id}/materials`)));
      if (active) setSummary([...new Set(groups.flat().map(line => line.materialName))]);
    }
    void load().catch(() => { if (active) setFailed(true); });
    return () => { active = false; };
  }, [roomId, wallId, refreshKey]);

  return <section className="space-y-1 text-sm">
    <h4 className="font-semibold">Materiales asignados</h4>
    {failed ? <p className="text-slate-600">No se pudieron consultar los materiales.</p>
      : summary?.length ? <ul className="list-disc pl-4">{summary.map(name => <li key={name}>{name}</li>)}</ul>
      : <p className="text-slate-600">{summary ? "Sin materiales asignados." : "Consultando materiales…"}</p>}
  </section>;
}

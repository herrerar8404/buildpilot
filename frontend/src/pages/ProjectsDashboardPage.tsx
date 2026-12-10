import { useAccount } from "../access/SessionGate";
import { useState } from "react";
import { Link } from "react-router-dom";
import { DeleteProjectDialog } from "../components/projects/DeleteProjectDialog";
import { ProjectFormModal } from "../components/projects/ProjectFormModal";
import { ProjectStatusBadge } from "../components/projects/ProjectStatusBadge";
import { useProjects } from "../hooks/useProjects";
import { createProject, deleteProject, updateProject } from "../services/projectService";
import type { Project, ProjectUpsertRequest } from "../types/project";

export function ProjectsDashboardPage() {
  const { session } = useAccount();
  const canManage = !session.enabled || session.owner;
  const { projects, loading, error, reload } = useProjects();
  const [search, setSearch] = useState("");
  const [editingProject, setEditingProject] = useState<Project | null>(null);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [projectToDelete, setProjectToDelete] = useState<Project | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const searchKey = search.trim().toLocaleLowerCase("es-MX");
  const visibleProjects = projects.filter(project =>
    [project.projectName, project.clientName].some(value => value.toLocaleLowerCase("es-MX").includes(searchKey))
  );

  async function handleCreate(payload: ProjectUpsertRequest): Promise<void> {
    setActionError(null);
    await createProject(payload);
    await reload();
  }

  async function handleEdit(payload: ProjectUpsertRequest): Promise<void> {
    if (!editingProject) {
      throw new Error("No hay proyecto seleccionado para editar.");
    }

    setActionError(null);
    await updateProject(editingProject.id, { ...payload, expectedRevision: editingProject.editRevision });
    await reload();
    setEditingProject(null);
  }

  async function handleDelete(): Promise<void> {
    if (!projectToDelete) {
      return;
    }

    setDeleting(true);
    setActionError(null);
    try {
      await deleteProject(projectToDelete.id);
      await reload();
      setProjectToDelete(null);
    } catch (err) {
      setActionError(err instanceof Error ? err.message : "No fue posible eliminar el proyecto.");
    } finally {
      setDeleting(false);
    }
  }

  return (
    <section className="space-y-5">
      <div className="workspace-panel space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-2xl font-bold text-slate-900">Proyectos</h2>
          </div>
          {canManage && <button
            type="button"
            onClick={() => setIsCreateOpen(true)}
            className="workspace-primary"
          >
            Nuevo proyecto
          </button>}
        </div>

        <label className="block max-w-md text-sm font-medium">
          Buscar proyecto o cliente
          <input type="search" value={search} onChange={event => setSearch(event.target.value)}
            className="workspace-input mt-1" />
        </label>
      </div>

      {actionError && <p role="alert" className="rounded-md bg-red-50 p-3 text-sm text-red-800">{actionError}</p>}
      <div className="overflow-hidden rounded-xl bg-white shadow-sm ring-1 ring-slate-200">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-200">
            <thead className="bg-slate-50">
              <tr>
                <th scope="col" className="px-3 py-3 text-left text-sm font-semibold text-slate-700">Proyecto</th>
                <th scope="col" className="hidden px-3 py-3 text-left text-sm font-semibold text-slate-700 md:table-cell">Cliente</th>
                <th scope="col" className="hidden px-3 py-3 text-left text-sm font-semibold text-slate-700 md:table-cell">Estatus</th>
                <th scope="col" className="hidden px-3 py-3 text-left text-sm font-semibold text-slate-700 md:table-cell">Terreno</th>
                <th scope="col" className="hidden px-3 py-3 text-left text-sm font-semibold text-slate-700 md:table-cell">Habitaciones</th>
                <th scope="col" className="px-3 py-3 text-right text-sm font-semibold text-slate-700">Acciones</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white">
              {loading ? (
                <tr>
                  <td colSpan={6} className="px-4 py-8 text-center text-sm text-slate-500">
                    <span role="status">Cargando proyectos…</span>
                  </td>
                </tr>
              ) : error ? (
                <tr>
                  <td colSpan={6} className="px-4 py-8 text-center text-sm text-red-600">
                    <p role="alert" className="mb-2">{error}</p>
                    <button type="button" className="workspace-secondary" onClick={() => void reload()}>Reintentar</button>
                  </td>
                </tr>
              ) : projects.length === 0 ? (
                <tr>
                  <td colSpan={6} className="px-4 py-8 text-center text-sm text-slate-500">
                    No hay proyectos registrados. Crea uno nuevo para comenzar.
                  </td>
                </tr>
              ) : visibleProjects.length === 0 ? (
                <tr><td colSpan={6} className="px-4 py-8 text-center text-sm text-slate-600">No hay coincidencias.</td></tr>
              ) : (
                visibleProjects.map((project) => (
                  <tr key={project.id}>
                    <th scope="row" className="break-words px-3 py-3 text-left align-top">
                      <p className="font-semibold text-slate-900">{project.projectName}</p>
                      {project.constructionType && <p className="text-xs font-normal text-slate-600">{project.constructionType}</p>}
                      <div className="mt-1 space-y-1 text-xs font-normal text-slate-700 md:hidden">
                        <p>{project.clientName}</p>
                        <ProjectStatusBadge status={project.status} />
                        <p>{project.roomCount} {project.roomCount === 1 ? "habitación" : "habitaciones"}</p>
                      </div>
                    </th>
                    <td className="hidden px-3 py-3 text-sm text-slate-700 md:table-cell">{project.clientName}</td>
                    <td className="hidden px-3 py-3 md:table-cell">
                      <ProjectStatusBadge status={project.status} />
                    </td>
                    <td className="hidden px-3 py-3 text-sm text-slate-700 md:table-cell">
                      {project.landWidth != null && project.landLength != null
                        ? `${project.landWidth.toFixed(2)} × ${project.landLength.toFixed(2)} m` : "Pendiente"}
                    </td>
                    <td className="hidden px-3 py-3 text-sm text-slate-700 md:table-cell">{project.roomCount}</td>
                    <td className="px-3 py-3 align-top">
                      <div className="flex flex-col items-end gap-2 sm:flex-row sm:flex-wrap sm:justify-end">
                        <Link
                          to={`/floor-plan/${project.id}`}
                          className="workspace-secondary whitespace-nowrap"
                        >
                          Abrir plano
                        </Link>
                        <Link
                          to={`/quotations?projectId=${project.id}`}
                          className="workspace-secondary whitespace-nowrap"
                        >
                          Cotización
                        </Link>
                        {project.accessRole !== "CONSULTA" && <button
                          type="button"
                          onClick={() => setEditingProject(project)}
                          className="workspace-secondary"
                        >
                          Editar
                        </button>}
                        {canManage && <button
                          type="button"
                          onClick={() => setProjectToDelete(project)}
                          className="workspace-secondary text-red-800"
                        >
                          Eliminar
                        </button>}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      <ProjectFormModal
        open={isCreateOpen}
        mode="create"
        onClose={() => setIsCreateOpen(false)}
        onSubmit={handleCreate}
      />

      <ProjectFormModal
        open={Boolean(editingProject)}
        mode="edit"
        initialProject={editingProject}
        onClose={() => setEditingProject(null)}
        onSubmit={handleEdit}
      />

      <DeleteProjectDialog
        project={projectToDelete}
        deleting={deleting}
        onCancel={() => setProjectToDelete(null)}
        onConfirm={handleDelete}
      />
    </section>
  );
}


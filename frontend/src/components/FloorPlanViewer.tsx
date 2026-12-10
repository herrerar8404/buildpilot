import { StairPanel, StairsLayer, useStairs } from "./Staircases";
import { SidewalkLayer, SidewalkPanel, useSidewalks } from "./Sidewalks";
import { DecorativeTrimLayer, DecorativeTrimPanel, useDecorativeTrims } from "./DecorativeTrims";
import { useProjectRole } from "../access/useProjectRole";
import { usePlanGeometryEditor } from "../hooks/usePlanGeometryEditor";
import { PlanDrawingLayer, planWidth, planHeight } from "./PlanDrawingLayer";
import { wallShareCandidates } from "../utils/planEditing";
import type { WallEditRequest } from "./PhysicalWallsPanel";
import { WallMaterialsSummary } from "./WallMaterialsSummary";
import { PlanWall } from "./PlanWall";
import { ProjectWorkspaceNav } from "./ProjectWorkspaceNav";
import { Link } from "react-router-dom";
import { PlanValidationPanel } from "./PlanValidationPanel";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { HorizontalSurfacesPanel } from "./HorizontalSurfacesPanel";
import { ProjectLevelControls } from "./ProjectLevelControls";
import { RoomEstimationPanel } from "./RoomEstimationPanel";
import { AddRoomModal } from "./AddRoomModal";
import { RoomEditPanel } from "./RoomEditPanel";
import { RoomListSidebar } from "./RoomListSidebar";
import { createRoom, deleteRoom, getFloorPlan, updateRoom } from "../services/floorPlanService";
import type { FloorPlanResponse, FloorPlanRoom, RoomFormValues, RoomUpsertRequest, WallOpeningPosition } from "../types/floorPlan";

type FloorPlanViewerProps = {
  projectId: number | null;
};

const SVG_WIDTH = planWidth;
const SVG_HEIGHT = planHeight;
const SVG_PADDING = 26;

function toSafeNumber(value: number | null | undefined): number {
  return value ?? 0;
}

function clamp(value: number, min: number, max: number): number {
  return Math.max(min, Math.min(value, max));
}

function roomVisualStyle(room: FloorPlanRoom, selected: boolean) {
  const strokeWidth = selected ? 2 : 1;

  if (room.shapeType === "OPEN_AREA") {
    return {
      fill: selected ? "#dceff0" : "#fafaf9",
      stroke: selected ? "#116b73" : "#a8a29e",
      strokeDasharray: "8 5",
      strokeWidth
    };
  }

  if (room.shapeType === "IRREGULAR") {
    return {
      fill: selected ? "#dceff0" : "#fafaf9",
      stroke: selected ? "#116b73" : "#a8a29e",
      strokeDasharray: "2 0",
      strokeWidth
    };
  }

  return {
    fill: selected ? "#dceff0" : "#fafaf9",
    stroke: selected ? "#116b73" : "#a8a29e",
    strokeDasharray: "2 0",
    strokeWidth
  };
}

export function FloorPlanViewer({ projectId }: FloorPlanViewerProps) {
  const role = useProjectRole(projectId);
  const canEdit = role === "OWNER" || role === "EDITOR";
  const [wallId, setWallId] = useState<number | null>(null);
  const [editRequest, setEditRequest] = useState<WallEditRequest | null>(null);
  const [zoom, setZoom] = useState(1);
  const [dimensions, setDimensions] = useState(false);
  const [showAreas, setShowAreas] = useState(false);
  const [showStructure, setShowStructure] = useState(false);
  const [openingType, setOpeningType] = useState<WallOpeningPosition["type"]>("DOOR");
  const [drawnRoom, setDrawnRoom] = useState<Partial<RoomFormValues>>();
  const wallEditor = useRef<HTMLDivElement>(null);
  const [wallFormHost, setWallFormHost] = useState<HTMLDivElement | null>(null);
  const [data, setData] = useState<FloorPlanResponse | null>(null);
  const [selectedLevelId, setSelectedLevelId] = useState<number | null>(null);
  const [showReference, setShowReference] = useState(false);
  const loadVersion = useRef(0);
  const [mutating, setMutating] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [selectedRoomId, setSelectedRoomId] = useState<number | null>(null);
  const [showAddRoomModal, setShowAddRoomModal] = useState(false);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);

  const stairs = useStairs(projectId, selectedLevelId);
  const sidewalks = useSidewalks(projectId, selectedLevelId);
  const trims = useDecorativeTrims(projectId, selectedLevelId, loadVersion.current);

  const loadFloorPlan = useCallback(async (targetProjectId: number, preferredLevelId?: number): Promise<void> => {
    const version = ++loadVersion.current;
    setLoading(true);
    setError(null);

    try {
      const result = await getFloorPlan(targetProjectId);
      if (version !== loadVersion.current) return;
      setData(result);
      setSelectedLevelId(previous => {
        const wanted = preferredLevelId ?? previous;
        return result.levels.some(level => level.id === wanted) ? wanted! : result.levels[0]?.id ?? null;
      });
    } catch (err) {
      if (version !== loadVersion.current) return;
      const message = err instanceof Error ? err.message : "Error desconocido";
      setError(message);
      setData(null);
    } finally {
      if (version === loadVersion.current) setLoading(false);
    }
  }, []);

  useEffect(() => {
    setData(null);
    setZoom(1);
    setWallId(null);
    setEditRequest(null);
    setSelectedLevelId(null);
    setSelectedRoomId(null);
    setShowAddRoomModal(false);
    setShowReference(false);
    setStatusMessage(null);
    if (!projectId) {
      setData(null);
      setError(null);
      setLoading(false);
      setSelectedRoomId(null);
      return;
    }

    void loadFloorPlan(projectId);
    return () => { loadVersion.current++; };
  }, [projectId, loadFloorPlan]);

  useEffect(() => {
    if (!data) {
      return;
    }

    const exists = data.rooms.some((room) => room.id === selectedRoomId && room.levelId === selectedLevelId);
    if (!exists) {
      setSelectedRoomId(null);
    }
  }, [data, selectedRoomId, selectedLevelId]);

  const selectedRoom = useMemo(() => {
    if (!data || selectedRoomId == null) {
      return null;
    }

    return data.rooms.find((room) => room.id === selectedRoomId && room.levelId === selectedLevelId) ?? null;
  }, [data, selectedRoomId, selectedLevelId]);

  const layout = useMemo(() => {
    const fallback = {
      landWidthMeters: 10,
      landLengthMeters: 10,
      landX: SVG_PADDING,
      landY: SVG_PADDING,
      landWidthPx: SVG_WIDTH - SVG_PADDING * 2,
      landHeightPx: SVG_HEIGHT - SVG_PADDING * 2,
      scale: 1
    };

    if (!data) {
      return fallback;
    }

    const roomExtentX = data.rooms.reduce((max, room) => {
      return Math.max(max, toSafeNumber(room.positionX) + Math.max(toSafeNumber(room.width), 0));
    }, 0);

    const roomExtentY = data.rooms.reduce((max, room) => {
      return Math.max(max, toSafeNumber(room.positionY) + Math.max(toSafeNumber(room.length), 0));
    }, 0);

    const exteriorPoints = sidewalks.sidewalks.flatMap(item => item.outline).concat(sidewalks.preview?.outline ?? []);
    for (const item of stairs.stairs) {
      item.geometry.flights.forEach(f => exteriorPoints.push(...f.contour));
      item.geometry.landings.forEach(p => exteriorPoints.push(...p.contour));
    }
    if (stairs.preview) stairs.preview.geometry.flights.forEach(f => exteriorPoints.push(...f.contour));
    const minX = exteriorPoints.reduce((min,p) => Math.min(min,p.x), 0);
    const minY = exteriorPoints.reduce((min,p) => Math.min(min,p.y), 0);
    const landWidthMeters = Math.max(...exteriorPoints.map(p=>p.x), toSafeNumber(data.landWidth), roomExtentX, ...(data.buildableContour ?? []).map(point => point.x), ...(data.surfaces ?? []).map(surface => surface.x + surface.width), 1) - minX;
    const landLengthMeters = Math.max(...exteriorPoints.map(p=>p.y), toSafeNumber(data.landLength), roomExtentY, ...(data.buildableContour ?? []).map(point => point.y), ...(data.surfaces ?? []).map(surface => surface.y + surface.length), 1) - minY;

    const drawableWidth = SVG_WIDTH - SVG_PADDING * 2;
    const drawableHeight = SVG_HEIGHT - SVG_PADDING * 2;
    const scale = Math.min(drawableWidth / landWidthMeters, drawableHeight / landLengthMeters);

    const landWidthPx = landWidthMeters * scale;
    const landHeightPx = landLengthMeters * scale;

    const landX = (SVG_WIDTH - landWidthPx) / 2 - minX * scale;
    const landY = (SVG_HEIGHT - landHeightPx) / 2 - minY * scale;

    return {
      landWidthMeters,
      landLengthMeters,
      landX,
      landY,
      landWidthPx: Math.max(toSafeNumber(data.landWidth), 0) * scale,
      landHeightPx: Math.max(toSafeNumber(data.landLength), 0) * scale,
      scale
    };
  }, [data, sidewalks.sidewalks, sidewalks.preview, stairs.stairs, stairs.preview]);

  async function refreshFloorPlan(): Promise<void> {
    if (!projectId) {
      return;
    }

    await loadFloorPlan(projectId);
  }

  const activeRooms = useMemo(() => data?.rooms.filter(room => room.levelId === selectedLevelId) ?? [], [data, selectedLevelId]);
  const editor = usePlanGeometryEditor({
    projectId, levelId: selectedLevelId, rooms: activeRooms, selectedRoom, layout,
    onUpdated: refreshFloorPlan,
    onDraw: values => {
      setDrawnRoom(values);
      setShowAddRoomModal(true);
    },
  });

  async function handleCreateRoom(payload: RoomUpsertRequest): Promise<void> {
    if (!projectId) {
      throw new Error("Se requiere un proyecto valido.");
    }

    if (!selectedLevelId) throw new Error("Selecciona una planta");
    setMutating(true);
    try {
      await createRoom(projectId, { ...payload, levelId: selectedLevelId });
      setStatusMessage("Habitación creada en la planta seleccionada.");
      await refreshFloorPlan();
    } finally { setMutating(false); }
  }

  async function handleUpdateRoom(roomId: number, payload: RoomUpsertRequest): Promise<void> {
    setMutating(true);
    try {
      await updateRoom(roomId, payload);
      setStatusMessage("Habitación actualizada.");
      await refreshFloorPlan();
    } finally { setMutating(false); }
  }

  async function handleDeleteRoom(roomId: number): Promise<void> {
    setMutating(true);
    try {
      await deleteRoom(roomId);
      setSelectedRoomId(null);
      setStatusMessage("Habitación eliminada.");
      await refreshFloorPlan();
    } finally { setMutating(false); }
  }

  if (!projectId) {
    return (
      <div className="rounded-xl border border-dashed border-slate-300 bg-white p-8 text-center text-slate-500">
        Ingresa un ID de proyecto para cargar el plano.
      </div>
    );
  }

  if (loading && !data) {
    return <div className="rounded-xl bg-white p-8 text-slate-600">Cargando plano...</div>;
  }

  if (error && !data) {
    return (
      <div className="rounded-xl border border-red-200 bg-red-50 p-6 text-red-700">
        No se pudo cargar el plano: {error}
      </div>
    );
  }

  if (!data) {
    return null;
  }

  const activeWalls = new Map(activeRooms.flatMap(room =>
    (room.walls ?? []).filter(wall => wall.ownerRoomId === room.id).map(wall => [wall.id, { room, wall }] as const)));
  const selectedWall = wallId == null ? undefined : activeWalls.get(wallId);
  function selectRoom(id: number) {
    editor.choose("select");
    setWallId(null);
    setEditRequest(null);
    setSelectedRoomId(id);
  }
  const orderedLevels = [...data.levels].sort((a, b) => (a.elevation ?? 0) - (b.elevation ?? 0));
  const levelIndex = orderedLevels.findIndex(level => level.id === selectedLevelId);
  const referenceLevel = orderedLevels[levelIndex - 1] ?? orderedLevels[levelIndex + 1];
  const referenceRooms = showReference && referenceLevel ? data.rooms.filter(room => room.levelId === referenceLevel.id) : [];
  const gridSize = layout.scale > 32 ? layout.scale / 4 : layout.scale;
  const referenceWalls = referenceRooms.flatMap(room =>
    (room.walls ?? []).filter(wall => wall.ownerRoomId === room.id).map(wall => ({ wall, room })));
  return (
    <section className="space-y-4">
      <ProjectWorkspaceNav projectId={projectId} name={data.projectName} current="Plano" />
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-3xl font-bold text-[#172b3a]">Plano de obra</h2>
        <Link className="text-sm text-brand-700 underline" to={`/structure/${projectId}`}>Datos y versiones estructurales</Link>
      </div>
      <ProjectLevelControls readOnly={!canEdit} projectId={projectId} levels={data.levels} selectedLevelId={selectedLevelId}
        disabled={loading || mutating || editor.busy || showAddRoomModal}
        onSelect={id => { setSelectedLevelId(id); setSelectedRoomId(null); setWallId(null); setEditRequest(null); setShowAddRoomModal(false); }}
        onChanged={async id => { setWallId(null); setEditRequest(null); setSelectedRoomId(null); await loadFloorPlan(projectId, id); }} />
      {data.levels.length > 1 && <label className="flex items-center gap-2 text-sm">
        <input type="checkbox" checked={showReference} onChange={e => setShowReference(e.target.checked)} />
        Mostrar {referenceLevel?.name ?? "planta contigua"} como referencia (sin edición)
      </label>}

      {statusMessage ? (
        <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{statusMessage}</div>
      ) : null}

      {error ? <div className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</div> : null}

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-[minmax(0,1fr)_20rem]">
        <div className="rounded-xl bg-white p-3 shadow-sm ring-1 ring-slate-200">
          <div className="mb-3 flex flex-wrap items-center gap-2" role="group" aria-label="Controles del plano">
            <button type="button" className="rounded border px-3 py-1.5 text-sm aria-pressed:bg-teal-50" aria-pressed={dimensions}
              onClick={() => setDimensions(value => !value)}>Cotas</button>
            <button type="button" className="rounded border px-3 py-1.5 disabled:opacity-50" aria-label="Alejar plano" disabled={zoom <= 1}
              onClick={() => setZoom(value => value - 0.25)}>−</button>
            <button type="button" className="rounded border px-3 py-1.5 text-sm tabular-nums" aria-label="Restablecer zoom"
              onClick={() => setZoom(1)}>{Math.round(zoom * 100)}%</button>
            <button type="button" className="rounded border px-3 py-1.5 disabled:opacity-50" aria-label="Acercar plano" disabled={zoom >= 2}
              onClick={() => setZoom(value => value + 0.25)}>+</button>
            <button type="button" className="rounded border px-3 py-1.5 text-sm aria-pressed:bg-teal-50"
              aria-pressed={showAreas} onClick={() => setShowAreas(value => !value)}>Áreas</button>
            <button type="button" className="rounded border px-3 py-1.5 text-sm aria-pressed:bg-teal-50"
              aria-pressed={showStructure} onClick={() => setShowStructure(value => !value)}>Función estructural</button>
            <span className="ml-auto text-sm font-medium">{data.levels.find(level => level.id === selectedLevelId)?.name}</span>
          </div>
          {canEdit && <fieldset disabled={editor.busy || loading || mutating || showAddRoomModal || !selectedLevelId}
            className="mb-3 space-y-2 border-t border-stone-200 pt-3">
            <legend className="sr-only">Edición gráfica</legend>
            <div className="flex flex-wrap items-center gap-2">
              <label className="text-sm">Herramienta del plano
                <select className="ml-2 rounded border p-1.5" value={editor.tool}
                  onChange={event => editor.choose(event.target.value as typeof editor.tool)}>
                  <option value="select">Seleccionar</option>
                  <option value="rectangle">Dibujar rectángulo</option>
                  <option value="polygon">Dibujar polígono</option>
                  <option value="move" disabled={!editor.selected}>Mover espacio seleccionado</option>
                  <option value="resize" disabled={!editor.selected || selectedRoom?.shapeType !== "RECTANGLE"}>Redimensionar rectángulo</option>
                  <option value="vertex" disabled={!editor.selected?.contour}>Editar vértices</option>
                  <option value="opening">Colocar puerta o ventana</option>
                </select>
              </label>
              <button type="button" disabled={!editor.canUndo} onClick={() => void editor.replay(true)} className="rounded border px-2 py-1 text-sm disabled:opacity-50">Deshacer ajuste</button>
              <button type="button" disabled={!editor.canRedo} onClick={() => void editor.replay(false)} className="rounded border px-2 py-1 text-sm disabled:opacity-50">Rehacer ajuste</button>
              {editor.tool !== "select" && <button type="button" className="rounded border px-2 py-1 text-sm" onClick={() => editor.choose("select")}>Cancelar herramienta</button>}
            </div>
            {editor.tool !== "select" && editor.tool !== "opening" && <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={editor.grid} onChange={event => editor.setGrid(event.target.checked)} />
              Ajustar a cuadrícula de 0.25 m si no coincide con una esquina o borde
            </label>}
            {editor.tool === "opening" && <label className="text-sm">Abertura
              <select className="ml-2 rounded border p-1.5" value={openingType} onChange={event => setOpeningType(event.target.value as typeof openingType)}>
                <option value="DOOR">Puerta</option><option value="WINDOW">Ventana</option>
              </select> <span>Pulsa un punto del muro para revisar sus medidas.</span>
            </label>}
            {editor.tool === "polygon" && <p className="text-sm">Marca los vértices en orden y usa Revisar nuevo espacio para cerrar el contorno.</p>}
            {editor.tool === "rectangle" && <p className="text-sm">Arrastra entre dos esquinas del espacio.</p>}
            {(editor.tool === "move" || editor.tool === "resize") && <p className="text-sm">
              {editor.tool === "move" ? "Arrastra para cambiar la posición del espacio seleccionado." : "Arrastra para ajustar el ancho y largo desde el mismo origen."}
            </p>}
            {editor.tool === "vertex" && <p className="text-sm">Arrastra los puntos del contorno seleccionado.</p>}
          </fieldset>}
          <div className="overflow-auto rounded-lg border border-stone-200 bg-white" tabIndex={0} aria-label="Área desplazable del plano">
            <svg ref={editor.svg}
              className="block min-w-0" style={{ width: `${zoom * 100}%`, maxWidth: "none", aspectRatio: `${SVG_WIDTH} / ${SVG_HEIGHT}` }}
              viewBox={`0 0 ${SVG_WIDTH} ${SVG_HEIGHT}`}
              preserveAspectRatio="xMidYMid meet"
              role="group"
              aria-label="Dibujo del plano"
            >
              <defs><pattern id="plan-grid" x={layout.landX} y={layout.landY} width={gridSize} height={gridSize} patternUnits="userSpaceOnUse">
                <path d={`M${gridSize} 0H0V${gridSize}`} fill="none" stroke="#e7e5e4" strokeWidth="0.7" />
              </pattern></defs>
              <rect width={SVG_WIDTH} height={SVG_HEIGHT} fill={editor.grid ? "url(#plan-grid)" : "#fff"} />


              {data.landWidth != null && data.landWidth > 0 && data.landLength != null && data.landLength > 0 && <rect data-testid="land-boundary"
                x={layout.landX}
                y={layout.landY}
                width={layout.landWidthPx}
                height={layout.landHeightPx}
                fill="none"
                stroke="#94a3b8" strokeDasharray="5 4"
                strokeWidth={1}
              />}
              {!!data.buildableContour?.length && <polygon data-testid="buildable-boundary" points={data.buildableContour.map(point => `${layout.landX + point.x * layout.scale},${layout.landY + point.y * layout.scale}`).join(" ")} fill="none" stroke="#b45309" strokeWidth="2" strokeDasharray="10 4" pointerEvents="none"><title>Límite edificable explícito</title></polygon>}

              {[...referenceRooms, ...activeRooms].map((room) => {
                const reference = room.levelId !== selectedLevelId;
                const roomX = toSafeNumber(room.positionX);
                const roomY = toSafeNumber(room.positionY);
                const roomWidthMeters = clamp(
                  Math.max(toSafeNumber(room.width), 0),
                  0,
                  Math.max(layout.landWidthMeters - roomX, 0)
                );
                const roomLengthMeters = clamp(
                  Math.max(toSafeNumber(room.length), 0),
                  0,
                  Math.max(layout.landLengthMeters - roomY, 0)
                );

                const x = layout.landX + roomX * layout.scale;
                const y = layout.landY + roomY * layout.scale;
                const width = roomWidthMeters * layout.scale;
                const height = roomLengthMeters * layout.scale;
                const labelX = x + width / 2;
                const labelY = y + height / 2;
                const isSelected = selectedRoomId === room.id;
                const invalid = editor.affected.includes(room.id) || data.validation?.issues.some(issue => issue.severity === "ERROR" && issue.roomIds.includes(room.id));
                const style = { ...roomVisualStyle(room, isSelected), ...(invalid ? { stroke: "#b91c1c", strokeWidth: 3 } : {}) };

                return (
                  <g
                    key={room.id}
                    data-testid={reference ? "reference-room" : "active-room"}
                    aria-label={reference ? undefined : room.name}
                    aria-hidden={reference || undefined}
                    opacity={reference ? 0.2 : 1}
                    pointerEvents={reference ? "none" : undefined}
                    onClick={() => { if (!reference) selectRoom(room.id); }}
                    className={reference ? "" : "cursor-pointer"}
                    role={reference ? undefined : "button"}
                    tabIndex={reference ? -1 : 0}
                    onKeyDown={(event) => {
                      if (!reference && (event.key === "Enter" || event.key === " ")) {
                        event.preventDefault();
                        selectRoom(room.id);
                      }
                    }}
                  >
                    {room.geometryMode === "PHYSICAL_WALLS" && room.shapeType === "IRREGULAR" && room.contour?.length ? <polygon data-testid="room-polygon" points={room.contour.map(point => `${x + point.x * layout.scale},${y + point.y * layout.scale}`).join(" ")} fill={style.fill} fillOpacity={0.8} stroke={style.stroke} strokeWidth={style.strokeWidth} /> : <rect
                      x={x}
                      y={y}
                      width={Math.max(width, 1)}
                      height={Math.max(height, 1)}
                      fill={style.fill}
                      fillOpacity={0.8}
                      stroke={invalid ? style.stroke : room.geometryMode === "PHYSICAL_WALLS" ? "#94a3b8" : style.stroke}
                      strokeWidth={style.strokeWidth}
                      strokeDasharray={room.geometryMode === "PHYSICAL_WALLS" ? "4 5" : style.strokeDasharray}
                      rx={4}
                    />}

                    {width > 35 && height > 24 ? (
                      <>
                        <text
                          x={labelX}
                          y={labelY - 11}
                          textAnchor="middle"
                          dominantBaseline="middle"
                          fontSize={13}
                          fontWeight={700}
                          fill="#172b3a"
                        >
                          {room.name}
                        </text>
                        {showAreas && room.area != null && <text
                          x={labelX}
                          y={labelY + 4}
                          textAnchor="middle"
                          dominantBaseline="middle"
                          fontSize={11}
                          fill="#334155"
                        >
                          {room.area.toLocaleString("es-MX")} m²
                        </text>}
                        {dimensions && <text
                          x={labelX}
                          y={labelY + 16}
                          textAnchor="middle"
                          dominantBaseline="middle"
                          fontSize={11}
                          fill="#334155"
                        >
                          {toSafeNumber(room.width)} m × {toSafeNumber(room.length)} m
                        </text>}
                      </>
                    ) : null}
                  </g>
                );
              })}
              {(data.surfaces ?? []).filter(surface => surface.attachments.some(a => a.levelId === selectedLevelId)).map(surface => <g key={surface.id} pointerEvents="none" data-testid="horizontal-surface-outline">
                <title>{surface.name} · {surface.netArea} m² netos</title>
                {surface.contour?.length ? <polygon points={surface.contour.map(point => `${layout.landX + point.x * layout.scale},${layout.landY + point.y * layout.scale}`).join(" ")} fill="none" stroke="#047857" strokeWidth="3" strokeDasharray="6 3" /> : <rect x={layout.landX + surface.x * layout.scale} y={layout.landY + surface.y * layout.scale} width={surface.width * layout.scale} height={surface.length * layout.scale} fill="none" stroke="#047857" strokeWidth="3" strokeDasharray="6 3" />}
                {surface.holes.map(hole => <rect key={hole.id} data-testid="surface-hole-outline" x={layout.landX + hole.x * layout.scale} y={layout.landY + hole.y * layout.scale} width={hole.width * layout.scale} height={hole.length * layout.scale} fill="none" stroke="#c2410c" strokeWidth="3" strokeDasharray="3 2"><title>{hole.name}</title></rect>)}
              </g>)}
              {referenceWalls.concat([...activeWalls.values()].sort((a, b) => Number(a.wall.id === wallId) - Number(b.wall.id === wallId))).map(({ wall, room }) => {
                const horizontal = wall.sideNumber % 2 === 1;
                const x = toSafeNumber(room.positionX) + (horizontal ? wall.offset : wall.sideNumber === 2 ? toSafeNumber(room.width) : 0);
                const y = toSafeNumber(room.positionY) + (horizontal ? wall.sideNumber === 3 ? toSafeNumber(room.length) : 0 : wall.offset);
                const mapPoint = (mx: number, my: number): [number, number] =>
                  [layout.landX + mx * layout.scale, layout.landY + my * layout.scale];
                return <PlanWall key={wall.id} wall={wall}
                  start={mapPoint(wall.startX ?? x, wall.startY ?? y)}
                  end={mapPoint(wall.endX ?? x + (horizontal ? wall.length : 0), wall.endY ?? y + (horizontal ? 0 : wall.length))}
                  scale={layout.scale} reference={room.levelId !== selectedLevelId} selected={wallId === wall.id} dimensions={dimensions}
                  onSelect={offset => {
                    if (editor.tool === "opening") {
                      setEditRequest({ wall, newOpening: { type: openingType, x: offset ?? 0 } });
                      editor.choose("select");
                    } else if (wall.id !== wallId) setEditRequest(null);
                    setWallId(wall.id);
                    setSelectedRoomId(room.id);
                  }} />;
              })}
              {showStructure && [...activeWalls.values()].filter(({ wall }) => wall.structuralRole === "LOAD_BEARING_PROPOSED"
                && wall.startX != null && wall.endX != null && wall.startY != null && wall.endY != null)
                .map(({ wall }) => <text key={wall.id} x={layout.landX + (wall.startX! + wall.endX!) * layout.scale / 2}
                  y={layout.landY + (wall.startY! + wall.endY!) * layout.scale / 2 - 10}
                  textAnchor="middle" fontSize={10} fill="#854d0e" pointerEvents="none">Carga propuesta · sin revisión</text>)}
              <SidewalkLayer state={sidewalks} layout={layout} project={editor.project} canvasWidth={SVG_WIDTH} canvasHeight={SVG_HEIGHT} />
              <StairsLayer state={stairs} map={editor.project} layout={layout} canvasWidth={SVG_WIDTH} canvasHeight={SVG_HEIGHT} />
              <DecorativeTrimLayer state={trims} map={editor.project} />
              <PlanDrawingLayer tool={editor.tool} draft={editor.draft} vertices={editor.vertices} selected={editor.selected}
                rejected={Boolean(editor.error)} project={editor.project} onStart={editor.start}
                onMove={editor.move} onFinish={editor.finish} onCancel={editor.cancelGesture} />
            </svg>
          </div>
          {canEdit && <fieldset disabled={editor.busy || loading || mutating || showAddRoomModal}
            className="space-y-2 empty:hidden">
            <legend className="sr-only">Revisión del ajuste gráfico</legend>
            {editor.draft && <p className="text-sm tabular-nums">X {editor.draft.x} m · Y {editor.draft.y} m · {editor.draft.width} × {editor.draft.length} m</p>}
            {editor.tool === "polygon" && editor.vertices.length > 0 && <p className="text-sm tabular-nums">
              Último vértice · X {editor.vertices[editor.vertices.length - 1].x} m · Y {editor.vertices[editor.vertices.length - 1].y} m
            </p>}
            {((editor.tool === "rectangle" && editor.draft) || (editor.tool === "polygon" && editor.vertices.length >= 3)) &&
              <button type="button" className="rounded bg-brand-600 px-3 py-1.5 text-sm text-white" onClick={editor.confirmDrawing}>Revisar nuevo espacio</button>}
            {editor.draft && (editor.tool === "move" || editor.tool === "resize" || editor.tool === "vertex") && <div className="space-y-2">
              <p className="text-sm text-slate-600">Guardar aplica las validaciones del plano y puede actualizar cantidades, costos y el estado de las revisiones estructurales.</p>
              <button type="button" className="rounded bg-brand-600 px-3 py-1.5 text-sm text-white" onClick={() => void editor.save()}>Guardar ajuste del plano</button>
            </div>}
            {editor.error && <p role="alert" className="text-sm text-red-700">{editor.error}</p>}
          </fieldset>}

        </div>
        <div className="min-w-0 space-y-3">
          <div ref={setWallFormHost} className="empty:hidden" />
          {selectedWall && <aside className="space-y-3 rounded-xl border border-stone-200 bg-white p-4" aria-label="Muro seleccionado">
            <div>
              <h3 className="text-xl font-semibold">{selectedWall.wall.name}</h3>
              <p className="text-sm text-slate-600">{selectedWall.room.levelName} · {selectedWall.room.name}</p>
            </div>
            <dl className="divide-y divide-stone-200 text-sm tabular-nums">
              {([
                ["Longitud", selectedWall.wall.length],
                ["Altura", selectedWall.wall.height],
                ["Espesor", selectedWall.wall.thickness],
              ] as const).map(([label, value]) => <div key={label} className="flex justify-between gap-2 py-2">
                <dt>{label}</dt><dd>{value.toLocaleString("es-MX", { maximumFractionDigits: 4 })} m</dd>
              </div>)}
            </dl>
            <p className="text-sm">{selectedWall.wall.openings.length} aberturas</p>
            <WallMaterialsSummary key={selectedWall.wall.id} roomId={selectedWall.room.id}
              wallId={selectedWall.wall.id} refreshKey={loadVersion.current} />
            {canEdit && <button type="button" className="w-full rounded bg-brand-600 px-3 py-2 font-medium text-white"
              onClick={() => {
                setEditRequest({ wall: selectedWall.wall });
              }}>Editar muro</button>}
            {canEdit && wallShareCandidates(selectedWall.wall, activeRooms).map(({ room, values }) =>
              <button type="button" key={`${room.id}-${values.targetSideNumber}`}
                className="block text-left text-sm text-brand-700 underline"
                onClick={() => {
                  setEditRequest({ wall: selectedWall.wall, share: values });
                  wallEditor.current?.focus();
                }}>Revisar tramo coincidente con {room.name}</button>)}
          </aside>}
        <RoomListSidebar
          rooms={activeRooms}
          selectedRoomId={selectedRoomId}
          onSelectRoom={selectRoom}
          onAddRoom={canEdit ? () => { setDrawnRoom(undefined); setShowAddRoomModal(true); } : undefined}
        />

        </div>
      </div>
      {canEdit && <RoomEditPanel levels={data.levels} selectedRoom={selectedRoom} onUpdateRoom={handleUpdateRoom} onDeleteRoom={handleDeleteRoom} />}
      {canEdit && <PlanValidationPanel projectId={projectId} report={data.validation} boundary={data.buildableContour ?? []}
        landWidth={data.landWidth} landLength={data.landLength} rooms={data.rooms} disabled={loading || mutating || editor.busy || showAddRoomModal}
        onChanged={refreshFloorPlan} onSelectRoom={id => { const room = data.rooms.find(room => room.id === id); if (room) { setSelectedLevelId(room.levelId); selectRoom(room.id); } }} />}

      {canEdit && selectedRoom && <div ref={wallEditor} tabIndex={-1} aria-label="Edición de muros y materiales">
        <RoomEstimationPanel key={`room-${selectedRoom.id}`} room={selectedRoom} projectId={projectId}
          onChanged={refreshFloorPlan} editRequest={editRequest} wallFormHost={wallFormHost} />
      </div>}

      <StairPanel state={stairs} levelId={selectedLevelId} levels={data.levels} surfaces={data.surfaces ?? []} canEdit={canEdit}
        onChanged={refreshFloorPlan} onPick={() => { sidewalks.setPick(null); trims.setPicking(undefined); editor.choose("select"); editor.svg.current?.scrollIntoView({ block: "center" }); }} />
      <SidewalkPanel state={sidewalks} level={selectedLevelId} canEdit={canEdit} onChanged={refreshFloorPlan}
        onPick={() => { stairs.setPick(null); editor.choose("select"); editor.svg.current?.scrollIntoView({ block: "center" }); }} />
      <DecorativeTrimPanel state={trims} rooms={activeRooms} canEdit={canEdit} onChanged={refreshFloorPlan}
        onPick={() => { stairs.setPick(null); editor.choose("select"); editor.svg.current?.scrollIntoView({ block: "center" }); }} />
      {canEdit && <HorizontalSurfacesPanel key={`surfaces-${projectId}`} projectId={projectId} rooms={data.rooms} levels={data.levels} surfaces={data.surfaces ?? []} selectedRoom={selectedRoom} onChanged={refreshFloorPlan} />}

      {canEdit && <AddRoomModal key={`add-room-level-${selectedLevelId}-${showAddRoomModal}`} drawnValues={drawnRoom} open={showAddRoomModal} onClose={() => setShowAddRoomModal(false)} onSubmit={handleCreateRoom} />}
    </section>
  );
}

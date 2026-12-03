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
import type { FloorPlanResponse, FloorPlanRoom, RoomUpsertRequest } from "../types/floorPlan";

type FloorPlanViewerProps = {
  projectId: number | null;
};

const SVG_WIDTH = 920;
const SVG_HEIGHT = 560;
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
      fill: selected ? "#bbf7d0" : "#dcfce7",
      stroke: selected ? "#15803d" : "#16a34a",
      strokeDasharray: "8 5",
      strokeWidth
    };
  }

  if (room.shapeType === "IRREGULAR") {
    return {
      fill: selected ? "#ddd6fe" : "#ede9fe",
      stroke: selected ? "#6d28d9" : "#7c3aed",
      strokeDasharray: "2 0",
      strokeWidth
    };
  }

  return {
    fill: selected ? "#93c5fd" : "#bfdbfe",
    stroke: selected ? "#1d4ed8" : "#2563eb",
    strokeDasharray: "2 0",
    strokeWidth
  };
}

function shapeLabel(room: FloorPlanRoom): string {
  if (room.shapeType === "OPEN_AREA") {
    return "Open Area";
  }
  if (room.shapeType === "IRREGULAR") {
    return "Irregular";
  }
  return "Rectangle";
}

export function FloorPlanViewer({ projectId }: FloorPlanViewerProps) {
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

    const landWidthMeters = Math.max(toSafeNumber(data.landWidth), roomExtentX, ...(data.buildableContour ?? []).map(point => point.x), ...(data.surfaces ?? []).map(surface => surface.x + surface.width), 1);
    const landLengthMeters = Math.max(toSafeNumber(data.landLength), roomExtentY, ...(data.buildableContour ?? []).map(point => point.y), ...(data.surfaces ?? []).map(surface => surface.y + surface.length), 1);

    const drawableWidth = SVG_WIDTH - SVG_PADDING * 2;
    const drawableHeight = SVG_HEIGHT - SVG_PADDING * 2;
    const scale = Math.min(drawableWidth / landWidthMeters, drawableHeight / landLengthMeters);

    const landWidthPx = landWidthMeters * scale;
    const landHeightPx = landLengthMeters * scale;

    const landX = (SVG_WIDTH - landWidthPx) / 2;
    const landY = (SVG_HEIGHT - landHeightPx) / 2;

    return {
      landWidthMeters,
      landLengthMeters,
      landX,
      landY,
      landWidthPx: Math.max(toSafeNumber(data.landWidth), 0) * scale,
      landHeightPx: Math.max(toSafeNumber(data.landLength), 0) * scale,
      scale
    };
  }, [data]);

  async function refreshFloorPlan(): Promise<void> {
    if (!projectId) {
      return;
    }

    await loadFloorPlan(projectId);
  }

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

  const activeRooms = data.rooms.filter(room => room.levelId === selectedLevelId);
  const referenceRooms = showReference ? data.rooms.filter(room => room.levelId !== selectedLevelId) : [];
  return (
    <section className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">{data.projectName}</h2>
          <p className="text-sm text-slate-600">Proyecto ID: {data.projectId}</p><Link className="text-sm text-blue-700 underline" to={`/structure/${projectId}`}>Datos y versiones estructurales</Link>
        </div>
        <div className="text-sm text-slate-600">
          Terreno: {data.landWidth == null ? "ancho sin definir" : `${data.landWidth.toFixed(2)} m`} × {data.landLength == null ? "largo sin definir" : `${data.landLength.toFixed(2)} m`}
        </div>
      </div>

      <PlanValidationPanel projectId={projectId} report={data.validation} boundary={data.buildableContour ?? []}
        landWidth={data.landWidth} landLength={data.landLength} rooms={data.rooms} disabled={loading || mutating || showAddRoomModal}
        onChanged={refreshFloorPlan} onSelectRoom={id => { const room = data.rooms.find(room => room.id === id); if (room) { setSelectedLevelId(room.levelId); setSelectedRoomId(room.id); } }} />
      <ProjectLevelControls projectId={projectId} levels={data.levels} selectedLevelId={selectedLevelId}
        disabled={loading || mutating || showAddRoomModal}
        onSelect={id => { setSelectedLevelId(id); setSelectedRoomId(null); setShowAddRoomModal(false); }}
        onChanged={async id => { setSelectedRoomId(null); await loadFloorPlan(projectId, id); }} />
      {data.levels.length > 1 && <label className="flex items-center gap-2 text-sm">
        <input type="checkbox" checked={showReference} onChange={e => setShowReference(e.target.checked)} />
        Mostrar la otra planta como referencia (sin edición)
      </label>}

      {statusMessage ? (
        <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{statusMessage}</div>
      ) : null}

      {error ? <div className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</div> : null}

      <div className="grid grid-cols-1 gap-4 xl:grid-cols-[280px_minmax(0,1fr)_360px]">
        <RoomListSidebar
          rooms={activeRooms}
          selectedRoomId={selectedRoomId}
          onSelectRoom={setSelectedRoomId}
          onAddRoom={() => setShowAddRoomModal(true)}
        />

        <div className="rounded-xl bg-white p-3 shadow-sm ring-1 ring-slate-200">
          <div className="overflow-hidden rounded-lg border border-slate-200 bg-slate-100">
            <svg
              className="h-[560px] w-full"
              viewBox={`0 0 ${SVG_WIDTH} ${SVG_HEIGHT}`}
              preserveAspectRatio="xMidYMid meet"
              role="img"
              aria-label="2D floor plan preview"
            >
              <rect x={0} y={0} width={SVG_WIDTH} height={SVG_HEIGHT} fill="#f8fafc" />


              {data.landWidth != null && data.landWidth > 0 && data.landLength != null && data.landLength > 0 && <rect data-testid="land-boundary"
                x={layout.landX}
                y={layout.landY}
                width={layout.landWidthPx}
                height={layout.landHeightPx}
                fill="#f1f5f9"
                stroke="#334155"
                strokeWidth={2}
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
                const invalid = data.validation?.issues.some(issue => issue.severity === "ERROR" && issue.roomIds.includes(room.id));
                const style = { ...roomVisualStyle(room, isSelected), ...(invalid ? { stroke: "#b91c1c", strokeWidth: 3 } : {}) };

                return (
                  <g
                    key={room.id}
                    data-testid={reference ? "reference-room" : "active-room"}
                    aria-label={reference ? undefined : room.name}
                    aria-hidden={reference || undefined}
                    opacity={reference ? 0.2 : 1}
                    pointerEvents={reference ? "none" : undefined}
                    onClick={() => { if (!reference) setSelectedRoomId(room.id); }}
                    className={reference ? "" : "cursor-pointer"}
                    role={reference ? undefined : "button"}
                    tabIndex={reference ? -1 : 0}
                    onKeyDown={(event) => {
                      if (!reference && (event.key === "Enter" || event.key === " ")) {
                        event.preventDefault();
                        setSelectedRoomId(room.id);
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

                    {(room.walls ?? []).map(wall => {
                      const horizontal = wall.sideNumber % 2 === 1;
                      const startX = x + (horizontal ? wall.offset * layout.scale : (wall.sideNumber === 2 ? width : 0));
                      const startY = y + (horizontal ? (wall.sideNumber === 3 ? height : 0) : wall.offset * layout.scale);
                      return <line key={wall.id} data-testid="physical-wall-line" x1={wall.startX == null ? startX : layout.landX + wall.startX * layout.scale} y1={wall.startY == null ? startY : layout.landY + wall.startY * layout.scale}
                        x2={wall.endX == null ? startX + (horizontal ? wall.length * layout.scale : 0) : layout.landX + wall.endX * layout.scale}
                        y2={wall.endY == null ? startY + (horizontal ? 0 : wall.length * layout.scale) : layout.landY + wall.endY * layout.scale} stroke="#334155"
                        strokeWidth={Math.max(2, wall.thickness * layout.scale)}><title>{wall.name} · {wall.length} m</title></line>;
                    })}
                    {width > 35 && height > 24 ? (
                      <>
                        <text
                          x={labelX}
                          y={labelY - 11}
                          textAnchor="middle"
                          dominantBaseline="middle"
                          fontSize={13}
                          fontWeight={700}
                          fill="#1e3a8a"
                        >
                          {room.name}
                        </text>
                        <text
                          x={labelX}
                          y={labelY + 4}
                          textAnchor="middle"
                          dominantBaseline="middle"
                          fontSize={11}
                          fill="#334155"
                        >
                          {shapeLabel(room)} - {room.wallCount} {room.geometryMode === "PHYSICAL_WALLS" ? "tramos" : "paredes"}
                        </text>
                        <text
                          x={labelX}
                          y={labelY + 16}
                          textAnchor="middle"
                          dominantBaseline="middle"
                          fontSize={11}
                          fill="#334155"
                        >
                          {toSafeNumber(room.width)}m x {toSafeNumber(room.length)}m
                        </text>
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
            </svg>
          </div>

          <p className="mt-3 text-xs text-slate-500">
            La escala se calcula automáticamente según dimensiones del terreno y tamaño de canvas.
          </p>
        </div>

        <RoomEditPanel levels={data.levels} selectedRoom={selectedRoom} onUpdateRoom={handleUpdateRoom} onDeleteRoom={handleDeleteRoom} />
      </div>

      {selectedRoom && <RoomEstimationPanel key={`room-${selectedRoom.id}`} room={selectedRoom} projectId={projectId} onChanged={refreshFloorPlan} />}

      <HorizontalSurfacesPanel key={`surfaces-${projectId}`} projectId={projectId} rooms={data.rooms} levels={data.levels} surfaces={data.surfaces ?? []} selectedRoom={selectedRoom} onChanged={refreshFloorPlan} />

      <AddRoomModal key={`add-room-level-${selectedLevelId}`} open={showAddRoomModal} onClose={() => setShowAddRoomModal(false)} onSubmit={handleCreateRoom} />
    </section>
  );
}

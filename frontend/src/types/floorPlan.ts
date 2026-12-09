import type { PlanPoint } from "../utils/polygon";
export type RoomType =
  | "BEDROOM"
  | "KITCHEN"
  | "LIVING_ROOM"
  | "BATHROOM"
  | "DINING_ROOM"
  | "GARAGE"
  | "OFFICE"
  | "PATIO"
  | "OTHER";

export type RoomShapeType = "RECTANGLE" | "OPEN_AREA" | "IRREGULAR";

export interface RoomOpening {
  wallNumber: number;
  type: "DOOR" | "WINDOW";
  width: number;
  height: number;
}

export interface ProjectLevel {
  id: number;
  projectId: number;
  levelIndex: number;
  name: string;
  elevation: number | null;
  height: number | null;
  referenceElevation: boolean;
  roomCount: number;
}

export interface LevelRequest {
  name: string;
  elevation: number | null;
  height: number | null;
}

export type GeometryMode = "LEGACY" | "PHYSICAL_WALLS";
export interface WallOpeningPosition {
  id?: number;
  type: "DOOR" | "WINDOW";
  x: number; y: number; width: number; height: number;
}
export interface PhysicalWallGeometry {
  startX?: number; startY?: number; endX?: number; endY?: number;
  ownerRoomId: number; ownerRoomName: string;
  sharedRoomId: number | null; sharedRoomName: string | null;
  id: number; name: string; sideNumber: number; offset: number;
  length: number; height: number; thickness: number;
  structuralRole: "UNDETERMINED" | "PARTITION" | "LOAD_BEARING_PROPOSED";
  openings: WallOpeningPosition[];
}

export interface FloorPlanRoom {
  editRevision?: number;
  enclosure?: "UNSPECIFIED" | "OPEN" | "CLOSED";
  contour?: PlanPoint[]; area?: number | null; perimeter?: number | null;
  sides?: { number: number; x1: number; y1: number; x2: number; y2: number; length: number; interiorSign: number }[];
  geometryMode: GeometryMode;
  walls: PhysicalWallGeometry[];
  levelId: number;
  levelName: string;
  id: number;
  name: string;
  roomType: RoomType | null;
  shapeType: RoomShapeType;
  wallCount: number;
  height: number | null;
  openings: RoomOpening[];
  width: number | null;
  length: number | null;
  positionX: number | null;
  positionY: number | null;
}

export interface PlanValidation {
  status: "VALID" | "INVALID" | "INCOMPLETE"; units: string; distanceTolerance: number; checkedAt: string;
  issues: { code: string; severity: "ERROR" | "WARNING" | "PENDING"; message: string; levelId: number | null; roomIds: number[]; wallIds: number[]; surfaceIds: number[] }[];
}

export interface FloorPlanResponse {
  buildableContour?: PlanPoint[]; validation?: PlanValidation;
  surfaces: import("./horizontalSurface").HorizontalSurface[];
  projectId: number;
  projectName: string;
  landWidth: number | null;
  landLength: number | null;
  rooms: FloorPlanRoom[];
  levels: ProjectLevel[];
  selectedLevelId: number | null;
}

export interface ApiErrorResponse {
  status: number;
  error: string;
  message: string;
  path: string;
  timestamp: string;
  fieldErrors?: string[];
}

export interface RoomUpsertRequest {
  expectedRevision?: number;
  contour?: PlanPoint[]; enclosure?: "UNSPECIFIED" | "OPEN" | "CLOSED";
  geometryMode?: GeometryMode;
  levelId?: number;
  name: string;
  roomType: RoomType | null;
  shapeType: RoomShapeType;
  wallCount: number;
  height: number;
  width: number;
  length: number;
  positionX: number;
  positionY: number;
}

export interface RoomFormValues {
  contour?: PlanPoint[]; enclosure?: "UNSPECIFIED" | "OPEN" | "CLOSED";
  geometryMode: GeometryMode;
  name: string;
  roomType: RoomType;
  shapeType: RoomShapeType;
  wallCount: string;
  height: string;
  width: string;
  length: string;
  positionX: string;
  positionY: string;
}

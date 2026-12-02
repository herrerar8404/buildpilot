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

export interface FloorPlanRoom {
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

export interface FloorPlanResponse {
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

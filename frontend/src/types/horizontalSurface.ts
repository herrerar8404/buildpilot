import type { Element } from "../services/estimationService";
export type SurfaceKind = "FLOOR" | "ROOF" | "INTERFLOOR";
export type SurfaceFace = "TOP" | "BOTTOM";
export interface SurfaceBox { x: number; y: number; width: number; length: number }
export interface SurfaceHole extends SurfaceBox { id?: number; name: string }
export interface SurfaceAttachment extends SurfaceBox {
  id?: number; roomId: number; face: SurfaceFace; roomName?: string; levelId?: number; netArea?: number;
}
export interface HorizontalSurface extends SurfaceBox {
  id: number; name: string; kind: SurfaceKind; elevation: number; thickness: number;
  ownerRoomId: number; ownerRoomName: string; netArea: number; geometricVolume: number;
  holes: SurfaceHole[]; attachments: SurfaceAttachment[]; components: Element[];
}

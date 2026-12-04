export type Scope = "COUNTRY" | "REGION" | "MUNICIPALITY";
export interface Territory {
  scope: Scope; countryCode: string; country: string; region: string | null; municipality: string | null;
}
export interface ProjectLocation {
  countryCode: string | null; country: string | null; region: string | null;
  municipality: string | null; locality: string | null; address: string | null;
  latitude: number | null; longitude: number | null;
}
export interface DocumentMetadata {
  title: string; issuer: string; territory: Territory; referenceCode: string | null;
  edition: string; publicationDate: string | null; amendments: string | null;
  effectiveFrom: string | null; effectiveUntil: string | null; declaredValidity: string | null;
  sourceUrl: string | null; sourceDescription: string; storageAllowed: boolean;
  redistributionAllowed: boolean; rightsBasis: string;
}
export interface NormativeDocument {
  id: number; key: string; revisionNumber: number; metadata: DocumentMetadata;
  retrievalState: "REFERENCE_ONLY" | "STORED" | "DOWNLOAD_FAILED"; sha256: string | null;
  bytes: number; mediaType: string | null; resolvedUrl: string | null;
  retrievalError: string | null; verificationState: string; actor: string; createdAt: string;
}
export interface ProfileMetadata {
  title: string; territory: Territory; normativeEdition: string; scopeDescription: string;
  maxLevels: number; uses: string[]; capabilities: ("CM1" | "RC1" | "MX1")[];
  documentVersionIds: number[]; methodRevision: string | null; engineVersion: string | null;
  implementationRevision: string | null; implementedClauses: string[]; excludedClauses: string[];
  requiredInputs: string[]; units: string; validationReference: string | null;
}
export type ProfileState = "DRAFT" | "IN_REVIEW" | "APPROVED" | "RETIRED";
export interface NormativeProfile {
  id: number; key: string; revisionNumber: number; metadata: ProfileMetadata;
  snapshotHash: string; state: ProfileState; documents: NormativeDocument[];
  pending: string[]; actor: string; createdAt: string;
}
export interface NormativeContext {
  id: number | null; revisionNumber: number; location: ProjectLocation;
  profile: NormativeProfile | null; reason: string | null; actor: string | null; createdAt: string | null;
}
export interface ContextHistory {
  current: NormativeContext; history: NormativeContext[]; suggestion: ProjectLocation;
}
export interface Eligibility {
  eligible: boolean; profileVersionId: number | null; capability: string; reasons: string[];
}
export interface NormativeAccess {
  localAdministrationConfigured: boolean; canManageCatalog: boolean;
  professionalApprovalAvailable: boolean; allowedDownloadHosts: string[]; maxDocumentBytes: number;
}
export interface NormativeAudit {
  id: number; entityKind: string; entityId: number; action: string;
  fromState: string | null; toState: string | null; reason: string; actor: string; createdAt: string;
}
export const initialTerritory: Territory = {
  scope: "MUNICIPALITY", countryCode: "MX", country: "México", region: "Zacatecas", municipality: "Sombrerete",
};
export const profileStateLabel: Record<ProfileState, string> = {
  DRAFT: "Borrador", IN_REVIEW: "En revisión", APPROVED: "Aprobado", RETIRED: "Retirado",
};

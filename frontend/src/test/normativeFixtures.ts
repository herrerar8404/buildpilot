import type { ContextHistory, NormativeDocument, NormativeProfile } from "../types/normative";
import { initialTerritory } from "../types/normative";
export const documentFixture: NormativeDocument = { id: 7, key: "fixture", revisionNumber: 1,
  metadata: { title: "Documento fixture", issuer: "Emisor fixture", territory: initialTerritory,
    referenceCode: null, edition: "2026", publicationDate: null, amendments: null,
    effectiveFrom: null, effectiveUntil: null, declaredValidity: null, sourceUrl: "https://example.invalid/source.pdf",
    sourceDescription: "Archivo sintético de prueba", storageAllowed: true, redistributionAllowed: true, rightsBasis: "Fixture propio" },
  retrievalState: "STORED", sha256: "a".repeat(64), bytes: 20, mediaType: "application/pdf",
  resolvedUrl: null, retrievalError: null, verificationState: "UNVERIFIED", actor: "Admin", createdAt: "2026-12-04T15:00:00Z" };
export const profileFixture: NormativeProfile = { id: 8, key: "perfil-fixture", revisionNumber: 1,
  metadata: { title: "Perfil fixture", territory: initialTerritory, normativeEdition: "2026",
    scopeDescription: "Solo prueba", maxLevels: 2, uses: ["Vivienda"], capabilities: ["CM1"],
    documentVersionIds: [7], methodRevision: null, engineVersion: null, implementationRevision: null,
    implementedClauses: [], excludedClauses: [], requiredInputs: [], units: "kN, m, s", validationReference: null },
  snapshotHash: "b".repeat(64), state: "DRAFT", documents: [documentFixture], pending: ["Método sin implementar"], actor: "Admin", createdAt: "2026-12-04T15:00:00Z" };
export const contextFixture: ContextHistory = { current: { id: null, revisionNumber: 0,
  location: { countryCode: null, country: null, region: null, municipality: null, locality: null,
    address: "Dirección anterior", latitude: null, longitude: null }, profile: null, reason: null, actor: null, createdAt: null },
  history: [], suggestion: { countryCode: "MX", country: "México", region: "Zacatecas", municipality: "Sombrerete", locality: null, address: null, latitude: null, longitude: null } };

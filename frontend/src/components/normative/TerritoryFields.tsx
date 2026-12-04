import type { Territory } from "../../types/normative";
export const catalogIdentifierPattern = "[A-Za-z0-9._\\-]{1,80}";
export const fieldClass = "block w-full rounded border border-slate-300 p-2 text-sm";
export const buttonClass = "rounded border border-slate-300 px-3 py-2 text-sm disabled:opacity-50";
export function TerritoryFields({ value, onChange, prefix }: {
  value: Territory; onChange: (value: Territory) => void; prefix: string;
}) {
  return <fieldset className="grid gap-2 md:grid-cols-2"><legend>Jurisdicción {prefix}</legend>
    <label>Alcance territorial {prefix}<select className={fieldClass} value={value.scope} onChange={e => {
      const scope = e.target.value as Territory["scope"];
      onChange({ ...value, scope, region: scope === "COUNTRY" ? null : value.region,
        municipality: scope === "MUNICIPALITY" ? value.municipality : null });
    }}><option value="COUNTRY">País</option><option value="REGION">Estado/provincia</option><option value="MUNICIPALITY">Municipio</option></select></label>
    <label>Código de país {prefix}<input required pattern="[A-Z]{2}" maxLength={2} className={fieldClass} value={value.countryCode} onChange={e => onChange({ ...value, countryCode: e.target.value.toUpperCase() })} /></label>
    <label>País {prefix}<input required maxLength={120} className={fieldClass} value={value.country} onChange={e => onChange({ ...value, country: e.target.value })} /></label>
    {value.scope !== "COUNTRY" && <label>Estado/provincia {prefix}<input required maxLength={160} className={fieldClass} value={value.region ?? ""} onChange={e => onChange({ ...value, region: e.target.value || null })} /></label>}
    {value.scope === "MUNICIPALITY" && <label>Municipio {prefix}<input required maxLength={160} className={fieldClass} value={value.municipality ?? ""} onChange={e => onChange({ ...value, municipality: e.target.value || null })} /></label>}
  </fieldset>;
}

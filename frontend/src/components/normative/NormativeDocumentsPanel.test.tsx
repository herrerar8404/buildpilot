import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { NormativeDocumentsPanel } from "./NormativeDocumentsPanel";
import { documentFixture } from "../../test/normativeFixtures";
import { api } from "../../services/estimationService";
vi.mock("../../services/estimationService", () => ({ api: vi.fn(), API_BASE: "" }));
const mocked=vi.mocked(api);
beforeEach(()=>{mocked.mockReset();});
async function copy(canManage=true){const user=userEvent.setup();render(<NormativeDocumentsPanel documents={[documentFixture]} token="test-key" canManage={canManage} onSaved={async()=>{}}/>);await user.click(screen.getByRole("button",{name:/Documento fixture · fixture v1/}));if(canManage)await user.click(screen.getByRole("button",{name:"Copiar referencia a una versión nueva"}));return user;}
it("uploads actual bytes to a new documentary version and preserves its edition",async()=>{
 const user=await copy();await user.selectOptions(screen.getByLabelText("Cómo obtener el documento"),"UPLOAD");await user.upload(screen.getByLabelText("Archivo del documento (máximo 8 MiB)"),new File(["%PDF-1.7\nfixture"],"fixture.pdf",{type:"application/pdf"}));await user.type(screen.getByLabelText("Motivo de la versión documental"),"Adjunto nuevo");mocked.mockResolvedValueOnce({...documentFixture,id:10,revisionNumber:2});await user.click(screen.getByRole("button",{name:"Guardar versión documental"}));await waitFor(()=>expect(screen.getByRole("status")).toHaveTextContent("v2 guardado"));expect(mocked).toHaveBeenCalledWith("/normative/documents","POST",expect.objectContaining({expectedRevision:1,mode:"UPLOAD",contentBase64:btoa("%PDF-1.7\nfixture"),metadata:expect.objectContaining({edition:"2026"})}),{"X-Normative-Admin-Token":"test-key"});
});
it("shows failed retrieval without inventing downloadable bytes or checksum",async()=>{
 const user=await copy();await user.selectOptions(screen.getByLabelText("Cómo obtener el documento"),"DOWNLOAD");await user.type(screen.getByLabelText("Motivo de la versión documental"),"Reintento");mocked.mockResolvedValueOnce({...documentFixture,id:10,revisionNumber:2,retrievalState:"DOWNLOAD_FAILED",sha256:null,bytes:0,retrievalError:"Fuente no disponible"});await user.click(screen.getByRole("button",{name:"Guardar versión documental"}));expect(await screen.findByRole("status")).toHaveTextContent("la descarga falló");expect(screen.getByText("Fuente no disponible")).toBeVisible();expect(screen.queryByRole("button",{name:"Descargar archivo conservado"})).not.toBeInTheDocument();expect(screen.getByText(/sin archivo\/huella disponible/)).toBeVisible();
});
it("keeps catalog writes disabled without an administrator permission",async()=>{
 await copy(false);expect(screen.getByRole("button",{name:"Guardar versión documental"})).toBeDisabled();expect(screen.getByRole("button",{name:"Copiar referencia a una versión nueva"})).toBeDisabled();expect(mocked).not.toHaveBeenCalled();
});

it("uses an identifier pattern accepted by modern browser constraint validation",()=>{
 render(<NormativeDocumentsPanel documents={[]} token="" canManage={false} onSaved={async()=>{}}/>);
 const pattern=screen.getByLabelText("Identificador del documento").getAttribute("pattern")!;
 const regex=new RegExp(`^(?:${pattern})$`,"v");
 expect(regex.test("norm-2026_v1.2")).toBe(true);expect(regex.test("invalid identifier")).toBe(false);
});

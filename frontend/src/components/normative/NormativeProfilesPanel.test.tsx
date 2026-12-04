import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { NormativeProfilesPanel } from "./NormativeProfilesPanel";
import { documentFixture, profileFixture } from "../../test/normativeFixtures";
import { api } from "../../services/estimationService";
vi.mock("../../services/estimationService", () => ({ api: vi.fn(), API_BASE: "" }));
const mocked=vi.mocked(api);
beforeEach(()=>{mocked.mockReset();});
it("copies pinned document versions to a new draft without an approval action",async()=>{
 const user=userEvent.setup();render(<NormativeProfilesPanel profiles={[profileFixture]} documents={[documentFixture]} token="key" canManage onSaved={async()=>{}}/>);await user.click(screen.getByRole("button",{name:/Perfil fixture · perfil-fixture v1/}));await user.click(screen.getByRole("button",{name:"Copiar perfil a una versión nueva"}));await user.type(screen.getByLabelText("Motivo de la versión de perfil"),"Edición siguiente");mocked.mockResolvedValueOnce({...profileFixture,id:10,revisionNumber:2});await user.click(screen.getByRole("button",{name:"Guardar perfil como borrador"}));expect(await screen.findByRole("status")).toHaveTextContent("borrador");expect(mocked).toHaveBeenCalledWith("/normative/profiles","POST",expect.objectContaining({expectedRevision:1,metadata:expect.objectContaining({documentVersionIds:[7]})}),{"X-Normative-Admin-Token":"key"});expect(screen.queryByRole("button",{name:/aprobar/i})).not.toBeInTheDocument();
});
it("updates the catalog state on refresh while retaining unsaved profile edits",async()=>{
 const user=userEvent.setup();const props={profiles:[profileFixture],documents:[documentFixture],token:"key",canManage:true,onSaved:async()=>{}};const view=render(<NormativeProfilesPanel {...props}/>);await user.click(screen.getByRole("button",{name:/Perfil fixture · perfil-fixture v1/}));await user.click(screen.getByRole("button",{name:"Copiar perfil a una versión nueva"}));await user.clear(screen.getByLabelText("Nombre del perfil"));await user.type(screen.getByLabelText("Nombre del perfil"),"Borrador en edición");view.rerender(<NormativeProfilesPanel {...props} profiles={[{...profileFixture,state:"RETIRED"}]}/>);expect(await screen.findByRole("heading",{name:/Perfil fixture · v1 · Retirado/})).toBeVisible();expect(screen.getByLabelText("Nombre del perfil")).toHaveValue("Borrador en edición");expect(screen.queryByRole("button",{name:"Retirar esta versión del perfil"})).not.toBeInTheDocument();
});

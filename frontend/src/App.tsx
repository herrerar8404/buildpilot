import { AccountPage } from "./pages/AccountPage";
import { SessionGate } from "./access/SessionGate";
import { OperationsPage } from "./pages/OperationsPage";
import { RecipesPage } from "./pages/RecipesPage";
import { NormativePage } from "./pages/NormativePage";
import { StructurePage } from "./pages/StructurePage";
import { Navigate, Route, Routes } from "react-router-dom";
import { AppLayout } from "./layouts/AppLayout";
import { FloorPlanPage } from "./pages/FloorPlanPage";
import { MaterialsPage } from "./pages/MaterialsPage";
import { ProjectsDashboardPage } from "./pages/ProjectsDashboardPage";
import { QuotationsPage } from "./pages/QuotationsPage";

export default function App() {
  return (
    <SessionGate>
      <Routes>
        <Route element={<AppLayout />}>
          <Route path="/account" element={<AccountPage />} />
          <Route path="/dashboard" element={<ProjectsDashboardPage />} />
          <Route path="/floor-plan" element={<FloorPlanPage />} />
          <Route path="/floor-plan/:projectId" element={<FloorPlanPage />} />
          <Route path="/structure" element={<StructurePage />} />
          <Route path="/structure/:projectId" element={<StructurePage />} />
          <Route path="/normative" element={<NormativePage />} />
          <Route path="/operations" element={<OperationsPage />} />
          <Route path="/recipes" element={<RecipesPage />} />
          <Route path="/materials" element={<MaterialsPage />} />
          <Route path="/quotations" element={<QuotationsPage />} />
          <Route path="*" element={<Navigate to="/dashboard" replace />} />
        </Route>
      </Routes>
    </SessionGate>
  );
}

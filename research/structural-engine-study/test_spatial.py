"""Reference invariants, signed equilibrium and rejection of wrong spatial outputs."""
import json
import math
import unittest
from fractions import Fraction
from pathlib import Path
from run_study import compare
from spatial_reference import reference, solve_three

SPEC = json.loads(Path(__file__).with_name("cases.json").read_text())
CASES = {c["id"]: c for c in SPEC["cases"] if c.get("family") == "spatial_two_storey"}


class SpatialReferenceTests(unittest.TestCase):
    def test_rational_solver_pivots_and_rejects_singular_systems(self):
        matrix = [[Fraction(v) for v in row] for row in ((0, 2, 0), (1, 0, 0), (0, 0, 4))]
        self.assertEqual(solve_three(matrix, list(map(Fraction, (4, 3, 20)))), [3, 2, 5])
        with self.assertRaises(ValueError):
            solve_three([[Fraction(0)] * 3 for _ in range(3)], [Fraction(1)] * 3)

    def test_frozen_values_match_exact_arithmetic_reference(self):
        for case in CASES.values():
            actual = reference(case["inputs"])
            self.assertEqual(set(actual), set(case["expected"]))
            self.assertEqual(len(actual), 37)
            for key, value in actual.items():
                self.assertTrue(math.isclose(value, case["expected"][key], rel_tol=1e-12, abs_tol=1e-14), key)

    def test_symmetric_case_has_closed_form_shear_deflections_without_torsion(self):
        case = CASES["spatial_symmetric"]
        p, expected = case["inputs"], case["expected"]
        lower, upper = p["storeys"]
        k1 = 4 * 12 * p["E"] * p["Iz"] * lower["stiffness_scale"] / lower["height"]**3
        k2 = 4 * 12 * p["E"] * p["Iz"] * upper["stiffness_scale"] / upper["height"]**3
        self.assertAlmostEqual(expected["floor1_ux_m"], 50 / k1, places=14)
        self.assertAlmostEqual(expected["floor2_ux_m"], 50 / k1 + 30 / k2, places=14)
        for floor in (1, 2):
            self.assertEqual(expected[f"floor{floor}_uy_m"], 0)
            self.assertEqual(expected[f"floor{floor}_rz_rad"], 0)

    def test_reflection_changes_signed_x_and_torque_but_not_y(self):
        a, b = CASES["spatial_asymmetric"]["expected"], CASES["spatial_mirrored"]["expected"]
        for floor in (1, 2):
            for suffix, sign in (("ux_m", -1), ("uy_m", 1), ("rz_rad", -1)):
                self.assertAlmostEqual(a[f"floor{floor}_{suffix}"] * sign, b[f"floor{floor}_{suffix}"], places=14)
        for key, sign in (("base_fx_kN", -1), ("base_fy_kN", 1), ("base_torque_kNm", -1)):
            self.assertAlmostEqual(a[key] * sign, b[key], places=12)
        self.assertNotEqual(a["floor1_rz_rad"], 0)
        self.assertNotEqual(a["floor1_column1_ux_m"], a["floor1_column3_ux_m"])

    def test_individual_base_reactions_balance_applied_force_and_planar_torque(self):
        for case in CASES.values():
            p, r = case["inputs"], case["expected"]
            fx = sum(r[f"base_column{i}_fx_kN"] for i in range(1, 5))
            fy = sum(r[f"base_column{i}_fy_kN"] for i in range(1, 5))
            torque = sum(r[f"base_column{i}_mz_kNm"] + (c["x"] - p["diaphragm_origin"][0]) * r[f"base_column{i}_fy_kN"]
                         - (c["y"] - p["diaphragm_origin"][1]) * r[f"base_column{i}_fx_kN"]
                         for i, c in enumerate(p["columns"], 1))
            for value, component in ((fx, 0), (fy, 1), (torque, 2)):
                self.assertAlmostEqual(value + sum(load[component] for load in p["floor_loads"]), 0, places=10)

    def test_zero_missing_or_reversed_torsion_cannot_pass(self):
        case = CASES["spatial_asymmetric"]
        for change in ("zero", "missing", "reverse"):
            observed = dict(case["expected"])
            key = "floor1_rz_rad"
            if change == "missing":
                del observed[key]
            else:
                observed[key] = 0 if change == "zero" else -observed[key]
            self.assertFalse(all(compare(case, observed, 1e-7, 1e-10).values()), change)


if __name__ == "__main__":
    unittest.main()

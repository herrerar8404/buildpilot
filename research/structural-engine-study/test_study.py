"""Independent reference arithmetic and checks that prevent false-positive reports."""
import json
import math
import unittest
from pathlib import Path
from run_study import compare

SPEC = json.loads(Path(__file__).with_name("cases.json").read_text())
CASES = {case["id"]: case for case in SPEC["cases"]}

class ReferenceTests(unittest.TestCase):
    def test_axial_reference_from_force_deformation_relation(self):
        p, r = CASES["axial"]["inputs"], CASES["axial"]["expected"]
        self.assertAlmostEqual(r["u_m"], p["P"]*p["L"]/(p["E"]*p["A"]))
        self.assertEqual(r["reaction_kN"], -p["P"])

    def test_cantilever_reference_from_euler_bernoulli_and_equilibrium(self):
        p, r = CASES["cantilever"]["inputs"], CASES["cantilever"]["expected"]
        self.assertAlmostEqual(r["uy_m"], -p["P"]*p["L"]**3/(3*p["E"]*p["I"]))
        self.assertEqual(r["reaction_y_kN"], p["P"])
        self.assertEqual(r["reaction_mz_kNm"], p["P"]*p["L"])

    def test_uniform_beam_reference_from_euler_bernoulli_and_equilibrium(self):
        p, r = CASES["uniform_beam"]["inputs"], CASES["uniform_beam"]["expected"]
        self.assertAlmostEqual(r["uy_mid_m"], -5*p["w"]*p["L"]**4/(384*p["E"]*p["I"]))
        self.assertEqual(r["abs_moment_mid_kNm"], p["w"]*p["L"]**2/8)
        self.assertEqual(r["reaction_left_kN"]+r["reaction_right_kN"], p["w"]*p["L"])

    def test_two_dof_static_reference_from_storey_equilibrium(self):
        p, r = CASES["two_storey_static"]["inputs"], CASES["two_storey_static"]["expected"]
        self.assertAlmostEqual(r["u1_m"], (p["F1"]+p["F2"])/p["k1"])
        self.assertAlmostEqual(r["u2_m"], r["u1_m"]+p["F2"]/p["k2"])
        self.assertEqual(r["base_reaction_kN"], -(p["F1"]+p["F2"]))

    def test_two_dof_modal_reference_from_characteristic_polynomial(self):
        p, r = CASES["two_storey_modal"]["inputs"], CASES["two_storey_modal"]["expected"]
        # det(K-lambda*M)=m1*m2*lambda²-((k1+k2)*m2+k2*m1)*lambda+k1*k2.
        a=p["m1"]*p["m2"];b=(p["k1"]+p["k2"])*p["m2"]+p["k2"]*p["m1"];c=p["k1"]*p["k2"]
        for name, sign in (("lambda1_s2",-1),("lambda2_s2",1)):
            expected=(b+sign*math.sqrt(b*b-4*a*c))/(2*a)
            self.assertTrue(math.isclose(r[name],expected,rel_tol=1e-12))

    def test_eccentric_diaphragms_reference_from_storey_equilibrium(self):
        case = CASES["eccentric_diaphragms"]
        p, reference = case["inputs"], case["expected"]
        b = p["half_width"]
        total_x = 0.0
        total_rz = 0.0
        floor_moments = [-f * y for f, y in zip(p["load_x_kN"], p["load_y_m"])]
        for index, k in enumerate(p["spring_stiffness_kN_m"]):
            # Equal springs make the translation and torsion stiffness terms diagonal.
            total_x += sum(p["load_x_kN"][index:]) / (2 * k)
            total_rz += sum(floor_moments[index:]) / (2 * k * b**2)
            self.assertAlmostEqual(reference[f"floor{index + 1}_x_m"], total_x)
            self.assertAlmostEqual(reference[f"floor{index + 1}_rz_rad"], total_rz)

        negative = reference["base_negative_y_rx_kN"]
        positive = reference["base_positive_y_rx_kN"]
        self.assertAlmostEqual(negative + positive, -sum(p["load_x_kN"]))
        self.assertAlmostEqual(b * (negative - positive), -sum(floor_moments))
        self.assertAlmostEqual(reference["base_mz_kNm"], -sum(floor_moments))
        self.assertNotEqual(negative, positive)

    def test_wrong_or_missing_measurements_are_not_passes(self):
        case=CASES["axial"]
        self.assertFalse(all(compare(case,{"u_m":0,"reaction_kN":-100},1e-7,1e-10).values()))
        self.assertFalse(all(compare(case,{},1e-7,1e-10).values()))

    def test_non_finite_or_boolean_measurements_are_not_numbers(self):
        for value in (float("nan"),float("inf"),True):
            self.assertFalse(compare(CASES["axial"],{"u_m":value,"reaction_kN":-100},1e-7,1e-10)["u_m"])

    def test_instability_requires_recorded_failure_instead_of_a_success_flag(self):
        case=CASES["unstable"]
        self.assertFalse(all(compare(case,{"failure_detected":True},1e-7,1e-10).values()))
        self.assertFalse(all(compare(case,{"failure_detected":True,"analysis_code":0},1e-7,1e-10).values()))
        self.assertTrue(all(compare(case,{"failure_detected":True,"analysis_code":-3},1e-7,1e-10).values()))

if __name__ == "__main__":
    unittest.main()

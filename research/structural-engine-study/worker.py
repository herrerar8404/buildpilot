"""Fixed, synthetic models for internal solver evaluation. Not a production adapter."""
import json
import sys
from importlib.metadata import version
from pathlib import Path


def opensees_case(case):
    import openseespy.opensees as ops
    ops.wipe()
    if case.get("family") == "spatial_two_storey":
        from spatial_worker import run_spatial
        return run_spatial(case["inputs"])
    c, p = case["id"], case["inputs"]
    if c in ("two_storey_static", "two_storey_modal"):
        ops.model("basic", "-ndm", 1, "-ndf", 1)
        # Coincident zero-length spring nodes represent floor DOFs, not spatial building geometry.
        for n in (1, 2, 3):
            ops.node(n, 0.0)
        ops.fix(1, 1)
        for tag, k, i, j in ((1, p["k1"], 1, 2), (2, p["k2"], 2, 3)):
            ops.uniaxialMaterial("Elastic", tag, k)
            ops.element("zeroLength", tag, i, j, "-mat", tag, "-dir", 1)
        if c == "two_storey_modal":
            ops.mass(2, p["m1"])
            ops.mass(3, p["m2"])
            values = sorted(ops.eigen("-fullGenLapack", 2))
            return {"lambda1_s2": values[0], "lambda2_s2": values[1]}
        loads = [(2, [p["F1"]]), (3, [p["F2"]])]
    elif c == "axial":
        ops.model("basic", "-ndm", 1, "-ndf", 1)
        ops.node(1, 0.0)
        ops.node(2, p["L"])
        ops.fix(1, 1)
        ops.uniaxialMaterial("Elastic", 1, p["E"])
        ops.element("truss", 1, 1, 2, p["A"], 1)
        loads = [(2, [p["P"]])]
    else:
        ops.model("basic", "-ndm", 2, "-ndf", 3)
        ops.node(1, 0.0, 0.0)
        ops.node(2, p["L"] / 2 if c == "uniform_beam" else p["L"], 0.0)
        if c == "uniform_beam":
            ops.node(3, p["L"], 0.0)
            ops.fix(1, 1, 1, 0)
            ops.fix(3, 0, 1, 0)
        elif c == "cantilever":
            ops.fix(1, 1, 1, 1)
        else:
            # Only axial translation restrained: rigid-body transverse mechanism remains.
            ops.fix(1, 1, 0, 0)
        ops.geomTransf("Linear", 1)
        ops.element("elasticBeamColumn", 1, 1, 2, p["A"], p["E"], p["I"], 1)
        if c == "uniform_beam":
            ops.element("elasticBeamColumn", 2, 2, 3, p["A"], p["E"], p["I"], 1)
        loads = [] if c == "uniform_beam" else [(2, [0.0, -p["P"], 0.0])]
    ops.timeSeries("Linear", 1)
    ops.pattern("Plain", 1, 1)
    for node, values in loads:
        ops.load(node, *values)
    if c == "uniform_beam":
        ops.eleLoad("-ele", 1, 2, "-type", "-beamUniform", -p["w"])
    ops.constraints("Plain")
    ops.numberer("RCM")
    ops.system("FullGeneral")
    ops.algorithm("Linear")
    ops.integrator("LoadControl", 1.0)
    ops.analysis("Static")
    code = ops.analyze(1)
    if c == "unstable":
        if code == 0:
            raise RuntimeError("Unstable model unexpectedly solved")
        return {"failure_detected": True, "analysis_code": code}
    if code != 0:
        raise RuntimeError(f"OpenSees analysis failed: {code}")
    ops.reactions()
    if c == "axial":
        return {"u_m": ops.nodeDisp(2, 1), "reaction_kN": ops.nodeReaction(1, 1)}
    if c == "cantilever":
        return {"uy_m": ops.nodeDisp(2, 2), "reaction_y_kN": ops.nodeReaction(1, 2), "reaction_mz_kNm": ops.nodeReaction(1, 3)}
    if c == "uniform_beam":
        return {"uy_mid_m": ops.nodeDisp(2, 2), "reaction_left_kN": ops.nodeReaction(1, 2), "reaction_right_kN": ops.nodeReaction(3, 2), "abs_moment_mid_kNm": abs(ops.eleForce(1)[5])}
    return {"u1_m": ops.nodeDisp(2, 1), "u2_m": ops.nodeDisp(3, 1), "base_reaction_kN": ops.nodeReaction(1, 1)}


def pynite_case(case):
    from Pynite import FEModel3D
    c, p = case["id"], case["inputs"]
    m = FEModel3D()
    if c == "two_storey_static":
        for i in range(3):
            m.add_node(f"N{i}", i * 3.0, 0, 0)
            m.def_support(f"N{i}", i == 0, True, True, True, True, True)
        m.add_spring("K1", "N0", "N1", p["k1"])
        m.add_spring("K2", "N1", "N2", p["k2"])
        m.add_node_load("N1", "FX", p["F1"], case="D")
        m.add_node_load("N2", "FX", p["F2"], case="D")
    else:
        m.add_node("N0", 0, 0, 0)
        m.add_node("N1", p["L"], 0, 0)
        m.add_material("synthetic", p["E"], p["E"] / 2.6, 0.3, 0.0)
        m.add_section("specified", p["A"], p.get("I", 0.002), p.get("I", 0.002), 0.001)
        m.add_member("B", "N0", "N1", "synthetic", "specified")
        if c == "axial":
            m.def_support("N0", True, True, True, True, True, True)
            m.def_support("N1", False, True, True, True, True, True)
            m.add_node_load("N1", "FX", p["P"], case="D")
        elif c == "uniform_beam":
            m.def_support("N0", True, True, True, True, True, False)
            m.def_support("N1", False, True, True, True, True, False)
            m.add_member_dist_load("B", "Fy", -p["w"], -p["w"], case="D")
        elif c == "cantilever":
            m.def_support("N0", True, True, True, True, True, True)
            m.add_node_load("N1", "FY", -p["P"], case="D")
        else:
            m.def_support("N0", True, False, True, True, True, False)
            m.def_support("N1", False, False, True, True, True, False)
            m.add_node_load("N1", "FY", -p["P"], case="D")
    m.add_load_combo("D", {"D": 1.0})
    try:
        m.analyze_linear(check_stability=True)
    except Exception as exc:
        if c == "unstable" and any(token in str(exc).lower() for token in ("unstable", "singular", "instability")):
            return {"failure_detected": True, "exception": type(exc).__name__, "message": str(exc)}
        raise
    if c == "unstable":
        raise RuntimeError("Unstable model unexpectedly solved")
    if c == "axial":
        return {"u_m": m.nodes["N1"].DX["D"], "reaction_kN": m.nodes["N0"].RxnFX["D"]}
    if c == "cantilever":
        return {"uy_m": m.nodes["N1"].DY["D"], "reaction_y_kN": m.nodes["N0"].RxnFY["D"], "reaction_mz_kNm": m.nodes["N0"].RxnMZ["D"]}
    if c == "uniform_beam":
        return {"uy_mid_m": m.members["B"].deflection("dy", p["L"] / 2, "D"), "reaction_left_kN": m.nodes["N0"].RxnFY["D"], "reaction_right_kN": m.nodes["N1"].RxnFY["D"], "abs_moment_mid_kNm": abs(m.members["B"].moment("Mz", p["L"] / 2, "D"))}
    return {"u1_m": m.nodes["N1"].DX["D"], "u2_m": m.nodes["N2"].DX["D"], "base_reaction_kN": m.nodes["N0"].RxnFX["D"]}


if __name__ == "__main__":
    solver, case_id, output = sys.argv[1:]
    cases = json.loads(Path(__file__).with_name("cases.json").read_text())["cases"]
    case = next(c for c in cases if c["id"] == case_id)
    if solver not in case["solvers"]:
        raise ValueError("Unsupported solver/case combination")
    result = opensees_case(case) if solver == "opensees" else pynite_case(case)
    engine_version = version("PyNiteFEA")
    if solver == "opensees":
        import openseespy.opensees as ops
        engine_version = ops.version()
    Path(output).write_text(json.dumps({"solver": solver, "case": case_id, "package_version": version("openseespy" if solver == "opensees" else "PyNiteFEA"), "engine_version": engine_version, "result": result}, allow_nan=False))

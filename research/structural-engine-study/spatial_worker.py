"""Fixed OpenSees 3D models; deliberately independent of spatial_reference.py."""


def run_spatial(inputs):
    import openseespy.opensees as ops

    p = inputs
    ops.wipe()
    ops.model("basic", "-ndm", 3, "-ndf", 6)
    cx, cy = p["diaphragm_origin"]
    # Vertical members: local x = global Z, local y = global X, local z = global Y.
    ops.geomTransf("Linear", 1, 0.0, 1.0, 0.0)
    base_nodes = []
    for i, column in enumerate(p["columns"], 1):
        ops.node(i, column["x"], column["y"], 0.0)
        ops.fix(i, 1, 1, 1, 1, 1, 1)
        base_nodes.append(i)
    floor_nodes = []
    retained_nodes = []
    previous_nodes = base_nodes
    elevation = 0.0
    for floor, storey in enumerate(p["storeys"], 1):
        elevation += storey["height"]
        retained = 1000 + floor
        ops.node(retained, cx, cy, elevation)
        ops.fix(retained, 0, 0, 1, 1, 1, 0)
        nodes = []
        for i, column in enumerate(p["columns"], 1):
            node = floor * 100 + i
            ops.node(node, column["x"], column["y"], elevation)
            ops.fix(node, 0, 0, 1, 1, 1, 0)
            factor = column["stiffness_scale"] * storey["stiffness_scale"]
            ops.element("elasticBeamColumn", floor * 10 + i, previous_nodes[i - 1], node,
                        p["A"] * factor, p["E"], p["G"], p["J"] * factor,
                        p["Iy"] * factor, p["Iz"] * factor, 1)
            nodes.append(node)
        ops.rigidDiaphragm(3, retained, *nodes)
        floor_nodes.append(nodes)
        retained_nodes.append(retained)
        previous_nodes = nodes
    ops.timeSeries("Linear", 1)
    ops.pattern("Plain", 1, 1)
    for node, (fx, fy, mz) in zip(retained_nodes, p["floor_loads"], strict=True):
        ops.load(node, fx, fy, 0.0, 0.0, 0.0, mz)
    ops.constraints("Transformation")
    ops.numberer("RCM")
    ops.system("FullGeneral")
    ops.algorithm("Linear")
    ops.integrator("LoadControl", 1.0)
    ops.analysis("Static")
    code = ops.analyze(1)
    if code != 0:
        raise RuntimeError(f"Spatial OpenSees analysis failed: {code}")
    ops.reactions()
    result = {}
    for floor, (retained, nodes) in enumerate(zip(retained_nodes, floor_nodes, strict=True), 1):
        result.update({f"floor{floor}_ux_m": ops.nodeDisp(retained, 1),
                       f"floor{floor}_uy_m": ops.nodeDisp(retained, 2),
                       f"floor{floor}_rz_rad": ops.nodeDisp(retained, 6)})
        for i, node in enumerate(nodes, 1):
            result[f"floor{floor}_column{i}_ux_m"] = ops.nodeDisp(node, 1)
            result[f"floor{floor}_column{i}_uy_m"] = ops.nodeDisp(node, 2)
    fx_sum, fy_sum, torque = 0.0, 0.0, 0.0
    for i, (node, column) in enumerate(zip(base_nodes, p["columns"], strict=True), 1):
        fx, fy, mz = ops.nodeReaction(node, 1), ops.nodeReaction(node, 2), ops.nodeReaction(node, 6)
        result.update({f"base_column{i}_fx_kN": fx, f"base_column{i}_fy_kN": fy,
                       f"base_column{i}_mz_kNm": mz})
        fx_sum += fx
        fy_sum += fy
        torque += mz + (column["x"] - cx) * fy - (column["y"] - cy) * fx
    result.update(base_fx_kN=fx_sum, base_fy_kN=fy_sum, base_torque_kNm=torque)
    return result

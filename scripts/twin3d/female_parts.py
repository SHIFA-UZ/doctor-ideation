"""Reads the two sources of the female figure into two files of plain arrays.

usage: female_parts.py <bodyparts3d 4.0 obj dir> <release 3.0 dir> <hra united female .glb> <out dir>
Writes <out>/bp.pkl (element id -> vertices in millimetres, faces), <out>/bounds.json (for classify.py) and
<out>/hra.pkl (HRA node name -> vertices in metres with the node's placement applied, faces).
"""
import json, os, pickle, sys
import numpy as np, trimesh

OBJ, V3, GLB, OUT = sys.argv[1:5]

def load(path):
    v, f = [], []
    for l in open(path, errors="replace"):
        if l.startswith("v "):
            v.append(l.split()[1:4])
        elif l.startswith("f "):
            f.append([p.split("/")[0] for p in l.split()[1:4]])
    return np.asarray(v, dtype=np.float64), np.asarray(f, dtype=np.int64) - 1

parts, bounds = {}, {}
for d in (OBJ, V3):
    for n in sorted(os.listdir(d)):
        if n.endswith(".obj"):
            v, f = load(f"{d}/{n}")
            if len(v):
                parts[n[:-4]] = (v, f)
                if d == OBJ:
                    bounds[n[:-4]] = list(v.min(0)) + list(v.max(0))
pickle.dump(parts, open(f"{OUT}/bp.pkl", "wb"))
json.dump(bounds, open(f"{OUT}/bounds.json", "w"))

scene = trimesh.load(GLB, process=False)
hra = {}
for name in scene.graph.nodes_geometry:
    placed, geometry = scene.graph[name]
    m = scene.geometry[geometry]
    hra[name] = (np.asarray(trimesh.transform_points(m.vertices, placed)), np.asarray(m.faces))
pickle.dump(hra, open(f"{OUT}/hra.pkl", "wb"))
print(len(parts), "BodyParts3D elements,", len(hra), "HRA parts")

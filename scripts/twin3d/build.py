"""Builds one GLB per twin view from BodyParts3D elements: one named mesh per body group.

usage: build.py <obj dir> <classes.json> <out dir> <release 3.0 dir>
Release 4.0 has no lung surfaces and no rectus abdominis; those come from release 3.0 (same body, same coordinates).
"""
import collections, json, re, sys
import numpy as np, trimesh, fast_simplification
from scipy.spatial import cKDTree

OBJ, CLASSES, OUT, V3 = sys.argv[1:5]
d = json.load(open(CLASSES))
groups, names = d["groups"], d["names"]
CAP = {"skeleton": 30000, "organs": 26000, "muscles": 30000, "vessels": 34000}
EXTRA = {"LIMB_VESSELS": 70000, "ABDOMINAL_VESSELS": 50000, "REST": 30000, "BRAIN_NERVES": 40000, "RIBS_STERNUM": 40000,
         "SPINE": 40000, "SKULL": 36000, "MUSCLES_HEAD_NECK": 36000}

def load(e):
    v, f = [], []
    for l in open(f"{V3}/{e}.obj" if e.startswith("FMA") else f"{OBJ}/{e}.obj", errors="replace"):
        if l.startswith("v "):
            v.append(l.split()[1:4])
        elif l.startswith("f "):
            f.append([p.split("/")[0] for p in l.split()[1:4]])
    v = np.asarray(v, dtype=np.float64)
    return v, np.asarray(f, dtype=np.int64) - 1

def thin(v, f, target):
    if len(f) <= max(target, 40):
        return v, f
    try:
        v2, f2 = fast_simplification.simplify(v.astype(np.float32), f.astype(np.int32), target_count=int(max(target, 40)))
        return np.asarray(v2, dtype=np.float64), np.asarray(f2, dtype=np.int64)
    except Exception as err:  # keep the part as it is rather than lose it
        print("  not thinned", err)
        return v, f

def to_scene(v):  # millimetres, z up, front at -y  ->  metres, y up, front at +z
    return np.stack([v[:, 0], v[:, 2], -v[:, 1]], axis=1) / 1000.0

def join(parts):
    vs, fs, n = [], [], 0
    for v, f in parts:
        vs.append(v); fs.append(f + n); n += len(v)
    return np.concatenate(vs), np.concatenate(fs)

by = collections.defaultdict(list)
for e, ps in groups.items():
    for view, g in ps:
        by[(view, g)].append(e)
for e in ("FMA7333", "FMA7337", "FMA7370", "FMA7371", "FMA7383"):
    by[("organs", "LUNGS")].append(e); names[e] = "lobe of lung"
for e in ("FMA13377", "FMA13378"):
    by[("muscles", "MUSCLES_ABDOMEN")].append(e); names[e] = "rectus abdominis"
cache = {}
def raw(e):
    if e not in cache:
        cache[e] = load(e)
    return cache[e]

report = {}
bone_points, bone_labels = [], []
SKIN_OF = {"SKULL": 0, "TEETH_MOUTH": 0, "SHOULDER_ARM": 1, "WRIST_HAND": 1, "RIBS_STERNUM": 2, "SPINE": 2, "PELVIS_HIP": 2,
           "THIGH_KNEE_SHIN": 3, "ANKLE_FOOT": 3}
for view in ("skeleton", "organs", "muscles", "vessels"):
    scene = trimesh.Scene()
    for (v_, g), es in sorted(by.items()):
        if v_ != view:
            continue
        total = sum(len(raw(e)[1]) for e in es)
        ratio = min(1.0, EXTRA.get(g, CAP[view]) / total)
        parts = []
        for e in es:
            v, f = raw(e)
            v, f = thin(v, f, len(f) * ratio)
            parts.append((v, f))
            if view == "skeleton" and "tooth" not in names[e]:
                lab = SKIN_OF[g]
                n = names[e]
                if re.search(r"cervical vertebra|atlas|axis", n):
                    lab = 0
                if re.search(r"clavicle|scapula", n):
                    lab = 2
                pts = v[:: max(1, len(v) // 400)]
                if "femur" in n:
                    pts = pts[pts[:, 2] < 800]
                if "humerus" in n:
                    pts = pts[pts[:, 2] < 1290]
                bone_points.append(pts); bone_labels.append(np.full(len(pts), lab))
        v, f = join(parts)
        scene.add_geometry(trimesh.Trimesh(to_scene(v), f, process=False), node_name=g, geom_name=g)
        report[f"{view}/{g}"] = [len(es), total, len(f)]
    scene.export(f"{OUT}/{view}.raw.glb")
    cache.clear()

# skin: one mesh in the source, cut into the four skin areas by the nearest bone
(e,) = by[("skin", "SKIN")]
v, f = raw(e)
v, f = thin(v, f, 44000)
tree = cKDTree(np.concatenate(bone_points))
labels = np.concatenate(bone_labels)[tree.query(v[f].mean(axis=1))[1]]
scene = trimesh.Scene()
for i, g in enumerate(("SKIN_HEAD_NECK", "SKIN_ARMS", "SKIN_TRUNK", "SKIN_LEGS")):
    m = trimesh.Trimesh(to_scene(v), f[labels == i], process=False)
    m.remove_unreferenced_vertices()
    scene.add_geometry(m, node_name=g, geom_name=g)
    report[f"skin/{g}"] = [1, int((labels == i).sum()), len(m.faces)]
scene.export(f"{OUT}/skin.raw.glb")
json.dump(report, open(f"{OUT}/report.json", "w"), indent=1)
for k, r in report.items():
    print(k, r)

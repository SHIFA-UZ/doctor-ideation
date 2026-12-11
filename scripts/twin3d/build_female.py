"""Builds the female figure's GLB per twin view: BodyParts3D posed into the HRA female body, plus HRA's female parts.

usage: build_female.py <hra parts .pkl> <bodyparts3d parts .pkl> <classes.json> <pose.json> <out dir>
"""
import collections, json, pickle, re, sys
import numpy as np, trimesh, fast_simplification
from scipy.spatial import cKDTree
from pose_female import Bodies, Pose, S, SEGMENTS

HRA, BP, CLASSES, POSE, OUT = sys.argv[1:6]
B = Bodies(pickle.load(open(HRA, "rb")), pickle.load(open(BP, "rb")), json.load(open(CLASSES)))
pose = Pose(json.load(open(POSE)))
groups, names = B.groups, B.names
CAP = {"skeleton": 30000, "organs": 26000, "muscles": 30000, "vessels": 34000}
EXTRA = {"LIMB_VESSELS": 70000, "ABDOMINAL_VESSELS": 50000, "REST": 30000, "BRAIN_NERVES": 40000, "RIBS_STERNUM": 40000,
         "SPINE": 40000, "SKULL": 36000, "MUSCLES_HEAD_NECK": 36000, "BREAST": 30000, "REPRODUCTIVE": 30000}
MALE = r"penis|testi|prostate|seminal|deferent|epididymis|^urethra$|^urinary bladder$"
# HRA's female parts: twin view, place, and the names that belong to it
FEMALE = [
    ("organs", "REPRODUCTIVE", r"VH_F_((anterior_wall|posterior_wall|body|fundus)_of_uterus|cornua|lower_uterine_segment|cervix|"
                               r"(external|internal)_cervical_os|cervicovaginal_junction|vagina|(left|right)_ovary|"
                               r"(ampulla|fibria)_of_uterine_tube_[LR]|isthmus_of_fallopian_tube_[LR]|uterine_tube_infundibulum_[LR]|"
                               r"abdominal_ostium_of_uterine_tube|(left|right)_round_ligament_of_uterus|ovarian_ligament_[LR]|"
                               r"suspensory_ligament_of_ovary_[LR])"),
    ("organs", "BREAST", r"VH_F_(fat|areola|areolar_tubercles|nipple|mammary_lobes|main_lactiferous_ducts|main_lactiferous_sinuses)_[LR]"),
    ("organs", "KIDNEYS_URINARY", r"VH_F_(fundus_of_urinary_bladder_(base|dome)|urinary_bladder_neck_smooth_muscle|trigone_of_urinary_bladder|"
                                  r"ureteral_orifice_[LR])"),
    ("vessels", "PELVIC_VESSELS", r"VH_F_(left|right)_uterine_(artery|vein)"),
]
LIMBS = {"MUSCLES_SHOULDER": "arm", "MUSCLES_UPPER_ARM": "arm", "MUSCLES_FOREARM_HAND": "arm", "MUSCLES_CHEST": "arm", "MUSCLES_BACK": "arm",
         "MUSCLES_HIP": "leg", "MUSCLES_THIGH": "leg", "MUSCLES_LOWER_LEG": "leg"}

def thin(v, f, target):
    if len(f) <= max(target, 40):
        return v, f
    try:
        v2, f2 = fast_simplification.simplify(v.astype(np.float32), f.astype(np.int32), target_count=int(max(target, 40)))
        return np.asarray(v2, dtype=np.float64), np.asarray(f2, dtype=np.int64)
    except Exception as err:  # keep the part as it is rather than lose it
        print("  not thinned", err)
        return v, f

def weld(v, f):  # HRA's meshes repeat a point for every face; thinning needs them joined
    m = trimesh.Trimesh(v, f, process=False)
    m.merge_vertices(merge_tex=True, merge_norm=True)
    return np.asarray(m.vertices, dtype=np.float64), np.asarray(m.faces, dtype=np.int64)

def join(parts):
    vs, fs, n = [], [], 0
    for v, f in parts:
        vs.append(v); fs.append(f + n); n += len(v)
    return np.concatenate(vs), np.concatenate(fs)

# bone points of every segment, in the unposed body: a soft part moves with the bones it lies at
seg_points = collections.defaultdict(list)
for e in B.skeleton():
    v = S(B.bp[e][0])
    seg_points[B.segment_of_bone(e)].append(v[:: max(1, len(v) // 300)])
trees = {s: cKDTree(np.concatenate(seg_points[s])) for s in SEGMENTS}

def weights(v, family):
    """Each point's share of every segment: nearer bones count more. family: None (trunk only), 'arm', 'leg' or 'any'."""
    w = np.zeros((len(v), len(SEGMENTS)))
    if family is None:
        w[:, 0] = 1
        return w
    d = np.stack([trees[s].query(v)[0] for s in SEGMENTS], 1)
    allowed = np.array([s == "trunk" or family == "any" or s.startswith(family) or (family == "arm" and s.startswith("fore")) for s in SEGMENTS])
    left = v[:, 0] > 0
    for i, s in enumerate(SEGMENTS):
        if s != "trunk":
            side_ok = left if s.endswith("_L") else ~left
            w[:, i] = np.where(side_ok & allowed[i], 1.0 / (d[:, i] + 0.004) ** 4, 0)
        else:
            w[:, i] = 1.0 / (d[:, i] + 0.004) ** 4
    return w / w.sum(1, keepdims=True)

def family_of(view, g, v):
    if view == "organs":
        return None
    if view == "muscles":
        return LIMBS.get(g)
    if g in ("LIMB_VESSELS", "REST", "PELVIC_VESSELS", "NECK_VESSELS"):
        # the limb whose bones most of the vessel lies nearest to
        d = np.stack([trees[s].query(v[:: max(1, len(v) // 60)])[0] for s in SEGMENTS], 1).argmin(1)
        votes = collections.Counter(SEGMENTS[i].split("_")[0] for i in d)
        limb = max((k for k in votes if k != "trunk"), key=lambda k: votes[k], default=None)
        return None if limb is None else "arm" if limb in ("arm", "fore") else "leg"
    return None

by = collections.defaultdict(list)
for e, ps in groups.items():
    if re.search(MALE, names[e]):
        continue
    for view, g in ps:
        by[(view, g)].append(e)
for e in ("FMA7333", "FMA7337", "FMA7370", "FMA7371", "FMA7383"):
    by[("organs", "LUNGS")].append(e); names[e] = "lobe of lung"
for e in ("FMA13377", "FMA13378"):
    by[("muscles", "MUSCLES_ABDOMEN")].append(e); names[e] = "rectus abdominis"
hra_by = collections.defaultdict(list)
for view, g, pattern in FEMALE:
    hra_by[(view, g)] = [n for n in B.h if re.fullmatch(pattern, n)]
    assert hra_by[(view, g)], pattern

report = {}
bone_points, bone_labels = [], []
SKIN_OF = {"SKULL": 0, "TEETH_MOUTH": 0, "SHOULDER_ARM": 1, "WRIST_HAND": 1, "RIBS_STERNUM": 2, "SPINE": 2, "PELVIS_HIP": 2,
           "THIGH_KNEE_SHIN": 3, "ANKLE_FOOT": 3}
for view in ("skeleton", "organs", "muscles", "vessels"):
    scene = trimesh.Scene()
    for key in sorted(set(by) | set(hra_by)):
        v_, g = key
        if v_ != view:
            continue
        es, hs = by.get(key, []), hra_by.get(key, [])
        total = sum(len(B.bp[e][1]) for e in es) + sum(len(B.h[n][1]) for n in hs)
        ratio = min(1.0, EXTRA.get(g, CAP[view]) / total)
        parts = []
        for e in es:
            v, f = B.bp[e]
            v, f = thin(v, f, len(f) * ratio)
            v = S(v)
            if view == "skeleton":
                p = pose.segment(B.segment_of_bone(e), v)
                if "tooth" not in names[e]:
                    lab = SKIN_OF[g]
                    n = names[e]
                    if re.search(r"cervical vertebra|atlas|axis", n):
                        lab = 0
                    if re.search(r"clavicle|scapula", n):
                        lab = 2
                    keep = np.ones(len(v), bool)
                    if "femur" in n:
                        keep = v[:, 1] < 0.8
                    if "humerus" in n:
                        keep = v[:, 1] < 1.29
                    pts = p[keep][:: max(1, len(v) // 400)]
                    bone_points.append(pts); bone_labels.append(np.full(len(pts), lab))
            else:
                p = pose.blend(v, weights(v, family_of(view, g, v)))
            parts.append((p, f))
        for n in hs:
            v, f = weld(*B.h[n])
            parts.append(thin(v, f, len(f) * ratio))
        v, f = join(parts)
        scene.add_geometry(trimesh.Trimesh(v, f, process=False), node_name=g, geom_name=g)
        report[f"{view}/{g}"] = [len(es) + len(hs), total, len(f)]
    scene.export(f"{OUT}/{view}.raw.glb")

# skin: the female skin, cut into the four skin areas by the nearest bone of the posed skeleton
v, f = weld(*B.h["VH_F_skin"])
v, f = thin(v, f, 44000)
tree = cKDTree(np.concatenate(bone_points))
labels = np.concatenate(bone_labels)[tree.query(v[f].mean(axis=1))[1]]
scene = trimesh.Scene()
for i, g in enumerate(("SKIN_HEAD_NECK", "SKIN_ARMS", "SKIN_TRUNK", "SKIN_LEGS")):
    m = trimesh.Trimesh(v, f[labels == i], process=False)
    m.remove_unreferenced_vertices()
    scene.add_geometry(m, node_name=g, geom_name=g)
    report[f"skin/{g}"] = [1, int((labels == i).sum()), len(m.faces)]
scene.export(f"{OUT}/skin.raw.glb")
json.dump(report, open(f"{OUT}/report.json", "w"), indent=1)
for k, r in report.items():
    print(k, r)

"""Poses the BodyParts3D body (a man, arms down) into the HRA female body (arms and legs apart).

The trunk and head follow the female spine: width scaled, height mapped vertebra by vertebra, depth shifted with the
spine's curve. Each limb is a rigid segment turned about its joint; soft parts blend between the segments' moves.
"""
import pickle, json, re, numpy as np, trimesh
from scipy.spatial import cKDTree
from scipy.spatial.transform import Rotation as R

def S(v):  # BodyParts3D millimetres, z up, front at -y  ->  metres, y up, front at +z
    return np.stack([v[:, 0], v[:, 2], -v[:, 1]], 1) / 1000.0

ORD = ["first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth"]
SPINE = [("atlas", "cervical_vertebra_1$"), ("axis", "cervical_vertebra_2$")]
SPINE += [(f"{ORD[i-1]} cervical vertebra", f"cervical_vertebra_{i}$") for i in range(3, 8)]
SPINE += [(f"{ORD[i-1]} thoracic vertebra", f"thoracic_vertebra_{i}$") for i in range(1, 13)]
SPINE += [(f"{ORD[i-1]} lumbar vertebra", f"lumbar_vertebra_{i}$") for i in range(1, 6)]
SPINE += [("sacrum", "VH_F_sacrum")]
SEGMENTS = ["trunk", "leg_L", "leg_R", "arm_L", "fore_L", "arm_R", "fore_R"]

def top(v, q=96): return v[v[:, 1] > np.percentile(v[:, 1], q)]
def bottom(v, q=4): return v[v[:, 1] < np.percentile(v[:, 1], q)]

class Bodies:
    def __init__(self, hra, bp, classes):
        self.h, self.bp = hra, bp
        self.names, self.groups = classes["names"], classes["groups"]
        v, f = hra["VH_F_skin"]
        self.skin = trimesh.Trimesh(v, f, process=False)
        self.tree = cKDTree(self.skin.vertices); self.nrm = self.skin.vertex_normals
    def ids(self, pattern): return [e for e, n in self.names.items() if re.fullmatch(pattern, n)]
    def b(self, pattern): return np.concatenate([S(self.bp[e][0]) for e in self.ids(pattern)])
    def hra(self, pattern): return np.concatenate([self.h[n][0] for n in self.h if re.search(pattern, n)])
    def depth(self, p):  # how deep a point lies under the female skin (negative: outside)
        d, i = self.tree.query(p)
        return -np.einsum("ij,ij->i", p - self.skin.vertices[i], self.nrm[i])
    def segment_of_bone(self, e):
        n = self.names[e]; side = "L" if S(self.bp[e][0])[:, 0].mean() > 0 else "R"
        g = self.groups[e][0][1]
        if re.search(r"femur|patella|tibia|fibula", n) or g == "ANKLE_FOOT": return "leg_" + side
        if "humerus" in n: return "arm_" + side
        if re.search(r"radius|ulna", n) or g == "WRIST_HAND": return "fore_" + side
        return "trunk"
    def skeleton(self): return [e for e, ps in self.groups.items() if ps and ps[0][0] == "skeleton"]

class Pose:
    def __init__(self, d): self.d = d
    def trunk(self, p):
        d = self.d
        y = np.interp(p[:, 1], d["ya"], d["yb"])
        lo, hi = p[:, 1] < d["ya"][0], p[:, 1] > d["ya"][-1]
        y[lo] = d["yb"][0] + (p[lo, 1] - d["ya"][0]) * d["sy"]; y[hi] = d["yb"][-1] + (p[hi, 1] - d["ya"][-1]) * d["sy"]
        z = d["sz"] * p[:, 2] + np.interp(p[:, 1], d["ya"], d["zg"])
        return np.stack([d["sx"] * p[:, 0] + d["tx"], y, z], 1)
    def segment(self, name, p):
        if name == "trunk": return self.trunk(p)
        j = self.d["joints"][name]
        c = np.array(j["centre"])
        parent = j.get("parent", "trunk")
        to = self.segment(parent, c[None])[0] + np.array(j.get("move", [0, 0, 0]))
        return R.from_rotvec(j["rotvec"]).apply((p - c) * j["scale"]) + to
    def blend(self, p, weights):  # weights: (n, 7) rows summing to 1
        out = np.zeros_like(p)
        for i, s in enumerate(SEGMENTS):
            m = weights[:, i] > 0
            if m.any(): out[m] += weights[m, i, None] * self.segment(s, p[m])
        return out

def fit(B):
    """The pose that lays BodyParts3D's bones on the female ones and its arms inside the female skin."""
    A = np.array([B.b(p).mean(0) for p, _ in SPINE]); H = np.array([B.hra(q).mean(0) for _, q in SPINE])
    # width: left and right kidneys, and the heads of the thigh bones
    r1 = (B.hra("kidney_capsule_L").mean(0)[0] - B.hra("kidney_capsule_R").mean(0)[0]) / (B.b("left kidney").mean(0)[0] - B.b("right kidney").mean(0)[0])
    r2 = (top(B.hra("VH_F_femur_L")).mean(0)[0] - top(B.hra("VH_F_femur_R")).mean(0)[0]) / (top(B.b("left femur")).mean(0)[0] - top(B.b("right femur")).mean(0)[0])
    sx = (r1 + r2) / 2
    # depth: breastbone to spine
    st_a, st_h = B.b("body of sternum").mean(0), B.hra("VH_F_sternum").mean(0)
    k = np.argmin(np.abs(A[:, 1] - st_a[1])); kh = np.argmin(np.abs(H[:, 1] - st_h[1]))
    sz = (st_h[2] - H[kh, 2]) / (st_a[2] - A[k, 2])
    # height: the vertebrae, then the hip joints and the top of the head
    hip_a = (top(B.b("left femur")).mean(0) + top(B.b("right femur")).mean(0)) / 2
    hip_h = (top(B.hra("VH_F_femur_L")).mean(0) + top(B.hra("VH_F_femur_R")).mean(0)) / 2
    skin_a = B.b("skin")
    ya = list(A[:, 1]) + [hip_a[1], skin_a[:, 1].max()]; yb = list(H[:, 1]) + [hip_h[1], B.skin.vertices[:, 1].max()]
    zg = list(H[:, 2] - sz * A[:, 2]) + [hip_h[2] - sz * hip_a[2], H[0, 2] - sz * A[0, 2]]
    o = np.argsort(ya); ya, yb, zg = np.array(ya)[o], np.array(yb)[o], np.array(zg)[o]
    assert (np.diff(yb) > 0).all(), "landmarks out of order"
    sy = (yb[-1] - yb[0]) / (ya[-1] - ya[0])
    d = {"sx": float(sx), "tx": float(H[:, 0].mean() - sx * A[:, 0].mean()), "sy": float(sy), "sz": float(sz),
         "ya": ya.tolist(), "yb": yb.tolist(), "zg": zg.tolist(), "joints": {}}
    pose = Pose(d)
    print(f"trunk: width x{sx:.3f} (kidneys {r1:.3f}, hips {r2:.3f}), height x{sy:.3f}, depth x{sz:.3f}")
    for side, x in (("left", "L"), ("right", "R")):
        fem, tib = B.b(f"{side} femur"), B.b(f"{side} tibia")
        hf, ht = B.hra(f"VH_F_femur_{x}"), B.hra(f"VH_F_tibia_{x}")
        c = top(fem).mean(0); target = top(hf).mean(0)
        a = bottom(tib).mean(0) - c; b = bottom(ht).mean(0) - target
        r, _ = R.align_vectors([b / np.linalg.norm(b)], [a / np.linalg.norm(a)])
        d["joints"]["leg_" + x] = {"centre": c.tolist(), "rotvec": r.as_rotvec().tolist(), "scale": float(np.linalg.norm(b) / np.linalg.norm(a)),
                                   "move": (target - pose.trunk(c[None])[0]).tolist()}
        print(f"leg {x}: turned {np.degrees(np.linalg.norm(r.as_rotvec())):.1f} deg, length x{d['joints']['leg_'+x]['scale']:.3f}, hip moved {np.round((target - pose.trunk(c[None])[0])*1000)} mm")
    score = lambda p: np.clip(B.depth(p), -0.02, 0.012).mean()
    for side, x, sgn in (("left", "L", 1), ("right", "R", -1)):
        hum = B.b(f"{side} humerus")[::7]; fore = B.b(f"{side} (radius|ulna)")[::7]
        hand = np.concatenate([S(B.bp[e][0]) for e in B.skeleton() if B.segment_of_bone(e) == "fore_" + x and B.groups[e][0][1] == "WRIST_HAND"])[::9]
        c = top(hum, 93).mean(0); el = bottom(hum).mean(0)
        ja = d["joints"]["arm_" + x] = {"centre": c.tolist(), "rotvec": [0, 0, 0], "scale": d["sy"], "move": [0, 0, 0]}
        jf = d["joints"]["fore_" + x] = {"centre": el.tolist(), "rotvec": [0, 0, 0], "scale": d["sy"], "parent": "arm_" + x}
        # the female arm's centre line: the skin beyond the trunk, cut in slices along its own axis
        sv = B.skin.vertices; c_t = pose.trunk(c[None])[0]
        arm = sv[(sgn * sv[:, 0] > sgn * c_t[0] + 0.02) & (sv[:, 1] < c_t[1] - 0.03)]
        u = np.linalg.svd(arm - arm.mean(0), full_matrices=False)[2][0]; u = -u if u[1] > 0 else u
        t = (arm - arm.mean(0)) @ u
        cuts = np.linspace(np.percentile(t, 2), np.percentile(t, 80), 9)
        mids = np.array([arm[(t >= lo) & (t < hi)].mean(0) for lo, hi in zip(cuts[:-1], cuts[1:])])
        line = np.linalg.svd(mids - mids.mean(0), full_matrices=False)[2][0]; line = -line if line[1] > 0 else line
        tip_skin = ((arm - c_t) @ line).max()
        all_arm = np.concatenate([hum, fore, hand])
        wrist = bottom(fore).mean(0); axis = (wrist - c) / np.linalg.norm(wrist - c)
        r, _ = R.align_vectors([line], [axis])
        off = (mids.mean(0) - c_t) - ((mids.mean(0) - c_t) @ line) * line  # the line's distance from the shoulder joint
        off = off * min(1.0, 0.03 / np.linalg.norm(off))
        sc = (tip_skin - 0.012) / ((all_arm - c) @ axis).max()
        ja["rotvec"] = r.as_rotvec().tolist(); ja["scale"] = jf["scale"] = float(sc); ja["move"] = off.tolist()
        print(f"arm {x}: axis turned {np.degrees(np.linalg.norm(r.as_rotvec())):.1f} deg, size x{sc:.3f}, joint moved {np.round(off * 1000)} mm")
        best2 = (-1,)
        fh = np.concatenate([fore, hand])
        for ab2 in range(-12, 13, 3):
            for fl2 in range(-9, 40, 3):
                for tw in range(-40, 41, 20):
                    jf["rotvec"] = R.from_euler("zxy", [sgn * ab2, -fl2, sgn * tw], degrees=True).as_rotvec().tolist()
                    t = score(pose.segment("fore_" + x, fh))
                    if t > best2[0]: best2 = (t, ab2, fl2, tw)
        _, ab2, fl2, tw = best2
        jf["rotvec"] = R.from_euler("zxy", [sgn * ab2, -fl2, sgn * tw], degrees=True).as_rotvec().tolist()
        inside = (B.depth(pose.segment("fore_" + x, fh)) > 0).mean()
        print(f"  elbow {ab2}/{fl2}, twist {tw}; forearm and hand bones under the skin: {inside:.0%}")
    return d

if __name__ == "__main__":  # usage: pose_female.py <hra.pkl> <bp.pkl> <classes.json> <pose.json>
    import sys
    B = Bodies(pickle.load(open(sys.argv[1], "rb")), pickle.load(open(sys.argv[2], "rb")), json.load(open(sys.argv[3])))
    d = fit(B)
    json.dump(d, open(sys.argv[4], "w"), indent=1)
    pose = Pose(d)
    points = np.concatenate([pose.segment(B.segment_of_bone(e), S(B.bp[e][0]))[::5] for e in B.skeleton()])
    print(f"bone points under the female skin: {(B.depth(points) > 0).mean():.1%}")

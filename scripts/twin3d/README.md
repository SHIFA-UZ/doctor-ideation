# The twin's 3D body (TWIN-06)

What is in `composeApp/src/commonMain/composeResources/files/twin3d` and how to make it again.

## Model files (`organs.glb`, `skeleton.glb`, `muscles.glb`, `vessels.glb`, `skin.glb`)

Source: BodyParts3D, © The Database Center for Life Science, licensed under CC Attribution 4.0 International
(https://dbarchive.biosciencedbc.jp/en/bodyparts3d/lic.html).

1. From `https://dbarchive.biosciencedbc.jp/data/bodyparts3d/LATEST/` take `isa_BP3D_4.0_obj_99.zip` (unpack it),
   `isa_element_parts.txt` and `partof_element_parts.txt` into one folder (`SRC`).
2. From `https://dbarchive.biosciencedbc.jp/data/bodyparts3d/20110915/BodyParts3D_3.0_obj_95.zip` take
   `FMA7333`, `FMA7337`, `FMA7370`, `FMA7371`, `FMA7383` (lung lobes) and `FMA13377`, `FMA13378` (rectus abdominis)
   as `.obj` into a second folder (`V3`): release 4.0 has neither.
3. Write the bounds of every part (the `Bounds(mm)` line of each `.obj`) into `bounds.json` as
   `{"FJ1234": [x0, y0, z0, x1, y1, z1]}`.
4. `python3 classify.py SRC bounds.json classes.json` sorts the parts into the twin's views and places.
5. `pip install numpy scipy trimesh fast-simplification`, then
   `python3 build.py SRC/isa_BP3D_4.0_obj_99 classes.json OUT V3` writes `OUT/<view>.raw.glb`.
6. `npx @gltf-transform/cli optimize OUT/<view>.raw.glb <view>.glb --compress meshopt --simplify false --flatten false
   --join false --instance false --palette false --prune false --texture-compress false` for each view.

Each mesh of a file is named by the twin's place (`BodyRegion.key`); `REST` is context that can't be chosen.
`TwinBody3dTest` checks the names against the app.

## The female body (`female/*.glb`, TWIN-09)

Sources: the BodyParts3D files above, and the Human Reference Atlas 3D reference organs of the Visible Human Female,
Kristen Browne and Heidi Schlehlein, HuBMAP, licensed under CC Attribution 4.0 International
(`https://cdn.humanatlas.io/digital-objects/ref-organ/united-female/v1.8/assets/3d-vh-f-united.glb`, 320 MB).

1. `python3 female_parts.py SRC/isa_BP3D_4.0_obj_99 V3 3d-vh-f-united.glb WORK` reads both sources into
   `WORK/bp.pkl`, `WORK/hra.pkl` and `WORK/bounds.json`.
2. `python3 classify.py SRC WORK/bounds.json WORK/classes.json` as above.
3. `python3 pose_female.py WORK/hra.pkl WORK/bp.pkl WORK/classes.json WORK/pose.json` finds the pose that lays
   BodyParts3D's bones on the female ones and its arms inside the female skin, and prints how well it fits.
4. `python3 build_female.py WORK/hra.pkl WORK/bp.pkl WORK/classes.json WORK/pose.json OUT` writes
   `OUT/<view>.raw.glb`: BodyParts3D posed, without the male parts, plus HRA's skin, uterus, vagina, ovaries, tubes,
   breasts, bladder and uterine vessels (the `FEMALE` list in the script).
5. Compress each view as in step 6 above into `female/<view>.glb`.

## Viewer (`twin3d.js`)

`npm install three@0.170.0 esbuild`, then
`npx esbuild viewer.js --bundle --minify --format=iife --global-name=ShifaTwin3D --target=es2019 --outfile=twin3d.js`.

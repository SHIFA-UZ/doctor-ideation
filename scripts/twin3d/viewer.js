// Shifa patient twin: live 3D body. One instance draws one body; the host app
// hands it the model files and the state (view, group statuses, selection).
import {
  AmbientLight, Box3, Color, DirectionalLight, HemisphereLight, MeshStandardMaterial, PerspectiveCamera, Raycaster, Scene,
  Vector2, Vector3, WebGLRenderer, DoubleSide, FrontSide,
} from 'three';
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import { MeshoptDecoder } from 'three/examples/jsm/libs/meshopt_decoder.module.js';

const VIEWS = ['organs', 'skeleton', 'muscles', 'vessels', 'skin'];
const DEFAULT_COLORS = { plain: '#C9D3DA', info: '#00A99D', attention: '#D92D20', ghost: '#8FA3AD', rest: '#B8C4CC' };
const TAP_SLOP = 6; // px a pointer may move and still count as a tap

function bytesOf(data) {
  if (data instanceof ArrayBuffer) return Promise.resolve(data);
  if (typeof data === 'string' && data.startsWith('b64:')) {
    const bin = atob(data.slice(4));
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return Promise.resolve(out.buffer);
  }
  return fetch(data).then((r) => {
    if (!r.ok) throw new Error('twin3d: ' + r.status + ' for model file');
    return r.arrayBuffer();
  });
}

export function create(container, options = {}) {
  const renderer = new WebGLRenderer({ antialias: true, alpha: true, powerPreference: 'low-power' });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
  renderer.setClearColor(0x000000, 0);
  const canvas = renderer.domElement;
  canvas.style.cssText = 'display:block;width:100%;height:100%;touch-action:none;outline:none';
  container.appendChild(canvas);

  const scene = new Scene();
  scene.add(new AmbientLight(0xffffff, 0.55));
  scene.add(new HemisphereLight(0xffffff, 0x9aa7b0, 0.9));
  const key = new DirectionalLight(0xffffff, 1.6);
  const camera = new PerspectiveCamera(28, 1, 0.05, 30);
  camera.add(key);
  key.position.set(0.6, 0.9, 1.2);
  scene.add(camera);

  const controls = new OrbitControls(camera, canvas);
  controls.enableDamping = true;
  controls.dampingFactor = 0.12;
  controls.enablePan = true;
  controls.screenSpacePanning = true;
  controls.minPolarAngle = Math.PI * 0.12;
  controls.maxPolarAngle = Math.PI * 0.88;
  controls.zoomToCursor = true;

  const loader = new GLTFLoader();
  loader.setMeshoptDecoder(MeshoptDecoder);

  const views = {}; // name -> { root, groups: { KEY: mesh } }
  const loading = {};
  let state = { layer: 'organs', status: {}, selected: null, colors: {}, reset: 0 };
  let stops = null;
  let home = null; // { target, distance }
  let fly = null;
  let dirty = true;
  let disposed = false;

  const colors = () => Object.assign({}, DEFAULT_COLORS, options.colors || {}, state.colors || {});

  function material() {
    return new MeshStandardMaterial({ roughness: 0.62, metalness: 0.02, side: DoubleSide });
  }

  function provide(name, data) {
    if (views[name] || loading[name]) return loading[name] || Promise.resolve();
    loading[name] = bytesOf(data)
      .then((buffer) => loader.parseAsync(buffer, ''))
      .then((gltf) => {
        if (disposed) return;
        const groups = {};
        gltf.scene.traverse((o) => {
          if (!o.isMesh) return;
          if (!o.geometry.getAttribute('normal')) o.geometry.computeVertexNormals();
          o.material = material();
          let n = o;
          while (n && !/^[A-Z_]+$/.test(n.name || '')) n = n.parent;
          o.userData.group = n ? n.name : o.name;
          groups[o.userData.group] = o;
        });
        views[name] = { root: gltf.scene, groups };
        scene.add(gltf.scene);
        if (!home) frame();
        paint();
        if (options.onLoaded) options.onLoaded(name);
      })
      .catch((e) => {
        delete loading[name];
        if (options.onError) options.onError(name, String(e && e.message ? e.message : e));
      });
    return loading[name];
  }

  function frame() {
    const box = new Box3();
    Object.values(views).forEach((v) => box.expandByObject(v.root));
    if (box.isEmpty()) return;
    const size = box.getSize(new Vector3());
    const centre = box.getCenter(new Vector3());
    // tall enough for the body and wide enough for its arms (the female figure holds them apart)
    const half = Math.tan((camera.fov * Math.PI) / 360);
    const fit = Math.max(size.y / 2 / half, size.x / 2 / (half * Math.max(camera.aspect, 0.1)));
    home = { target: centre.clone(), distance: fit * 1.12 };
    controls.minDistance = fit * 0.12;
    controls.maxDistance = fit * 1.8;
    place(home.target, home.distance, 0);
  }

  function place(target, distance, azimuth) {
    controls.target.copy(target);
    camera.position.set(target.x + Math.sin(azimuth) * distance, target.y, target.z + Math.cos(azimuth) * distance);
    controls.update();
    dirty = true;
  }

  function paint() {
    backdrop();
    const c = colors();
    VIEWS.forEach((name) => {
      const v = views[name];
      if (!v) return;
      const active = name === state.layer;
      const ghost = !active && ((name === 'skin') || (name === 'skeleton' && state.layer !== 'skin'));
      v.root.visible = active || ghost;
      Object.entries(v.groups).forEach(([group, mesh]) => {
        const m = mesh.material;
        if (!active) {
          m.color.set(c.ghost);
          m.transparent = true;
          m.opacity = name === 'skin' ? 0.05 : 0.09;
          m.side = FrontSide;
          m.depthWrite = false;
          m.emissive.set(0x000000);
          m.emissiveIntensity = 0;
          mesh.renderOrder = name === 'skin' ? 3 : 2;
          // A view that was on show before is solid: without this its material stays so (a teal head over the organs).
          m.needsUpdate = true;
          return;
        }
        m.side = DoubleSide;
        const status = state.status[group];
        const rest = group === 'REST';
        const chosen = state.selected === group;
        const dimmed = state.selected && !chosen;
        // The chosen group takes its own colour (the body is teal, so a teal glow didn't show); red stays red.
        const tone = status === 'ATTENTION' ? c.attention : chosen && c.chosen ? c.chosen : status === 'INFO' ? c.info : c.plain;
        m.color.set(rest ? c.rest : tone);
        m.emissive.set(chosen ? m.color : 0x000000);
        m.emissiveIntensity = chosen ? 0.12 : 0;
        m.transparent = rest || !!dimmed;
        m.opacity = rest ? 0.3 : dimmed ? 0.22 : 1;
        m.depthWrite = !m.transparent;
        mesh.renderOrder = m.transparent ? 1 : 0;
        m.needsUpdate = true;
      });
    });
    dirty = true;
  }

  function focus(group) {
    const v = views[state.layer];
    if (!home) return;
    let target = home.target;
    let distance = home.distance;
    if (group && v && v.groups[group]) {
      const box = new Box3().setFromObject(v.groups[group]);
      const size = box.getSize(new Vector3());
      target = box.getCenter(new Vector3());
      distance = Math.min(home.distance, Math.max(size.length() * 2.4, home.distance * 0.5));
    }
    const dir = camera.position.clone().sub(controls.target).normalize();
    fly = { t: 0, fromT: controls.target.clone(), toT: target.clone(), fromP: camera.position.clone(), toP: target.clone().add(dir.multiplyScalar(distance)) };
  }

  function setState(next) {
    const s = typeof next === 'string' ? JSON.parse(next) : next;
    const before = state;
    state = {
      layer: s.layer || before.layer, status: s.status || {}, selected: s.selected || null, colors: s.colors || before.colors,
      reset: s.reset || 0,
    };
    stops = s.background || stops;
    paint();
    if (state.reset !== before.reset) resetView();
    else if (state.selected !== before.selected || state.layer !== before.layer) focus(state.selected);
  }

  // The stage's light behind the body: the host's colours, centre to edge.
  // Only once the view on show is drawn: until then the box stays clear and the app's pictures show through it.
  function backdrop() {
    if (!stops || !stops.length || !views[state.layer]) return;
    container.style.background = stops.length === 1
      ? stops[0]
      : 'radial-gradient(circle farthest-side at 50% 50%, ' + stops[0] + ' 0%, ' + stops[1] + ' 45%, ' + stops[stops.length - 1] + ' 100%)';
  }

  function resetView() {
    if (home) { fly = null; place(home.target, home.distance, 0); }
  }

  // tap an organ
  const ray = new Raycaster();
  let down = null;
  controls.enableZoom = false; // the wheel scrolls the page until the body is touched
  canvas.addEventListener('pointerdown', (e) => { down = { x: e.clientX, y: e.clientY }; fly = null; controls.enableZoom = true; });
  canvas.addEventListener('pointerleave', (e) => { if (e.pointerType === 'mouse') controls.enableZoom = false; });
  canvas.addEventListener('pointerup', (e) => {
    if (!down || Math.hypot(e.clientX - down.x, e.clientY - down.y) > TAP_SLOP) { down = null; return; }
    down = null;
    const v = views[state.layer];
    if (!v) return;
    const r = canvas.getBoundingClientRect();
    ray.setFromCamera(new Vector2(((e.clientX - r.left) / r.width) * 2 - 1, -((e.clientY - r.top) / r.height) * 2 + 1), camera);
    const hits = ray.intersectObjects(Object.values(v.groups).filter((m) => m.userData.group !== 'REST'), false);
    if (hits.length && options.onSelect) options.onSelect(hits[0].object.userData.group);
  });
  controls.addEventListener('change', () => { dirty = true; });

  function resize() {
    const w = container.clientWidth, h = container.clientHeight;
    if (!w || !h) return;
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
    dirty = true;
  }
  const watcher = typeof ResizeObserver !== 'undefined' ? new ResizeObserver(resize) : null;
  if (watcher) watcher.observe(container); else window.addEventListener('resize', resize);
  resize();

  function tick() {
    if (disposed) return;
    requestAnimationFrame(tick);
    if (fly) {
      fly.t = Math.min(1, fly.t + 0.06);
      const k = 1 - Math.pow(1 - fly.t, 3);
      controls.target.lerpVectors(fly.fromT, fly.toT, k);
      camera.position.lerpVectors(fly.fromP, fly.toP, k);
      if (fly.t >= 1) fly = null;
      dirty = true;
    }
    if (controls.update()) dirty = true;
    if (dirty) { dirty = false; renderer.render(scene, camera); }
  }
  tick();

  function dispose() {
    disposed = true;
    if (watcher) watcher.disconnect(); else window.removeEventListener('resize', resize);
    controls.dispose();
    Object.values(views).forEach((v) => v.root.traverse((o) => { if (o.isMesh) { o.geometry.dispose(); o.material.dispose(); } }));
    renderer.dispose();
    renderer.forceContextLoss();
    canvas.remove();
  }

  return { provide, setState, resetView, dispose, has: (name) => !!views[name], canvas };
}

export function supported() {
  try {
    const c = document.createElement('canvas');
    return !!(c.getContext('webgl2') || c.getContext('webgl'));
  } catch (e) {
    return false;
  }
}

// Phones: the page is the viewer. Messages to the app are plain text: ready, unsupported, loaded:<file>, error:<file>,
// select:<group>.
export function boot() {
  const send = (text) => {
    if (window.ShifaTwinHost) window.ShifaTwinHost.post(text);
    else if (window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.shifaTwin) {
      window.webkit.messageHandlers.shifaTwin.postMessage(text);
    }
  };
  if (!supported()) { send('unsupported'); return null; }
  const twin = create(document.getElementById('stage'), {
    onSelect: (k) => send('select:' + k),
    onLoaded: (n) => send('loaded:' + n),
    onError: (n) => send('error:' + n),
  });
  send('ready');
  return twin;
}

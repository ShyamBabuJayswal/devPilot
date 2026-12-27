import * as THREE from "three"

import { type Atlas, createAtlas, EXCERPTS, PLAIN, rowsAt, TILES } from "@/components/world/code-atlas"
import { type Clock, MOST_SHEETS, place, type Pose, random, SHEET, type Shot, shotOf } from "@/components/world/formations"
import { type Excerpt, type Formation, world } from "@/components/world/store"

export type Colors = Record<"background" | "sheet" | "text" | "keyword" | "string" | "accent", string>

const FOV = 38
const HALF_VIEW = Math.tan(THREE.MathUtils.degToRad(FOV / 2))

const vertexShader = /* glsl */ `
  attribute vec3 aState; // tile, glow, dim
  varying vec3 vState;
  varying vec3 vNormalWorld;
  varying vec3 vPlace;
  varying vec3 vFace;
  varying vec2 vUv;
  varying float vDepth;
  void main() {
    vec4 place = modelMatrix * instanceMatrix * vec4(position, 1.0);
    vec4 view = viewMatrix * place;
    vState = aState;
    vFace = normal;
    vNormalWorld = normalize(mat3(modelMatrix * instanceMatrix) * normal);
    vPlace = place.xyz;
    vUv = position.xy / vec2(${SHEET.width.toFixed(2)}, ${SHEET.height.toFixed(2)}) + 0.5;
    vDepth = -view.z;
    gl_Position = projectionMatrix * view;
  }
`

const fragmentShader = /* glsl */ `
  uniform sampler2D uAtlas;
  uniform sampler2D uShadowMap;
  uniform mat4 uShadowMatrix;
  uniform float uShadow;
  uniform float uLamp;
  uniform vec3 uLight;
  uniform vec3 uBackground;
  uniform vec3 uSheet;
  uniform vec3 uText;
  uniform vec3 uKeyword;
  uniform vec3 uString;
  uniform vec3 uAccent;
  uniform vec2 uFog;
  uniform vec4 uRows[${EXCERPTS}]; // printed from, printed to, answer from, answer to
  varying vec3 vState;
  varying vec3 vNormalWorld;
  varying vec3 vPlace;
  varying vec3 vFace;
  varying vec2 vUv;
  varying float vDepth;

  float inside(float value, vec2 range) {
    return step(range.x, value) * step(value, range.y);
  }

  /** 1 where the light arrives, 0 in the shadow of another sheet. */
  float lit(vec3 normal) {
    vec3 at = (uShadowMatrix * vec4(vPlace + normal * 0.09, 1.0)).xyz;
    if (any(lessThan(at, vec3(0.0))) || any(greaterThan(at, vec3(1.0)))) return 1.0;
    float open = 0.0;
    // A turned ring of samples gives a soft edge.
    float turn = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) * 6.2832;
    for (int i = 0; i < 6; i++) {
      float angle = turn + float(i) * 1.0472;
      vec2 offset = vec2(cos(angle), sin(angle)) * (i % 2 == 0 ? 0.0045 : 0.002);
      open += step(at.z - 0.002, textureLod(uShadowMap, at.xy + offset, 0.0).r);
    }
    return open / 6.0;
  }

  void main() {
    vec3 normal = normalize(vNormalWorld);
    float glow = vState.y;
    float tile = floor(vState.x + 0.5);
    int excerpt = int(tile) - ${PLAIN};
    vec3 color = uSheet;

    if (abs(vFace.z) > 0.5) {
      vec2 uv = vFace.z > 0.0 ? vUv : vec2(1.0 - vUv.x, vUv.y);
      vec2 cell = vec2(mod(tile, ${TILES}.0), ${TILES - 1}.0 - floor(tile / ${TILES}.0));
      vec3 ink = texture2D(uAtlas, (clamp(uv, 0.004, 0.996) + cell) / ${TILES}.0).rgb;
      if (excerpt >= 0) {
        vec4 rows = excerpt == 0 ? uRows[0] : excerpt == 1 ? uRows[1] : uRows[2];
        float row = 1.0 - uv.y;
        color = mix(color, uAccent, inside(row, rows.zw) * glow * 0.26);
        color = mix(color, uAccent, inside(row, rows.xy) * step(uv.x, 0.022) * glow);
      }
      color = mix(color, uText, ink.r * 0.9);
      color = mix(color, uKeyword, ink.g);
      color = mix(color, uString, ink.b);
    } else {
      color = mix(uSheet, uText, 0.22);
    }

    // One warm lamp from the upper left, and a cooler sky that fills the shadows.
    float open = uShadow > 0.0 ? mix(1.0, lit(normal), uShadow) : 1.0;
    float lamp = max(dot(normal, uLight), 0.0) * open;
    vec3 light = vec3(0.56, 0.575, 0.6) + (normal.y * 0.5 + 0.5) * 0.1 + lamp * uLamp * vec3(0.82, 0.79, 0.74);
    vec3 eye = normalize(cameraPosition - vPlace);
    float shine = pow(max(dot(normal, normalize(uLight + eye)), 0.0), 36.0) * open * 0.07;
    color = color * light * (1.0 + glow * 0.22 * uLamp) + shine * uLamp;

    color = mix(color, uBackground, max(smoothstep(uFog.x, uFog.y, vDepth), vState.z));
    gl_FragColor = vec4(color, 1.0);
  }
`

const LIGHT = new THREE.Vector3(-0.5, 0.72, 0.62).normalize()

const damp = THREE.MathUtils.damp

/** Lets the browser convert any CSS colour, such as oklch(), to plain red, green and blue. */
function toRgb(css: string) {
  const context = document.createElement("canvas").getContext("2d", { willReadFrequently: true })!
  context.fillStyle = css
  context.fillRect(0, 0, 1, 1)
  const [r, g, b] = context.getImageData(0, 0, 1, 1).data
  return new THREE.Vector3(r / 255, g / 255, b / 255)
}

function sheetGeometry() {
  const { width, height } = SHEET
  const x = width / 2
  const y = height / 2
  const r = 0.09
  const shape = new THREE.Shape()
  shape.moveTo(-x + r, -y)
  shape.lineTo(x - r, -y).quadraticCurveTo(x, -y, x, -y + r)
  shape.lineTo(x, y - r).quadraticCurveTo(x, y, x - r, y)
  shape.lineTo(-x + r, y).quadraticCurveTo(-x, y, -x, y - r)
  shape.lineTo(-x, -y + r).quadraticCurveTo(-x, -y, -x + r, -y)
  const geometry = new THREE.ExtrudeGeometry(shape, { depth: 0.05, bevelEnabled: false, curveSegments: 4 })
  return geometry.translate(0, 0, -0.025)
}

const newPose = (): Pose => ({
  position: new THREE.Vector3(),
  rotation: new THREE.Quaternion(),
  scale: 0,
  glow: 0,
  dim: 0,
})

/**
 * One set of code sheets that lives behind every page. Each page asks for a formation, and the same sheets
 * fly from the old one to the new one.
 */
export class WorldScene {
  private renderer: THREE.WebGLRenderer
  private scene = new THREE.Scene()
  private camera = new THREE.PerspectiveCamera(FOV, 1, 0.1, 200)
  private count = window.innerWidth < 768 ? 150 : MOST_SHEETS
  private sheets: THREE.InstancedMesh
  private state: THREE.InstancedBufferAttribute
  private material: THREE.ShaderMaterial
  private atlas: Atlas
  private texture: THREE.CanvasTexture
  private printed: Excerpt[] = []

  private lamp = new THREE.OrthographicCamera()
  private shadow: THREE.WebGLRenderTarget
  private depthOnly = new THREE.ShaderMaterial({
    vertexShader: `void main() {
      gl_Position = projectionMatrix * viewMatrix * modelMatrix * instanceMatrix * vec4(position, 1.0);
    }`,
    fragmentShader: `void main() { gl_FragColor = vec4(1.0); }`,
  })

  private poses: Pose[] = []
  private lastDepth: Float32Array
  /** How late and how fast each sheet moves, so that they do not all fly as one. */
  private wait: Float32Array
  private speed: Float32Array
  private from = newPose()
  private to = newPose()
  private matrix = new THREE.Matrix4()
  private scale = new THREE.Vector3()
  private point3 = new THREE.Vector3()

  private clock: Clock = { time: 0, flow: 0, spin: 0 }
  private pointer = new THREE.Vector2()
  private look = new THREE.Vector2()
  private view = { x: 0.5, y: 0.5, distance: 20, pitch: 0, yaw: 0, shadow: 0, size: 8, near: 10, far: 40, opacity: 0 }
  private framed = false
  private gathered = false
  private width = 1
  private height = 1

  /** The world only moves for a while after something happened. Energy eases it in and out. */
  private awakeUntil = 0
  private energy = 1
  private moving = false
  private mouse: { x: number; y: number } | null = null
  private pointed = -1
  private ray = new THREE.Raycaster()
  private localRay = new THREE.Ray()
  private box = new THREE.Box3(
    new THREE.Vector3(-SHEET.width / 2, -SHEET.height / 2, -0.03),
    new THREE.Vector3(SHEET.width / 2, SHEET.height / 2, 0.03)
  )

  private frame = 0
  private last = 0
  private ratio = Math.min(window.devicePixelRatio, 1.5)
  private pace = { frames: 0, time: 0, before: 0, settled: false }

  constructor(
    private canvas: HTMLCanvasElement,
    colors: Colors
  ) {
    this.renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true })
    const small = this.count < MOST_SHEETS
    this.atlas = small ? createAtlas(256, 320) : createAtlas(512, 640)
    this.texture = new THREE.CanvasTexture(this.atlas.canvas)
    this.texture.anisotropy = Math.min(4, this.renderer.capabilities.getMaxAnisotropy())
    const shadowSize = small ? 512 : 1024
    this.shadow = new THREE.WebGLRenderTarget(shadowSize, shadowSize, {
      depthTexture: new THREE.DepthTexture(shadowSize, shadowSize),
    })

    this.material = new THREE.ShaderMaterial({
      vertexShader,
      fragmentShader,
      uniforms: {
        uAtlas: { value: this.texture },
        uShadowMap: { value: this.shadow.depthTexture },
        uShadowMatrix: { value: new THREE.Matrix4() },
        uShadow: { value: 0 },
        uLamp: { value: 1 },
        uLight: { value: LIGHT },
        uRows: { value: Array.from({ length: EXCERPTS }, () => new THREE.Vector4()) },
        uBackground: { value: null },
        uSheet: { value: null },
        uText: { value: null },
        uKeyword: { value: null },
        uString: { value: null },
        uAccent: { value: null },
        uFog: { value: new THREE.Vector2(10, 40) },
      },
    })
    const geometry = sheetGeometry()
    this.state = new THREE.InstancedBufferAttribute(new Float32Array(this.count * 3), 3)
    this.state.setUsage(THREE.DynamicDrawUsage)
    geometry.setAttribute("aState", this.state)
    this.sheets = new THREE.InstancedMesh(geometry, this.material, this.count)
    this.sheets.instanceMatrix.setUsage(THREE.DynamicDrawUsage)
    this.sheets.frustumCulled = false

    this.scene.add(this.sheets)

    this.lastDepth = new Float32Array(this.count)
    this.wait = Float32Array.from({ length: this.count }, (_, index) => random(index + 0.71) * 0.35)
    this.speed = Float32Array.from({ length: this.count }, (_, index) => 2.6 + random(index + 0.5) * 2.6)
    for (let index = 0; index < this.count; index++) {
      this.poses.push(newPose())
    }
    this.setColors(colors)
    this.resize()
  }

  setColors(colors: Colors) {
    const { uniforms } = this.material
    uniforms.uBackground.value = toRgb(colors.background)
    uniforms.uSheet.value = toRgb(colors.sheet)
    uniforms.uText.value = toRgb(colors.text)
    uniforms.uKeyword.value = toRgb(colors.keyword)
    uniforms.uString.value = toRgb(colors.string)
    uniforms.uAccent.value = toRgb(colors.accent)
    // White paper needs less light than dark paper, or its print fades away.
    uniforms.uLamp.value = uniforms.uSheet.value.y > 0.5 ? 0.42 : 1
  }

  resize() {
    this.width = Math.max(this.canvas.clientWidth, 1)
    this.height = Math.max(this.canvas.clientHeight, 1)
    this.renderer.setPixelRatio(this.ratio)
    this.renderer.setSize(this.width, this.height, false)
  }

  /** Both values go from -1 to 1. */
  aim(x: number, y: number) {
    this.pointer.set(x, y)
  }

  /** Keeps the world moving for this long. It comes to rest by itself. */
  start(milliseconds = 1800) {
    this.awakeUntil = Math.max(this.awakeUntil, performance.now() + milliseconds)
    if (this.frame) return
    this.last = performance.now()
    const tick = (now: number) => {
      this.frame = requestAnimationFrame(tick)
      // The first frame can be stamped before start(), and a gap means the page was in the background.
      const gap = Math.max(now - this.last, 0)
      this.last = now
      this.keepPace(gap)
      const delta = Math.min(gap / 1000, 0.1)
      const active = now < this.awakeUntil || world.warp || (world.busy && !world.matches)
      this.energy = damp(this.energy, active ? 1 : 0, active ? 4 : 1.6, delta)
      this.draw(delta)
      if (!active && this.energy < 0.01 && !this.moving) this.stop()
    }
    this.frame = requestAnimationFrame(tick)
  }

  stop() {
    cancelAnimationFrame(this.frame)
    this.frame = 0
  }

  /** Shows the finished formation at once, for a paused world and for people who prefer no motion. */
  still() {
    if (!this.clock.time) this.clock.time = 3
    this.draw(1000, true)
  }

  dispose() {
    this.stop()
    this.sheets.geometry.dispose()
    this.sheets.dispose()
    this.texture.dispose()
    this.material.dispose()
    this.depthOnly.dispose()
    this.shadow.depthTexture?.dispose()
    this.shadow.dispose()
    this.renderer.dispose()
  }

  /** Draws fewer pixels on a slow computer, but only when that really helps. */
  private keepPace(gap: number) {
    const pace = this.pace
    if (pace.settled || gap > 200) return
    pace.time += gap
    if (++pace.frames < 60) return
    const average = pace.time / pace.frames
    pace.frames = pace.time = 0
    if (pace.before && average > pace.before * 0.9) {
      this.ratio /= 0.75
      pace.settled = true
    } else if (average > 24 && this.ratio > 0.8) {
      pace.before = average
      this.ratio *= 0.75
    } else {
      pace.settled = true
      return
    }
    this.resize()
  }

  /** Prints the excerpts when they change. */
  private print() {
    if (world.excerpts === this.printed) return
    this.printed = world.excerpts
    if (!this.printed.length) return
    this.printed.slice(0, EXCERPTS).forEach((excerpt, slot) => {
      const rows = this.atlas.drawExcerpt(slot, excerpt)
      const [from, to] = rowsAt(0, rows, rows)
      const { mark, startLine } = excerpt
      const [first, last] = mark ? rowsAt(mark[0] - startLine, mark[1] - startLine + 1, rows) : [2, 2]
      this.material.uniforms.uRows.value[slot].set(from, to, first, last)
    })
    this.texture.needsUpdate = true
  }

  private draw(delta: number, still = false) {
    this.moving = false
    this.print()
    const { stages } = world
    if (!stages.length) return
    const at = THREE.MathUtils.clamp(world.progress, 0, stages.length - 1)
    const first = stages[Math.floor(at)]
    const second = stages[Math.min(Math.floor(at) + 1, stages.length - 1)]
    const mix = at - Math.floor(at)

    if (!still) {
      const flowing = delta * this.energy
      this.clock.time += flowing
      this.clock.flow += flowing * (world.warp ? 34 : 2.2)
      this.clock.spin += flowing * (world.busy && !world.matches ? 1.5 : 0.22)
    }

    const visible = this.moveCamera(first, second, mix, delta)
    this.canvas.style.opacity = this.view.opacity.toFixed(3)
    if (!visible && this.view.opacity < 0.01) return

    // Sheets leaving the portal go back to its far end without flying through the picture.
    const inPortal = (mix ? second : first).name === "portal"
    for (let index = 0; index < this.count; index++) {
      const pose = this.poses[index]
      const target = this.from
      place(first.name, index, this.count, this.clock, target)
      if (mix > 0 && first !== second) {
        // Each sheet leaves at its own moment.
        const wait = this.wait[index]
        const own = THREE.MathUtils.smootherstep(mix, wait, wait + 0.65)
        place(second.name, index, this.count, this.clock, this.to)
        target.position.lerp(this.to.position, own)
        target.rotation.slerp(this.to.rotation, own)
        target.scale += (this.to.scale - target.scale) * own
        target.glow += (this.to.glow - target.glow) * own
        target.dim += (this.to.dim - target.dim) * own
      }
      if (!this.gathered) {
        // The first formation starts wide and small, and pulls itself together.
        pose.position.copy(target.position).multiplyScalar(1.5)
        pose.rotation.copy(target.rotation)
        pose.scale = target.scale * 0.3
      }
      const jumped = inPortal && Math.abs(target.position.z - this.lastDepth[index]) > 25
      this.lastDepth[index] = target.position.z
      const near =
        still || (jumped && pose.scale > 0.9)
          ? 1
          : 1 - Math.exp(-(this.speed[index] + (world.warp ? 20 : 0)) * delta)
      if (index === this.pointed) target.scale *= 1.18
      this.moving ||=
        pose.position.distanceToSquared(target.position) > 1e-4 ||
        Math.abs(pose.scale - target.scale) + Math.abs(pose.glow - target.glow) + Math.abs(pose.dim - target.dim) > 0.01
      pose.position.lerp(target.position, near)
      pose.rotation.slerp(target.rotation, near)
      pose.scale += (target.scale - pose.scale) * near
      pose.glow += (target.glow - pose.glow) * near
      pose.dim += (target.dim - pose.dim) * near

      this.matrix.compose(pose.position, pose.rotation, this.scale.setScalar(Math.max(pose.scale, 0.0001)))
      this.sheets.setMatrixAt(index, this.matrix)
      const tile = index < Math.min(this.printed.length, EXCERPTS) ? PLAIN + index : (index * 7) % PLAIN
      this.state.setXYZ(index, tile, pose.glow, pose.dim)
    }
    this.gathered = true
    this.sheets.instanceMatrix.needsUpdate = true
    this.state.needsUpdate = true
    if (this.view.shadow > 0.01) this.drawShadows()
    this.renderer.render(this.scene, this.camera)
    this.moveLabels((mix > 0.5 ? second : first).name)
    this.point()
  }

  private moveCamera(first: (typeof world.stages)[0], second: typeof first, mix: number, delta: number) {
    const a = this.frameFor(first)
    const b = first === second ? a : this.frameFor(second)
    const view = this.view
    const visible = Boolean(a || b)
    const start = a ?? b
    const end = b ?? a
    if (start && end) {
      const ease = THREE.MathUtils.smootherstep(mix, 0, 1)
      const instant = !this.framed || delta > 1
      this.framed = true
      for (const key of ["x", "y", "distance", "pitch", "yaw", "shadow", "size", "near", "far"] as const) {
        const goal = start[key] + (end[key] - start[key]) * ease
        this.moving ||= !instant && Math.abs(goal - view[key]) > 0.004
        view[key] = instant ? goal : damp(view[key], goal, 3.2, delta)
      }
    }
    this.moving ||= Math.abs(view.opacity - (visible ? 1 : 0)) > 0.005
    view.opacity = damp(view.opacity, visible ? 1 : 0, 4, delta)

    this.moving ||= this.look.distanceToSquared(this.pointer) > 1e-4
    this.look.lerp(this.pointer, 1 - Math.exp(-3 * delta))
    const pitch = view.pitch + this.look.y * 0.09
    const yaw = view.yaw + this.look.x * 0.16
    this.camera.position.set(
      Math.sin(yaw) * Math.cos(pitch) * view.distance,
      Math.sin(pitch) * view.distance,
      Math.cos(yaw) * Math.cos(pitch) * view.distance
    )
    this.camera.lookAt(0, 0, 0)
    this.camera.aspect = this.width / this.height
    // Slides the picture so that the formation sits in its slot.
    this.camera.setViewOffset(
      this.width,
      this.height,
      (0.5 - view.x) * this.width,
      (0.5 - view.y) * this.height,
      this.width,
      this.height
    )
    this.material.uniforms.uFog.value.set(view.near, view.far)
    this.material.uniforms.uShadow.value = view.shadow > 0.01 ? view.shadow : 0
    return visible
  }

  /** Sees the sheets from the lamp, to know which ones stand in the light. */
  private drawShadows() {
    const { lamp } = this
    const { size } = this.view
    lamp.left = lamp.bottom = -size
    lamp.right = lamp.top = size
    lamp.near = 0
    lamp.far = size * 4
    lamp.position.copy(LIGHT).multiplyScalar(size * 2)
    lamp.lookAt(0, 0, 0)
    lamp.updateProjectionMatrix()
    lamp.updateMatrixWorld()
    this.scene.overrideMaterial = this.depthOnly
    this.renderer.setRenderTarget(this.shadow)
    this.renderer.render(this.scene, lamp)
    this.renderer.setRenderTarget(null)
    this.scene.overrideMaterial = null
    // From -1..1 to 0..1, which is how a texture is read.
    this.material.uniforms.uShadowMatrix.value
      .makeTranslation(0.5, 0.5, 0.5)
      .scale(this.scale.setScalar(0.5))
      .multiply(lamp.projectionMatrix)
      .multiply(lamp.matrixWorldInverse)
  }

  /** Remembers where the mouse is, or null when it is not over the world. */
  hover(mouse: { x: number; y: number } | null) {
    this.mouse = mouse
    const before = this.pointed
    this.point()
    return before !== this.pointed
  }

  /** The file on the sheet at this place on the screen. */
  linkAt(x: number, y: number) {
    const index = this.sheetAt(x, y)
    const label = index < world.matches ? world.labels[index] : null
    return label instanceof HTMLAnchorElement ? label.href : world.links[index]?.href
  }

  private sheetAt(x: number, y: number) {
    this.ray.setFromCamera(new THREE.Vector2((x / this.width) * 2 - 1, 1 - (y / this.height) * 2), this.camera)
    let nearest = Infinity
    let found = -1
    for (let index = 0; index < this.count; index++) {
      const pose = this.poses[index]
      if (pose.scale < 0.1) continue
      this.matrix.compose(pose.position, pose.rotation, this.scale.setScalar(pose.scale)).invert()
      this.localRay.copy(this.ray.ray).applyMatrix4(this.matrix)
      const hit = this.localRay.intersectBox(this.box, this.point3)
      if (!hit) continue
      const distance = hit.applyMatrix4(this.matrix.invert()).distanceTo(this.camera.position)
      if (distance < nearest) {
        nearest = distance
        found = index
      }
    }
    return found
  }

  private point() {
    const index = this.mouse && world.links.length ? this.sheetAt(this.mouse.x, this.mouse.y) : -1
    const link = index >= world.matches ? world.links[index] : undefined
    const front = index >= 0 && index < world.matches
    this.pointed = link ? index : -1
    document.documentElement.style.cursor = link || front ? "pointer" : ""
    const { tip } = world
    if (!tip) return
    tip.style.opacity = link ? "1" : "0"
    if (!link) return
    if (tip.textContent !== link.text) tip.textContent = link.text
    this.follow(tip, this.poses[index])
  }

  /** Puts an element just below a sheet. */
  private follow(element: HTMLElement, pose: Pose) {
    this.point3.copy(pose.position)
    this.point3.y -= (SHEET.height / 2) * pose.scale + 0.12
    this.point3.project(this.camera)
    const x = ((this.point3.x + 1) / 2) * this.width
    const y = ((1 - this.point3.y) / 2) * this.height
    element.style.transform = `translate(${x.toFixed(1)}px, ${y.toFixed(1)}px) translateX(-50%)`
  }

  /** The camera settings that fit a formation in its slot, or null while the slot is hidden. */
  private frameFor({ name, slot }: (typeof world.stages)[0]) {
    const box = slot?.getBoundingClientRect()
    if (!box?.width || !box.height) return null
    const shot: Shot = shotOf(name, this.count)
    const distance =
      shot.distance ??
      (this.height / HALF_VIEW) *
        (shot.tall
          ? Math.max(shot.radius / box.width, shot.tall / box.height)
          : shot.radius / Math.min(box.width, box.height))
    return {
      x: (box.left + box.width / 2) / this.width,
      y: (box.top + box.height / 2) / this.height,
      distance,
      pitch: shot.pitch,
      yaw: shot.yaw,
      shadow: shot.shadow,
      size: shot.radius * 1.5,
      near: distance + shot.radius * shot.fog[0],
      far: distance + shot.radius * shot.fog[1],
    }
  }

  private moveLabels(name: Formation) {
    const named = name === "ask" || name === "sphere"
    world.labels.forEach((label, index) => {
      const pose = this.poses[index]
      if (!label || !pose) return
      this.follow(label, pose)
      label.style.opacity = !named ? "0" : String(THREE.MathUtils.smoothstep(pose.glow, 0.6, 0.95))
    })
  }
}

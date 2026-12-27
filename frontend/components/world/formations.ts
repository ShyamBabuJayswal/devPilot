import * as THREE from "three"

import { type Formation, world } from "@/components/world/store"

export const SHEET = { width: 1.6, height: 2 }

export type Pose = {
  position: THREE.Vector3
  rotation: THREE.Quaternion
  scale: number
  /** Brightens a sheet, and marks the answer on an excerpt. */
  glow: number
  /** Fades the sheet into the background. */
  dim: number
}

export type Shot = {
  /** Half the size of the formation, which has to fit in its slot. */
  radius: number
  /** Half its height, when it is taller than it is wide. */
  tall?: number
  /** A fixed camera distance, for formations that surround the camera. */
  distance?: number
  pitch: number
  yaw: number
  /** How dark shadows are. */
  shadow: number
  /** Where the fog starts and ends, in radii from the centre. */
  fog: [number, number]
}

/** Clocks that can speed up and slow down without a jump. */
export type Clock = { time: number; flow: number; spin: number }

export const PORTAL_LENGTH = 62
const PER_RING = 13
const GOLDEN = Math.PI * (3 - Math.sqrt(5))
const CENTRES = [
  [0, 0.4, 0],
  [4.4, 2.2, 1],
  [-4.2, 2.4, -1.4],
  [3.4, -2.8, -2],
  [-3.6, -2.4, 2],
  [0.4, 4.6, -2.6],
  [0.2, -4.8, 0.6],
]

/** The same "random" number for the same seed, so every sheet keeps its place. */
export function random(seed: number) {
  const value = Math.sin(seed * 127.1 + 311.7) * 43758.5453
  return value - Math.floor(value)
}

// Worked out once, because every sheet needs them on every frame.
export const MOST_SHEETS = 240
const FIRST = Float32Array.from({ length: MOST_SHEETS }, (_, index) => random(index))
const SECOND = Float32Array.from({ length: MOST_SHEETS }, (_, index) => random(index + 0.37))

const euler = new THREE.Euler()
const basis = new THREE.Matrix4()
const axisX = new THREE.Vector3()
const axisY = new THREE.Vector3(0, 0, 1)
const axisZ = new THREE.Vector3()

const turn = (pose: Pose, x: number, y: number, z = 0) =>
  pose.rotation.setFromEuler(euler.set(x, y, z, "YXZ"))

function towerSize(files: number) {
  const perLayer = THREE.MathUtils.clamp(Math.round(Math.sqrt(files) * 1.25), 5, 22)
  const layers = Math.ceil(files / perLayer)
  return { perLayer, layers, radius: Math.max((perLayer * 1.85) / (Math.PI * 2), 1.5) }
}
const shownFiles = (count: number) => THREE.MathUtils.clamp(world.files || 60, 1, count)
const sphereRadius = (files: number) => 1.6 + Math.sqrt(files) * 0.36

const FRONT_RADIUS = 4.6
/** Files at the front grow with the ball behind them, so their code stays readable. */
const frontZoom = (files: number) => Math.max((sphereRadius(files) + 1) / FRONT_RADIUS, 1)

export function shotOf(name: Formation, count: number): Shot {
  switch (name) {
    case "storm":
      return { radius: 7, pitch: 0.16, yaw: 0, shadow: 0.8, fog: [0.3, 2] }
    case "catalogue":
      return { radius: 9.4, pitch: 0.5, yaw: 0.62, shadow: 0.8, fog: [0.5, 1.7] }
    case "clusters":
      return { radius: 7, pitch: 0.12, yaw: 0.2, shadow: 0.8, fog: [0.3, 1.8] }
    case "ask":
      return { radius: 5.6, pitch: 0.04, yaw: 0, shadow: 0.8, fog: [0.4, 2.4] }
    case "portal":
      return { radius: 10, distance: 10, pitch: 0, yaw: 0, shadow: 0, fog: [0.6, 3.6] }
    case "tower": {
      const { layers, radius } = towerSize(shownFiles(count))
      return {
        radius: Math.max((layers * 2.2) / 2, radius) + 1.3,
        pitch: 0.24,
        yaw: 0,
        shadow: 0.8,
        fog: [0.3, 1.9],
      }
    }
    case "sphere": {
      const zoom = frontZoom(shownFiles(count))
      return {
        radius: world.matches ? FRONT_RADIUS * zoom : sphereRadius(shownFiles(count)) + 1,
        tall: world.matches ? (world.matches * 1.85 + 1.9) * zoom : undefined,
        pitch: 0.06,
        yaw: 0,
        shadow: 0.8,
        fog: [0.3, 1.9],
      }
    }
  }
}

/** Puts one sheet in its place for a formation at this moment. */
export function place(name: Formation, index: number, count: number, clock: Clock, pose: Pose) {
  const { time, spin } = clock
  const a = FIRST[index]
  const b = SECOND[index]
  pose.scale = 1
  pose.glow = 0
  pose.dim = 0

  switch (name) {
    case "storm": {
      if (index === 0) {
        // One readable sheet in the eye of the storm.
        pose.position.set(0, Math.sin(time * 0.8) * 0.18, 2)
        turn(pose, -0.06, Math.sin(time * 0.45) * 0.4)
        pose.scale = 2.3
        pose.glow = 1
        return
      }
      const radius = 4.6 + 4 * Math.sqrt(a)
      const angle = index * GOLDEN + (time * 1.1) / radius
      const front = Math.max(Math.cos(angle), 0)
      const height = (b - 0.5) * (3 + radius * 0.8)
      pose.position.set(
        Math.sin(angle) * radius,
        // Leave the view of the middle sheet open.
        Math.sign(height) * Math.max(Math.abs(height), front * 5),
        Math.cos(angle) * radius
      )
      turn(
        pose,
        (a - 0.5) * 1.1 + Math.sin(time * 0.6 + index) * 0.12,
        angle + (b - 0.5) * 1.4,
        (a - 0.5) * 0.7
      )
      pose.scale = 0.5 + b * 0.45
      return
    }
    case "catalogue": {
      const columns = Math.max(4, Math.round(Math.sqrt(count / 3.4)))
      const rows = Math.ceil(count / columns)
      const x = ((index % columns) - (columns - 1) / 2) * 1.8
      const z = (Math.floor(index / columns) - (rows - 1) / 2) * (17 / rows)
      const scan = ((time * 0.2) % 1) * 24 - 12
      const lift = Math.exp(-((z - scan) ** 2) * 0.9)
      pose.position.set(x, lift * 1.5 - 0.4, z)
      turn(pose, -0.12 - lift * 0.12, 0)
      pose.glow = lift
      return
    }
    case "clusters":
    case "ask": {
      const found = name === "ask" && index < 3
      if (found) {
        const side = index - 1
        pose.position.set(side * 3.1, 0.3 - Math.abs(side) * 0.3 + Math.sin(time * 0.9 + index) * 0.08, 3.6)
        turn(pose, -0.03, -side * 0.34)
        pose.scale = 1.55
        pose.glow = 1
        return
      }
      const centre = CENTRES[index % CENTRES.length]
      const place = Math.floor(index / CENTRES.length)
      const total = count / CENTRES.length
      const up = 1 - (2 * (place + 0.5)) / total
      const angle = place * GOLDEN + time * 0.25
      const flat = Math.sqrt(Math.max(1 - up * up, 0))
      const radius = 1.15 + a * 0.75
      const orbit = time * 0.12
      const x = centre[0] + Math.sin(angle) * flat * radius
      const z = centre[2] + Math.cos(angle) * flat * radius
      pose.position.set(
        x * Math.cos(orbit) + z * Math.sin(orbit),
        centre[1] + up * radius,
        z * Math.cos(orbit) - x * Math.sin(orbit)
      )
      turn(pose, -up * 0.9, angle + orbit)
      pose.scale = 0.42
      if (name === "ask") {
        pose.position.multiplyScalar(1.25)
        pose.position.z -= 4
        pose.dim = 0.45
      }
      return
    }
    case "portal": {
      const rings = Math.ceil(count / PER_RING)
      const ring = Math.floor(index / PER_RING)
      const angle = ((index % PER_RING) / PER_RING) * Math.PI * 2 + ring * 0.21 + time * 0.03
      const depth =
        ((((ring / rings) * PORTAL_LENGTH - clock.flow) % PORTAL_LENGTH) + PORTAL_LENGTH) % PORTAL_LENGTH
      const radius = 5.6 + a * 0.9
      pose.position.set(Math.cos(angle) * radius, Math.sin(angle) * radius, 13 - depth)
      // Print faces the middle, and lines run around the tunnel.
      axisZ.set(-Math.cos(angle), -Math.sin(angle), 0)
      axisX.crossVectors(axisY, axisZ)
      pose.rotation.setFromRotationMatrix(basis.makeBasis(axisX, axisY, axisZ))
      pose.scale = 1.25
      pose.glow = a > 0.93 ? 1 : 0
      return
    }
    case "tower": {
      const files = shownFiles(count)
      if (index >= files) return hide(pose)
      const { perLayer, layers, radius } = towerSize(files)
      const layer = Math.floor(index / perLayer)
      const onLayer = Math.min(perLayer, files - layer * perLayer)
      const angle = ((index % perLayer) / onLayer) * Math.PI * 2 + spin + layer * 0.16
      pose.position.set(
        Math.sin(angle) * radius,
        (layer - (layers - 1) / 2) * 2.2 + Math.sin(time * 0.8 + index) * 0.04,
        Math.cos(angle) * radius
      )
      turn(pose, 0, angle)
      // Sheets light up from the bottom as the repo is read.
      const at = (index + 0.5) / files
      if (world.indexed < 1) {
        pose.dim = at > world.indexed ? 0.72 : 0
        pose.glow = Math.max(0, 1 - Math.abs(at - world.indexed) * 9)
      }
      return
    }
    case "sphere": {
      const files = shownFiles(count)
      if (index < world.matches) {
        const zoom = frontZoom(files)
        const row = (world.matches - 1) / 2 - index
        const side = world.matches > 1 ? (index % 2 ? 0.45 : -0.45) : 0
        pose.position.set(side * zoom, (row * 3.75 + 0.25) * zoom, sphereRadius(files) + 1.5)
        turn(pose, 0, (index % 2 ? -1 : 1) * (0.2 + Math.sin(time * 0.7 + index) * 0.06))
        pose.scale = 1.6 * zoom
        pose.glow = 1
        return
      }
      if (index >= Math.max(files, world.matches)) return hide(pose)
      const up = 1 - (2 * (index + 0.5)) / files
      const flat = Math.sqrt(Math.max(1 - up * up, 0))
      const angle = index * GOLDEN + spin
      const radius = sphereRadius(files)
      pose.position.set(Math.sin(angle) * flat * radius, up * radius, Math.cos(angle) * flat * radius)
      turn(pose, -Math.asin(up) * 0.8, angle)
      pose.scale = 0.72
      pose.dim = world.matches ? 0.5 : 0
      // While searching, light runs from top to bottom.
      if (world.busy && !world.matches) pose.glow = Math.max(0, 1 - Math.abs(up - Math.cos(time * 2.4)) * 3)
      return
    }
  }
}

function hide(pose: Pose) {
  pose.position.set(0, 0, 0)
  pose.rotation.identity()
  pose.scale = 0
}

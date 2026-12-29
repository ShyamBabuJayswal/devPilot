import type { Overview } from "@/lib/api"

export const NODE = { width: 200, height: 72 }
const GAP = { x: 40, y: 72 }
const PER_ROW = 4
export const WIDTH = PER_ROW * NODE.width + (PER_ROW - 1) * GAP.x

export type Box = { x: number; y: number }

/** Puts every part below the parts that use it, in rows of at most four. */
export function layOut({ parts, links }: Pick<Overview, "parts" | "links">) {
  const uses = new Map(parts.map(({ id }) => [id, links.filter(({ from }) => from === id).map(({ to }) => to)]))
  const level = new Map(parts.map(({ id }) => [id, 0]))
  const place = (id: string, depth: number, above: Set<string>) => {
    // Parts can use each other in a circle. The link that closes it goes back up.
    if (above.has(id)) return
    if (depth > level.get(id)!) level.set(id, depth)
    else if (above.size) return
    const path = new Set(above).add(id)
    uses.get(id)!.forEach((next) => place(next, level.get(id)! + 1, path))
  }
  const used = new Set(links.map(({ to }) => to))
  parts.filter(({ id }) => !used.has(id)).forEach(({ id }) => place(id, 0, new Set()))
  parts.filter(({ id }) => used.has(id) && !level.get(id)).forEach(({ id }) => place(id, 0, new Set()))

  const boxes = new Map<string, Box>()
  const centre = (id: string) => boxes.get(id)!.x + NODE.width / 2
  let row = 0
  for (const depth of [...new Set(level.values())].sort((a, b) => a - b)) {
    // Parts stand under the ones that use them, so that fewer lines cross.
    const wish = (id: string) => {
      const users = links.filter(({ from, to }) => to === id && boxes.has(from)).map(({ from }) => centre(from))
      return users.length ? users.reduce((sum, x) => sum + x, 0) / users.length : WIDTH / 2
    }
    const ids = parts
      .filter(({ id }) => level.get(id) === depth)
      .map(({ id }) => ({ id, wish: wish(id) }))
      .sort((a, b) => a.wish - b.wish)
    for (let start = 0; start < ids.length; start += PER_ROW, row++) {
      const some = ids.slice(start, start + PER_ROW)
      const left = (WIDTH - some.length * NODE.width - (some.length - 1) * GAP.x) / 2
      some.forEach(({ id }, index) =>
        boxes.set(id, { x: left + index * (NODE.width + GAP.x), y: row * (NODE.height + GAP.y) })
      )
    }
  }
  return { boxes, height: row * (NODE.height + GAP.y) - GAP.y }
}

/** A line from the edge of one box to the edge of another. */
export function curve(from: Box, to: Box) {
  const x1 = from.x + NODE.width / 2
  const x2 = to.x + NODE.width / 2
  if (from.y === to.y) {
    const right = to.x > from.x
    const start = right ? from.x + NODE.width : from.x
    const end = right ? to.x : to.x + NODE.width
    const y = from.y + NODE.height / 2
    // Neighbours get a straight line, and others an arc below the boxes between them.
    if (Math.abs(to.x - from.x) <= NODE.width + GAP.x) return `M${start},${y} L${end},${y}`
    const bottom = from.y + NODE.height
    return `M${x1},${bottom} C${x1},${bottom + 48} ${x2},${bottom + 48} ${x2},${bottom}`
  }
  const down = to.y > from.y
  // Lines that go back up keep to one side, so they do not cover the ones going down.
  const aside = down ? 0 : 24
  const y1 = down ? from.y + NODE.height : from.y
  const y2 = down ? to.y : to.y + NODE.height
  const bend = (y2 - y1) / 2
  return `M${x1 + aside},${y1} C${x1 + aside},${y1 + bend} ${x2 + aside},${y2 - bend} ${x2 + aside},${y2}`
}

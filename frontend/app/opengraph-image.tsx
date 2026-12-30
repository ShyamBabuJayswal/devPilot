import { ImageResponse } from "next/og"

export const alt = "DevPilot: understand any GitHub repo by asking it questions"
export const size = { width: 1200, height: 630 }
export const contentType = "image/png"

/** The same made-up file as on the home page, as [indent, width] of each line. */
const LINES = [[0, 250], [1, 220], [0, 0], [1, 300], [2, 260], [1, 30], [0, 0], [1, 180], [0, 30]]
const FOUND = [3, 4, 5]

/** The picture that chat apps and social networks show next to a link to DevPilot. */
export default function Image() {
  return new ImageResponse(
    (
      <div style={{ width: "100%", height: "100%", display: "flex", background: "#09090b", color: "#fafafa", padding: 72 }}>
        <div style={{ display: "flex", flexDirection: "column", justifyContent: "space-between", width: 610 }}>
          <div style={{ display: "flex", fontSize: 34 }}>DevPilot</div>
          <div style={{ display: "flex", fontSize: 68, lineHeight: 1.1, letterSpacing: -2 }}>
            Understand any GitHub repo by asking it questions
          </div>
          <div style={{ display: "flex", fontSize: 28, color: "#a1a1aa" }}>Answers link to the files and lines they used</div>
        </div>
        <div style={{ display: "flex", flex: 1, alignItems: "center", justifyContent: "flex-end" }}>
          <div
            style={{
              display: "flex",
              flexDirection: "column",
              width: 390,
              padding: "28px 0",
              borderRadius: 16,
              background: "#27272a",
              border: "1px solid #3f3f46",
            }}
          >
            {LINES.map(([indent, width], index) => (
              <div
                key={index}
                style={{
                  display: "flex",
                  alignItems: "center",
                  height: 40,
                  paddingLeft: 28 + indent * 28,
                  background: FOUND.includes(index) ? "#a3004c" : "#27272a",
                }}
              >
                <div style={{ width, height: 12, borderRadius: 6, background: FOUND.includes(index) ? "#fafafa" : "#71717a" }} />
              </div>
            ))}
          </div>
        </div>
      </div>
    ),
    size
  )
}

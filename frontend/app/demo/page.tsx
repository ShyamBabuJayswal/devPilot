import type { Metadata } from "next"

import { DemoScreen } from "@/components/demo/demo-screen"

export const metadata: Metadata = {
  title: "Demo | DevPilot",
  description: "Ask DevPilot about its own code, without an account",
}

export default function DemoPage() {
  return (
    <div className="flex h-dvh flex-col">
      <DemoScreen />
    </div>
  )
}

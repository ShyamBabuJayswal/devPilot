import type { Metadata } from "next"

import { DemoOverview } from "@/components/overview/overview-screen"

export const metadata: Metadata = { title: "Demo overview | DevPilot" }

export default function DemoOverviewPage() {
  return <DemoOverview />
}

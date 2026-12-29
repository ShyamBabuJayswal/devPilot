import type { Metadata } from "next"

import { RequireUser } from "@/components/app/session"
import { RepoOverview } from "@/components/overview/overview-screen"

export const metadata: Metadata = { title: "Overview | DevPilot" }

export default async function OverviewPage({ params }: PageProps<"/repos/[repoId]/overview">) {
  const { repoId } = await params
  return (
    <RequireUser>
      <RepoOverview repoId={repoId} />
    </RequireUser>
  )
}

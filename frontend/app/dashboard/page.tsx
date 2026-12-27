import type { Metadata } from "next"

import { Header } from "@/components/app/header"
import { RequireUser } from "@/components/app/session"
import { Dashboard } from "@/components/repos/dashboard"

export const metadata: Metadata = { title: "Your repos | DevPilot" }

export default function DashboardPage() {
  return (
    <>
      <Header />
      <RequireUser>
        <Dashboard />
      </RequireUser>
    </>
  )
}

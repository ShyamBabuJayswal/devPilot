import type { Metadata } from "next"

import { AdminPanel } from "@/components/admin/admin-panel"
import { Header } from "@/components/app/header"
import { RequireAdmin } from "@/components/app/session"

export const metadata: Metadata = { title: "Admin | DevPilot" }

export default function AdminPage() {
  return (
    <>
      <Header />
      <RequireAdmin>
        <AdminPanel />
      </RequireAdmin>
    </>
  )
}

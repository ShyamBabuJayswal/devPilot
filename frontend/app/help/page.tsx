import type { Metadata } from "next"

import { Header } from "@/components/app/header"
import { HelpForm } from "@/components/app/help-form"
import { RequireUser } from "@/components/app/session"

export const metadata: Metadata = { title: "Help | DevPilot" }

export default function HelpPage() {
  return (
    <>
      <Header />
      <RequireUser>
        <HelpForm />
      </RequireUser>
    </>
  )
}
